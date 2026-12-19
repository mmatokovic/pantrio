package dev.mmatokovic.pantrio.app.job;

public interface JobAdmission {

    void execute(String jobName, Runnable start);
}
