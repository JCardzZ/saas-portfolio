package dev.portfolio.application.service;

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
import dev.portfolio.domain.model.jobs.JobFitVerdict;
import dev.portfolio.domain.model.jobs.JobOfferAnalysisDomain;
import dev.portfolio.domain.model.jobs.JobOfferDomain;
import dev.portfolio.domain.model.jobs.JobOfferStatus;
import dev.portfolio.domain.model.jobs.JobPostingDomain;
import dev.portfolio.domain.model.jobs.JobWorkMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JobCopilotServiceTest {

    private static final RateLimitPolicy QUOTA = new RateLimitPolicy(500, Duration.ofHours(24));
    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    private static final String OFFER = """
            Senior Backend Engineer (remoto, LATAM). Buscamos experiencia con Java 17, Spring Boot y
            gestión de APIs con Apigee. Inglés B2. Salario: USD 4.000 - 5.000 al mes.""";
    private static final String CAREER = "<!-- nota interna -->\n# Manuel Cardoza — Senior Backend & API Platform Engineer\n\nJava y Apigee.";

    private final JobOfferRepositoryPort repository = mock(JobOfferRepositoryPort.class);
    private final CareerStoryPort careerStory = mock(CareerStoryPort.class);
    private final GeminiAiPort ai = mock(GeminiAiPort.class);
    private final RateLimiterPort rateLimiter = mock(RateLimiterPort.class);
    private final JobBoardPort jobBoard = mock(JobBoardPort.class);
    private final JobCopilotService service =
            new JobCopilotService(repository, careerStory, ai, jobBoard, rateLimiter, QUOTA, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void setUp() {
        when(careerStory.loadStory(CvLanguage.ES)).thenReturn(Optional.of(CAREER));
        when(rateLimiter.tryAcquire(anyString(), any())).thenReturn(new RateLimitDecision(true, 500, 499, Duration.ZERO));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void capturesTheOfferWithTheModelAnalysisCleanedUp() {
        when(ai.analyseJobOffer(anyString(), anyString())).thenReturn(new JobOfferAnalysisDomain(
                "  Senior Backend\nEngineer ", "Acme", "", "remote", "USD 4.000 - 5.000", "ES",
                List.of("Java 17", "Java 17", " ", "Apigee"), 140, "Encaja por Java y Apigee.",
                List.of("Java 17: 7 años"), List.of("Inglés B2 no consta"), null));

        JobOfferDomain offer = service.capture("  " + OFFER + "  ", " https://www.linkedin.com/jobs/view/123 ");

        assertThat(offer.title()).isEqualTo("Senior Backend Engineer");
        assertThat(offer.company()).isEqualTo("Acme");
        assertThat(offer.location()).isNull();
        assertThat(offer.workMode()).isEqualTo(JobWorkMode.REMOTE);
        assertThat(offer.language()).isEqualTo("es");
        assertThat(offer.requirements()).containsExactly("Java 17", "Apigee");
        assertThat(offer.fit().score()).isEqualTo(100);
        assertThat(offer.fit().verdict()).isEqualTo(JobFitVerdict.STRONG);
        assertThat(offer.fit().redFlags()).isEmpty();
        assertThat(offer.status()).isEqualTo(JobOfferStatus.NEW);
        assertThat(offer.sourceUrl()).isEqualTo("https://www.linkedin.com/jobs/view/123");
        assertThat(offer.description()).isEqualTo(OFFER.strip());
        assertThat(offer.createdAt()).isEqualTo(NOW);
        assertThat(offer.contentHash()).hasSize(64);
    }

    @Test
    void sendsTheCareerWithoutHtmlCommentsAndUsesTheSharedAiQuota() {
        when(ai.analyseJobOffer(anyString(), anyString())).thenReturn(analysis(70));

        service.capture(OFFER, null);

        ArgumentCaptor<String> career = ArgumentCaptor.forClass(String.class);
        verify(ai).analyseJobOffer(eq(OFFER.strip()), career.capture());
        assertThat(career.getValue()).doesNotContain("nota interna").startsWith("# Manuel Cardoza");
        verify(rateLimiter).tryAcquire(RAGService.GLOBAL_RATE_LIMIT_KEY, QUOTA);
    }

    @Test
    void capsTheListsTheModelReturns() {
        List<String> many = IntStream.range(0, 30).mapToObj(i -> "punto " + i + " " + "x".repeat(300)).toList();
        when(ai.analyseJobOffer(anyString(), anyString())).thenReturn(new JobOfferAnalysisDomain(
                "t".repeat(500), null, null, "en la luna", null, "español", many, -5, "s".repeat(5000), many, many, many));

        JobOfferDomain offer = service.capture(OFFER, null);

        assertThat(offer.title()).hasSize(160);
        assertThat(offer.workMode()).isEqualTo(JobWorkMode.UNKNOWN);
        assertThat(offer.language()).isNull();
        assertThat(offer.requirements()).hasSize(JobCopilotService.MAX_REQUIREMENTS).allSatisfy(item -> assertThat(item).hasSizeLessThanOrEqualTo(160));
        assertThat(offer.fit().matched()).hasSize(JobCopilotService.MAX_POINTS);
        assertThat(offer.fit().score()).isZero();
        assertThat(offer.fit().verdict()).isEqualTo(JobFitVerdict.WEAK);
        assertThat(offer.fit().summary()).hasSize(600);
    }

    @Test
    void anAnalysisWithoutScoreIsAProviderFailureNotAZero() {
        when(ai.analyseJobOffer(anyString(), anyString())).thenReturn(new JobOfferAnalysisDomain(
                "Backend", null, null, null, null, null, List.of(), null, "", List.of(), List.of(), List.of()));

        assertThatThrownBy(() -> service.capture(OFFER, null)).isInstanceOf(AiServiceUnavailableException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void rejectsShortOrHugeOffersBeforeCallingTheModel() {
        assertThatThrownBy(() -> service.capture("Backend Java", null)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.capture("x".repeat(JobCopilotService.MAX_DESCRIPTION_LENGTH + 1), null))
                .isInstanceOf(InvalidRequestException.class);
        verify(ai, never()).analyseJobOffer(anyString(), anyString());
    }

    @Test
    void onlyKeepsHttpLinksAndNeverOpensThem() {
        assertThatThrownBy(() -> service.capture(OFFER, "file:///etc/passwd")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.capture(OFFER, "javascript:alert(1)")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.capture(OFFER, "https://")).isInstanceOf(InvalidRequestException.class);
        verify(ai, never()).analyseJobOffer(anyString(), anyString());
    }

    @Test
    void theSameOfferPastedTwiceIsRejectedWhateverItsSpacingOrCase() {
        String hash = JobCopilotService.contentHash(OFFER);
        assertThat(JobCopilotService.contentHash("  " + OFFER.toUpperCase().replace(" ", "   ") + "\n")).isEqualTo(hash);
        when(repository.existsByContentHash(hash)).thenReturn(true);

        assertThatThrownBy(() -> service.capture(OFFER, null)).isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("ya está capturada");
        verify(ai, never()).analyseJobOffer(anyString(), anyString());
    }

    @Test
    void withTheDailyAiQuotaSpentItAnswers429WithoutCallingTheModel() {
        when(rateLimiter.tryAcquire(anyString(), any())).thenReturn(new RateLimitDecision(false, 500, 0, Duration.ofHours(3)));

        assertThatThrownBy(() -> service.capture(OFFER, null)).isInstanceOf(RateLimitExceededException.class);
        verify(ai, never()).analyseJobOffer(anyString(), anyString());
    }

    @Test
    void withoutACareerStoryThereIsNothingToCompareWith() {
        when(careerStory.loadStory(CvLanguage.ES)).thenReturn(Optional.of("<!-- rag:skip -->"));

        assertThatThrownBy(() -> service.capture(OFFER, null)).isInstanceOf(SystemUnavailableException.class);
        verify(ai, never()).analyseJobOffer(anyString(), anyString());
    }

    @Test
    void withoutTextItReadsTheOfferFromItsBoardThroughTheRecognisedLink() {
        String link = "https://job-boards.greenhouse.io/gitlab/jobs/8955474002";
        when(jobBoard.fetch(new JobBoardLink(JobBoard.GREENHOUSE, "gitlab", "8955474002"))).thenReturn(new JobPostingDomain(
                "Backend Engineer", "GitLab", "Remote", List.of(), "Buscamos Java, Spring Boot, Kafka y APIs con OAuth2 para la plataforma."));
        when(ai.analyseJobOffer(anyString(), anyString())).thenReturn(analysis(80));

        JobOfferDomain offer = service.capture("  ", link);

        assertThat(offer.description()).startsWith("Backend Engineer\nEmpresa: GitLab").contains("OAuth2");
        assertThat(offer.sourceUrl()).isEqualTo(link);
    }

    @Test
    void withoutTextALinkFromAnywhereElseAsksForTheTextWithoutCallingOut() {
        assertThatThrownBy(() -> service.capture(null, "https://www.linkedin.com/jobs/view/4500792686/"))
                .isInstanceOf(InvalidRequestException.class).hasMessageContaining("Greenhouse, Lever, Ashby").hasMessageContaining("pega el texto");
        assertThatThrownBy(() -> service.capture("", null)).isInstanceOf(InvalidRequestException.class);
        verify(jobBoard, never()).fetch(any());
        verify(ai, never()).analyseJobOffer(anyString(), anyString());
    }

    @Test
    void pastedTextWinsOverTheLinkAndTheBoardIsNotCalled() {
        when(ai.analyseJobOffer(anyString(), anyString())).thenReturn(analysis(70));

        service.capture(OFFER, "https://jobs.lever.co/leverdemo/ad208490-4052-4f91-a57e-433f2d1e484b");

        verify(jobBoard, never()).fetch(any());
    }

    @Test
    void findAndDeleteAnswer404ForUnknownOffers() {
        when(repository.findById("nope")).thenReturn(Optional.empty());
        when(repository.deleteById("nope")).thenReturn(false);

        assertThatThrownBy(() -> service.find("nope")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete("nope")).isInstanceOf(ResourceNotFoundException.class);
    }

    private static JobOfferAnalysisDomain analysis(int score) {
        return new JobOfferAnalysisDomain("Backend", "Acme", "LATAM", "REMOTE", null, "es", List.of("Java"), score,
                "Resumen", List.of("Java"), Collections.emptyList(), List.of());
    }
}
