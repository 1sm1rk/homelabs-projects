package de.homelabs.projects.domain;

/** What a grant allows. Ordered: a later constant includes the earlier ones. */
public enum AccessLevel {
    read, write;

    public static AccessLevel parse(String value) {
        for (AccessLevel level : values()) {
            if (level.name().equals(value)) {
                return level;
            }
        }
        throw new IllegalArgumentException("level must be one of read, write");
    }
}
