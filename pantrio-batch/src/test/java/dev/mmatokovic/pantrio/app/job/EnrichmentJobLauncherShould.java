package dev.mmatokovic.pantrio.app.job;

import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EnrichmentJobLauncherShould {

    @Mock
    private Job job;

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
        verifyNoInteractions(jobOperator, jobRepository, jobAdmission);
    }
}
