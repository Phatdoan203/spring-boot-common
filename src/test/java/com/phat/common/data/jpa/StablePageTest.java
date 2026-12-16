package com.phat.common.data.jpa;

import java.util.Objects;

import org.junit.jupiter.api.Test;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import static org.junit.jupiter.api.Assertions.*;

class StablePageTest {
    static final class Row {
        private final long id;
        private final int rank;

        Row(long id, int rank) {
            this.id = id;
            this.rank = rank;
        }

        long id() {
            return id;
        }

        int rank() {
            return rank;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Row other
                    && id == other.id
                    && rank == other.rank;
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, rank);
        }
    }

    @Test
    void uniqueTieBreakerMakesPageBoundaryIndependentOfInputOrder() {
        var rows = List.of(new Row(3, 10), new Row(1, 10), new Row(2, 10));
        var byRank = Comparator.comparingInt(Row::rank);
        assertNotEquals(rows.stream().sorted(byRank).limit(2).toList(),
                rows.reversed().stream().sorted(byRank).limit(2).toList());
        for (var input : List.of(rows, rows.reversed())) {
            var page = PageRequest.of(1, 2);
            var ids = input.stream().sorted(byRank.thenComparingLong(Row::id))
                    .skip(page.getOffset()).limit(page.getPageSize()).map(Row::id).toList();
            assertEquals(List.of(3L), ids);
        }
    }
}
