package com.service_donneurs.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import com.service_donneurs.config.DonorIdentityProperties;
import com.service_donneurs.dto.DonneurRequest;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.DonneurRepository;

class DonneurServiceTest {

    @Test
    void donorListContainsOnlyItsOwnRecord() {
        DonneurRepository repository = mock(DonneurRepository.class);
        Donneur owner = donor(3L);
        when(repository.findById(3L)).thenReturn(Optional.of(owner));

        List<?> results = new DonneurService(repository, donorIdentity(), passwordEncoder())
                .getAll("donor", "DONOR");

        assertEquals(1, results.size());
        verify(repository).findById(3L);
        verify(repository, never()).findAll();
    }

    @Test
    void donorCannotReadAnotherDonorsRecord() {
        DonneurRepository repository = mock(DonneurRepository.class);
        when(repository.findById(9L)).thenReturn(Optional.of(donor(9L)));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(repository, donorIdentity(), passwordEncoder())
                        .getById(9L, "donor", "DONOR"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void staffCanListAllDonors() {
        DonneurRepository repository = mock(DonneurRepository.class);
        when(repository.findAll()).thenReturn(List.of(donor(3L), donor(9L)));

        List<?> results = new DonneurService(repository, donorIdentity(), passwordEncoder())
                .getAll("staff", "STAFF_CENTRE");

        assertEquals(2, results.size());
        verify(repository).findAll();
    }

    @Test
    void unauthenticatedCallerCannotListDonors() {
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(
                        mock(DonneurRepository.class),
                        donorIdentity(),
                        passwordEncoder()).getAll(null, null));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    // R10 — only the eight contract blood groups may be stored.

    @Test
    void createUnknownBloodGroupIsRejectedWithBadRequest() {
        DonneurRepository repository = mock(DonneurRepository.class);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(repository, donorIdentity(), passwordEncoder())
                        .create(request("Z_POS")));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void updateUnknownBloodGroupIsRejectedWithBadRequest() {
        DonneurRepository repository = mock(DonneurRepository.class);
        when(repository.findById(1L)).thenReturn(Optional.of(donor(1L)));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(repository, donorIdentity(), passwordEncoder())
                        .update(1L, request("Z_POS"), "staff", "STAFF_CENTRE"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void createNormalisesTheBloodGroup() {
        DonneurRepository repository = mock(DonneurRepository.class);
        when(repository.save(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = new DonneurService(repository, donorIdentity(), passwordEncoder())
                .create(request("o_pos"));

        assertEquals("O_POS", response.groupeSanguin());
    }

    private static DonneurRequest request(String groupeSanguin) {
        return new DonneurRequest(
                "12345678", "Nom", "Prenom", LocalDate.of(1990, 1, 1),
                70, groupeSanguin, "Tunis", "00000000", true, "motdepasse");
    }

    // The donor login — CIN as username, the stored password checked by hash.

    @Test
    void authenticateReturnsTheDonorIdForValidCredentials() {
        DonneurRepository repository = mock(DonneurRepository.class);
        Donneur registered = donor(3L);
        registered.setMotDePasseHash(new BCryptPasswordEncoder().encode("motdepasse"));
        when(repository.findByCin("12345678")).thenReturn(Optional.of(registered));

        var response = new DonneurService(repository, donorIdentity(), passwordEncoder())
                .authentifier("12345678", "motdepasse");

        assertEquals(3L, response.id());
        assertEquals("12345678", response.cin());
    }

    @Test
    void authenticateRejectsAWrongPassword() {
        DonneurRepository repository = mock(DonneurRepository.class);
        Donneur registered = donor(3L);
        registered.setMotDePasseHash(new BCryptPasswordEncoder().encode("motdepasse"));
        when(repository.findByCin("12345678")).thenReturn(Optional.of(registered));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(repository, donorIdentity(), passwordEncoder())
                        .authentifier("12345678", "mauvais"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
    }

    @Test
    void authenticateRejectsAnUnknownCinWithTheSameError() {
        DonneurRepository repository = mock(DonneurRepository.class);
        when(repository.findByCin("99999999")).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(repository, donorIdentity(), passwordEncoder())
                        .authentifier("99999999", "motdepasse"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
    }

    @Test
    void authenticateRejectsADonorWithoutAPassword() {
        DonneurRepository repository = mock(DonneurRepository.class);
        when(repository.findByCin("12345678")).thenReturn(Optional.of(donor(3L)));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(repository, donorIdentity(), passwordEncoder())
                        .authentifier("12345678", "motdepasse"));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
    }

    // Creation — the password is required and stored hashed.

    @Test
    void createWithoutAPasswordIsRejected() {
        DonneurRepository repository = mock(DonneurRepository.class);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> new DonneurService(repository, donorIdentity(), passwordEncoder())
                        .create(new DonneurRequest(
                                "12345678", "Nom", "Prenom", LocalDate.of(1990, 1, 1),
                                70, "A_POS", "Tunis", "00000000", true, null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void createStoresThePasswordHashedAndNeverInClear() {
        DonneurRepository repository = mock(DonneurRepository.class);
        when(repository.findByCin("12345678")).thenReturn(Optional.empty());
        when(repository.save(org.mockito.ArgumentMatchers.any()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        new DonneurService(repository, donorIdentity(), passwordEncoder())
                .create(request("A_POS"));

        verify(repository).save(org.mockito.ArgumentMatchers.argThat(
                donneur -> donneur.getMotDePasseHash() != null
                        && !"motdepasse".equals(donneur.getMotDePasseHash())
                        && new BCryptPasswordEncoder()
                                .matches("motdepasse", donneur.getMotDePasseHash())));
    }

    private static PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    private static Donneur donor(Long id) {
        Donneur donneur = new Donneur();
        donneur.setId(id);
        donneur.setCin("12345678");
        return donneur;
    }

    private static DonorIdentityProperties donorIdentity() {
        DonorIdentityProperties identity = new DonorIdentityProperties();
        identity.setDemoDonorSubject("donor");
        identity.setDemoDonorId(3L);
        return identity;
    }
}
