package de.homelabs.projects.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import de.homelabs.projects.domain.AccessLevel;
import de.homelabs.projects.domain.AccessService;
import de.homelabs.projects.domain.ActivityService;
import de.homelabs.projects.domain.AdministrationService;
import de.homelabs.projects.domain.AttachmentService;
import de.homelabs.projects.domain.CommentService;
import de.homelabs.projects.domain.EntityType;
import de.homelabs.projects.domain.ItemStatus;
import de.homelabs.projects.domain.ItemSummary;
import de.homelabs.projects.domain.OverviewService;
import de.homelabs.projects.domain.Project;
import de.homelabs.projects.domain.ProjectService;
import de.homelabs.projects.domain.ProjectStatus;
import de.homelabs.projects.domain.ProjectSummary;
import de.homelabs.projects.domain.TaskService;
import de.homelabs.projects.domain.WorkPackageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The project list and the project page with its tabs, plus the actions on a project. The
 * views offer only what the caller may do; the services enforce it regardless.
 */
@Controller
class ProjectViewController {

    private static final int LIMIT = 100;

    /** Project codes are upper case, so they never collide with the lower-case routes. */
    static final String CODE = "{code:[A-Z0-9]{2,6}}";

    private final ProjectService projects;
    private final WorkPackageService workPackages;
    private final TaskService tasks;
    private final CommentService comments;
    private final ActivityService activities;
    private final AttachmentService attachments;
    private final AccessService access;
    private final AdministrationService administration;
    private final OverviewService overview;

    ProjectViewController(ProjectService projects, WorkPackageService workPackages, TaskService tasks,
            CommentService comments, ActivityService activities, AttachmentService attachments,
            AccessService access, AdministrationService administration, OverviewService overview) {
        this.projects = projects;
        this.workPackages = workPackages;
        this.tasks = tasks;
        this.comments = comments;
        this.activities = activities;
        this.attachments = attachments;
        this.access = access;
        this.administration = administration;
        this.overview = overview;
    }

    /** One line of the plan: a work package, a task below it, or a task without one. */
    public record Row(ItemSummary item, String kind, String group, boolean foldable) {
    }

