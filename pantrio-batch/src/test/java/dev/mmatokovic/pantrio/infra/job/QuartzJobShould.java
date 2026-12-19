package dev.mmatokovic.pantrio.infra.job;

import dev.mmatokovic.pantrio.app.job.EnrichmentJobLauncher;
import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.quartz.JobExecutionContext;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class QuartzJobShould {

    @Mock
    private EnrichmentJobLauncher enrichmentJobLauncher;

    @Mock
    private JobExecutionContext jobExecutionContext;

    @Test
    void executeInternal_skipWhenTheSharedLauncherRejectsAdmission() {
        var quartzJob = new QuartzJob(enrichmentJobLauncher);
        doThrow(new ConflictException("Job itemEnrichmentJob is already running")).when(enrichmentJobLauncher).start();

        assertThatCode(() -> quartzJob.executeInternal(jobExecutionContext)).doesNotThrowAnyException();

        verify(enrichmentJobLauncher).start();
        verifyNoMoreInteractions(enrichmentJobLauncher);
    }
}
