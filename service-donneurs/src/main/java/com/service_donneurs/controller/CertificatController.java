package com.service_donneurs.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.service_donneurs.dto.CertificatResponse;
import com.service_donneurs.dto.CertificatVerificationResponse;
import com.service_donneurs.service.CertificatService;

@RestController
@RequestMapping("/api/v1")
public class CertificatController {

    private final CertificatService certificatService;

    public CertificatController(CertificatService certificatService) {
        this.certificatService = certificatService;
    }

    @GetMapping(
            value = "/dons/{id}/certificat",
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PDF_VALUE})
    public ResponseEntity<?> getCertificat(
            @PathVariable Long id,
            @RequestHeader(value = "X-Donneur-Id", required = false) String donneurId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept) {

        if (accept != null && accept.contains(MediaType.APPLICATION_PDF_VALUE)) {
            byte[] pdf = certificatService.getCertificatPdf(id, donneurId, userRole);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"certificat-don-" + id + ".pdf\"")
                    .body(pdf);
        }

        CertificatResponse certificat = certificatService.getCertificat(id, donneurId, userRole);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(certificat);
    }

    @GetMapping("/certificats/{numero}")
    public ResponseEntity<CertificatVerificationResponse> verifierCertificat(
            @PathVariable String numero) {
        return new ResponseEntity<>(
                certificatService.verifierCertificat(numero),
                HttpStatus.OK);
    }
}
