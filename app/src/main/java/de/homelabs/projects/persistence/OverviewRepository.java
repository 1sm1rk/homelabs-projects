package de.homelabs.projects.persistence;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import de.homelabs.projects.domain.ItemStatus;

/** The few columns the figures of the overview are counted from. */
@Repository
public class OverviewRepository {

    public record Line(UUID projectId, ItemStatus status, String assigneeSub, LocalDate dueDate) {
    }

    private final JdbcClient jdbc;

    OverviewRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Line> lines(Collection<UUID> projectIds) {
        if (projectIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT project_id, status, assignee_sub, due_date FROM work_package "
                        + "WHERE project_id IN (:ids) UNION ALL "
                        + "SELECT project_id, status, assignee_sub, due_date FROM task WHERE project_id IN (:ids)")
                .param("ids", projectIds)
                .query((rs, rowNum) -> new Line(rs.getObject("project_id", UUID.class),
                        ItemStatus.parse(rs.getString("status")), rs.getString("assignee_sub"),
                        rs.getObject("due_date", LocalDate.class)))
                .list();
    }
}
