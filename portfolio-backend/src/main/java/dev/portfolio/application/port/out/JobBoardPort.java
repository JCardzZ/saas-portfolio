package dev.portfolio.application.port.out;

import dev.portfolio.domain.model.jobs.JobBoardLink;
import dev.portfolio.domain.model.jobs.JobPostingDomain;

/** Lee una oferta de la API pública de su portal. */
public interface JobBoardPort {

    /**
     * @throws dev.portfolio.domain.exception.ResourceNotFoundException si el portal ya no la publica
     * @throws dev.portfolio.domain.exception.SystemUnavailableException si el portal no responde o responde algo inesperado
     */
    JobPostingDomain fetch(JobBoardLink link);
}
