package ch.usi.studysystem.domain.common;

import java.util.List;
import java.util.function.Function;

/**
 * One page of a list plus what the UI needs to draw a pager: the current page, the page size,
 * the total number of matches and the number of pages. {@code size} is 0 when all rows were asked for. Serialized as
 * {@code { "items": [...], "page": 1, "size": 20, "total": 61, "totalPages": 4 }}.
 */
public record Page<T>(List<T> items, int page, int size, long total, int totalPages) {

    public static <T> Page<T> of(List<T> items, PageRequest request, long total) {
        if (request.isAll()) {
            return new Page<>(items, 1, PageRequest.ALL, total, 1);
        }
        int pages = (int) Math.max(1, (total + request.size() - 1) / request.size());
        return new Page<>(items, request.page(), request.size(), total, pages);
    }

    public <R> Page<R> map(Function<T, R> mapper) {
        return new Page<>(items.stream().map(mapper).toList(), page, size, total, totalPages);
    }
}
