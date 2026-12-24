package de.homelabs.projects.domain;

import java.util.List;
import java.util.UUID;

/** A named set of users that can be granted projects. */
public record Group(UUID id, String name, List<Member> members) {

    public record Member(String sub, String username) {
    }
}
