package de.homelabs.projects.ui;

import java.util.Arrays;
import java.util.List;

/** Reading and checking what a form sent; the messages are shown next to the form. */
final class Forms {

    static String required(String value, String field, int max) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        if (text.length() > max) {
            throw new IllegalArgumentException(field + " must have at most " + max + " characters");
        }
        return text;
    }

    /** Comma-separated label names; an empty field means no labels. */
    static List<String> labels(String value) {
        return value == null ? List.of()
                : Arrays.stream(value.split(",")).map(String::strip).filter(label -> !label.isEmpty()).toList();
    }

    static String lines(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").strip();
    }

    /** A new description: nothing if the field stayed empty. */
    static String optional(String value) {
        String text = lines(value);
        return text.isEmpty() ? null : text;
    }

    /**
     * The description of an edit as {@code [description, description_html]}: both absent
     * when the field was not touched, so stored markup is never rewritten by accident.
     */
    static String[] description(String value, String storedHtml) {
        String text = lines(value);
        if (text.equals(lines(Views.editable(storedHtml)))) {
            return new String[] { null, null };
        }
        return Views.isPlain(storedHtml) ? new String[] { text, null } : new String[] { null, text };
    }

    private Forms() {
    }
}
