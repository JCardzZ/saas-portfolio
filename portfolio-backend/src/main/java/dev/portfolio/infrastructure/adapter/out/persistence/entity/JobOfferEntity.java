package dev.portfolio.infrastructure.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "job_offers")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class JobOfferEntity {

    @Id
    private String id;

    @Column(name = "source_url", length = 2048)
    private String sourceUrl;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(length = 120)
    private String company;

    @Column(length = 120)
    private String location;

    @Column(name = "work_mode", nullable = false, length = 16)
    private String workMode;

    @Column(length = 120)
    private String salary;

    @Column(length = 8)
    private String language;

    @Column(name = "requirements_json", nullable = false, columnDefinition = "TEXT")
    private String requirementsJson;

    @Column(name = "fit_score", nullable = false)
    private int fitScore;

    @Column(name = "fit_summary", nullable = false, columnDefinition = "TEXT")
    private String fitSummary;

    @Column(name = "matched_json", nullable = false, columnDefinition = "TEXT")
    private String matchedJson;

    @Column(name = "gaps_json", nullable = false, columnDefinition = "TEXT")
    private String gapsJson;

    @Column(name = "red_flags_json", nullable = false, columnDefinition = "TEXT")
    private String redFlagsJson;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
