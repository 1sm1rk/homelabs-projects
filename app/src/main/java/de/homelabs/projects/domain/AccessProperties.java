package de.homelabs.projects.domain;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param adminSubs subjects that are admins by configuration, on top of the flag in the
 *                  database — how the first admin of an instance comes to be
 */
@ConfigurationProperties("projects.access")
public record AccessProperties(List<String> adminSubs) {

    public AccessProperties {
        adminSubs = adminSubs == null ? List.of()
                : adminSubs.stream().map(String::trim).filter(sub -> !sub.isEmpty()).toList();
    }
}
