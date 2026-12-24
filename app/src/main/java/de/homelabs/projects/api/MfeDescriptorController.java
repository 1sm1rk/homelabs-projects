package de.homelabs.projects.api;

import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The service's micro frontend, described for the app that mounts it: how its menu entry
 * reads and which stylesheets (relative to {@code /mfe/}) it brings. Its views are the
 * HTML under {@code /ui/**}. The descriptor carries no roles — who may open it is the app's decision.
 */
@RestController
public class MfeDescriptorController {

    private final String version;

    public MfeDescriptorController(ObjectProvider<BuildProperties> build) {
        BuildProperties properties = build.getIfAvailable();
        this.version = properties == null ? "dev" : properties.getVersion();
    }

    @GetMapping("/mfe/descriptor")
    ResponseEntity<Descriptor> descriptor() {
        return ResponseEntity.ok().cacheControl(CacheControl.noCache()).body(new Descriptor("projects", version,
                new Nav(new Label("Projekte", "Projects"), "folder", 10), List.of("projects.css")));
    }

    record Descriptor(
            @JsonProperty("id") String id,
            @JsonProperty("version") String version,
            @JsonProperty("nav") Nav nav,
            @JsonProperty("styles") List<String> styles) {
    }

    record Nav(@JsonProperty("label") Label label, @JsonProperty("icon") String icon, @JsonProperty("order") int order) {
    }

    record Label(@JsonProperty("de") String de, @JsonProperty("en") String en) {
    }
}
