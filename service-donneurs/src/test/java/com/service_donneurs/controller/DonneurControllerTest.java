package com.service_donneurs.controller;

import com.service_donneurs.dto.DonneurAuthentificationRequest;
import com.service_donneurs.dto.DonneurAuthentificationResponse;
import com.service_donneurs.service.DonneurService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Le point d'entree interne de connexion donneur. `/{id}` est reserve a GET,
 * PUT et DELETE, donc `POST /authentification` ne peut pas y etre confondu.
 */
class DonneurControllerTest {

    @Test
    void authentificationDelegatesToTheService() {
        DonneurService service = mock(DonneurService.class);
        when(service.authentifier("09123456", "motdepasse"))
                .thenReturn(new DonneurAuthentificationResponse(7L, "09123456"));
        DonneurController controller = new DonneurController(service);

        DonneurAuthentificationResponse response = controller.authentifier(
                new DonneurAuthentificationRequest("09123456", "motdepasse"));

        assertEquals(7L, response.id());
        assertEquals("09123456", response.cin());
        verify(service).authentifier("09123456", "motdepasse");
    }

    @Test
    void aRejectedLoginKeepsTheUnauthorizedStatus() {
        DonneurService service = mock(DonneurService.class);
        when(service.authentifier("09123456", "mauvais"))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Identifiants invalides"));
        DonneurController controller = new DonneurController(service);

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> controller.authentifier(
                        new DonneurAuthentificationRequest("09123456", "mauvais")));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
    }
}
