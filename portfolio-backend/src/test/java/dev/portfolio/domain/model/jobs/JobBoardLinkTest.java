package dev.portfolio.domain.model.jobs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobBoardLinkTest {

    private static final String UUID = "ad208490-4052-4f91-a57e-433f2d1e484b";

    @Test
    void recognisesTheJobLinksOfTheSupportedBoards() {
        assertThat(JobBoardLink.parse("https://job-boards.greenhouse.io/gitlab/jobs/8955474002"))
                .contains(new JobBoardLink(JobBoard.GREENHOUSE, "gitlab", "8955474002"));
        assertThat(JobBoardLink.parse("https://boards.greenhouse.io/gitlab/jobs/8955474002/?gh_src=abc"))
                .contains(new JobBoardLink(JobBoard.GREENHOUSE, "gitlab", "8955474002"));
        assertThat(JobBoardLink.parse("https://jobs.lever.co/leverdemo/" + UUID + "/apply"))
                .contains(new JobBoardLink(JobBoard.LEVER, "leverdemo", UUID));
        assertThat(JobBoardLink.parse("https://jobs.ashbyhq.com/Ashby/" + UUID + "/application?src=x"))
                .contains(new JobBoardLink(JobBoard.ASHBY, "Ashby", UUID));
    }

    @Test
    void linkedInAndOtherSitesAreNotReadable() {
        assertThat(JobBoardLink.parse("https://www.linkedin.com/jobs/view/4500792686/")).isEmpty();
        assertThat(JobBoardLink.parse("https://empleos.ejemplo.com/oferta/77")).isEmpty();
        assertThat(JobBoardLink.parse(null)).isEmpty();
        assertThat(JobBoardLink.parse("no es un enlace")).isEmpty();
    }

    /** Nada de lo que permita llamar a otro sitio o colar algo en la dirección de la API. */
    @ParameterizedTest
    @ValueSource(strings = {
            "https://boards.greenhouse.io.evil.com/gitlab/jobs/1",
            "https://evil.com/boards.greenhouse.io/gitlab/jobs/1",
            "https://user@boards.greenhouse.io/gitlab/jobs/1",
            "https://boards.greenhouse.io:8443/gitlab/jobs/1",
            "ftp://boards.greenhouse.io/gitlab/jobs/1",
            "https://boards.greenhouse.io/gitlab/jobs/abc",
            "https://boards.greenhouse.io/../internal/jobs/1",
            "https://boards.greenhouse.io/git%2Flab/jobs/1",
            "https://boards.greenhouse.io/gitlab/jobs/1/../../admin",
            "https://jobs.lever.co/leverdemo/not-a-uuid",
            "https://jobs.lever.co/leverdemo/" + UUID + "/extra/path",
            "https://jobs.ashbyhq.com/-evil/" + UUID,
    })
    void rejectsAnythingOutsideTheExactShapeOfEachBoard(String url) {
        assertThat(JobBoardLink.parse(url)).isEmpty();
    }

    @Test
    void turnsAPostingIntoTheTextItWouldHaveBeenPasted() {
        JobPostingDomain posting = new JobPostingDomain("Backend Engineer", "GitLab", "Remote", List.of("Contrato: FullTime"), "  Java y Kafka.  ");

        assertThat(posting.asText()).isEqualTo("Backend Engineer\nEmpresa: GitLab\nUbicación: Remote\nContrato: FullTime\n\nJava y Kafka.");
    }
}
