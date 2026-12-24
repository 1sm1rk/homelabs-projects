package de.homelabs.projects.domain;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.homelabs.projects.persistence.GrantRepository;
import de.homelabs.projects.persistence.PrincipalRepository;

/** Users, groups and project grants. Every operation is for admins only. */
@Service
public class AdministrationService {

    private static final int MAX_GROUP_NAME = 100;

    private final AccessService access;
    private final AccessProperties properties;
    private final PrincipalRepository principals;
    private final GrantRepository grants;
    private final EntityLookup lookup;
    private final ActivityService activities;

    public AdministrationService(AccessService access, AccessProperties properties, PrincipalRepository principals,
            GrantRepository grants, EntityLookup lookup, ActivityService activities) {
        this.access = access;
        this.properties = properties;
        this.principals = principals;
        this.grants = grants;
        this.lookup = lookup;
        this.activities = activities;
    }

    /** Everybody who can be granted something, admins by configuration marked as admins. */
    public List<User> users() {
        access.requireAdmin();
        return principals.users().stream()
                .map(user -> properties.adminSubs().contains(user.sub())
                        ? new User(user.sub(), user.username(), true, user.lastSeenAt())
                        : user)
                .toList();
    }

    @Transactional
    public User setAdmin(String sub, boolean admin) {
        access.requireAdmin();
        requireUser(sub);
        if (!admin) {
            if (properties.adminSubs().contains(sub)) {
                throw new ConflictException("this user is an admin by configuration and cannot be demoted here");
            }
            if (properties.adminSubs().isEmpty() && principals.flaggedAdmins() <= 1 && access.isAdmin(sub)) {
                throw new ConflictException("the last admin cannot be removed");
            }
        }
        principals.setAdmin(sub, admin);
        return users().stream().filter(user -> user.sub().equals(sub)).findFirst().orElseThrow();
    }

    public List<Group> groups() {
        access.requireAdmin();
        return principals.groups();
    }

    public Group group(UUID id) {
        return groups().stream().filter(group -> group.id().equals(id)).findFirst()
                .orElseThrow(() -> new NotFoundException("no group " + id));
    }

    @Transactional
    public Group createGroup(String name) {
        access.requireAdmin();
        UUID id = UUID.randomUUID();
        principals.insertGroup(id, groupName(name, id));
        return group(id);
    }

    @Transactional
    public Group renameGroup(UUID id, String name) {
        access.requireAdmin();
        if (principals.renameGroup(id, groupName(name, id)) == 0) {
            throw new NotFoundException("no group " + id);
        }
        return group(id);
    }

    /** Removes the group with its memberships and grants. */
    @Transactional
    public void deleteGroup(UUID id) {
        access.requireAdmin();
        if (principals.deleteGroup(id) == 0) {
            throw new NotFoundException("no group " + id);
        }
    }

    @Transactional
    public Group addMember(UUID groupId, String sub) {
        group(groupId);
        requireUser(sub);
        principals.addMember(groupId, sub);
        return group(groupId);
    }

    @Transactional
    public Group removeMember(UUID groupId, String sub) {
        group(groupId);
        principals.removeMember(groupId, sub);
        return group(groupId);
    }

    public List<Grant> grants(String project) {
        access.requireAdmin();
        return grants.forProject(lookup.requireProject(project).id());
    }

    /** Sets the level of one principal in a project, replacing an earlier one. */
    @Transactional
    public List<Grant> grant(Caller caller, String project, String principalType, String principalId,
            AccessLevel level) {
        access.requireAdmin();
        Project target = lookup.requireProject(project);
        String name = switch (principalType) {
            case "user" -> {
                requireUser(principalId);
                grants.putUser(target.id(), principalId, level);
                yield displayName(principalType, principalId);
            }
            case "group" -> {
                Group group = group(groupId(principalId));
                grants.putGroup(target.id(), group.id(), level);
                yield group.name();
            }
            default -> throw new IllegalArgumentException("principal_type must be one of user, group");
        };
        activities.record(caller, EntityType.project, target.id(), ActivityService.UPDATED,
                "grant " + principalType + " " + name + ": " + level);
        return grants.forProject(target.id());
    }

    @Transactional
    public List<Grant> revoke(Caller caller, String project, String principalType, String principalId) {
        access.requireAdmin();
        Project target = lookup.requireProject(project);
        int removed = switch (principalType) {
            case "user" -> grants.removeUser(target.id(), principalId);
            case "group" -> grants.removeGroup(target.id(), groupId(principalId));
            default -> throw new IllegalArgumentException("principal_type must be one of user, group");
        };
        if (removed > 0) {
            activities.record(caller, EntityType.project, target.id(), ActivityService.UPDATED,
                    "grant " + principalType + " " + displayName(principalType, principalId) + " removed");
        }
        return grants.forProject(target.id());
    }

    /** The activity log names people and groups, not their ids. */
    private String displayName(String principalType, String principalId) {
        return "group".equals(principalType) ? group(groupId(principalId)).name()
                : principals.users().stream().filter(user -> user.sub().equals(principalId))
                        .map(User::username).findFirst().orElse(principalId);
    }

    private void requireUser(String sub) {
        if (!principals.userExists(sub)) {
            throw new NotFoundException("no user " + sub);
        }
    }

    private String groupName(String name, UUID id) {
        String value = name == null ? "" : name.strip();
        if (value.isEmpty() || value.length() > MAX_GROUP_NAME) {
            throw new IllegalArgumentException("name must have 1 to " + MAX_GROUP_NAME + " characters");
        }
        if (principals.groupNameTaken(value, id)) {
            throw new ConflictException("a group with this name already exists");
        }
        return value;
    }

    private static UUID groupId(String value) {
        return Values.parseUuid(value)
                .orElseThrow(() -> new IllegalArgumentException("principal_id of a group must be its id"));
    }
}
