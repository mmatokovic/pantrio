package dev.mmatokovic.pantrio.domain.exception;

public class NoSuchElementFoundException extends RuntimeException {

    public NoSuchElementFoundException(String message) {
        super(message);
    }
}
