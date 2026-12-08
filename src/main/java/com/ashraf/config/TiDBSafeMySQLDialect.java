package com.ashraf.config;

import org.hibernate.dialect.MySQLDialect;
import org.hibernate.dialect.RowLockStrategy;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;

/**
 * MySQL dialect that locks rows with a plain {@code FOR UPDATE}.
 *
 * TiDB reports itself as MySQL 8, so the stock dialect writes {@code FOR UPDATE OF <alias>},
 * and TiDB reads the alias as a table name ("Table 'fatafat.o1_0' doesn't exist").
 * Our locked queries each select a single table, so a plain {@code FOR UPDATE} locks
 * exactly the same rows on both MySQL and TiDB.
 */
public class TiDBSafeMySQLDialect extends MySQLDialect {

    public TiDBSafeMySQLDialect() {
        super();
    }

    public TiDBSafeMySQLDialect(DialectResolutionInfo info) {
        super(info);
    }

    @Override
    public RowLockStrategy getWriteRowLockStrategy() {
        return RowLockStrategy.NONE;
    }

    @Override
    public RowLockStrategy getReadRowLockStrategy() {
        return RowLockStrategy.NONE;
    }
}
