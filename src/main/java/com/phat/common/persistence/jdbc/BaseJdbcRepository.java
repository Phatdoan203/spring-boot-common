package com.phat.common.persistence.jdbc;

import java.util.Objects;

import com.phat.common.core.exception.ResourceNotFoundException;
import com.phat.common.persistence.BaseRepository;
import com.phat.common.persistence.pagination.PageLimits;
import com.phat.common.response.PageResponse;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.dao.support.DataAccessUtils;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcOperations;

import java.util.Map;
import java.util.Optional;

/** PostgreSQL CRUD using fixed, consumer-owned SQL and named values. */
public abstract class BaseJdbcRepository<T, ID> implements BaseRepository<T, ID> {
    public static final class Statements {
        private final String byId;
        private final String page;
        private final String count;
        private final String insert;
        private final String update;
        private final String delete;

        public Statements(String byId, String page, String count, String insert, String update, String delete) {
            this.byId = byId;
            this.page = page;
            this.count = count;
            this.insert = insert;
            this.update = update;
            this.delete = delete;
        }

        public String getById() {
            return byId;
        }

        public String byId() {
            return byId;
        }

        public String getPage() {
            return page;
        }

        public String page() {
            return page;
        }

        public String getCount() {
            return count;
        }

        public String count() {
            return count;
        }

        public String getInsert() {
            return insert;
        }

        public String insert() {
            return insert;
        }

        public String getUpdate() {
            return update;
        }

        public String update() {
            return update;
        }

        public String getDelete() {
            return delete;
        }

        public String delete() {
            return delete;
        }

        @Override
        public boolean equals(Object value) {
            return value instanceof Statements other
                    && Objects.equals(byId, other.byId)
                    && Objects.equals(page, other.page)
                    && Objects.equals(count, other.count)
                    && Objects.equals(insert, other.insert)
                    && Objects.equals(update, other.update)
                    && Objects.equals(delete, other.delete);
        }

        @Override
        public int hashCode() {
            return Objects.hash(byId, page, count, insert, update, delete);
        }

        @Override
        public String toString() {
            return "Statements[byId=" + byId
                    + ", page=" + page
                    + ", count=" + count
                    + ", insert=" + insert
                    + ", update=" + update
                    + ", delete=" + delete
                    + "]";
        }
    }

    private final NamedParameterJdbcOperations jdbc;
    private final RowMapper<T> mapper;
    private final Statements sql;

    protected BaseJdbcRepository(NamedParameterJdbcOperations jdbc, RowMapper<T> mapper, Statements sql) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.sql = sql;
    }

    /** Return a new parameter source per call. The path ID overrides any submitted ID on update. */
    protected abstract MapSqlParameterSource parameters(T entity);

    @Override
    public Optional<T> findById(ID id) {
        return DataAccessUtils.optionalResult(jdbc.query(sql.byId(), Map.of("id", id), mapper));
    }

    @Override
    public PageResponse<T> findPage(int page, int size) {
        var params = Map.of("limit", size, "offset", PageLimits.offset(page, size));
        long total = jdbc.queryForObject(sql.count(), Map.of(), Long.class);
        return new PageResponse<>(jdbc.query(sql.page(), params, mapper), page, size, total);
    }

    @Override
    public T insert(T entity) {
        return DataAccessUtils.requiredSingleResult(jdbc.query(sql.insert(), parameters(entity), mapper));
    }

    @Override
    public T update(ID id, T entity) {
        var params = parameters(entity).addValue("id", id);
        return DataAccessUtils.optionalResult(jdbc.query(sql.update(), params, mapper))
                .orElseThrow(ResourceNotFoundException::new);
    }

    @Override
    public boolean remove(ID id) {
        int affected = jdbc.update(sql.delete(), Map.of("id", id));
        if (affected > 1) throw new IncorrectResultSizeDataAccessException(1, affected);
        return affected == 1;
    }
}
