package nsu.hoi.xml.application.domain;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

public record Reference(Kind kind, String value) {
    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");

    public enum Kind { ID, NAME }

    public Reference {
        Objects.requireNonNull(kind);
        value = Objects.requireNonNull(normalize(value), "Empty reference");
    }

    public String key() {
        return kind == Kind.ID ? "id:" + value : "name:" + nameKey(value);
    }

    public static String nameKey(String value) {
        return normalize(value).toLowerCase(Locale.ROOT);
    }

    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String normalized = WHITESPACE.matcher(value).replaceAll(" ").strip();
        return normalized.isEmpty() ? null : normalized;
    }
}
