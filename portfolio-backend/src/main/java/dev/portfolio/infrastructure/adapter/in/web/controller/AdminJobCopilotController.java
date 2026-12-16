package dev.portfolio.infrastructure.adapter.in.web.controller;

import dev.portfolio.api.AdminJobCopilotApi;
import dev.portfolio.application.port.in.JobCopilotUseCase;
import dev.portfolio.infrastructure.adapter.in.web.mapper.JobOfferWebMapper;
import dev.portfolio.model.JobOffer;
import dev.portfolio.model.JobOfferCaptureRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class AdminJobCopilotController implements AdminJobCopilotApi {

    private final JobCopilotUseCase jobCopilot;
    private final JobOfferWebMapper mapper;

    @Override
    public ResponseEntity<List<JobOffer>> adminJobsGet() {
        return ResponseEntity.ok(mapper.toDto(jobCopilot.findAll()));
    }

    @Override
    public ResponseEntity<JobOffer> adminJobsPost(JobOfferCaptureRequest request) {
        String sourceUrl = request.getSourceUrl() == null ? null : request.getSourceUrl().toString();
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toDto(jobCopilot.capture(request.getDescription(), sourceUrl)));
    }

    @Override
    public ResponseEntity<JobOffer> adminJobsIdGet(String id) {
        return ResponseEntity.ok(mapper.toDto(jobCopilot.find(id)));
    }

    @Override
    public ResponseEntity<Void> adminJobsIdDelete(String id) {
        jobCopilot.delete(id);
        return ResponseEntity.noContent().build();
    }
}
