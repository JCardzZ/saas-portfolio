package dev.portfolio.application.service;

import dev.portfolio.application.port.in.JobCopilotUseCase;
import dev.portfolio.application.port.out.CareerStoryPort;
import dev.portfolio.application.port.out.GeminiAiPort;
import dev.portfolio.application.port.out.JobBoardPort;
import dev.portfolio.application.port.out.JobOfferRepositoryPort;
import dev.portfolio.application.port.out.RateLimiterPort;
import dev.portfolio.domain.exception.AiServiceUnavailableException;
import dev.portfolio.domain.exception.InvalidRequestException;
import dev.portfolio.domain.exception.RateLimitExceededException;
import dev.portfolio.domain.exception.ResourceNotFoundException;
import dev.portfolio.domain.exception.SystemUnavailableException;
import dev.portfolio.domain.model.CvLanguage;
import dev.portfolio.domain.model.RateLimitDecision;
import dev.portfolio.domain.model.RateLimitPolicy;
import dev.portfolio.domain.model.jobs.JobBoard;
import dev.portfolio.domain.model.jobs.JobBoardLink;
import dev.portfolio.domain.model.jobs.JobFitDomain;
import dev.portfolio.domain.model.jobs.JobOfferAnalysisDomain;
import dev.portfolio.domain.model.jobs.JobOfferDomain;
import dev.portfolio.domain.model.jobs.JobOfferStatus;
import dev.portfolio.domain.model.jobs.JobWorkMode;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

/**
 * Copiloto de búsqueda de empleo: captura una oferta pegada por el administrador, pide al modelo
 * sus datos y su encaje con la trayectoria, y la guarda.
 * <p>
 * El texto de la oferta viene de un portal que no controlamos y lo que responde el modelo sale de
 * ese texto: los dos se tratan como datos. La entrada se acota antes de ir al modelo y de la
 * respuesta solo sobrevive lo que encaja en la forma, los tamaños y los rangos esperados.
 * <p>
 * Sin texto, la oferta se lee de su portal solo si el enlace es de uno compatible ({@link JobBoard}):
 * se reconoce la empresa y el id ({@link JobBoardLink}) y el adaptador llama a la API pública del
 * portal, nunca a la dirección pegada. Cualquier otro enlace solo se guarda. Nada de esto se publica
 * en la telemetría (es pública) ni entra en el índice del asistente.
 */
public class JobCopilotService implements JobCopilotUseCase {

    static final int MIN_DESCRIPTION_LENGTH = 80;
    static final int MAX_DESCRIPTION_LENGTH = 20_000;
    static final int MAX_URL_LENGTH = 2048;
    static final int MAX_REQUIREMENTS = 15;
    static final int MAX_POINTS = 8;
    /** Comparte la cuota diaria del asistente: es el mismo proveedor y la misma capa gratuita. */
    static final String AI_QUOTA_KEY = RAGService.GLOBAL_RATE_LIMIT_KEY;
    private static final String UNTITLED = "Oferta sin título";
    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");
    private static final Pattern HTML_COMMENT = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern LANGUAGE = Pattern.compile("^[a-z]{2}$");

    private final JobOfferRepositoryPort repository;
    private final CareerStoryPort careerStory;
    private final GeminiAiPort ai;
    private final JobBoardPort jobBoard;
    private final RateLimiterPort rateLimiter;
    private final RateLimitPolicy quota;
    private final Clock clock;

    public JobCopilotService(JobOfferRepositoryPort repository, CareerStoryPort careerStory, GeminiAiPort ai,
                             JobBoardPort jobBoard, RateLimiterPort rateLimiter, RateLimitPolicy quota, Clock clock) {
        this.repository = repository;
        this.careerStory = careerStory;
        this.ai = ai;
        this.jobBoard = jobBoard;
        this.rateLimiter = rateLimiter;
        this.quota = quota;
        this.clock = clock;
    }

    @Override
    public JobOfferDomain capture(String description, String sourceUrl) {
        String url = validUrl(sourceUrl);
        String offer = description == null ? "" : description.strip();
        if (offer.isEmpty()) {
            offer = readFromBoard(url);
        }
        if (offer.length() < MIN_DESCRIPTION_LENGTH) {
            throw new InvalidRequestException("Pega el texto completo de la oferta (al menos %d caracteres)".formatted(MIN_DESCRIPTION_LENGTH));
        }
        if (offer.length() > MAX_DESCRIPTION_LENGTH) {
            throw new InvalidRequestException("La oferta no puede superar los %d caracteres".formatted(MAX_DESCRIPTION_LENGTH));
        }
        String hash = contentHash(offer);
        if (repository.existsByContentHash(hash)) {
            throw new InvalidRequestException("Esta oferta ya está capturada");
        }
        String career = careerStory.loadStory(CvLanguage.ES)
                .map(story -> HTML_COMMENT.matcher(story).replaceAll("").strip())
                .filter(story -> !story.isEmpty())
                .orElseThrow(() -> new SystemUnavailableException("No hay trayectoria con la que comparar la oferta"));

        RateLimitDecision decision = rateLimiter.tryAcquire(AI_QUOTA_KEY, quota);
        if (!decision.allowed()) {
            throw new RateLimitExceededException(decision.limit(), decision.retryAfter());
        }
        JobOfferAnalysisDomain analysis = ai.analyseJobOffer(offer, career);
        return repository.save(toOffer(UUID.randomUUID().toString(), url, offer, hash, analysis, Instant.now(clock)));
    }

