package dev.mmatokovic.pantrio.app.job;

import java.time.LocalDateTime;

public interface JobManagementService {

    void execute();

    void interrupt();

    LocalDateTime reschedule(String cron);

    void changeState(JobStateEnum jobState);

    String getJobStatus();
}
