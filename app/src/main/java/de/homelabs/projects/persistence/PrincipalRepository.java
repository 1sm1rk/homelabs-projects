package de.homelabs.projects.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import de.homelabs.projects.domain.Group;
import de.homelabs.projects.domain.User;

/** JDBC access to the people and groups that grants point at. */
@Repository
public class PrincipalRepository {

    private final JdbcClient jdbc;

    public PrincipalRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<User> users() {
        return jdbc.sql("SELECT sub, username, is_admin, last_seen_at FROM app_user ORDER BY lower(username), sub")
                .query(this::mapUser)
                .list();
    }

    public boolean userExists(String sub) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_user WHERE sub = ?)")
                .param(sub).query(Boolean.class).single();
    }

    public void setAdmin(String sub, boolean admin) {
        jdbc.sql("UPDATE app_user SET is_admin = ? WHERE sub = ?").param(admin).param(sub).update();
    }

    public int flaggedAdmins() {
        return jdbc.sql("SELECT count(*) FROM app_user WHERE is_admin").query(Integer.class).single();
    }

    public List<Group> groups() {
        Map<UUID, Group> groups = new LinkedHashMap<>();
        jdbc.sql("SELECT g.id, g.name, u.sub, u.username FROM user_group g "
                        + "LEFT JOIN user_group_member m ON m.group_id = g.id "
                        + "LEFT JOIN app_user u ON u.sub = m.user_sub ORDER BY lower(g.name), lower(u.username)")
                .query(rs -> {
                    UUID id = rs.getObject("id", UUID.class);
                    Group group = groups.get(id);
                    if (group == null) {
                        group = new Group(id, rs.getString("name"), new ArrayList<>());
                        groups.put(id, group);
                    }
                    if (rs.getString("sub") != null) {
                        group.members().add(new Group.Member(rs.getString("sub"), rs.getString("username")));
                    }
                });
        return List.copyOf(groups.values());
    }

    public boolean groupNameTaken(String name, UUID except) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM user_group WHERE lower(name) = lower(?) AND id <> ?)")
                .param(name).param(except).query(Boolean.class).single();
    }

    public void insertGroup(UUID id, String name) {
        jdbc.sql("INSERT INTO user_group (id, name) VALUES (?, ?)").param(id).param(name).update();
    }

    public int renameGroup(UUID id, String name) {
        return jdbc.sql("UPDATE user_group SET name = ? WHERE id = ?").param(name).param(id).update();
    }

    public int deleteGroup(UUID id) {
        return jdbc.sql("DELETE FROM user_group WHERE id = ?").param(id).update();
    }

    public void addMember(UUID groupId, String sub) {
        jdbc.sql("INSERT INTO user_group_member (group_id, user_sub) VALUES (?, ?) ON CONFLICT DO NOTHING")
                .param(groupId).param(sub).update();
    }

    public void removeMember(UUID groupId, String sub) {
        jdbc.sql("DELETE FROM user_group_member WHERE group_id = ? AND user_sub = ?")
                .param(groupId).param(sub).update();
    }

    private User mapUser(ResultSet rs, int rowNum) throws SQLException {
        return new User(rs.getString("sub"), rs.getString("username"), rs.getBoolean("is_admin"),
                Rows.instant(rs, "last_seen_at"));
    }
}
