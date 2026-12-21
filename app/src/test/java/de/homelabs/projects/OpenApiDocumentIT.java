package de.homelabs.projects;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Produces and guards the OpenAPI document of the REST API. The running app (real
 * controllers, real Postgres) renders its document; it must equal the committed
 * {@code app/openapi/openapi.yaml}. An API change therefore fails the build until the
 * file is regenerated with {@code mvn verify -Dopenapi.update=true} and committed —
 * the change then shows up as a diff in the pull request, and CI attaches the file to
 * every release.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
@Testcontainers
@Import(TestSecurityConfig.class)
class OpenApiDocumentIT extends ApiTestSupport {

    private static final Path COMMITTED = Path.of("openapi", "openapi.yaml");

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Test
    void committedDocumentMatchesTheRunningApi() throws Exception {
        Response response = get("/v3/api-docs.yaml", bearerToken("openapi-it"));
        assertThat(response.status()).isEqualTo(200);
        String generated = response.body().stripTrailing() + "\n";

        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(COMMITTED.getParent());
            Files.writeString(COMMITTED, generated, StandardCharsets.UTF_8);
        }

        assertThat(COMMITTED).as("regenerate with: mvn verify -Dopenapi.update=true").exists();
        assertThat(Files.readString(COMMITTED, StandardCharsets.UTF_8))
                .as("app/openapi/openapi.yaml is stale — regenerate with: mvn verify -Dopenapi.update=true")
                .isEqualTo(generated);
    }
}
