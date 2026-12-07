package com.rooted.rooted_backend.music;

import org.springframework.http.HttpStatus;

public class MusicPaymentException extends RuntimeException {

    private final HttpStatus status;

    public MusicPaymentException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public static MusicPaymentException badRequest(String message) {
        return new MusicPaymentException(HttpStatus.BAD_REQUEST, message);
    }

    public static MusicPaymentException forbidden() {
        return new MusicPaymentException(HttpStatus.FORBIDDEN, "This purchase session is not valid.");
    }

    public static MusicPaymentException notFound() {
        return new MusicPaymentException(HttpStatus.NOT_FOUND, "The requested purchase or music track was not found.");
    }

    public static MusicPaymentException conflict(String message) {
        return new MusicPaymentException(HttpStatus.CONFLICT, message);
    }

    public static MusicPaymentException unavailable() {
        return new MusicPaymentException(HttpStatus.SERVICE_UNAVAILABLE,
                "Payment service is not configured or is temporarily unavailable.");
    }
}
