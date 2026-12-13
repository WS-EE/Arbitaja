package com.arbitaja.backend.common.web;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DataIntegrityMessagesTest {

    private static DataIntegrityViolationException violation(String postgresMessage) {
        return new DataIntegrityViolationException("could not execute statement", new SQLException(postgresMessage));
    }

    @Test
    void describesForeignKeyBlockingADelete() {
        String message = DataIntegrityMessages.describe(violation(
            "ERROR: update or delete on table \"competition\" violates foreign key constraint \"fk8iu5\" on table \"scoring_history\"\n"
                + "  Detail: Key (id)=(3) is still referenced from table \"scoring_history\"."));

        assertEquals("Cannot delete or change this competition because recorded scores still refer to it. Remove those first.", message);
    }

    @Test
    void describesForeignKeyToMissingRow() {
        String message = DataIntegrityMessages.describe(violation(
            "ERROR: insert or update on table \"competitor_competition\" violates foreign key constraint \"fkfn8w9\"\n"
                + "  Detail: Key (competitor_id)=(999999) is not present in table \"competitor\"."));

        assertEquals("The competitor competition refers to competitors that do not exist.", message);
    }

    @Test
    void namesTheCurrentRbacTables() {
        String message = DataIntegrityMessages.describe(violation(
            "ERROR: update or delete on table \"role\" violates foreign key constraint \"fk2\" on table \"role_hierarchy\"\n"
                + "  Detail: Key (id)=(4) is still referenced from table \"role_hierarchy\"."));

        assertEquals("Cannot delete or change this role because role inheritance links still refer to it. Remove those first.", message);
    }

    @Test
    void describesUniqueViolation() {
        String message = DataIntegrityMessages.describe(violation(
            "ERROR: duplicate key value violates unique constraint \"school_name_key\"\n  Detail: Key (name)=(Tallinn) already exists."));

        assertEquals("A record with name 'Tallinn' already exists.", message);
    }

    @Test
    void describesNotNullViolation() {
        String message = DataIntegrityMessages.describe(violation(
            "ERROR: null value in column \"name\" of relation \"school\" violates not-null constraint"));

        assertEquals("The field 'name' is required.", message);
    }

    @Test
    void fallsBackToGenericMessage() {
        assertEquals("The change conflicts with existing data.", DataIntegrityMessages.describe(violation("something else")));
    }
}
