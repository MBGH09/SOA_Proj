package com.service_donneurs.controller;

import com.service_donneurs.dto.CertificatVerificationResponse;
import com.service_donneurs.dto.CertificatDonResponse;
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

    @Test
    void privateCertificateRouteAcceptsStaffLoginAsIdentityHeader() throws Exception {
        CertificatService service = mock(CertificatService.class);
        when(service.getByDonId(8L, "staff", "STAFF_CENTRE")).thenReturn(
                new CertificatDonResponse(
                        "EMIS",
                        "CERT-8",
                        "DON-8",
                        LocalDate.of(2026, 12, 1),
                        "Amira Ben Salem",
                        "****5678",
                        "Centre Sfax",
                        450,
                        "CNTS"));
        MockMvc mockMvc = standaloneSetup(new CertificatController(service)).build();

        mockMvc.perform(get("/api/v1/dons/8/certificat")
                        .header("X-User-Id", "staff")
                        .header("X-User-Role", "STAFF_CENTRE"))
                .andExpect(status().isOk());

        verify(service).getByDonId(8L, "staff", "STAFF_CENTRE");
    }
}
