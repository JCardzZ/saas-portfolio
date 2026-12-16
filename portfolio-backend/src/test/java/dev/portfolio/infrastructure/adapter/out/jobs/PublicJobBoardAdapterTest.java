package dev.portfolio.infrastructure.adapter.out.jobs;

import dev.portfolio.domain.exception.ResourceNotFoundException;
import dev.portfolio.domain.exception.SystemUnavailableException;
import dev.portfolio.domain.model.jobs.JobBoard;
import dev.portfolio.domain.model.jobs.JobBoardLink;
import dev.portfolio.domain.model.jobs.JobPostingDomain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class PublicJobBoardAdapterTest {

    private static final String UUID = "ad208490-4052-4f91-a57e-433f2d1e484b";

    private MockRestServiceServer server;
    private PublicJobBoardAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new PublicJobBoardAdapter(builder.build());
    }

    @Test
    void readsAGreenhouseJobFromItsPublicApiAndTurnsTheDoublyEscapedHtmlIntoText() {
        server.expect(requestTo("https://boards-api.greenhouse.io/v1/boards/gitlab/jobs/8955474002")).andExpect(method(org.springframework.http.HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"title": "Associate Backend Engineer", "company_name": "GitLab", "location": {"name": "Remote, United Kingdom"},
                         "content": "&lt;p&gt;Ruby &amp;amp; Go&lt;/p&gt;&lt;ul&gt;&lt;li&gt;APIs&lt;/li&gt;&lt;li&gt;PostgreSQL&lt;/li&gt;&lt;/ul&gt;"}
                        """, MediaType.APPLICATION_JSON));

        JobPostingDomain posting = adapter.fetch(new JobBoardLink(JobBoard.GREENHOUSE, "gitlab", "8955474002"));

        assertThat(posting.title()).isEqualTo("Associate Backend Engineer");
        assertThat(posting.company()).isEqualTo("GitLab");
        assertThat(posting.location()).isEqualTo("Remote, United Kingdom");
        assertThat(posting.description()).isEqualTo("Ruby & Go\n\n- APIs\n- PostgreSQL");
        server.verify();
    }

    @Test
    void readsALeverPostingWithItsListsAndSalary() {
        server.expect(requestTo("https://api.lever.co/v0/postings/leverdemo/" + UUID))
                .andRespond(withSuccess("""
                        {"text": "Customer Success Manager", "workplaceType": "hybrid",
                         "categories": {"location": "Atlanta, Georgia", "commitment": "Full Time"},
                         "salaryRange": {"min": 85000, "max": 175000, "currency": "USD", "interval": "per-year-salary"},
                         "descriptionPlain": "Join the team.", "lists": [{"text": "Skill Set:", "content": "<li>SaaS</li><li>CRM</li>"}],
                         "additionalPlain": "Benefits."}
                        """, MediaType.APPLICATION_JSON));

        JobPostingDomain posting = adapter.fetch(new JobBoardLink(JobBoard.LEVER, "leverdemo", UUID));

        assertThat(posting.asText()).contains("Customer Success Manager", "Empresa: leverdemo", "Ubicación: Atlanta, Georgia",
                "Modalidad: hybrid", "Contrato: Full Time", "Salario: 85000 - 175000 USD (per-year-salary)",
                "Join the team.", "Skill Set:", "- SaaS", "- CRM", "Benefits.");
    }

    @Test
    void findsTheAshbyJobInsideTheWholeBoard() {
        server.expect(requestTo("https://api.ashbyhq.com/posting-api/job-board/Ashby?includeCompensation=true"))
                .andRespond(withSuccess("""
                        {"jobs": [{"id": "00000000-0000-0000-0000-000000000000", "title": "Otra"},
                                  {"id": "%s", "title": "Engineering Manager", "location": "Remote - European Union",
                                   "workplaceType": "Remote", "isRemote": true, "employmentType": "FullTime",
                                   "compensation": {"compensationTierSummary": "€150K – €250K"}, "descriptionPlain": "Lead a team."}]}
                        """.formatted(UUID), MediaType.APPLICATION_JSON));

        JobPostingDomain posting = adapter.fetch(new JobBoardLink(JobBoard.ASHBY, "Ashby", UUID));

        assertThat(posting.title()).isEqualTo("Engineering Manager");
        assertThat(posting.details()).containsExactly("Modalidad: Remote", "Remoto", "Contrato: FullTime", "Salario: €150K – €250K");
        assertThat(posting.description()).isEqualTo("Lead a team.");
    }

    @Test
    void aJobTheBoardNoLongerPublishesIsNotFound() {
        server.expect(requestTo("https://api.lever.co/v0/postings/leverdemo/" + UUID)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> adapter.fetch(new JobBoardLink(JobBoard.LEVER, "leverdemo", UUID))).isInstanceOf(ResourceNotFoundException.class);

        server.reset();
        server.expect(requestTo("https://api.ashbyhq.com/posting-api/job-board/Ashby?includeCompensation=true"))
                .andRespond(withSuccess("{\"jobs\": []}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.fetch(new JobBoardLink(JobBoard.ASHBY, "Ashby", UUID))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aBoardThatFailsOrRedirectsAsksForTheText() {
        server.expect(requestTo("https://boards-api.greenhouse.io/v1/boards/gitlab/jobs/1")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        assertThatThrownBy(() -> adapter.fetch(new JobBoardLink(JobBoard.GREENHOUSE, "gitlab", "1")))
                .isInstanceOf(SystemUnavailableException.class).hasMessageContaining("pega el texto");

        server.reset();
        server.expect(requestTo("https://boards-api.greenhouse.io/v1/boards/gitlab/jobs/2"))
                .andRespond(withStatus(HttpStatus.FOUND).location(java.net.URI.create("http://169.254.169.254/")));
        assertThatThrownBy(() -> adapter.fetch(new JobBoardLink(JobBoard.GREENHOUSE, "gitlab", "2"))).isInstanceOf(SystemUnavailableException.class);
    }

    @Test
    void htmlBecomesReadableText() {
        assertThat(PublicJobBoardAdapter.htmlToText("<h2>Rol</h2><p>Java&nbsp;17 &amp; <b>Spring</b></p><br/><ul><li>A</li><li>B</li></ul>"))
                .isEqualTo("Rol\nJava 17 & Spring\n\n- A\n- B");
    }
}
