package de.homelabs.projects.domain;

/** The subject of the running request — the identity every access decision is about. */
public interface CurrentUser {

    String sub();
}
