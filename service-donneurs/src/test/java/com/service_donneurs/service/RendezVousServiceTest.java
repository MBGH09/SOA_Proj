package com.service_donneurs.service;

import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.dto.RendezVousRequest;
import com.service_donneurs.dto.RendezVousResponse;
import com.service_donneurs.model.Ajournement;
import com.service_donneurs.model.Centre;
import com.service_donneurs.model.Creneau;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.model.RendezVous;
import com.service_donneurs.repository.AjournementRepository;
import com.service_donneurs.repository.CentreRepository;
import com.service_donneurs.repository.CreneauRepository;
import com.service_donneurs.repository.DonneurRepository;
import com.service_donneurs.repository.RendezVousRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RendezVousServiceTest {

    @Mock private RendezVousRepository rendezVousRepository;
    @Mock private DonneurRepository    donneurRepository;
    @Mock private CentreRepository     centreRepository;
    @Mock private CreneauRepository    creneauRepository;
    @Mock private EligibilityService   eligibilityService;
    @Mock private AjournementRepository ajournementRepository;

    private RendezVousService service;

    /** Donneur éligible de référence (30 ans, 70 kg). */
    private Donneur donneur;
    /** Centre de référence. */
    private Centre  centre;
    /** Créneau avec capacité 2 rattaché au centre. */
    private Creneau creneau;

    @BeforeEach
    void setUp() {
        service = new RendezVousService(
                rendezVousRepository,
                donneurRepository,
                centreRepository,
                creneauRepository,
                eligibilityService,
                ajournementRepository);

        centre = new Centre();
        centre.setId(1L);
        centre.setNom("CRTS Sfax");

        creneau = new Creneau();
        // Creneau.id is managed by JPA — set via reflection for unit tests
        setId(creneau, 5L);
        creneau.setCentre(centre);
        creneau.setDebut(LocalDateTime.now().plusDays(1));
        creneau.setFin(LocalDateTime.now().plusDays(1).plusHours(1));
        creneau.setCapacite(2);

        donneur = new Donneur();
        donneur.setId(10L);
        donneur.setNom("Ben Ali");
        donneur.setPrenom("Ahmed");
        donneur.setDateNaissance(LocalDate.now().minusYears(30));
        donneur.setPoidsKg(70);
        donneur.setGroupeSanguin("A_POS");
        donneur.setPremierDon(false);
    }

    // -----------------------------------------------------------------------
    // 1. Donneur inconnu → 404
    // -----------------------------------------------------------------------

    @Test
    void createReturnsNotFoundWhenDonorDoesNotExist() {

        when(donneurRepository.findById(9L)).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(
                        ResponseStatusException.class,
                        () -> service.create(new RendezVousRequest(9L, 1L, 5L, "EN_LIGNE")));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        assertEquals("Donneur introuvable", exception.getReason());

        verifyNoInteractions(centreRepository, creneauRepository, rendezVousRepository);
    }

    // -----------------------------------------------------------------------
    // 2. Créneau plein → 409 "Créneau complet"
    // -----------------------------------------------------------------------

    @Test
    void createReturns409WhenSlotIsFull() {

        when(donneurRepository.findById(10L)).thenReturn(Optional.of(donneur));
        when(centreRepository.findById(1L)).thenReturn(Optional.of(centre));
        when(creneauRepository.findById(5L)).thenReturn(Optional.of(creneau));
        when(ajournementRepository.findByDonneurId(10L)).thenReturn(Collections.emptyList());
        when(eligibilityService.verifier(donneur, false))
                .thenReturn(new EligibilityResponse(true, "ELIGIBLE"));
        // Capacité = 2, déjà 2 planifiés → plein
        when(rendezVousRepository.countByCreneauIdAndStatut(5L, "PLANIFIE")).thenReturn(2L);

        assertThatThrownBy(() ->
                service.create(new RendezVousRequest(10L, 1L, 5L, "EN_LIGNE")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode().value()).isEqualTo(409);
                    assertThat(rse.getReason()).isEqualTo("Créneau complet");
                });

        verify(rendezVousRepository, never()).save(any());
    }

    // -----------------------------------------------------------------------
    // 3. Donneur non éligible (ajournement actif) → 409
    // -----------------------------------------------------------------------

    @Test
    void createReturns409WhenDonorIsNotEligible() {

        Ajournement ajournement = new Ajournement();
        ajournement.setDonneur(donneur);
        ajournement.setMotif("MALADIE");
        ajournement.setDateDebut(LocalDate.now().minusDays(5));
        ajournement.setDateFin(LocalDate.now().plusDays(10));

        when(donneurRepository.findById(10L)).thenReturn(Optional.of(donneur));
        when(centreRepository.findById(1L)).thenReturn(Optional.of(centre));
        when(creneauRepository.findById(5L)).thenReturn(Optional.of(creneau));
        when(ajournementRepository.findByDonneurId(10L)).thenReturn(List.of(ajournement));
        when(eligibilityService.verifier(donneur, true))
                .thenReturn(new EligibilityResponse(false, "AJOURNEMENT_ACTIF"));

        assertThatThrownBy(() ->
                service.create(new RendezVousRequest(10L, 1L, 5L, "EN_LIGNE")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode().value()).isEqualTo(409);
                    assertThat(rse.getReason()).isEqualTo("AJOURNEMENT_ACTIF");
                });

        verify(rendezVousRepository, never()).save(any());
    }

    // -----------------------------------------------------------------------
    // 4. Chemin nominal : donneur éligible, créneau libre → rendez-vous créé
    // -----------------------------------------------------------------------

    @Test
    void createSucceedsWhenDonorIsEligibleAndSlotIsAvailable() {

        when(donneurRepository.findById(10L)).thenReturn(Optional.of(donneur));
        when(centreRepository.findById(1L)).thenReturn(Optional.of(centre));
        when(creneauRepository.findById(5L)).thenReturn(Optional.of(creneau));
        when(ajournementRepository.findByDonneurId(10L)).thenReturn(Collections.emptyList());
        when(eligibilityService.verifier(donneur, false))
                .thenReturn(new EligibilityResponse(true, "ELIGIBLE"));
        when(rendezVousRepository.countByCreneauIdAndStatut(5L, "PLANIFIE")).thenReturn(1L);
        when(rendezVousRepository.findByDonneurIdAndStatut(10L, "PLANIFIE"))
                .thenReturn(Collections.emptyList());

        RendezVous saved = new RendezVous();
        saved.setDonneur(donneur);
        saved.setCentre(centre);
        saved.setCreneau(creneau);
        saved.setCanal("EN_LIGNE");
        saved.setStatut("PLANIFIE");
        when(rendezVousRepository.save(any(RendezVous.class))).thenReturn(saved);

        RendezVousResponse response =
                service.create(new RendezVousRequest(10L, 1L, 5L, "EN_LIGNE"));

        assertThat(response.statut()).isEqualTo("PLANIFIE");
        assertThat(response.canal()).isEqualTo("EN_LIGNE");
        verify(rendezVousRepository).save(any(RendezVous.class));
    }

    // -----------------------------------------------------------------------
    // Reflection helper: set the JPA-managed id field on entities
    // -----------------------------------------------------------------------

    private static void setId(Object entity, Long value) {
        try {
            Field f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, value);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException("Could not set id via reflection", e);
        }
    }
}