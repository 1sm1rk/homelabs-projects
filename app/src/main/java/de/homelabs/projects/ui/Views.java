package de.homelabs.projects.ui;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.web.util.HtmlUtils;

import de.homelabs.projects.domain.ItemStatus;
import de.homelabs.projects.domain.ProjectStatus;

/**
 * What the templates cannot express themselves: dates, pill classes and the two shapes a
 * description is edited in.
 *
 * @param base the path the app serves this micro frontend under, e.g. {@code /projects}
 */
public record Views(String base, Locale locale) {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    /** Markup a plain-text field can reproduce: paragraphs and line breaks only. */
    private static final Pattern SIMPLE_TAGS = Pattern.compile("</?p>|<br\\s*/?>");

    /** A link below the micro frontend; no segments means its start page. */
    public String url(String... segments) {
        StringBuilder url = new StringBuilder(base);
        for (String segment : segments) {
            url.append('/').append(segment);
        }
        return url.toString();
    }

    public String date(LocalDate date) {
        return date == null ? "—" : DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
                .format(date);
    }

    public String date(Instant instant) {
        return instant == null ? "—" : date(LocalDate.ofInstant(instant, ZONE));
    }

    public String time(Instant instant) {
        return instant == null ? "—" : DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale).withZone(ZONE).format(instant);
    }

    public String pill(ItemStatus status) {
        return switch (status) {
            case todo -> "ui-pill";
            case in_progress -> "ui-pill ui-pill--progress";
            case blocked -> "ui-pill ui-pill--warning";
            case done -> "ui-pill ui-pill--success";
            case cancelled -> "ui-pill ui-pill--muted";
        };
    }

    public String pill(ProjectStatus status) {
        return status == ProjectStatus.active ? "ui-pill ui-pill--success" : "ui-pill ui-pill--muted";
    }

    /** Colour of a tile or avatar: the same text always gets the same one. */
    public String tone(String text) {
        return "ui-tone-" + (text == null ? 0 : Math.floorMod(text.hashCode(), 6));
    }

    public String rowTone(ItemStatus status) {
        return switch (status) {
            case in_progress -> "ui-row--progress";
            case done -> "ui-row--success";
            case blocked -> "ui-row--warning";
            case todo, cancelled -> "ui-row--neutral";
        };
    }

    public String rowTone(ProjectStatus status) {
        return status == ProjectStatus.active ? "ui-row--success" : "ui-row--neutral";
    }

    public static String initials(String name) {
        if (name == null || name.isBlank()) {
            return "?";
        }
        String[] parts = name.split("[\\s._-]+");
        String letters = parts.length > 1 && !parts[0].isEmpty() && !parts[1].isEmpty()
                ? "" + parts[0].charAt(0) + parts[1].charAt(0)
                : name.substring(0, Math.min(2, name.length()));
        return letters.toUpperCase(Locale.ROOT);
    }

    /** Stored HTML as the app can load it: attachment images go through the app's API proxy. */
    public String html(String stored) {
        return stored == null ? "" : stored.replace("src=\"/api/attachments/", "src=\"/api" + base + "/attachments/");
    }

    /** True if the description can be edited as plain text without losing markup. */
    public static boolean isPlain(String html) {
        return html == null || !SIMPLE_TAGS.matcher(html).replaceAll("").contains("<");
    }

    /** The text the description field is filled with: plain text, or the HTML source. */
    public static String editable(String html) {
        if (html == null) {
            return "";
        }
        if (!isPlain(html)) {
            return html;
        }
        return HtmlUtils.htmlUnescape(html.replaceAll("<br\\s*/?>\n?", "\n").replaceAll("</p>\\s*<p>", "\n\n")
                .replaceAll("</?p>", "")).strip();
    }
}
