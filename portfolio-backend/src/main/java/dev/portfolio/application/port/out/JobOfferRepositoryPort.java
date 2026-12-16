package dev.portfolio.application.port.out;

import dev.portfolio.domain.model.jobs.JobOfferDomain;

import java.util.List;
import java.util.Optional;

public interface JobOfferRepositoryPort {

    /** @return las ofertas capturadas, de la más reciente a la más antigua */
    List<JobOfferDomain> findAllNewestFirst();

    Optional<JobOfferDomain> findById(String id);

    boolean existsByContentHash(String contentHash);

    JobOfferDomain save(JobOfferDomain offer);

    /** @return {@code false} si no existía */
    boolean deleteById(String id);
}
