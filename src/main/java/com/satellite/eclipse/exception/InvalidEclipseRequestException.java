package com.satellite.eclipse.exception;

/** A request that cannot be calculated with the supported inputs and dataset. */
public class InvalidEclipseRequestException extends RuntimeException {
    public InvalidEclipseRequestException(String message) {
        super(message);
    }
}
