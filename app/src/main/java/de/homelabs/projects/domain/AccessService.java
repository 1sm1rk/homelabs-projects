package de.homelabs.projects.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import de.homelabs.projects.persistence.GrantRepository;

/**
 * The one access decision of the service. An admin may do everything; everybody else
 * has, per project, the highest level of their direct grant and their groups' grants —
 * or nothing, in which case the project does not exist for them.
 */
@Service
@EnableConfigurationProperties(AccessProperties.class)
public class AccessService {

    private final CurrentUser user;
    private final AccessProperties properties;
    private final GrantRepository grants;

    public AccessService(CurrentUser user, AccessProperties properties, GrantRepository grants) {
        this.user = user;
        this.properties = properties;
        this.grants = grants;
    }

    public boolean isAdmin() {
        return isAdmin(user.sub());
    }

    boolean isAdmin(String sub) {
        return properties.adminSubs().contains(sub) || grants.hasAdminFlag(sub);
    }

    /** The caller's level in a project; empty means no access at all. */
    public Optional<AccessLevel> level(UUID projectId) {
        return isAdmin() ? Optional.of(AccessLevel.write) : grants.effectiveLevel(projectId, user.sub());
    }

    public boolean canRead(UUID projectId) {
        return level(projectId).isPresent();
    }

    public boolean canWrite(UUID projectId) {
        return level(projectId).filter(AccessLevel.write::equals).isPresent();
    }

    /** The people a work item of this project can be assigned to. */
    public List<Group.Member> assignable(UUID projectId) {
        if (!canRead(projectId)) {
            throw new NotFoundException("no project " + projectId);
        }
        return grants.membersOf(projectId, properties.adminSubs());
    }

    /** For writes: the caller already resolved the project, so a refusal is a 403. */
    void requireWrite(UUID projectId) {
        if (!canWrite(projectId)) {
            throw new ForbiddenException("write access to this project is required");
        }
    }

    public void requireAdmin() {
        if (!isAdmin()) {
            throw new ForbiddenException("only an admin may do this");
        }
    }

    /** The subject list queries have to restrict to; {@code null} for an admin (no restriction). */
    String restrictedTo() {
        return isAdmin() ? null : user.sub();
    }
}
