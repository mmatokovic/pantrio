package dev.mmatokovic.pantrio.infra.job;

import dev.mmatokovic.pantrio.app.job.EnrichmentJobLauncher;
import dev.mmatokovic.pantrio.app.job.JobManagementException;
import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.springframework.scheduling.quartz.QuartzJobBean;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@DisallowConcurrentExecution
@RequiredArgsConstructor
public class QuartzJob extends QuartzJobBean {

    private final EnrichmentJobLauncher enrichmentJobLauncher;

    @Override
    protected void executeInternal(@NonNull JobExecutionContext context) throws JobExecutionException {
        try {
            enrichmentJobLauncher.start();
        } catch (ConflictException conflict) {
            log.atInfo().addKeyValue("reason", conflict.getMessage()).log("Scheduled enrichment launch skipped");
        } catch (JobManagementException failure) {
            throw new JobExecutionException(failure);
        }
    }
}
