package dev.mmatokovic.pantrio.infra.job;

import dev.mmatokovic.pantrio.app.job.JobAdmission;
import dev.mmatokovic.pantrio.domain.exception.ConflictException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;

@Component
public class JobAdmissionLock implements JobAdmission {

    private static final int ORACLE_RESOURCE_BUSY = 54;
    private static final String POSTGRES_LOCK_NOT_AVAILABLE = "55P03";

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate lockTransaction;
    private final TransactionTemplate withoutTransaction;

    public JobAdmissionLock(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        lockTransaction = new TransactionTemplate(transactionManager);
        lockTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        withoutTransaction = new TransactionTemplate(transactionManager);
        withoutTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
    }

    @Override
    public void execute(String jobName, Runnable start) {
        lockTransaction.executeWithoutResult(lock -> {
            acquire(jobName);
            // Keep the row locked while Spring Batch creates and commits the execution in its own transaction.
            withoutTransaction.executeWithoutResult(suspended -> start.run());
        });
    }

    private void acquire(String jobName) {
        try {
            jdbcTemplate.queryForObject("SELECT job_name FROM pantrio_job_admission WHERE job_name = ? FOR UPDATE NOWAIT", String.class, jobName);
        } catch (DataAccessException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql && (sql.getErrorCode() == ORACLE_RESOURCE_BUSY || POSTGRES_LOCK_NOT_AVAILABLE.equals(sql.getSQLState()))) {
                    throw new ConflictException("Job " + jobName + " is already running");
                }
            }
            throw failure;
        }
    }
}