    @Override
    public List<JobOfferDomain> findAll() {
        return repository.findAllNewestFirst();
    }

    @Override
    public JobOfferDomain find(String id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Oferta", id));
    }

    @Override
    public void delete(String id) {
        if (!repository.deleteById(id)) {
            throw new ResourceNotFoundException("Oferta", id);
        }
    }

    /** El texto de la oferta leído de su portal; si el enlace no es de uno compatible, se pide el texto. */
    private String readFromBoard(String url) {
        if (url == null) {
            throw new InvalidRequestException("Pega el texto de la oferta o un enlace de %s".formatted(supportedBoards()));
        }
        Optional<JobBoardLink> link = JobBoardLink.parse(url);
        if (link.isEmpty()) {
            throw new InvalidRequestException(
                    "Este enlace no se puede leer automáticamente (solo %s): pega el texto de la oferta".formatted(supportedBoards()));
        }
        String text = jobBoard.fetch(link.get()).asText();
        // Una oferta muy larga se recorta: el modelo no necesita más y así cabe en el límite.
        return text.substring(0, Math.min(text.length(), MAX_DESCRIPTION_LENGTH)).strip();
    }

    static String supportedBoards() {
        return Arrays.stream(JobBoard.values()).map(JobBoard::displayName).collect(Collectors.joining(", "));
    }

    /**
     * Deja de la respuesta del modelo solo lo que tiene la forma esperada. Sin puntuación no hay
     * evaluación que guardar: se trata como un fallo del proveedor (503), no como un cero.
     */
    static JobOfferDomain toOffer(String id, String url, String offer, String hash, JobOfferAnalysisDomain raw, Instant now) {
        if (raw == null || raw.score() == null) {
            throw new AiServiceUnavailableException("El motor de IA no puntuó la oferta");
        }
        int score = Math.max(0, Math.min(100, raw.score()));
        String title = clip(raw.title(), 160);
        String language = clip(raw.language(), 8).toLowerCase(Locale.ROOT);
        JobFitDomain fit = JobFitDomain.of(score, clip(raw.summary(), 600),
                points(raw.matched(), MAX_POINTS), points(raw.gaps(), MAX_POINTS), points(raw.redFlags(), MAX_POINTS));
        return new JobOfferDomain(id, url, offer, hash, title.isEmpty() ? UNTITLED : title,
                emptyToNull(clip(raw.company(), 120)), emptyToNull(clip(raw.location(), 120)), JobWorkMode.parse(raw.workMode()),
                emptyToNull(clip(raw.salary(), 120)), LANGUAGE.matcher(language).matches() ? language : null,
                points(raw.requirements(), MAX_REQUIREMENTS), fit, JobOfferStatus.NEW, now);
    }

    /** Huella del texto sin tener en cuenta mayúsculas ni espacios: la misma oferta copiada dos veces. */
    static String contentHash(String offer) {
        String normalised = WHITESPACE.matcher(offer).replaceAll(" ").strip().toLowerCase(Locale.ROOT);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normalised.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no está disponible", e);
        }
    }

    private static String validUrl(String sourceUrl) {
        if (sourceUrl == null || sourceUrl.isBlank()) {
            return null;
        }
        String url = sourceUrl.strip();
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (url.length() > MAX_URL_LENGTH || !Set.of("http", "https").contains(scheme) || uri.getHost() == null) {
                throw new InvalidRequestException("El enlace de la oferta debe ser una dirección http o https");
            }
            return url;
        } catch (URISyntaxException e) {
            throw new InvalidRequestException("El enlace de la oferta no es una dirección válida");
        }
    }

    private static List<String> points(List<String> values, int max) {
        if (values == null) {
            return List.of();
        }
        Set<String> kept = new LinkedHashSet<>();
        for (String value : values) {
            String point = clip(value, 160);
            if (!point.isEmpty() && kept.size() < max) {
                kept.add(point);
            }
        }
        return List.copyOf(kept);
    }

    private static String clip(String value, int max) {
        String line = value == null ? "" : WHITESPACE.matcher(value).replaceAll(" ").strip();
        return line.substring(0, Math.min(line.length(), max));
    }

    private static String emptyToNull(String value) {
        return value.isEmpty() ? null : value;
    }
}
