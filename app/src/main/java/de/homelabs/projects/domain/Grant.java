package de.homelabs.projects.domain;

/**
 * One grant of a project.
 *
 * @param principalType {@code user} or {@code group}
 * @param principalId   the user's subject or the group's id
 */
public record Grant(String principalType, String principalId, String name, AccessLevel level) {
}
