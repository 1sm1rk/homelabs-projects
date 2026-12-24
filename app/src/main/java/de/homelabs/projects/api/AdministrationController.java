package de.homelabs.projects.api;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import de.homelabs.projects.domain.AccessLevel;
import de.homelabs.projects.domain.AccessService;
import de.homelabs.projects.domain.AdministrationService;
import de.homelabs.projects.domain.Grant;
import de.homelabs.projects.domain.Group;
import de.homelabs.projects.domain.User;

/** Who the caller is, and (for admins) users, groups and project grants. */
@RestController
@RequestMapping("/api")
public class AdministrationController {

    private final AdministrationService administration;
    private final AccessService access;

    public AdministrationController(AdministrationService administration, AccessService access) {
        this.administration = administration;
        this.access = access;
    }

    @GetMapping("/me")
    public Me me(@AuthenticationPrincipal Jwt jwt) {
        return new Me(jwt.getSubject(), ApiSupport.username(jwt), access.isAdmin());
    }

    @GetMapping("/users")
    public List<User> users() {
        return administration.users();
    }

    @PatchMapping("/users/{sub}")
    public User updateUser(@PathVariable String sub, @Valid @RequestBody UpdateUserRequest request) {
        return administration.setAdmin(sub, request.admin());
    }

    @GetMapping("/groups")
    public List<Group> groups() {
        return administration.groups();
    }

    @PostMapping("/groups")
    @ResponseStatus(HttpStatus.CREATED)
    public Group createGroup(@Valid @RequestBody GroupRequest request) {
        return administration.createGroup(request.name());
    }

    @PatchMapping("/groups/{id}")
    public Group renameGroup(@PathVariable UUID id, @Valid @RequestBody GroupRequest request) {
        return administration.renameGroup(id, request.name());
    }

    @DeleteMapping("/groups/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteGroup(@PathVariable UUID id) {
        administration.deleteGroup(id);
    }

    @PutMapping("/groups/{id}/members/{sub}")
    public Group addMember(@PathVariable UUID id, @PathVariable String sub) {
        return administration.addMember(id, sub);
    }

    @DeleteMapping("/groups/{id}/members/{sub}")
    public Group removeMember(@PathVariable UUID id, @PathVariable String sub) {
        return administration.removeMember(id, sub);
    }

    @GetMapping("/projects/{idOrCode}/grants")
    public List<Grant> grants(@PathVariable String idOrCode) {
        return administration.grants(idOrCode);
    }

    @PutMapping("/projects/{idOrCode}/grants")
    public List<Grant> grant(@PathVariable String idOrCode, @Valid @RequestBody GrantRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return administration.grant(ApiSupport.caller(jwt, null), idOrCode, request.principalType(),
                request.principalId(), AccessLevel.parse(request.level()));
    }

    @DeleteMapping("/projects/{idOrCode}/grants/{principalType}/{principalId}")
    public List<Grant> revoke(@PathVariable String idOrCode, @PathVariable String principalType,
            @PathVariable String principalId, @AuthenticationPrincipal Jwt jwt) {
        return administration.revoke(ApiSupport.caller(jwt, null), idOrCode, principalType, principalId);
    }

    public record Me(String sub, String username, boolean admin) {
    }

    public record UpdateUserRequest(@NotNull Boolean admin) {
    }

    public record GroupRequest(@NotBlank String name) {
    }

    public record GrantRequest(@NotBlank String principalType, @NotBlank String principalId,
            @NotBlank String level) {
    }
}
