package de.homelabs.projects.persistence;

import java.util.Map;

/** The list-query form of the access rule; single resources are checked in the service. */
final class Visibility {

    /** Restricts {@code p} (the project alias) to what the subject holds a grant for. */
    static void restrict(StringBuilder sql, Map<String, Object> params, String viewerSub) {
        if (viewerSub == null) {
            return;
        }
        sql.append(" AND EXISTS (SELECT 1 FROM project_grant g WHERE g.project_id = p.id AND (g.user_sub = :viewer "
                + "OR g.group_id IN (SELECT m.group_id FROM user_group_member m WHERE m.user_sub = :viewer)))");
        params.put("viewer", viewerSub);
    }

    private Visibility() {
    }
}
