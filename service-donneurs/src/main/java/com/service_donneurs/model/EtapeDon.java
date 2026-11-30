package com.service_donneurs.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "etape_don")
public class EtapeDon {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "don_id")
    private Don don;

    @Enumerated(EnumType.STRING)
    private EtapeDonType etape;

    @Column(name = "date_heure")
    private LocalDateTime dateHeure;

    @Column(columnDefinition = "jsonb")
    private String donnees;

    public Long getId() {
        return id;
    }

    public Don getDon() {
        return don;
    }

    public void setDon(Don don) {
        this.don = don;
    }

    public EtapeDonType getEtape() {
        return etape;
    }

    public void setEtape(EtapeDonType etape) {
        this.etape = etape;
    }

    public LocalDateTime getDateHeure() {
        return dateHeure;
    }

    public void setDateHeure(LocalDateTime dateHeure) {
        this.dateHeure = dateHeure;
    }

    public String getDonnees() {
        return donnees;
    }

    public void setDonnees(String donnees) {
        this.donnees = donnees;
    }
}