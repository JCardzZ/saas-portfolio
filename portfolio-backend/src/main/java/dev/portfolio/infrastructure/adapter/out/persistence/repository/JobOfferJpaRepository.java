package dev.portfolio.infrastructure.adapter.out.persistence.repository;

import dev.portfolio.infrastructure.adapter.out.persistence.entity.JobOfferEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JobOfferJpaRepository extends JpaRepository<JobOfferEntity, String> {

    List<JobOfferEntity> findAllByOrderByCreatedAtDesc();

    boolean existsByContentHash(String contentHash);
}
