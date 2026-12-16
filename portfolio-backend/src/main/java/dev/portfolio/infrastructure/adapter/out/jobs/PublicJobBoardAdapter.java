package dev.portfolio.infrastructure.adapter.out.jobs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.portfolio.application.port.out.JobBoardPort;
import dev.portfolio.domain.exception.ResourceNotFoundException;
import dev.portfolio.domain.exception.SystemUnavailableException;
import dev.portfolio.domain.model.jobs.JobBoard;
import dev.portfolio.domain.model.jobs.JobBoardLink;
import dev.portfolio.domain.model.jobs.JobPostingDomain;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Lee ofertas de las API públicas de Greenhouse, Lever y Ashby, las que esos portales publican para
 * que otras webs muestren sus ofertas. Sin clave.
 * <p>
 * Las direcciones salen de plantillas fijas por portal con la empresa y el id ya validados en
 * {@link JobBoardLink}: nunca se llama a la dirección que se pegó. No se siguen redirecciones, los
 * tiempos de espera son cortos y la respuesta tiene un tamaño máximo (la de Ashby trae todas las
 * ofertas de la empresa).
 */
@Slf4j
@Component
public class PublicJobBoardAdapter implements JobBoardPort {

    static final String GREENHOUSE_JOB = "https://boards-api.greenhouse.io/v1/boards/{company}/jobs/{id}";
    static final String LEVER_POSTING = "https://api.lever.co/v0/postings/{company}/{id}";
    static final String ASHBY_BOARD = "https://api.ashbyhq.com/posting-api/job-board/{company}?includeCompensation=true";
    static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);
    private static final Pattern BREAKS = Pattern.compile("(?i)<\\s*(br|/p|/div|/h[1-6]|/ul|/ol|/tr)\\s*/?>");
    private static final Pattern LIST_ITEM = Pattern.compile("(?i)<\\s*li[^>]*>");
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern SPACES = Pattern.compile("[ \\t\\x0B\\f\\u00A0]+");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n\\s*\\n\\s*\\n+");

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PublicJobBoardAdapter(RestClient.Builder builder) {
        this(build(builder));
    }

    PublicJobBoardAdapter(RestClient restClient) {
        this.restClient = restClient;
    }

    private static RestClient build(RestClient.Builder builder) {
        // HttpClient no sigue redirecciones por defecto (Redirect.NEVER): una respuesta 3xx no lleva a otro sitio.
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(READ_TIMEOUT);
        return builder.clone().requestFactory(factory).defaultHeader("User-Agent", "portfolio-job-copilot").build();
    }

    @Override
    public JobPostingDomain fetch(JobBoardLink link) {
        return switch (link.board()) {
            case GREENHOUSE -> greenhouse(get(GREENHOUSE_JOB, link), link);
            case LEVER -> lever(get(LEVER_POSTING, link), link);
            case ASHBY -> ashby(get(ASHBY_BOARD, link), link);
        };
    }

    private JsonNode get(String template, JobBoardLink link) {
        String board = link.board().displayName();
        try {
            return restClient.get().uri(template, link.company(), link.jobId()).accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                            throw new ResourceNotFoundException("Oferta de " + board, link.jobId());
                        }
                        if (!response.getStatusCode().is2xxSuccessful()) {
                            throw new SystemUnavailableException("%s respondió %d al leer la oferta: pega el texto"
                                    .formatted(board, response.getStatusCode().value()));
                        }
                        return objectMapper.readTree(limited(response.getBody(), board));
                    });
        } catch (RestClientException e) {
            log.warn("Could not read a job posting from {}: {}", board, e.getClass().getSimpleName());
            throw new SystemUnavailableException("%s no responde: pega el texto de la oferta".formatted(board));
        }
    }

    private static byte[] limited(InputStream body, String board) throws IOException {
        byte[] bytes = body.readNBytes(MAX_RESPONSE_BYTES + 1);
        if (bytes.length > MAX_RESPONSE_BYTES) {
            throw new SystemUnavailableException("La respuesta de %s es demasiado grande: pega el texto de la oferta".formatted(board));
        }
        return bytes;
    }

    /** Greenhouse: el contenido llega como HTML con las entidades escapadas una vez más. */
    static JobPostingDomain greenhouse(JsonNode job, JobBoardLink link) {
        String company = text(job, "company_name");
        return new JobPostingDomain(text(job, "title"), company.isEmpty() ? link.company() : company,
                text(job.path("location"), "name"), List.of(), htmlToText(HtmlUtils.htmlUnescape(text(job, "content"))));
    }

    static JobPostingDomain lever(JsonNode posting, JobBoardLink link) {
        JsonNode categories = posting.path("categories");
        List<String> details = new ArrayList<>();
        detail(details, "Modalidad: ", text(posting, "workplaceType"));
        detail(details, "Contrato: ", text(categories, "commitment"));
        detail(details, "Salario: ", salary(posting.path("salaryRange")));
        StringBuilder body = new StringBuilder(text(posting, "descriptionPlain"));
        for (JsonNode list : posting.path("lists")) {
            body.append("\n\n").append(text(list, "text")).append('\n').append(htmlToText(text(list, "content")));
        }
        body.append("\n\n").append(text(posting, "additionalPlain"));
        return new JobPostingDomain(text(posting, "text"), link.company(), text(categories, "location"), details, body.toString());
    }

    /** Ashby solo publica el tablero entero: se busca la oferta por su id. */
    static JobPostingDomain ashby(JsonNode board, JobBoardLink link) {
        for (JsonNode job : board.path("jobs")) {
            if (link.jobId().equalsIgnoreCase(text(job, "id"))) {
                List<String> details = new ArrayList<>();
                detail(details, "Modalidad: ", text(job, "workplaceType"));
                if (job.path("isRemote").asBoolean(false)) {
                    detail(details, "", "Remoto");
                }
                detail(details, "Contrato: ", text(job, "employmentType"));
                detail(details, "Salario: ", text(job.path("compensation"), "compensationTierSummary"));
                return new JobPostingDomain(text(job, "title"), link.company(), text(job, "location"), details,
                        text(job, "descriptionPlain"));
            }
        }
        throw new ResourceNotFoundException("Oferta de " + link.board().displayName(), link.jobId());
    }

    /** HTML a texto: saltos de línea donde acaba un bloque, viñetas para los elementos de lista, sin etiquetas. */
    static String htmlToText(String html) {
        String text = BREAKS.matcher(html).replaceAll("\n");
        text = LIST_ITEM.matcher(text).replaceAll("\n- ");
        text = HtmlUtils.htmlUnescape(TAG.matcher(text).replaceAll(""));
        text = SPACES.matcher(text).replaceAll(" ");
        return BLANK_LINES.matcher(text).replaceAll("\n\n").strip();
    }

    private static String salary(JsonNode range) {
        if (!range.has("min") || !range.has("max")) {
            return "";
        }
        return "%s - %s %s (%s)".formatted(range.path("min").asText(), range.path("max").asText(),
                text(range, "currency"), text(range, "interval").toLowerCase(Locale.ROOT)).strip();
    }

    private static void detail(List<String> details, String label, String value) {
        if (!value.isBlank()) {
            details.add(label + value);
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isValueNode() && !value.isNull() ? value.asText().strip() : "";
    }
}
