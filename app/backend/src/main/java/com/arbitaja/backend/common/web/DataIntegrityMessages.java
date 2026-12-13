package com.arbitaja.backend.common.web;

import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a database constraint violation into a message a user can act on. The module
 * exception handlers use it as a fallback for violations the domain checks did not catch.
 */
public final class DataIntegrityMessages {

    /** A delete or key change that rows elsewhere still refer to. */
    private static final Pattern FOREIGN_KEY = Pattern.compile(
        "update or delete on table \"(\\w+)\" violates foreign key constraint \"\\w+\" on table \"(\\w+)\"");
    /**
     * An insert or update that refers to a missing row. PostgreSQL names only the inserting table in the
     * message; the missing one is in its detail: {@code Key (col)=(val) is not present in table "t"}.
     */
    private static final Pattern MISSING_REFERENCE = Pattern.compile(
        "insert or update on table \"(\\w+)\" violates foreign key constraint[\\s\\S]*?is not present in table \"(\\w+)\"");
    private static final Pattern REFERENCED_FROM = Pattern.compile("is still referenced from table \"(\\w+)\"");
    private static final Pattern UNIQUE = Pattern.compile("Key \\((.+?)\\)=\\((.*?)\\) already exists");
    private static final Pattern NOT_NULL = Pattern.compile("null value in column \"(\\w+)\"");

    private static final Map<String, String> READABLE_TABLES = Map.ofEntries(
        Map.entry("competition", "competitions"),
        Map.entry("competitor", "competitors"),
        Map.entry("competitor_competition", "competition memberships"),
        Map.entry("competition_scoring_criteria", "competition criteria"),
        Map.entry("scoring_history", "recorded scores"),
        Map.entry("scoring_criteria", "scoring criteria"),
        Map.entry("personal_data", "people (competitors, users or signups)"),
        Map.entry("user", "users"),
        Map.entry("user_role", "user role assignments"),
        Map.entry("role", "roles"),
        Map.entry("role_permission", "role permissions"),
        Map.entry("role_hierarchy", "role inheritance links"),
        Map.entry("sod_constraint", "separation-of-duties sets"),
        Map.entry("sod_constraint_role", "separation-of-duties set members"),
        Map.entry("permission", "permissions"),
        Map.entry("scoring_agent", "scoring agents"),
        Map.entry("scoring_check", "scoring checks"),
        Map.entry("scoring_check_run", "check runs"),
        Map.entry("scoring_hold", "judges' holds"),
        Map.entry("scoring_host", "target hosts"),
        Map.entry("script", "check scripts"),
        Map.entry("api_key", "API keys"),
        Map.entry("criteria_dependency", "criteria dependencies"),
        Map.entry("school", "schools"),
        Map.entry("signup_user", "signups")
    );

    private DataIntegrityMessages() {
    }

    public static String describe(DataIntegrityViolationException ex) {
        String detail = String.valueOf(NestedExceptionUtils.getMostSpecificCause(ex).getMessage());

        Matcher foreignKey = FOREIGN_KEY.matcher(detail);
        if (foreignKey.find()) {
            return "Cannot delete or change this " + singular(foreignKey.group(1)) + " because "
                + readable(foreignKey.group(2)) + " still refer to it. Remove those first.";
        }
        Matcher missing = MISSING_REFERENCE.matcher(detail);
        if (missing.find()) {
            return "The " + singular(missing.group(1)) + " refers to " + readable(missing.group(2)) + " that do not exist.";
        }
        Matcher referenced = REFERENCED_FROM.matcher(detail);
        if (referenced.find()) {
            return "Cannot delete this record because " + readable(referenced.group(1)) + " still refer to it.";
        }
        Matcher unique = UNIQUE.matcher(detail);
        if (unique.find()) {
            return "A record with " + unique.group(1) + " '" + unique.group(2) + "' already exists.";
        }
        Matcher notNull = NOT_NULL.matcher(detail);
        if (notNull.find()) {
            return "The field '" + notNull.group(1) + "' is required.";
        }
        return "The change conflicts with existing data.";
    }

    private static String readable(String table) {
        return READABLE_TABLES.getOrDefault(table, table.replace('_', ' ') + " records");
    }

    private static String singular(String table) {
        return table.replace('_', ' ');
    }
}
