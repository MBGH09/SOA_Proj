package com.service_donneurs.controller;

import com.service_donneurs.dto.CertificatVerificationResponse;
import com.service_donneurs.exception.GlobalExceptionHandler;
import com.service_donneurs.service.CertificatService;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

class CertificatControllerTest {

    @Test
    void publicVerificationRouteLooksUpCertificateByStringNumber() throws Exception {
        CertificatService service = mock(CertificatService.class);
        when(service.verifierParNumero("CERT-8")).thenReturn(
                new CertificatVerificationResponse(
                        true,
                        LocalDate.of(2026, 12, 1),
                        "Centre Sfax"));
        MockMvc mockMvc = standaloneSetup(new CertificatController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(get("/api/v1/certificats/CERT-8"))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        "{\"valid\":true,\"date\":\"2026-12-01\",\"centre\":\"Centre Sfax\"}"));

        verify(service).verifierParNumero("CERT-8");
    }
}
