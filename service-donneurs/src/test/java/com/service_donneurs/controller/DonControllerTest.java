package com.service_donneurs.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import com.service_donneurs.service.DonService;

class DonControllerTest {

    @Test
    void exposesTheDocumentedStepHistoryRoute() throws Exception {
        DonService donService = mock(DonService.class);
        when(donService.getEtapes(5L, "STAFF_CENTRE")).thenReturn(List.of());
        MockMvc mockMvc = standaloneSetup(new DonController(donService)).build();

        mockMvc.perform(get("/api/v1/dons/5/etapes")
                        .header("X-User-Role", "STAFF_CENTRE"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        verify(donService).getEtapes(5L, "STAFF_CENTRE");
    }
}
