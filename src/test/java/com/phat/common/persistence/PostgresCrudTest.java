package com.phat.common.persistence;

import com.phat.common.persistence.filter.*;
import com.phat.common.persistence.jdbc.DynamicSqlBuilder;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class PostgresCrudTest {
    @Container
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:17");

    @Test
    void requiresNewCommitsIndependentlyAndNestedRollsBackToSavepoint() {
        var ds = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        var jdbc = new NamedParameterJdbcTemplate(ds).getJdbcTemplate();
        jdbc.execute("create table tx_sample(id integer primary key)");
        var manager = new DataSourceTransactionManager(ds);
        var outer = new TransactionTemplate(manager);
        var independent = new TransactionTemplate(manager);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var nested = new TransactionTemplate(manager);
        nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        outer.executeWithoutResult(status -> {
            jdbc.update("insert into tx_sample values (1)");
            independent.executeWithoutResult(inner -> {
                assertEquals(List.of(), jdbc.queryForList("select id from tx_sample", Integer.class));
                jdbc.update("insert into tx_sample values (2)");
            });
            nested.executeWithoutResult(inner -> {
                jdbc.update("insert into tx_sample values (3)");
                inner.setRollbackOnly();
            });
            assertEquals(List.of(1, 2), jdbc.queryForList("select id from tx_sample order by id", Integer.class));
            status.setRollbackOnly();
        });
        assertEquals(List.of(2), jdbc.queryForList("select id from tx_sample", Integer.class));
    }

    @Test
    void usesNamedFilterParametersWithConsumerJoin() {
        var jdbc = new NamedParameterJdbcTemplate(
                new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
        jdbc.getJdbcTemplate().execute("create table search_owner(id bigint primary key, active boolean)");
        jdbc.getJdbcTemplate().execute("create table search_item(id bigint primary key, owner_id bigint, name text)");
        jdbc.getJdbcTemplate().update("insert into search_owner values (1, true), (2, false)");
        jdbc.getJdbcTemplate().update("insert into search_item values (1, 1, 'a_1'), (2, 2, 'a_2'), (3, 1, 'ab3')");
        var filter = new FilterGroup(LogicalOperator.AND,
                List.of(new SearchCriteria("name", SearchOperator.LIKE, "a_"),
                        new SearchCriteria("id", SearchOperator.IN, List.of("1", 2, 3))), null);
        var parts = DynamicSqlBuilder.build(new SearchRequest(filter, null, 0, 5), Map.of(
                "name", new SearchField("i.name", String.class, Set.of(SearchOperator.LIKE), false),
                "id", new SearchField("i.id", Long.class, Set.of(SearchOperator.IN), true)), "i.id");
        String sql = "select i.id from search_item i join search_owner o on o.id = i.owner_id where o.active and "
                + parts.predicate() + " order by " + parts.orderBy() + " limit :commonLimit offset :commonOffset";
        assertEquals(List.of(1L), jdbc.queryForList(sql, parts.pageParameters(), Long.class));
    }

    @Test
    void namedQueriesParticipateInSpringTransaction() {
        var ds = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        var jdbc = new NamedParameterJdbcTemplate(ds);
        jdbc.getJdbcTemplate().execute("create table items(id bigserial primary key, name text not null)");
        var items = new JdbcRepositoryTest.Items(jdbc);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var created = items.insert(new JdbcRepositoryTest.Item(null, "original"));
        tx.executeWithoutResult(status -> {
            items.update(created.id(), new JdbcRepositoryTest.Item(999L, "changed"));
            assertEquals("changed", items.findById(created.id()).orElseThrow().name());
            assertTrue(items.remove(created.id()));
            assertEquals(0, items.findPage(0, 10).totalElements());
            status.setRollbackOnly();
        });
        assertEquals(created, items.findPage(0, 10).content().getFirst());
    }
}
