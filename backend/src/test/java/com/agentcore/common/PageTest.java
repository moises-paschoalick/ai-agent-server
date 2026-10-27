package com.agentcore.common;

import com.agentcore.errors.ValidationException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageTest {

    private static final List<String> ITEMS = List.of("a", "b", "c");
    private static final Function<String, String> ID = Function.identity();

    private static Page<String> page(Integer limit, String order, String after, String before) {
        return Page.of(ITEMS, ID, ListQuery.of(limit, order, after, before));
    }

    @Test
    void defaultIsNewestFirstWithTwentyItems() {
        Page<String> page = page(null, null, null, null);
        assertThat(page.data()).containsExactly("c", "b", "a");
        assertThat(page.firstId()).isEqualTo("c");
        assertThat(page.lastId()).isEqualTo("a");
        assertThat(page.hasMore()).isFalse();
    }

    @Test
    void twoPagesWithAfter() {
        Page<String> first = page(2, "asc", null, null);
        assertThat(first.data()).containsExactly("a", "b");
        assertThat(first.hasMore()).isTrue();

        Page<String> second = page(2, "asc", first.lastId(), null);
        assertThat(second.data()).containsExactly("c");
        assertThat(second.hasMore()).isFalse();
    }

    @Test
    void beforeCursor() {
        assertThat(page(null, "asc", null, "c").data()).containsExactly("a", "b");
        assertThat(page(null, "desc", null, "a").data()).containsExactly("c", "b");
    }

    @Test
    void emptyListHasNullIds() {
        Page<String> empty = Page.of(List.of(), ID, ListQuery.of(null, null, null, null));
        assertThat(empty.data()).isEmpty();
        assertThat(empty.firstId()).isNull();
        assertThat(empty.lastId()).isNull();
        assertThat(empty.hasMore()).isFalse();
    }

    @Test
    void invalidQueries() {
        assertThatThrownBy(() -> ListQuery.of(0, null, null, null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> ListQuery.of(101, null, null, null))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getParam()).isEqualTo("limit"));
        assertThatThrownBy(() -> ListQuery.of(null, "random", null, null)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> page(null, null, "zzz", null))
                .isInstanceOfSatisfying(ValidationException.class, e -> assertThat(e.getParam()).isEqualTo("after"));
    }
}
