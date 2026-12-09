package com.arbitaja.backend.common.web;

import org.hibernate.query.sqm.PathElementException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequestErrorHandlerTest {

    private final RequestErrorHandler handler = new RequestErrorHandler();

    @Test
    void anUnresolvedSortPathIs400NamingTheProperty() {
        var ex = new InvalidDataAccessApiUsageException("wrapped", new IllegalArgumentException(
            new PathElementException("Could not resolve attribute 'bogus' of 'com.example.SecretEntity'")));

        ResponseEntity<Object> response = handler.handleDataAccessMisuse(ex);

        assertEquals(400, response.getStatusCode().value());
        assertEquals(new ErrorResponse("Invalid input", "Can't sort by 'bogus'"), response.getBody());
    }

    record Body(@com.fasterxml.jackson.annotation.JsonProperty("competition_id") Integer competitionId, Double points) {
    }

    @Test
    void validationMessagesUseTheJsonFieldNames() {
        assertEquals("competition_id", RequestErrorHandler.jsonName(Body.class, "competitionId"));
        assertEquals("points", RequestErrorHandler.jsonName(Body.class, "points"));
        assertEquals("roles[0].id", RequestErrorHandler.jsonName(Body.class, "roles[0].id"));
    }

    @Test
    void otherDataAccessMisuseStays500WithoutDetails() {
        ResponseEntity<Object> response = handler.handleDataAccessMisuse(
            new InvalidDataAccessApiUsageException("Parameter value [x] did not match expected type"));

        assertEquals(500, response.getStatusCode().value());
        assertEquals(new ErrorResponse("Internal server error", "An unexpected error occurred"), response.getBody());
    }
}