    @GetMapping({ "/ui", "/ui/" })
    String list(@RequestParam(defaultValue = "active") String status, @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "list") String view, Model model, HttpServletRequest request, Locale locale) {
        UiSupport.prepare(model, request, locale);
        List<ProjectStatus> statuses = status.isBlank() ? List.of(ProjectStatus.values())
                : List.of(ProjectStatus.parse(status));
        List<ProjectSummary> found = projects.find(statuses, null, q, LIMIT);
        List<ProjectSummary> active = projects.find(List.of(ProjectStatus.active), null, "", LIMIT);
        model.addAttribute("projects", found);
        model.addAttribute("activeCount", active.size());
        // The figures describe the running work, whatever the list is filtered to.
        model.addAttribute("totals", overview.of(active.stream().map(ProjectSummary::id).toList()).totals());
        model.addAttribute("progress", overview.of(found.stream().map(ProjectSummary::id).toList()).projects());
        model.addAttribute("view", "cards".equals(view) ? "cards" : "list");
        model.addAttribute("status", status);
        model.addAttribute("q", q);
        model.addAttribute("statuses", ProjectStatus.values());
        model.addAttribute("admin", access.isAdmin());
        return "projects/list";
    }

    @GetMapping("/ui/" + CODE)
    String plan(@PathVariable String code, @AuthenticationPrincipal Jwt jwt, Model model,
            HttpServletRequest request, Locale locale) {
        Project project = page(model, request, locale, code, "plan");
        work(project, jwt, model);
        return "projects/project";
    }

    private void work(Project project, Jwt jwt, Model model) {
        var packages = workPackages.find(new WorkPackageService.Filter(project.shortCode(), List.of(), null, null,
                true, LIMIT), UiSupport.caller(jwt));
        var allTasks = tasks.find(new TaskService.Filter(project.shortCode(), null, List.of(), null, null, null,
                true, LIMIT), UiSupport.caller(jwt));
        List<Row> rows = rows(packages, allTasks);
        model.addAttribute("rows", rows);
        model.addAttribute("lanes", lanes(rows));
        model.addAttribute("packages", packages);
        model.addAttribute("people", access.assignable(project.id()));
    }

    @GetMapping("/ui/" + CODE + "/{tab:board|comments|activity|attachments|access}")
    String tab(@PathVariable String code, @PathVariable String tab, @AuthenticationPrincipal Jwt jwt, Model model,
            HttpServletRequest request, Locale locale) {
        Project project = page(model, request, locale, code, tab);
        String parent = "project:" + project.shortCode();
        switch (tab) {
            case "board" -> work(project, jwt, model);
            case "comments" -> model.addAttribute("comments", comments.list(parent, LIMIT));
            case "activity" -> model.addAttribute("activities",
                    activities.list(EntityType.project, project.id(), LIMIT));
            case "attachments" -> model.addAttribute("attachments", attachments.list(parent, LIMIT));
            default -> {
                model.addAttribute("grants", administration.grants(project.shortCode()));
                model.addAttribute("users", administration.users());
                model.addAttribute("groups", administration.groups());
            }
        }
        return "projects/project";
    }

    @PostMapping("/ui/projects")
    void create(@RequestParam String name, @RequestParam(required = false) String shortCode,
            @RequestParam(required = false) String description, @RequestParam(required = false) String labels,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        Project project = projects.create(UiSupport.caller(jwt), new ProjectService.Create(
                Forms.required(name, "name", 200), shortCode, Forms.optional(description), null,
                Forms.labels(labels)));
        UiSupport.reload(response, UiSupport.views(request, locale).url(project.shortCode()));
    }

    @PostMapping("/ui/" + CODE + "/edit")
    void edit(@PathVariable String code, @RequestParam String name,
            @RequestParam(required = false) String description, @RequestParam(required = false) String labels,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        String[] content = Forms.description(description, projects.get(code).descriptionHtml());
        projects.update(UiSupport.caller(jwt), code, new ProjectService.Update(
                Forms.required(name, "name", 200), content[0], content[1], Forms.labels(labels)));
        UiSupport.reload(response, UiSupport.views(request, locale).url(code));
    }

    @PostMapping("/ui/" + CODE + "/transition")
    void transition(@PathVariable String code, @RequestParam String target, @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request, HttpServletResponse response, Locale locale) {
        projects.transition(UiSupport.caller(jwt), code, ProjectStatus.parse(target));
        UiSupport.reload(response, UiSupport.views(request, locale).url(code));
    }

    @PostMapping("/ui/" + CODE + "/comments")
    void comment(@PathVariable String code, @RequestParam String text, @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request, HttpServletResponse response, Locale locale) {
        comments.create(UiSupport.caller(jwt), "project:" + code, Forms.required(text, "text", 4000));
        UiSupport.reload(response, UiSupport.views(request, locale).url(code, "comments"));
    }

    @PostMapping("/ui/" + CODE + "/work-packages")
    void createWorkPackage(@PathVariable String code, @RequestParam String title,
            @RequestParam(required = false) String description, @RequestParam(required = false) String assignee,
            @RequestParam(required = false) String dueDate, @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request, HttpServletResponse response, Locale locale) {
        workPackages.create(UiSupport.caller(jwt), code, new WorkPackageService.Create(
                Forms.required(title, "title", 200), Forms.optional(description), null, assignee, dueDate, null));
        UiSupport.reload(response, UiSupport.views(request, locale).url(code));
    }

    @PostMapping("/ui/" + CODE + "/tasks")
    void createTask(@PathVariable String code, @RequestParam String title,
            @RequestParam(required = false) String description, @RequestParam(required = false) String workPackage,
            @RequestParam(required = false) String assignee, @RequestParam(required = false) String dueDate,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        tasks.create(UiSupport.caller(jwt), new TaskService.Create(Forms.required(title, "title", 200),
                Forms.optional(description), null, code, workPackage, assignee, dueDate, null));
        UiSupport.reload(response, UiSupport.views(request, locale).url(code));
    }

    @PostMapping("/ui/" + CODE + "/access")
    void grant(@PathVariable String code, @RequestParam String principal, @RequestParam String level,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        // "user:<sub>" or "group:<id>" — a subject may itself contain colons.
        String[] parts = principal.split(":", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("choose a user or a group");
        }
        administration.grant(UiSupport.caller(jwt), code, parts[0], parts[1], AccessLevel.parse(level));
        UiSupport.reload(response, UiSupport.views(request, locale).url(code, "access"));
    }

    @PostMapping("/ui/" + CODE + "/access/revoke")
    void revoke(@PathVariable String code, @RequestParam String principalType, @RequestParam String principalId,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        administration.revoke(UiSupport.caller(jwt), code, principalType, principalId);
        UiSupport.reload(response, UiSupport.views(request, locale).url(code, "access"));
    }

    private Project page(Model model, HttpServletRequest request, Locale locale, String code, String tab) {
        UiSupport.prepare(model, request, locale);
        Project project = projects.get(code);
        boolean admin = access.isAdmin();
        model.addAttribute("project", project);
        model.addAttribute("tab", tab);
        model.addAttribute("admin", admin);
        model.addAttribute("write", access.canWrite(project.id()) && project.status() != ProjectStatus.archived);
        model.addAttribute("itemStatuses", ItemStatus.values());
        model.addAttribute("summary", overview.of(List.of(project.id())).projects().get(project.id()));
        String parent = "project:" + project.shortCode();
        model.addAttribute("commentCount", comments.list(parent, LIMIT).size());
        model.addAttribute("attachmentCount", attachments.list(parent, LIMIT).size());
        return project;
    }

    /** The board's columns; cancelled work only gets one if there is any. */
    private static Map<ItemStatus, List<Row>> lanes(List<Row> rows) {
        Map<ItemStatus, List<Row>> lanes = new LinkedHashMap<>();
        for (ItemStatus status : ItemStatus.values()) {
            List<Row> own = rows.stream().filter(row -> row.item().status() == status).toList();
            if (status != ItemStatus.cancelled || !own.isEmpty()) {
                lanes.put(status, own);
            }
        }
        return lanes;
    }

    /** Work packages in plan order, each followed by its tasks; tasks without one at the end. */
    private static List<Row> rows(List<ItemSummary> packages, List<ItemSummary> allTasks) {
        Map<UUID, List<ItemSummary>> children = new LinkedHashMap<>();
        packages.forEach(item -> children.put(item.id(), new ArrayList<>()));
        List<ItemSummary> ungrouped = new ArrayList<>();
        for (ItemSummary task : allTasks) {
            children.getOrDefault(task.workPackageId(), ungrouped).add(task);
        }
        List<Row> rows = new ArrayList<>();
        for (ItemSummary item : packages) {
            List<ItemSummary> below = children.get(item.id());
            rows.add(new Row(item, "package", null, !below.isEmpty()));
            below.forEach(task -> rows.add(new Row(task, "child", item.reference(), false)));
        }
        ungrouped.forEach(task -> rows.add(new Row(task, "loose", null, false)));
        return rows;
    }
}
