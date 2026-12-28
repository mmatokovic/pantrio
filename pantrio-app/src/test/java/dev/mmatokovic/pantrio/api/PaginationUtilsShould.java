package dev.mmatokovic.pantrio.api;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

class PaginationUtilsShould {

    @Test
    void withStableOrder_appendIdToNonUniqueSort() {
        var pageable = PageRequest.of(1, 25, Sort.by(Sort.Order.desc("name"), Sort.Order.asc("createdAt")));

        assertThat(PaginationUtils.withStableOrder(pageable)).isEqualTo(
            PageRequest.of(1, 25, Sort.by(Sort.Order.desc("name"), Sort.Order.asc("createdAt"), Sort.Order.asc("id"))));
    }

    @Test
    void withStableOrder_preserveExplicitIdSort() {
        var pageable = PageRequest.of(0, 10, Sort.by(Sort.Order.desc("id")));

        assertThat(PaginationUtils.withStableOrder(pageable)).isSameAs(pageable);
    }

    @Test
    void withStableOrder_applyIdToUnpagedRequest() {
        assertThat(PaginationUtils.withStableOrder(Pageable.unpaged())).isEqualTo(Pageable.unpaged(Sort.by("id")));
    }
}
