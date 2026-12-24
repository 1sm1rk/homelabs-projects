package de.homelabs.projects.ui;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import de.homelabs.projects.domain.AccessService;
import de.homelabs.projects.domain.CommentService;
import de.homelabs.projects.domain.ItemStatus;
import de.homelabs.projects.domain.Label;
import de.homelabs.projects.domain.NotFoundException;
import de.homelabs.projects.domain.Project;
import de.homelabs.projects.domain.ProjectService;
import de.homelabs.projects.domain.ProjectStatus;
import de.homelabs.projects.domain.Task;
import de.homelabs.projects.domain.TaskService;
import de.homelabs.projects.domain.WorkPackage;
import de.homelabs.projects.domain.WorkPackageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** The page of one work package or task, and the actions on it. */
@Controller
class ItemViewController {

    private static final String PATH = "/ui/" + ProjectViewController.CODE + "/{ref:[A-Z0-9]{2,6}-[0-9]+}";

    private final ProjectService projects;
    private final WorkPackageService workPackages;
    private final TaskService tasks;
    private final CommentService comments;
    private final AccessService access;

    ItemViewController(ProjectService projects, WorkPackageService workPackages, TaskService tasks,
            CommentService comments, AccessService access) {
        this.projects = projects;
        this.workPackages = workPackages;
        this.tasks = tasks;
        this.comments = comments;
        this.access = access;
    }

    /** A work package or a task in the one shape the page shows. */
    public record Item(String type, String reference, String title, String descriptionHtml, ItemStatus status,
            String assigneeSub, String assigneeName, java.time.LocalDate dueDate, int sortOrder,
            UUID workPackageId, String workPackageReference, List<Label> labels, java.time.Instant createdAt,
            java.time.Instant updatedAt) {

        public boolean isTask() {
            return "task".equals(type);
        }

        public String labelText() {
            return String.join(", ", labels.stream().map(Label::name).toList());
        }
    }

    @GetMapping(PATH)
    String show(@PathVariable String code, @PathVariable String ref, @AuthenticationPrincipal Jwt jwt, Model model,
            HttpServletRequest request, Locale locale) {
        UiSupport.prepare(model, request, locale);
        Project project = projects.get(code);
        Item item = item(project, ref);
        model.addAttribute("project", project);
        model.addAttribute("item", item);
        model.addAttribute("write", access.canWrite(project.id()) && project.status() != ProjectStatus.archived);
        model.addAttribute("itemStatuses", ItemStatus.values());
        model.addAttribute("people", access.assignable(project.id()));
        model.addAttribute("packages", workPackages.find(new WorkPackageService.Filter(project.shortCode(),
                List.of(), null, null, true, 100), UiSupport.caller(jwt)));
        model.addAttribute("comments", comments.list(item.type() + ":" + item.reference(), 100));
        return "projects/item";
    }

    /** The same item as a drawer over the plan or the board. */
    @GetMapping(PATH + "/panel")
    String panel(@PathVariable String code, @PathVariable String ref,
            @RequestParam(defaultValue = "plan") String back, @AuthenticationPrincipal Jwt jwt, Model model,
            HttpServletRequest request, Locale locale) {
        show(code, ref, jwt, model, request, locale);
        model.addAttribute("back", "board".equals(back) ? "board" : "plan");
        return "projects/panel";
    }

    @PostMapping(PATH + "/edit")
    void edit(@PathVariable String code, @PathVariable String ref, @RequestParam String title,
            @RequestParam(required = false) String description, @RequestParam String status,
            @RequestParam(required = false, defaultValue = "") String assignee,
            @RequestParam(required = false, defaultValue = "") String dueDate,
            @RequestParam(required = false) Integer sortOrder,
            @RequestParam(required = false, defaultValue = "") String workPackage,
            @RequestParam(required = false) String labels,
            @RequestParam(required = false, defaultValue = "") String comment,
            @RequestParam(required = false) String back, @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request, HttpServletResponse response, Locale locale) {
        Item item = item(projects.get(code), ref);
        // Checked before anything is written, so a refused comment changes nothing.
        String note = comment.isBlank() ? null : Forms.required(comment, "comment", 4000);
        String[] content = Forms.description(description, item.descriptionHtml());
        String newTitle = Forms.required(title, "title", 200);
        if (item.isTask()) {
            tasks.update(UiSupport.caller(jwt), ref, new TaskService.Update(newTitle, content[0], content[1],
                    ItemStatus.parse(status), assignee, dueDate, sortOrder, workPackage, Forms.labels(labels)));
        } else {
            workPackages.update(UiSupport.caller(jwt), ref, new WorkPackageService.Update(newTitle, content[0],
                    content[1], ItemStatus.parse(status), assignee, dueDate, sortOrder, Forms.labels(labels)));
        }
        if (note != null) {
            comments.create(UiSupport.caller(jwt), item.type() + ":" + ref, note);
        }
        UiSupport.reload(response, back(UiSupport.views(request, locale), code, ref, back));
    }

    @PostMapping(PATH + "/status")
    void status(@PathVariable String code, @PathVariable String ref, @RequestParam String status,
            @RequestParam(required = false) String back, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        Item item = item(projects.get(code), ref);
        ItemStatus target = ItemStatus.parse(status);
        if (target != item.status()) {
            if (item.isTask()) {
                tasks.update(UiSupport.caller(jwt), ref,
                        new TaskService.Update(null, null, null, target, null, null, null, null, null));
            } else {
                workPackages.update(UiSupport.caller(jwt), ref,
                        new WorkPackageService.Update(null, null, null, target, null, null, null, null));
            }
        }
        UiSupport.reload(response, back(UiSupport.views(request, locale), code, ref, back));
    }

    @PostMapping(PATH + "/comments")
    void comment(@PathVariable String code, @PathVariable String ref, @RequestParam String text,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        Item item = item(projects.get(code), ref);
        comments.create(UiSupport.caller(jwt), item.type() + ":" + ref, Forms.required(text, "text", 4000));
        UiSupport.reload(response, UiSupport.views(request, locale).url(code, ref));
    }

    /** Where the reader was: the plan, the board, or else the item's own page. */
    private static String back(Views views, String code, String ref, String back) {
        if ("plan".equals(back)) {
            return views.url(code);
        }
        return "board".equals(back) ? views.url(code, "board") : views.url(code, ref);
    }

    /** A reference names either kind; an item of another project is not found here. */
    private Item item(Project project, String ref) {
        if (!ref.startsWith(project.shortCode() + "-")) {
            throw new NotFoundException("no item " + ref);
        }
        try {
            WorkPackage found = workPackages.get(ref);
            return new Item("work_package", found.reference(), found.title(), found.descriptionHtml(),
                    found.status(), found.assigneeSub(), found.assigneeName(), found.dueDate(), found.sortOrder(),
                    null, null, found.labels(), found.createdAt(), found.updatedAt());
        } catch (NotFoundException notAPackage) {
            Task found = tasks.get(ref);
            return new Item("task", found.reference(), found.title(), found.descriptionHtml(), found.status(),
                    found.assigneeSub(), found.assigneeName(), found.dueDate(), found.sortOrder(),
                    found.workPackageId(), found.workPackageReference(), found.labels(), found.createdAt(),
                    found.updatedAt());
        }
    }
}
