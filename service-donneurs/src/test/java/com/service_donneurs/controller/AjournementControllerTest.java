package com.service_donneurs.controller;

import com.service_donneurs.dto.AjournementRequest;
import com.service_donneurs.dto.AjournementResponse;
import com.service_donneurs.service.AjournementService;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class AjournementControllerTest {

    @Test
    void createsDeferralThroughVersionedDonorScopedRoute() throws Exception {
        AjournementService service = mock(AjournementService.class);
        AjournementRequest request = new AjournementRequest(
                7L,
                "INFECTION",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 15));
        when(service.create(7L, request, "STAFF_CENTRE"))
                .thenReturn(new AjournementResponse(
                        3L,
                        7L,
                        "INFECTION",
                        request.dateDebut(),
                        request.dateFin()));
        MockMvc mockMvc = standaloneSetup(new AjournementController(service)).build();

        mockMvc.perform(post("/api/v1/donneurs/7/ajournements")
                        .header("X-User-Role", "STAFF_CENTRE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "donneurId": 7,
                                  "motif": "INFECTION",
                                  "dateDebut": "2026-12-01",
                                  "dateFin": "2026-12-15"
                                }
                                """))
                .andExpect(status().isCreated());

        verify(service).create(7L, request, "STAFF_CENTRE");
    }
}
