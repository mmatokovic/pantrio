package dev.mmatokovic.pantrio.api;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

final class PaginationUtils {

    private PaginationUtils() { }

    static Pageable withStableOrder(Pageable pageable) {
        var sort = pageable.getSort();
        if (sort.getOrderFor("id") != null) {
            return pageable;
        }
        // Offset pagination requires a unique ordering when primary sort values are tied.
        var stableSort = sort.and(Sort.by("id"));
        return pageable.isPaged()
            ? PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), stableSort)
            : Pageable.unpaged(stableSort);
    }
}
