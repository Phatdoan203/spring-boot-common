package com.phat.common.persistence;

import java.util.Objects;

import com.phat.common.core.exception.ResourceNotFoundException;
import com.phat.common.persistence.jdbc.BaseJdbcRepository;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JdbcRepositoryTest {
    static final class Item {
        private final Long id;
        private final String name;

        Item(Long id, String name) {
            this.id = id;
            this.name = name;
        }

        Long id() {
            return id;
        }

        String name() {
            return name;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Item other
                    && Objects.equals(id, other.id)
                    && Objects.equals(name, other.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, name);
        }
    }

    static class Items extends BaseJdbcRepository<Item, Long> {
        static final Statements SQL = new Statements(
                "select id,name from items where id=:id",
                "select id,name from items order by id limit :limit offset :offset",
                "select count(*) from items",
                "insert into items(name) values(:name) returning id,name",
                "update items set name=:name where id=:id returning id,name",
                "delete from items where id=:id");
        static final RowMapper<Item> MAPPER = (rs, row) -> new Item(rs.getLong("id"), rs.getString("name"));

        Items(NamedParameterJdbcOperations jdbc) { super(jdbc, MAPPER, SQL); }

        protected MapSqlParameterSource parameters(Item item) {
            return new MapSqlParameterSource("id", item.id()).addValue("name", item.name());
        }
    }

    private final NamedParameterJdbcOperations jdbc = mock(NamedParameterJdbcOperations.class,
            withSettings().mockMaker(MockMakers.PROXY));
    private final Items items = new Items(jdbc);

    @Test
    void updateBindsValuesAndUsesPathId() {
        var input = new Item(999L, "'; drop table items; --");
        when(jdbc.query(eq(Items.SQL.update()), any(SqlParameterSource.class), same(Items.MAPPER)))
                .thenAnswer(call -> {
                    SqlParameterSource params = call.getArgument(1);
                    assertEquals(7L, params.getValue("id"));
                    assertEquals(input.name(), params.getValue("name"));
                    return List.of(new Item(7L, input.name()));
                });
        assertEquals(7L, items.update(7L, input).id());
    }

    @Test
    void handlesConcurrentRemovalAndBindsPagination() {
        assertThrows(ResourceNotFoundException.class, () -> items.update(1L, new Item(1L, "gone")));
        assertFalse(items.remove(1L));
        when(jdbc.queryForObject(Items.SQL.count(), Map.of(), Long.class)).thenReturn(10L);
        assertEquals(10L, items.findPage(2, 5).totalElements());
        verify(jdbc).query(Items.SQL.page(), Map.of("limit", 5, "offset", 10), Items.MAPPER);
    }
}
