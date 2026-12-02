package com.service_donneurs.exception;

import com.service_donneurs.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void responseStatusErrorsUseTheSharedEnvelope() {
        HttpServletRequest request = request();

        var response = handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.CONFLICT, "Créneau complet"),
                request);

        ApiErrorResponse body = response.getBody();
        assertEquals(409, response.getStatusCode().value());
        assertEquals(409, body.status());
        assertEquals("Conflict", body.error());
        assertEquals("Créneau complet", body.message());
        assertEquals("/api/v1/rendez-vous", body.path());
    }

    @Test
    void unexpectedErrorsDoNotLeakExceptionDetails() {
        var response = handler.handleUnexpected(
                new IllegalStateException("internal implementation detail"),
                request());

        ApiErrorResponse body = response.getBody();
        assertEquals(500, response.getStatusCode().value());
        assertEquals("Internal Server Error", body.error());
        assertFalse(body.message().contains("internal implementation detail"));
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/v1/rendez-vous");
        return request;
    }
}
