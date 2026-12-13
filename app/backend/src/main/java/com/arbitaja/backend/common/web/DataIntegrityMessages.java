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

    private static final Pattern FOREIGN_KEY = Pattern.compile(
        "(?:update or delete on|insert or update on) table \"(\\w+)\" violates foreign key constraint \"\\w+\" on table \"(\\w+)\"");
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
        Map.entry("role_permissions", "role permissions"),
        Map.entry("role_relation", "role inheritance links"),
        Map.entry("api_token", "API tokens"),
        Map.entry("scoring_agent", "scoring agents"),
        Map.entry("scoring_check", "scoring checks"),
        Map.entry("scoring_check_run", "check runs"),
        Map.entry("scoring_hold", "judges' holds"),
        Map.entry("scoring_host", "target hosts"),
        Map.entry("script", "check scripts"),
        Map.entry("api_key", "API keys"),
        Map.entry("criteria_dependency", "criteria dependencies"),
        Map.entry("signup_user", "signups")
    );

    private DataIntegrityMessages() {
    }

    public static String describe(DataIntegrityViolationException ex) {
        String detail = String.valueOf(NestedExceptionUtils.getMostSpecificCause(ex).getMessage());

        Matcher foreignKey = FOREIGN_KEY.matcher(detail);
        if (foreignKey.find()) {
            String table = foreignKey.group(1);
            String referencing = foreignKey.group(2);
            if (detail.startsWith("ERROR: update or delete")) {
                return "Cannot delete or change this " + singular(table) + " because "
                    + readable(referencing) + " still refer to it. Remove those first.";
            }
            return "The " + singular(table) + " refers to " + readable(referencing) + " that do not exist.";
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
