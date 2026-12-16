package com.phat.common.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ClassUtils;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Testcontainers(disabledWithoutDocker = true)
class PostgresTransactionTest {
    @Container
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:17");

    private DriverManagerDataSource source() {
        return new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    }

    @Test
    void postgresqlAbortsOneTransactionOnDeadlock() throws Exception {
        var ds = source();
        var jdbc = new JdbcTemplate(ds);
        jdbc.execute("create table deadlock_sample(id integer primary key, quantity integer not null)");
        jdbc.update("insert into deadlock_sample values (1, 10), (2, 10)");
        var ready = new CountDownLatch(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> lockRows(ds, ready, 1, 2));
            var second = workers.submit(() -> lockRows(ds, ready, 2, 1));
            var results = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
            assertTrue(results.contains("40P01"), results.toString());
            assertTrue(results.contains("committed"), results.toString());
        }
        assertEquals(List.of(11, 11), jdbc.queryForList("select quantity from deadlock_sample order by id", Integer.class));
    }

    private static String lockRows(DriverManagerDataSource ds, CountDownLatch ready, int first, int second)
            throws Exception {
        try (var connection = ds.getConnection();
             var statement = connection.createStatement();
             var update = connection.prepareStatement("update deadlock_sample set quantity=quantity+1 where id=?")) {
            connection.setAutoCommit(false);
            statement.execute("set local statement_timeout = '8s'");
            update.setInt(1, first);
            update.executeUpdate();
            ready.countDown();
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            update.setInt(1, second);
            try {
                update.executeUpdate();
                connection.commit();
                return "committed";
            } catch (SQLException failure) {
                connection.rollback();
                return failure.getSQLState();
            }
        }
    }

    @Test
    void repeatableReadKeepsSnapshotAndCompetingUpdateHitsLockTimeout() throws Exception {
        var ds = source();
        var jdbc = new JdbcTemplate(ds);
        jdbc.execute("create table lock_sample(id integer primary key, quantity integer not null)");
        jdbc.update("insert into lock_sample values (1, 10)");
        try (var first = ds.getConnection(); var second = ds.getConnection()) {
            first.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            assertEquals(10, quantity(first));
            second.createStatement().executeUpdate("update lock_sample set quantity=20 where id=1");
            second.commit();
            assertEquals(10, quantity(first));
            first.commit();
            assertEquals(20, quantity(first));

            first.createStatement().executeUpdate("update lock_sample set quantity=30 where id=1");
            second.createStatement().execute("set local lock_timeout = '250ms'");
            var conflict = assertThrows(SQLException.class,
                    () -> second.createStatement().executeUpdate("update lock_sample set quantity=40 where id=1"));
            assertEquals("55P03", conflict.getSQLState());
            second.rollback();
            first.rollback();
            assertEquals(20, quantity(first));
        }
    }

    @Test
    void jdbcAndJpaShareRollbackAndRefreshAfterJdbcWrite() {
        assumeTrue(ClassUtils.isPresent("org.hibernate.Session", getClass().getClassLoader()),
                "Run Maven with -Ppostgres-it to add Hibernate");
        var ds = source();
        var jdbc = new JdbcTemplate(ds);
        jdbc.execute("create table mixed_item(id bigint primary key, label varchar(255))");
        var factoryBean = new LocalContainerEntityManagerFactoryBean();
        factoryBean.setDataSource(ds);
        factoryBean.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factoryBean.setManagedTypes(org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes.of(MixedItem.class.getName()));
        factoryBean.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "none"));
        factoryBean.afterPropertiesSet();
        try {
            var emf = factoryBean.getObject();
            var manager = new JpaTransactionManager(emf);
            manager.setDataSource(ds);
            var entityManager = SharedEntityManagerCreator.createSharedEntityManager(emf);
            new TransactionTemplate(manager).executeWithoutResult(status -> {
                var item = new MixedItem(1L, "jpa");
                entityManager.persist(item);
                assertEquals(0, jdbc.queryForObject("select count(*) from mixed_item", Integer.class));
                entityManager.flush();
                assertEquals("jpa", jdbc.queryForObject("select label from mixed_item", String.class));
                jdbc.update("update mixed_item set label='jdbc' where id=1");
                assertEquals("jpa", entityManager.find(MixedItem.class, 1L).label);
                entityManager.refresh(item);
                assertEquals("jdbc", item.label);
                status.setRollbackOnly();
            });
            assertEquals(0, jdbc.queryForObject("select count(*) from mixed_item", Integer.class));
        } finally {
            factoryBean.destroy();
        }
    }

    private static int quantity(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("select quantity from lock_sample where id=1")) {
            assertTrue(rows.next());
            return rows.getInt(1);
        }
    }

    @Entity
    @Table(name = "mixed_item")
    public static class MixedItem {
        @Id
        private Long id;
        private String label;

        protected MixedItem() {}

        MixedItem(Long id, String label) {
            this.id = id;
            this.label = label;
        }
    }
}
