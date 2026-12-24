package de.homelabs.projects;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/** Admin sees everything; everybody else only what was granted, directly or through a group. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "projects.access.admin-subs=configured-admin")
@Testcontainers
@Import(TestSecurityConfig.class)
class AuthorizationIT extends ApiTestSupport {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Test
    void withoutAGrantNothingExists() throws Exception {
        String admin = bearerToken("az-admin");
        String code = project(admin, "NOPE");
        post("/api/projects/" + code + "/work-packages", "{\"title\":\"geheim wp\"}", admin);
        String task = post("/api/tasks", "{\"project\":\"NOPE\",\"title\":\"geheim task\"}", admin).body();
        Response attachment = upload("/api/attachments", admin, "project:NOPE", "a.txt", "text/plain",
                new byte[] {1});
        String stranger = userToken("az-stranger");

        assertThat(get("/api/projects", stranger).body()).isEqualTo("[]");
        assertThat(get("/api/work-packages", stranger).body()).isEqualTo("[]");
        assertThat(get("/api/tasks?q=geheim", stranger).body()).isEqualTo("[]");
        for (String path : new String[] { "/api/projects/NOPE", "/api/projects/" + uuidIn(get("/api/projects/NOPE",
                admin).body()), "/api/work-packages/NOPE-1", "/api/tasks/NOPE-2", "/api/tasks/" + uuidIn(task),
                "/api/comments?parent=project:NOPE", "/api/comments?parent=NOPE-2", "/api/activities?parent=NOPE",
                "/api/attachments?parent=project:NOPE", "/api/attachments/" + uuidIn(attachment.body()),
                "/api/attachments/" + uuidIn(attachment.body()) + "/content" }) {
            assertThat(get(path, stranger).status()).as(path).isEqualTo(404);
        }
        assertThat(patch("/api/projects/NOPE", "{\"name\":\"x\"}", stranger).status()).isEqualTo(404);
        assertThat(delete("/api/attachments/" + uuidIn(attachment.body()), stranger).status()).isEqualTo(404);
    }

    @Test
    void readGrantsReadingAndWriteGrantsWriting() throws Exception {
        String admin = bearerToken("az-admin");
        String code = project(admin, "LEVEL");
        String user = userToken("az-level");
        get("/api/me", user);
        String grants = "/api/projects/" + code + "/grants";

        assertThat(put(grants, grant("user", "az-level", "read"), admin).status()).isEqualTo(200);
        assertThat(get("/api/projects/" + code, user).status()).isEqualTo(200);
        assertThat(get("/api/projects", user).body()).contains("\"reference\":\"LEVEL\"");
        assertThat(post("/api/tasks", "{\"project\":\"LEVEL\",\"title\":\"t\"}", user).status()).isEqualTo(403);
        assertThat(post("/api/comments", "{\"parent\":\"project:LEVEL\",\"text\":\"t\"}", user).status())
                .isEqualTo(403);

        put(grants, grant("user", "az-level", "write"), admin);
        assertThat(post("/api/tasks", "{\"project\":\"LEVEL\",\"title\":\"t\"}", user).status()).isEqualTo(201);
        assertThat(post("/api/projects/LEVEL/archive", "{}", user).status()).isEqualTo(403);

        delete(grants + "/user/az-level", admin);
        assertThat(get("/api/projects/" + code, user).status()).isEqualTo(404);
    }

    @Test
    void aGroupGrantReachesItsMembersAndTheHigherLevelWins() throws Exception {
        String admin = bearerToken("az-admin");
        project(admin, "GRUPPE");
        String user = userToken("az-member");
        get("/api/me", user);
        String group = uuidIn(post("/api/groups", "{\"name\":\"Familie\"}", admin).body()).toString();
        assertThat(put("/api/groups/" + group + "/members/az-member", "{}", admin).body()).contains("az-member");
        put("/api/projects/GRUPPE/grants", grant("group", group, "write"), admin);
        put("/api/projects/GRUPPE/grants", grant("user", "az-member", "read"), admin);

        assertThat(post("/api/tasks", "{\"project\":\"GRUPPE\",\"title\":\"t\"}", user).status()).isEqualTo(201);
        assertThat(delete("/api/groups/" + group, admin).status()).isEqualTo(204);
        assertThat(post("/api/tasks", "{\"project\":\"GRUPPE\",\"title\":\"t\"}", user).status()).isEqualTo(403);
    }

    @Test
    void administrationAndProjectCreationAreForAdminsOnly() throws Exception {
        String user = userToken("az-plain");

        assertThat(get("/api/me", user).body()).contains("\"admin\":false");
        assertThat(get("/api/users", user).status()).isEqualTo(403);
        assertThat(get("/api/groups", user).status()).isEqualTo(403);
        assertThat(patch("/api/users/az-plain", "{\"admin\":true}", user).status()).isEqualTo(403);
        assertThat(post("/api/projects", "{\"name\":\"Meins\",\"short_code\":\"MEINS\"}", user).status())
                .isEqualTo(403);
    }

    @Test
    void theConfiguredAdminBootstrapsAndCannotBeDemoted() throws Exception {
        String configured = userToken("configured-admin");

        assertThat(get("/api/me", configured).body()).contains("\"admin\":true");
        String user = userToken("az-promoted");
        get("/api/me", user);
        assertThat(patch("/api/users/az-promoted", "{\"admin\":true}", configured).status()).isEqualTo(200);
        assertThat(get("/api/users", user).status()).isEqualTo(200);
        assertThat(patch("/api/users/configured-admin", "{\"admin\":false}", user).status()).isEqualTo(409);
    }

    private String project(String token, String code) throws Exception {
        assertThat(post("/api/projects", "{\"name\":\"" + code + "\",\"short_code\":\"" + code + "\"}", token)
                .status()).isEqualTo(201);
        return code;
    }

    private static String grant(String type, String id, String level) {
        return "{\"principal_type\":\"" + type + "\",\"principal_id\":\"" + id + "\",\"level\":\"" + level + "\"}";
    }
}
