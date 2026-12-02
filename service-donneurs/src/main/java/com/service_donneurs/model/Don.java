package com.service_donneurs.model;

import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Id;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

@Entity
@Table(name = "don")
public class Don {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "donneur_id")
    private Donneur donneur;

    @ManyToOne
    @JoinColumn(name = "centre_id")
    private Centre centre;

    @ManyToOne
    @JoinColumn(name = "rendez_vous_id")
    private RendezVous rendezVous;

    @Enumerated(EnumType.STRING)
    private EtapeDonType etape;

    @Enumerated(EnumType.STRING)
    private DecisionDon decision;

    @Enumerated(EnumType.STRING)
    private StatutSynchro statutSynchro;

    private String numeroDonNational;

    @Enumerated(EnumType.STRING)
    private CertificatStatut certificatStatut;

    private String numeroCertificat;

    private LocalDate dateCertificat;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Donneur getDonneur() {
        return donneur;
    }

    public void setDonneur(Donneur donneur) {
        this.donneur = donneur;
    }

    public Centre getCentre() {
        return centre;
    }

    public void setCentre(Centre centre) {
        this.centre = centre;
    }

    public RendezVous getRendezVous() {
        return rendezVous;
    }

    public void setRendezVous(RendezVous rendezVous) {
        this.rendezVous = rendezVous;
    }

    public EtapeDonType getEtape() {
        return etape;
    }

    public void setEtape(EtapeDonType etape) {
        this.etape = etape;
    }

    public DecisionDon getDecision() {
        return decision;
    }

    public void setDecision(DecisionDon decision) {
        this.decision = decision;
    }

    public StatutSynchro getStatutSynchro() {
        return statutSynchro;
    }

    public void setStatutSynchro(StatutSynchro statutSynchro) {
        this.statutSynchro = statutSynchro;
    }

    public String getNumeroDonNational() {
        return numeroDonNational;
    }

    public void setNumeroDonNational(String numeroDonNational) {
        this.numeroDonNational = numeroDonNational;
    }

    public CertificatStatut getCertificatStatut() {
        return certificatStatut;
    }

    public void setCertificatStatut(CertificatStatut certificatStatut) {
        this.certificatStatut = certificatStatut;
    }

    public String getNumeroCertificat() {
        return numeroCertificat;
    }

    public void setNumeroCertificat(String numeroCertificat) {
        this.numeroCertificat = numeroCertificat;
    }

    public LocalDate getDateCertificat() {
        return dateCertificat;
    }

    public void setDateCertificat(LocalDate dateCertificat) {
        this.dateCertificat = dateCertificat;
    }
}