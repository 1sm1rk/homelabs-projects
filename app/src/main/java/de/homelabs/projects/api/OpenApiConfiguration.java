package de.homelabs.projects.api;

import java.util.List;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.PropertyNamingStrategies;

import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Document-level metadata of the generated OpenAPI file: title, the bearer-token
 * scheme every {@code /api/**} call needs, and a host-less server entry — the default
 * would embed the build's random test port and make the committed file unstable.
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

    private static final String BEARER = "bearer";

    private static final String ERROR = "ErrorResponse";

    @Bean
    OpenAPI projectsOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("homelabs-projects API")
                        .description("Project-management backend: projects, work packages, tasks, "
                                + "labels, comments, activity and attachments. JSON field names are "
                                + "snake_case; every error is {\"error\": ...}.")
                        .version("1"))
                .servers(List.of(new Server().url("/")))
                .components(new Components()
                        .addSchemas(ERROR, new ObjectSchema()
                                .description("Body of every error response.")
                                .addProperty("error", new StringSchema().description("What went wrong."))
                                .addProperty("suggestions", new ArraySchema().items(new StringSchema())
                                        .description("Free short codes; only on a short-code collision (409)."))
                                .addRequiredItem("error"))
                        .addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    /**
     * The wire format is snake_case (see {@code spring.jackson.property-naming-strategy}),
     * but the schema generator runs on its own Jackson mapper, not Spring's — without
     * this resolver the document would describe {@code shortCode} while the API speaks
     * {@code short_code}.
     */
    @Bean
    ModelResolver snakeCaseModelResolver() {
        ObjectMapper mapper = Json.mapper().rebuild()
                .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
                .build();
        return new ModelResolver(mapper);
    }

    /**
     * One stable, unique operation id per handler ({@code task_find}, {@code project_create}):
     * the generator's default is the bare method name with numeric suffixes, which shifts
     * whenever a controller is added — and generated clients are named after it. The tag
     * is the controller's resource name for the same reason.
     */
    @Bean
    OperationCustomizer stableOperationIds() {
        return (operation, handlerMethod) -> {
            String resource = handlerMethod.getBeanType().getSimpleName().replace("Controller", "");
            String lower = Character.toLowerCase(resource.charAt(0)) + resource.substring(1);
            operation.setOperationId(lower + "_" + handlerMethod.getMethod().getName());
            operation.setTags(List.of(resource));
            return operation;
        };
    }

    /**
     * The shared error surface ({@link ApiExceptionHandler}) is invisible to the generator,
     * so it is stated here once per operation, only where it can occur: 401 on every
     * {@code /api} call, 400 where input is read, 404 where an identifier is resolved,
     * 409 on every write (archived project; short-code collision on project create).
     */
    @Bean
    OpenApiCustomizer errorResponses() {
        return openApi -> openApi.getPaths().forEach((path, item) -> {
            if (!path.startsWith("/api/")) {
                return;
            }
            item.readOperationsMap().forEach((method, operation) -> {
                boolean write = method != PathItem.HttpMethod.GET;
                boolean readsInput = operation.getRequestBody() != null
                        || (operation.getParameters() != null && !operation.getParameters().isEmpty());
                addError(operation, "401", "Missing or invalid token.");
                if (readsInput) {
                    addError(operation, "400", "Invalid input; the message names the offending field.");
                }
                if (path.contains("{") || write) {
                    addError(operation, "404", "Unknown entity (a foreign identifier answers like an absent one).");
                }
                if (write) {
                    addError(operation, "409", "The project is archived (read-only), or a short code is taken "
                            + "(then the body carries suggestions).");
                }
            });
        });
    }

    private static void addError(Operation operation, String status, String description) {
        Schema<?> error = new Schema<>().$ref("#/components/schemas/" + ERROR);
        operation.getResponses().addApiResponse(status, new ApiResponse().description(description)
                .content(new Content().addMediaType("application/json", new MediaType().schema(error))));
    }
}
