package com.vms.config;

import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Renames two enum values that already exist in older databases: vehicle status UNDER_MAINTENANCE became
 * MAINTENANCE and document type ROAD_TAX became TAX_TOKEN.
 *
 * <p>Hibernate (ddl-auto=update) never changes an existing table's CHECK constraint, so on a database created by an
 * earlier version it would still list the old value and reject the new one. For each column this drops such a
 * constraint, converts the rows, and adds the constraint back with the current values. It does nothing on a fresh
 * database or once converted, and only runs on PostgreSQL (tests use H2 with a fresh schema). It is safe to run
 * on every start.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class LegacyEnumMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LegacyEnumMigration.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final DataSource dataSource;

    public LegacyEnumMigration(DataSource dataSource, PlatformTransactionManager transactionManager) {
        this.dataSource = dataSource;
        this.jdbc = new JdbcTemplate(dataSource);
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!isPostgres()) {
            return;
        }
        rename("vehicles", "status", "UNDER_MAINTENANCE", "MAINTENANCE", List.of("ACTIVE", "INACTIVE", "MAINTENANCE"));
        rename("vehicle_documents", "type", "ROAD_TAX", "TAX_TOKEN",
                List.of("REGISTRATION", "INSURANCE", "TAX_TOKEN", "FITNESS_CERTIFICATE", "PERMIT", "OTHER"));
    }

    private boolean isPostgres() {
        try (var connection = dataSource.getConnection()) {
            return "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName());
        } catch (Exception ex) {
            return false;
        }
    }

    /** Table, column and value names are fixed constants above, never user input. */
    void rename(String table, String column, String oldValue, String newValue, List<String> allowed) {
        if (jdbc.queryForObject("select to_regclass(?) is not null", Boolean.class, "public." + table) != Boolean.TRUE) {
            return;
        }
        List<String> staleConstraints = jdbc.queryForList(
                "select conname from pg_constraint where conrelid = to_regclass(?) and contype = 'c' "
                        + "and pg_get_constraintdef(oid) like ?",
                String.class, "public." + table, "%'" + oldValue + "'%");
        Integer staleRows = jdbc.queryForObject(
                "select count(*) from public." + table + " where " + column + " = ?", Integer.class, oldValue);
        if (staleConstraints.isEmpty() && (staleRows == null || staleRows == 0)) {
            return;
        }
        tx.executeWithoutResult(status -> {
            for (String name : staleConstraints) {
                jdbc.execute("alter table public." + table + " drop constraint \"" + name + "\"");
            }
            int updated = jdbc.update("update public." + table + " set " + column + " = ? where " + column + " = ?",
                    newValue, oldValue);
            String values = String.join(", ", allowed.stream().map(v -> "'" + v + "'").toList());
            jdbc.execute("alter table public." + table + " drop constraint if exists " + table + "_" + column
                    + "_check");
            jdbc.execute("alter table public." + table + " add constraint " + table + "_" + column
                    + "_check check (" + column + " in (" + values + "))");
            log.info("Migrated {}.{}: {} rows {} -> {}, constraint replaced.", table, column, updated, oldValue,
                    newValue);
        });
    }
}
