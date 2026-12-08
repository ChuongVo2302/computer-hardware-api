package com.example.hardwarestore.common.util;

import com.example.hardwarestore.common.exception.BadRequestException;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Builds URL-friendly slugs from names: {@code "ASUS ROG Strix B650E-F"} -> {@code "asus-rog-strix-b650e-f"}.
 */
public final class Slugs {

    private static final Pattern ACCENT_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^a-z0-9]+");
    private static final Pattern EDGE_DASHES = Pattern.compile("^-+|-+$");

    private Slugs() {
    }

    /**
     * @throws BadRequestException if the name has no letters or digits at all (the slug would be empty)
     */
    public static String fromName(String name) {
        // "é" -> "e" + accent mark; then the accent marks are removed.
        String withoutAccents = ACCENT_MARKS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD)).replaceAll("");
        String lower = withoutAccents.toLowerCase(Locale.ROOT).replace('đ', 'd'); // "đ" has no accent mark to strip
        String dashed = NOT_LETTER_OR_DIGIT.matcher(lower).replaceAll("-");
        String slug = EDGE_DASHES.matcher(dashed).replaceAll("");
        if (slug.isEmpty()) {
            throw new BadRequestException("Name must contain at least one letter or digit");
        }
        return slug;
    }
}
