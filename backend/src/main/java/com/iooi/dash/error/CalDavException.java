package com.iooi.dash.error;

public class CalDavException extends RuntimeException {
    private final int status;

    public CalDavException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}