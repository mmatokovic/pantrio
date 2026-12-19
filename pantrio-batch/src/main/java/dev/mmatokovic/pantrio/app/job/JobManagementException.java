package dev.mmatokovic.pantrio.app.job;

public class JobManagementException extends RuntimeException {

    public JobManagementException(String message) {
        super(message);
    }

    public JobManagementException(String message, Throwable cause) {
        super(message, cause);
    }
}
