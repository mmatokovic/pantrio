package dev.mmatokovic.pantrio.app.job;

import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;

import java.time.Clock;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnrichmentJobLauncherShould {

    @Mock
    private Job job;

    @Mock
    private JobExecution jobExecution;

    @Mock
    private JobOperator jobOperator;

    @Mock
    private JobRepository jobRepository;

    @Mock
    private JobAdmission jobAdmission;

    @Test
    void start_rejectNewWorkAfterShutdownStarts() {
        var launcher = new EnrichmentJobLauncher(job, jobOperator, jobRepository, jobAdmission, Clock.systemUTC());
        when(job.getName()).thenReturn("itemEnrichmentJob");

        launcher.stopAcceptingStarts();

        assertThatExceptionOfType(ConflictException.class)
            .isThrownBy(launcher::start)
            .withMessage("Job itemEnrichmentJob is not accepting starts while the application is stopping");
        verifyNoMoreInteractions(job);
        verifyNoInteractions(jobOperator, jobRepository, jobAdmission, jobExecution);
    }

    @Test
    void start_reportsFailureWhenNoWorkerAcceptedTheExecution() throws Exception {
        var launcher = new EnrichmentJobLauncher(job, jobOperator, jobRepository, jobAdmission, Clock.systemUTC());
        when(job.getName()).thenReturn("itemEnrichmentJob");
        doAnswer(invocation -> {
            invocation.getArgument(1, Runnable.class).run();
            return null;
        }).when(jobAdmission).execute(eq("itemEnrichmentJob"), any(Runnable.class));
        when(jobRepository.findRunningJobExecutions("itemEnrichmentJob")).thenReturn(Set.of());
        when(jobOperator.start(eq(job), any(JobParameters.class))).thenReturn(jobExecution);
        when(jobExecution.getStatus()).thenReturn(BatchStatus.FAILED);
        when(jobExecution.getStartTime()).thenReturn(null);

        assertThatExceptionOfType(JobManagementException.class)
            .isThrownBy(launcher::start)
            .withMessage("Job itemEnrichmentJob failed before the batch worker started");
        verifyNoMoreInteractions(job, jobOperator, jobRepository, jobAdmission, jobExecution);
    }
}
