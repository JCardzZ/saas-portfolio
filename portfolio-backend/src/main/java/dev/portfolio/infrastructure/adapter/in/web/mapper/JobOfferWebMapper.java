package dev.portfolio.infrastructure.adapter.in.web.mapper;

import dev.portfolio.domain.model.jobs.JobOfferDomain;
import dev.portfolio.model.JobOffer;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface JobOfferWebMapper {

    JobOffer toDto(JobOfferDomain offer);

    List<JobOffer> toDto(List<JobOfferDomain> offers);

    default OffsetDateTime toOffsetDateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
