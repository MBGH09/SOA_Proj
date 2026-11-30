package com.service_donneurs.service;

import com.service_donneurs.config.BloodRulesProperties;
import com.service_donneurs.dto.EligibilityResponse;
import com.service_donneurs.model.Donneur;
import com.service_donneurs.repository.DonneurRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S3-11 — Unit tests for EligibilityService.
 *
 * Rules under test (from BloodRulesProperties defaults):
 *   ageMin = 18, ageMax = 70, agePremierDonMax = 65, poidsMinKg = 50
 */
@ExtendWith(MockitoExtension.class)
class EligibilityServiceTest {

    @Mock
    private DonneurRepository donneurRepository;

    private EligibilityService service;

    @BeforeEach
    void setUp() {
        BloodRulesProperties rules = new BloodRulesProperties();
        // defaults: ageMin=18, ageMax=70, agePremierDonMax=65, poidsMinKg=50
        service = new EligibilityService(donneurRepository, rules);
    }

    // -----------------------------------------------------------------------
    // Helper: build a standard eligible donor
    // -----------------------------------------------------------------------

    private Donneur eligibleDonor() {
        Donneur d = new Donneur();
        d.setId(1L);
        d.setDateNaissance(LocalDate.now().minusYears(30));
        d.setPoidsKg(70);
        d.setPremierDon(false);
        return d;
    }

    // -----------------------------------------------------------------------
    // Happy path
    // -----------------------------------------------------------------------

    @Test
    void eligibleDonorWithNoAjournementIsAccepted() {
        EligibilityResponse result = service.verifier(eligibleDonor(), false);

        assertThat(result.eligible()).isTrue();
        assertThat(result.motif()).isEqualTo("ELIGIBLE");
    }

    // -----------------------------------------------------------------------
    // Age limits
    // -----------------------------------------------------------------------

    @Test
    void donorBelowMinAgeIsRejected() {
        Donneur d = eligibleDonor();
        d.setDateNaissance(LocalDate.now().minusYears(17));

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isFalse();
        assertThat(result.motif()).isEqualTo("AGE_MIN_NON_ATTEINT");
    }

    @Test
    void donorAboveMaxAgeIsRejected() {
        Donneur d = eligibleDonor();
        d.setDateNaissance(LocalDate.now().minusYears(71));

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isFalse();
        assertThat(result.motif()).isEqualTo("AGE_MAX_DEPASSE");
    }

    @Test
    void donorExactlyAtMinAgeIsAccepted() {
        Donneur d = eligibleDonor();
        d.setDateNaissance(LocalDate.now().minusYears(18));

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isTrue();
    }

    @Test
    void donorExactlyAtMaxAgeIsAccepted() {
        Donneur d = eligibleDonor();
        d.setDateNaissance(LocalDate.now().minusYears(70));

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isTrue();
    }

    // -----------------------------------------------------------------------
    // Premier don age cap (65)
    // -----------------------------------------------------------------------

    @Test
    void firstTimeDonorAbove65IsRejected() {
        Donneur d = eligibleDonor();
        d.setDateNaissance(LocalDate.now().minusYears(66));
        d.setPremierDon(true);

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isFalse();
        assertThat(result.motif()).isEqualTo("PREMIER_DON_AGE_DEPASSE");
    }

    @Test
    void firstTimeDonorAt65IsAccepted() {
        Donneur d = eligibleDonor();
        d.setDateNaissance(LocalDate.now().minusYears(65));
        d.setPremierDon(true);

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isTrue();
    }

    // -----------------------------------------------------------------------
    // Weight limit
    // -----------------------------------------------------------------------

    @Test
    void donorBelowMinWeightIsRejected() {
        Donneur d = eligibleDonor();
        d.setPoidsKg(49);

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isFalse();
        assertThat(result.motif()).isEqualTo("POIDS_INSUFFISANT");
    }

    @Test
    void donorExactlyAtMinWeightIsAccepted() {
        Donneur d = eligibleDonor();
        d.setPoidsKg(50);

        EligibilityResponse result = service.verifier(d, false);

        assertThat(result.eligible()).isTrue();
    }

    // -----------------------------------------------------------------------
    // Active deferral
    // -----------------------------------------------------------------------

    @Test
    void donorWithActiveDeferralIsRejected() {
        EligibilityResponse result = service.verifier(eligibleDonor(), true);

        assertThat(result.eligible()).isFalse();
        assertThat(result.motif()).isEqualTo("AJOURNEMENT_ACTIF");
    }
}
