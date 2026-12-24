package de.homelabs.projects.domain;

/** The caller may know the thing exists but may not do this with it (403). */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
