package com.service_donneurs.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.AjournementRequest;
import com.service_donneurs.dto.AjournementResponse;
import com.service_donneurs.model.Ajournement;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.DonneurRepository;

class AjournementServiceTest {

    @Test
    void rejectsMissingOrInvalidRequiredFieldsBeforeDatabaseAccess() {
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        AjournementService service = new AjournementService(
                ajournementRepository,
                donneurRepository,
                new DonorIdentityProperties());
        LocalDate debut = LocalDate.now().plusDays(1);
        LocalDate fin = debut.plusDays(14);
        List<AjournementRequest> invalidRequests = List.of(
                new AjournementRequest(7L, null, debut, fin),
                new AjournementRequest(7L, "INFECTION", null, fin),
                new AjournementRequest(7L, "INFECTION", debut, null),
                new AjournementRequest(7L, "INCONNU", debut, fin),
                new AjournementRequest(7L, "INFECTION", fin, debut));

        for (AjournementRequest request : invalidRequests) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> service.create(7L, request, "STAFF_CENTRE"));
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        }

        verifyNoInteractions(ajournementRepository, donneurRepository);
    }

    @Test
    void acceptsValidMotifAndNormalizesItsCase() {
        AjournementRepository ajournementRepository = mock(AjournementRepository.class);
        DonneurRepository donneurRepository = mock(DonneurRepository.class);
        Donneur donor = new Donneur();
        donor.setId(7L);
        when(donneurRepository.findById(7L)).thenReturn(Optional.of(donor));
        when(ajournementRepository.save(any(Ajournement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        LocalDate debut = LocalDate.now().plusDays(1);
        LocalDate fin = debut.plusDays(14);

        AjournementResponse response = new AjournementService(
                ajournementRepository,
                donneurRepository,
                new DonorIdentityProperties())
                .create(
                        7L,
                        new AjournementRequest(7L, "infection", debut, fin),
                        "STAFF_CENTRE");

        assertEquals("INFECTION", response.motif());
        assertEquals(debut, response.dateDebut());
        assertEquals(fin, response.dateFin());
    }
}
