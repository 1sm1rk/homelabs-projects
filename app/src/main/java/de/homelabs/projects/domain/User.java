package de.homelabs.projects.domain;

import java.time.Instant;

/** A person who has called the service at least once. */
public record User(String sub, String username, boolean admin, Instant lastSeenAt) {
}
