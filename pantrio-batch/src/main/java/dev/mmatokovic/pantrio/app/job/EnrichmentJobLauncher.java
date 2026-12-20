package dev.mmatokovic.pantrio.app.job;

import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecutionException;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

@Slf4j
@Component
@DependsOn("batchTaskExecutor")
@RequiredArgsConstructor
public class EnrichmentJobLauncher {

    private static final Duration SUBMISSION_SHUTDOWN_WAIT = Duration.ofSeconds(5);

    private final Job generateItemEnrichmentJob;
    private final JobOperator jobOperator;
    private final JobRepository jobRepository;
    private final JobAdmission jobAdmission;
    private final Clock clock;
    private final ReentrantLock submissionLock = new ReentrantLock();
    private volatile boolean acceptingStarts = true;

    public void start() {
        var jobName = generateItemEnrichmentJob.getName();
        requireAcceptingStarts(jobName);
        if (!submissionLock.tryLock()) {
            throw new ConflictException("Job " + jobName + " is already running");
        }
        try {
            requireAcceptingStarts(jobName);
            jobAdmission.execute(jobName, () -> submit(jobName));
        } finally {
            submissionLock.unlock();
        }
    }

    @EventListener(ContextClosedEvent.class)
    void stopAcceptingStarts() {
        acceptingStarts = false;
    }

    @PreDestroy
    void finishSubmissionBeforeExecutorCloses() {
        stopAcceptingStarts();
        // Wait for a launch that already passed admission, not for the async job itself.
        try {
            if (submissionLock.tryLock(SUBMISSION_SHUTDOWN_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                submissionLock.unlock();
            } else {
                log.warn("Batch submission did not finish before its shutdown deadline");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while waiting for batch submission during shutdown");
        }
    }

    private void requireAcceptingStarts(String jobName) {
        if (!acceptingStarts) {
            throw new ConflictException("Job " + jobName + " is not accepting starts while the application is stopping");
        }
    }

    private void submit(String jobName) {
        requireAcceptingStarts(jobName);
        if (!jobRepository.findRunningJobExecutions(jobName).isEmpty()) {
            throw new ConflictException("Job " + jobName + " is already running");
        }

        var runId = clock.millis();
        var jobParameters = new JobParametersBuilder()
            .addLong("run.id", runId, false)
            .addString("launch.id", UUID.randomUUID().toString())
            .toJobParameters();
        requireAcceptingStarts(jobName);
        try {
            var execution = jobOperator.start(generateItemEnrichmentJob, jobParameters);
            if (execution.getStatus() == BatchStatus.FAILED && execution.getStartTime() == null) {
                throw new JobManagementException("Job " + jobName + " failed before the batch worker started");
            }
            log.atInfo()
                .addKeyValue("event.action", "batch.enrichment.submitted")
                .addKeyValue("job", jobName)
                .addKeyValue("run_id", runId)
                .addKeyValue("job_execution_id", execution.getId())
                .log("Job submitted");
        } catch (JobExecutionAlreadyRunningException e) {
            throw new ConflictException("Job " + jobName + " is already running");
        } catch (JobExecutionException e) {
            throw new JobManagementException("Job " + jobName + " could not be started", e);
        }
    }
}
