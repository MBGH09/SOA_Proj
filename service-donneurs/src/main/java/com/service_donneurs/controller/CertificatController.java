package com.service_donneurs.controller;

import com.service_donneurs.dto.CertificatDonResponse;
import com.service_donneurs.dto.CertificatVerificationResponse;
import com.service_donneurs.service.CertificatService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CertificatController {

    private final CertificatService certificatService;

    public CertificatController(CertificatService certificatService) {
        this.certificatService = certificatService;
    }

    @GetMapping({
            "/api/v1/dons/{donId}/certificat"
    })
    public ResponseEntity<?> getByDonId(
            @PathVariable Long donId,
            @RequestHeader(name = HttpHeaders.ACCEPT, required = false) String accept,
            @RequestHeader(name = "X-User-Id", required = false) String userId,
            @RequestHeader(name = "X-User-Role", required = false) String userRole) {

        CertificatDonResponse certificat =
                certificatService.getByDonId(donId, userId, userRole);
        if (accept != null && accept.contains(MediaType.APPLICATION_PDF_VALUE)) {
            byte[] pdf = certificatService.createPdf(certificat);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"certificat-don-" + donId + ".pdf\"")
                    .body(pdf);
        }
        return ResponseEntity.ok(certificat);
    }

    @GetMapping("/api/v1/certificats/{numero}")
    public CertificatVerificationResponse verifierParNumero(@PathVariable String numero) {
        return certificatService.verifierParNumero(numero);
    }
}
