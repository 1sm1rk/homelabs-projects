package de.homelabs.projects.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import de.homelabs.projects.domain.AccessLevel;
import de.homelabs.projects.domain.Grant;
import de.homelabs.projects.domain.Group;

/** JDBC access to project grants and the admin flag. */
@Repository
public class GrantRepository {

    private final JdbcClient jdbc;

    public GrantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean hasAdminFlag(String sub) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE sub = ? AND is_admin)")
                .param(sub)
                .query(Boolean.class)
                .single();
    }

    public Optional<AccessLevel> effectiveLevel(UUID projectId, String sub) {
        // 'write' sorts after 'read', so the first row in descending order is the highest.
        return jdbc.sql("SELECT g.level FROM project_grant g WHERE g.project_id = :project AND (g.user_sub = :sub "
                        + "OR g.group_id IN (SELECT m.group_id FROM user_group_member m WHERE m.user_sub = :sub)) "
                        + "ORDER BY g.level DESC LIMIT 1")
                .param("project", projectId)
                .param("sub", sub)
                .query((rs, rowNum) -> AccessLevel.parse(rs.getString("level")))
                .optional();
    }

    /** Who can work on a project: everybody with a grant on it, plus the admins. */
    public List<Group.Member> membersOf(UUID projectId, List<String> configuredAdmins) {
        return jdbc.sql("SELECT u.sub, u.username FROM app_user u WHERE u.is_admin OR u.sub IN (:admins) "
                        + "OR EXISTS (SELECT 1 FROM project_grant g WHERE g.project_id = :project "
                        + "AND (g.user_sub = u.sub OR g.group_id IN "
                        + "(SELECT m.group_id FROM user_group_member m WHERE m.user_sub = u.sub))) "
                        + "ORDER BY lower(u.username), u.sub")
                .param("project", projectId)
                // An empty IN list is not valid SQL; no subject is the empty string.
                .param("admins", configuredAdmins.isEmpty() ? List.of("") : configuredAdmins)
                .query((rs, rowNum) -> new Group.Member(rs.getString("sub"), rs.getString("username")))
                .list();
    }

    /** Groups first, then users, each by name. */
    public List<Grant> forProject(UUID projectId) {
        return jdbc.sql("SELECT CASE WHEN g.group_id IS NULL THEN 'user' ELSE 'group' END AS principal_type, "
                        + "COALESCE(g.group_id::text, g.user_sub) AS principal_id, "
                        + "COALESCE(ug.name, u.username) AS name, g.level FROM project_grant g "
                        + "LEFT JOIN user_group ug ON ug.id = g.group_id LEFT JOIN app_user u ON u.sub = g.user_sub "
                        + "WHERE g.project_id = ? ORDER BY principal_type, lower(COALESCE(ug.name, u.username))")
                .param(projectId)
                .query((rs, rowNum) -> new Grant(rs.getString("principal_type"), rs.getString("principal_id"),
                        rs.getString("name"), AccessLevel.parse(rs.getString("level"))))
                .list();
    }

    public void putUser(UUID projectId, String sub, AccessLevel level) {
        jdbc.sql("INSERT INTO project_grant (project_id, user_sub, level) VALUES (?, ?, ?) "
                        + "ON CONFLICT ON CONSTRAINT project_grant_user_key DO UPDATE SET level = excluded.level")
                .param(projectId).param(sub).param(level.name()).update();
    }

    public void putGroup(UUID projectId, UUID groupId, AccessLevel level) {
        jdbc.sql("INSERT INTO project_grant (project_id, group_id, level) VALUES (?, ?, ?) "
                        + "ON CONFLICT ON CONSTRAINT project_grant_group_key DO UPDATE SET level = excluded.level")
                .param(projectId).param(groupId).param(level.name()).update();
    }

    public int removeUser(UUID projectId, String sub) {
        return jdbc.sql("DELETE FROM project_grant WHERE project_id = ? AND user_sub = ?")
                .param(projectId).param(sub).update();
    }

    public int removeGroup(UUID projectId, UUID groupId) {
        return jdbc.sql("DELETE FROM project_grant WHERE project_id = ? AND group_id = ?")
                .param(projectId).param(groupId).update();
    }
}
