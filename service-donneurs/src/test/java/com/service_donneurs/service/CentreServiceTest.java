package com.service_donneurs.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.service_donneurs.repository.CentreRepository;

class CentreServiceTest {

    @Test
    void unknownCentreReturnsNotFoundForReadUpdateAndDelete() {
        CentreRepository repository = mock(CentreRepository.class);
        when(repository.findById(99L)).thenReturn(Optional.empty());
        CentreService service = new CentreService(repository);

        assertNotFound(() -> service.getById(99L));
        assertNotFound(() -> service.update(99L, null));
        assertNotFound(() -> service.delete(99L));

        verify(repository, never()).save(any());
        verify(repository, never()).delete(any());
    }

    private static void assertNotFound(Runnable action) {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                action::run);
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }
}
