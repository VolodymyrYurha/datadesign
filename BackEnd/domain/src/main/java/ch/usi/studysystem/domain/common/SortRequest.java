package ch.usi.studysystem.domain.common;

import java.util.Locale;

/**
 * How to order a list: a field name the API exposes (e.g. {@code name}) and a direction.
 * Each repository maps the field names it supports to real columns and ignores the rest, so user input
 * never reaches a query as-is (like an allow-listed {@code OrderBy} in .NET).
 */
public record SortRequest(String field, boolean descending) {

    /** {@code ?sort=name&order=desc}. A missing field means "use the repository's default". */
    public static SortRequest of(String field, String order) {
        String f = field == null || field.isBlank() ? null : field.strip().toLowerCase(Locale.ROOT);
        return new SortRequest(f, "desc".equalsIgnoreCase(order == null ? "" : order.strip()));
    }

    public static SortRequest defaults() {
        return new SortRequest(null, false);
    }

    /** 1 or -1, as Mongo {@code $sort} wants it. */
    public int mongoDirection() {
        return descending ? -1 : 1;
    }
}
