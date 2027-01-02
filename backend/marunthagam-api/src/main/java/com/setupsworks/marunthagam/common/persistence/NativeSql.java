package com.setupsworks.marunthagam.common.persistence;

import java.util.List;
import java.util.function.Function;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;

import org.hibernate.query.NativeQuery;
import org.springframework.stereotype.Component;

/**
 * SQL for what entities are no good at: reports over many tables, and single statements that must be atomic (a balance
 * that may not go below zero). It runs through the JPA session, so it sees what the transaction has saved so far and
 * needs no second connection. Values are always bound ({@link SqlValues}), never joined into the text. Only for
 * repositories.
 */
@Component
public class NativeSql {

    private final EntityManager entities;

    NativeSql(EntityManager entities) {
        this.entities = entities;
    }

    public <T> List<T> list(String sql, SqlValues values, Function<SqlRow, T> as) {
        NativeQuery<Tuple> query = entities.createNativeQuery(sql, Tuple.class).unwrap(tupleQuery());
        values.bindTo(query);
        return query.getResultList().stream().map(row -> as.apply(new SqlRow(row))).toList();
    }

    /** For a statement that always answers one row, such as a total. */
    public <T> T one(String sql, SqlValues values, Function<SqlRow, T> as) {
        return list(sql, values, as).getFirst();
    }

    /** The number a {@code select count(*)} answers. */
    public long count(String sql, SqlValues values) {
        return one(sql, values, row -> row.count(0));
    }

    /** What a {@code select exists (...)} answers. */
    public boolean test(String sql, SqlValues values) {
        return one(sql, values, row -> row.flag(0));
    }

    /** Runs an insert, update or delete; answers how many rows it changed. */
    public int run(String sql, SqlValues values) {
        NativeQuery<?> query = entities.createNativeQuery(sql).unwrap(NativeQuery.class);
        values.bindTo(query);
        return query.executeUpdate();
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Class<NativeQuery<Tuple>> tupleQuery() {
        return (Class) NativeQuery.class;
    }
}
