package ch.usi.studysystem.domain.common;

/**
 * Which page of a list to load. Pages are 1-based. Out-of-range values are clamped instead of failing,
 * so {@code ?page=0&size=5000} still returns something sensible. {@code size=0} means "all rows"
 * (the "All" option in the pager).
 *
 * <p>The defaults live here so every list endpoint behaves the same (like a shared {@code PagingOptions}
 * in .NET). The frontend sends its own page size; these only apply when it doesn't.
 */
public record PageRequest(int page, int size) {

    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;
    /** Page size that returns every row on one page. */
    public static final int ALL = 0;

    public PageRequest {
        if (size == ALL) {
            page = 1;
        } else {
            page = Math.max(1, page);
            size = size < 0 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        }
    }

    public static PageRequest of(Integer page, Integer size) {
        return new PageRequest(page == null ? DEFAULT_PAGE : page, size == null ? DEFAULT_SIZE : size);
    }

    public boolean isAll() {
        return size == ALL;
    }

    /** How many items to skip, for Mongo {@code $skip} or Cypher {@code SKIP}. */
    public long offset() {
        return (long) (page - 1) * size;
    }
}
