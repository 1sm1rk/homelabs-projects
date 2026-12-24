package de.homelabs.projects.ui;

import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.ui.Model;

import de.homelabs.projects.domain.Caller;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Shared plumbing of the views. */
final class UiSupport {

    /** Where the app mounts the service; only a single plain segment is believed. */
    private static final Pattern BASE = Pattern.compile("/[a-z][a-z0-9-]*");

    static Views views(HttpServletRequest request, Locale locale) {
        String base = request.getHeader("X-Base-Path");
        return new Views(base != null && BASE.matcher(base).matches() ? base : "/projects", locale);
    }

    static Caller caller(Jwt jwt) {
        String name = jwt.getClaimAsString("preferred_username");
        return new Caller(jwt.getSubject(), name == null || name.isBlank() ? jwt.getSubject() : name, null);
    }

    static Views prepare(Model model, HttpServletRequest request, Locale locale) {
        Views views = views(request, locale);
        model.addAttribute("v", views);
        return views;
    }

    /**
     * After a successful write: htmx loads the view again. No body — the form's own target
     * is only used for error messages.
     */
    static void reload(HttpServletResponse response, String path) {
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        response.setHeader("HX-Location",
                "{\"path\":\"" + path + "\",\"target\":\"#sh-outlet\",\"swap\":\"innerHTML\"}");
    }

    private UiSupport() {
    }
}
