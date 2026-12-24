package de.homelabs.projects.ui;

import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import de.homelabs.projects.domain.AdministrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Users and groups, for admins; the service refuses everybody else. */
@Controller
class AdminViewController {

    private final AdministrationService administration;

    AdminViewController(AdministrationService administration) {
        this.administration = administration;
    }

    @GetMapping("/ui/admin")
    String show(Model model, HttpServletRequest request, Locale locale) {
        UiSupport.prepare(model, request, locale);
        model.addAttribute("users", administration.users());
        model.addAttribute("groups", administration.groups());
        return "projects/admin";
    }

    // Subjects travel as form fields, never as path segments.
    @PostMapping("/ui/admin/users")
    void setAdmin(@RequestParam String sub, @RequestParam boolean admin, HttpServletRequest request,
            HttpServletResponse response, Locale locale) {
        administration.setAdmin(sub, admin);
        back(request, response, locale);
    }

    @PostMapping("/ui/admin/groups")
    void createGroup(@RequestParam String name, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        administration.createGroup(name);
        back(request, response, locale);
    }

    @PostMapping("/ui/admin/groups/{id}/delete")
    void deleteGroup(@PathVariable UUID id, HttpServletRequest request, HttpServletResponse response,
            Locale locale) {
        administration.deleteGroup(id);
        back(request, response, locale);
    }

    @PostMapping("/ui/admin/groups/{id}/members")
    void addMember(@PathVariable UUID id, @RequestParam String sub, HttpServletRequest request,
            HttpServletResponse response, Locale locale) {
        administration.addMember(id, sub);
        back(request, response, locale);
    }

    @PostMapping("/ui/admin/groups/{id}/members/remove")
    void removeMember(@PathVariable UUID id, @RequestParam String sub, HttpServletRequest request,
            HttpServletResponse response, Locale locale) {
        administration.removeMember(id, sub);
        back(request, response, locale);
    }

    private static void back(HttpServletRequest request, HttpServletResponse response, Locale locale) {
        UiSupport.reload(response, UiSupport.views(request, locale).url("admin"));
    }
}
