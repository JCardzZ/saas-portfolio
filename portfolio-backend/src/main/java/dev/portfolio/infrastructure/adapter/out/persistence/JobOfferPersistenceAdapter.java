package dev.portfolio.infrastructure.adapter.out.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.portfolio.application.port.out.JobOfferRepositoryPort;
import dev.portfolio.domain.model.jobs.JobFitDomain;
import dev.portfolio.domain.model.jobs.JobOfferDomain;
import dev.portfolio.domain.model.jobs.JobOfferStatus;
import dev.portfolio.domain.model.jobs.JobWorkMode;
import dev.portfolio.infrastructure.adapter.out.persistence.entity.JobOfferEntity;
import dev.portfolio.infrastructure.adapter.out.persistence.repository.JobOfferJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/** Ofertas del copiloto de empleo. Las listas se guardan como JSON en columnas de texto. */
@Component
@RequiredArgsConstructor
public class JobOfferPersistenceAdapter implements JobOfferRepositoryPort {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };

    private final JobOfferJpaRepository repository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public List<JobOfferDomain> findAllNewestFirst() {
        return repository.findAllByOrderByCreatedAtDesc().stream().map(this::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<JobOfferDomain> findById(String id) {
        return repository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByContentHash(String contentHash) {
        return repository.existsByContentHash(contentHash);
    }

    @Override
    @Transactional
    public JobOfferDomain save(JobOfferDomain offer) {
        JobFitDomain fit = offer.fit();
        return toDomain(repository.save(JobOfferEntity.builder()
                .id(offer.id())
                .sourceUrl(offer.sourceUrl())
                .description(offer.description())
                .contentHash(offer.contentHash())
                .title(offer.title())
                .company(offer.company())
                .location(offer.location())
                .workMode(offer.workMode().name())
                .salary(offer.salary())
                .language(offer.language())
                .requirementsJson(write(offer.requirements()))
                .fitScore(fit.score())
                .fitSummary(fit.summary())
                .matchedJson(write(fit.matched()))
                .gapsJson(write(fit.gaps()))
                .redFlagsJson(write(fit.redFlags()))
                .status(offer.status().name())
                .createdAt(offer.createdAt())
                .build()));
    }

    @Override
    @Transactional
    public boolean deleteById(String id) {
        if (!repository.existsById(id)) {
            return false;
        }
        repository.deleteById(id);
        return true;
    }

    private JobOfferDomain toDomain(JobOfferEntity entity) {
        JobFitDomain fit = JobFitDomain.of(entity.getFitScore(), entity.getFitSummary(), read(entity.getMatchedJson()),
                read(entity.getGapsJson()), read(entity.getRedFlagsJson()));
        return new JobOfferDomain(entity.getId(), entity.getSourceUrl(), entity.getDescription(), entity.getContentHash(),
                entity.getTitle(), entity.getCompany(), entity.getLocation(), JobWorkMode.parse(entity.getWorkMode()),
                entity.getSalary(), entity.getLanguage(), read(entity.getRequirementsJson()), fit,
                JobOfferStatus.valueOf(entity.getStatus()), entity.getCreatedAt());
    }

    private String write(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo guardar una lista de la oferta", e);
        }
    }

    private List<String> read(String json) {
        try {
            return objectMapper.readValue(json, STRINGS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Una lista guardada de la oferta no es JSON válido", e);
        }
    }
}
