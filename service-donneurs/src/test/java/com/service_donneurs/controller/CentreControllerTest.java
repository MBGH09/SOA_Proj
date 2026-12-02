package com.service_donneurs.controller;

import com.service_donneurs.service.CentreService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class CentreControllerTest {

    @Test
    void donorCannotCreateUpdateOrDeleteCentres() {
        CentreService centreService = mock(CentreService.class);
        CentreController controller = new CentreController(centreService);

        assertForbidden(() -> controller.create(null, "DONOR"));
        assertForbidden(() -> controller.update(1L, null, "DONOR"));
        assertForbidden(() -> controller.delete(1L, "DONOR"));

        verifyNoInteractions(centreService);
    }

    @Test
    void staffAndAdminsCanWriteCentres() {
        CentreService centreService = mock(CentreService.class);
        CentreController controller = new CentreController(centreService);

        controller.create(null, "STAFF_CENTRE");
        controller.update(1L, null, "ADMIN");
        controller.delete(1L, "STAFF_CENTRE");

        verify(centreService).create(null);
        verify(centreService).update(1L, null);
        verify(centreService).delete(1L);
    }

    private static void assertForbidden(Runnable action) {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                action::run);
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }
}
