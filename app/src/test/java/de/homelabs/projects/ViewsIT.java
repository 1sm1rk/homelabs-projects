package de.homelabs.projects;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/** The micro frontend's views and actions, as the app calls them. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(TestSecurityConfig.class)
class ViewsIT extends ApiTestSupport {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Test
    void anAdminCreatesAProjectWithItsPlanAndEveryViewRenders() throws Exception {
        String admin = bearerToken("ui-admin", "Ada Admin");

        Response created = form("/ui/projects", admin, "name", "Sicht Projekt", "shortCode", "SICHT",
                "description", "erste Zeile\nzweite Zeile", "labels", "a, b");
        assertThat(created.status()).as(created.body()).isEqualTo(204);
        assertThat(form("/ui/SICHT/work-packages", admin, "title", "Paket", "dueDate", "", "assignee", "").status())
                .isEqualTo(204);
        assertThat(form("/ui/SICHT/tasks", admin, "title", "Unteraufgabe", "workPackage", "SICHT-1",
                "assignee", "ui-admin", "dueDate", "2026-12-31").status()).isEqualTo(204);
        assertThat(form("/ui/SICHT/comments", admin, "text", "Hallo <b>Welt</b>").status()).isEqualTo(204);
        assertThat(form("/ui/SICHT/SICHT-2/comments", admin, "text", "am Task").status()).isEqualTo(204);
        upload("/api/attachments", admin, "project:SICHT", "notiz.txt", "text/plain", new byte[] {1});

        assertThat(page("/ui", admin)).contains("Sicht Projekt", "href=\"/projects/SICHT\"", "Neues Projekt",
                "data-trail");
        assertThat(page("/ui?status=&q=Sicht", admin)).contains("Sicht Projekt");
        assertThat(page("/ui/SICHT", admin)).contains("Paket", "Unteraufgabe", "data-ui-fold=\"SICHT-1\"",
                "31.12.2026", "Ada Admin", "erste Zeile<br", "hx-post=\"/projects/SICHT/tasks\"");
        assertThat(page("/ui/SICHT/comments", admin)).contains("Hallo &lt;b&gt;Welt&lt;/b&gt;");
        assertThat(page("/ui/SICHT/activity", admin)).contains("hat angelegt");
        assertThat(page("/ui/SICHT/attachments", admin)).contains("notiz.txt", "/api/projects/attachments/");
        assertThat(page("/ui/SICHT/access", admin)).contains("Noch niemand zugewiesen");
        assertThat(page("/ui/SICHT/SICHT-1", admin)).contains("Paket");
        assertThat(page("/ui/SICHT/SICHT-2", admin)).contains("Unteraufgabe", "am Task", "SICHT-1");
        assertThat(page("/ui", admin)).contains("ui-stat__value", "ui-meter", "Offene Punkte");
        assertThat(page("/ui?view=cards", admin)).contains("ui-card--link", "Sicht Projekt");
        assertThat(page("/ui/SICHT/board", admin)).contains("data-ui-drop=\"done\"",
                "data-ui-drag=\"/projects/SICHT/SICHT-2/status\"");
        assertThat(page("/ui/SICHT/SICHT-2/panel", admin)).contains("data-ui-autoopen", "name=\"back\"",
                "am Task");
        assertThat(form("/ui/SICHT/SICHT-2/edit", admin, "title", "Unteraufgabe", "status", "done", "back", "board",
                "workPackage", "SICHT-1", "comment", "fertig").status()).isEqualTo(204);
        assertThat(page("/ui/SICHT", admin)).contains("value=\"50\"");
        assertThat(page("/ui/admin", admin)).contains("Ada Admin", "Gruppe anlegen");
    }

    @Test
    void editingChangesOnlyWhatWasTouched() throws Exception {
        String admin = bearerToken("ui-admin", "Ada Admin");
        form("/ui/projects", admin, "name", "Edit", "shortCode", "EDIT");
        post("/api/tasks", """
                {"project":"EDIT","title":"reich","description_html":"<ul><li>Punkt</li></ul>"}""", admin);

        assertThat(form("/ui/EDIT/EDIT-1/edit", admin, "title", "umbenannt", "status", "in_progress",
                "description", "<ul><li>Punkt</li></ul>", "sortOrder", "1").status()).isEqualTo(204);

        String task = get("/api/tasks/EDIT-1", admin).body();
        assertThat(task).contains("umbenannt", "in_progress", "<ul><li>Punkt</li></ul>");
        assertThat(form("/ui/EDIT/EDIT-1/status", admin, "status", "done").status()).isEqualTo(204);
        assertThat(get("/api/tasks/EDIT-1", admin).body()).contains("\"status\":\"done\"");
        assertThat(form("/ui/EDIT/edit", admin, "name", "Neu", "description", "Text").status()).isEqualTo(204);
        assertThat(form("/ui/EDIT/transition", admin, "target", "archived").status()).isEqualTo(204);
        assertThat(page("/ui/EDIT", admin)).doesNotContain("hx-post=\"/projects/EDIT/tasks\"");
    }

    @Test
    void theViewsFollowTheGrantsAndAnAdminManagesThemHere() throws Exception {
        String admin = bearerToken("ui-admin", "Ada Admin");
        form("/ui/projects", admin, "name", "Rechte", "shortCode", "RECHT");
        String user = userToken("ui-user");

        assertThat(page("/ui", user)).doesNotContain("RECHT", "Neues Projekt");
        assertThat(get("/ui/RECHT", user).status()).isEqualTo(404);
        assertThat(get("/ui/admin", user).status()).isEqualTo(403);
        assertThat(form("/ui/projects", user, "name", "Meins").status()).isEqualTo(403);

        assertThat(form("/ui/admin/groups", admin, "name", "Team").status()).isEqualTo(204);
        String group = uuidIn(get("/api/groups", admin).body()).toString();
        assertThat(form("/ui/admin/groups/" + group + "/members", admin, "sub", "ui-user").status()).isEqualTo(204);
        assertThat(form("/ui/RECHT/access", admin, "principal", "group:" + group, "level", "read").status())
                .isEqualTo(204);

        assertThat(page("/ui/RECHT/activity", admin)).contains("grant group Team: read");
        assertThat(page("/ui/RECHT", user)).contains("Rechte").doesNotContain("hx-post", "/RECHT/access");
        Response refused = form("/ui/RECHT/comments", user, "text", "nein");
        assertThat(refused.status()).isEqualTo(403);
        assertThat(refused.body()).contains("ui-notice");

        assertThat(form("/ui/RECHT/access/revoke", admin, "principalType", "group", "principalId", group).status())
                .isEqualTo(204);
        assertThat(get("/ui/RECHT", user).status()).isEqualTo(404);
        assertThat(form("/ui/admin/groups/" + group + "/delete", admin).status()).isEqualTo(204);
    }

    @Test
    void aRefusedFormAnswersWithANoticeAndStoredMarkupCarriesNoBehaviour() throws Exception {
        String admin = bearerToken("ui-admin", "Ada Admin");
        form("/ui/projects", admin, "name", "Fehler", "shortCode", "FEHL");

        Response taken = form("/ui/projects", admin, "name", "Nochmal", "shortCode", "FEHL");
        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.body()).contains("ui-notice", "FEHL2");
        assertThat(form("/ui/FEHL/tasks", admin, "title", " ").status()).isEqualTo(422);

        post("/api/tasks", """
                {"project":"FEHL","title":"x","description_html":"<p hx-get=\\"/bff\\" data-hx-trigger=\\"load\\" data-ui-open=\\"x\\">t</p>"}""",
                admin);
        assertThat(page("/ui/FEHL/FEHL-1", admin)).contains("<p>t</p>").doesNotContain("data-hx-", "hx-get=\"/bff");
    }

    @Test
    void theTemplatesUseOnlySharedAndOwnClasses() throws IOException {
        List<String> used = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Matcher matcher = Pattern.compile("(?<![:-])class=\"([^\"]*)\"").matcher(Files.readString(file));
                while (matcher.find()) {
                    used.addAll(List.of(matcher.group(1).trim().split("\\s+")));
                }
            }
        }
        assertThat(used).isNotEmpty().allMatch(name -> name.matches("(ui|projects|is)-.+"));
    }

    private String page(String path, String token) throws Exception {
        Response response = get(path, token);
        assertThat(response.status()).as(path + " " + response.body()).isEqualTo(200);
        return response.body();
    }

    /** A form post as htmx sends it; arguments alternate between name and value. */
    private Response form(String path, String token, String... fields) throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < fields.length; i += 2) {
            body.append(i == 0 ? "" : "&").append(fields[i]).append('=')
                    .append(URLEncoder.encode(fields[i + 1], StandardCharsets.UTF_8));
        }
        return send(request(path, token, null)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("HX-Request", "true")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build());
    }
}
