package com.service_demandes.service;

import com.service_demandes.client.ConsultationResultat;
import com.service_demandes.client.DonStockClient;
import com.service_demandes.client.DonStockIndisponibleException;
import com.service_demandes.client.ReservationCommande;
import com.service_demandes.client.ReservationResultat;
import com.service_demandes.client.StatutReservation;
import com.service_demandes.entity.Demande;
import com.service_demandes.entity.StatutDemande;
import com.service_demandes.repository.DemandeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

/**
 * S6-10 — Job de réconciliation des demandes ouvertes.
 *
 * <p>S'exécute toutes les {@code RETRY_JOBS_INTERVAL_SEC} secondes (défaut 60 s).</p>
 *
 * <h3>Logique par statut</h3>
 * <table border="1">
 *   <tr><th>Statut</th><th>Action</th></tr>
 *   <tr><td>EN_ATTENTE</td>
 *       <td>Appelle {@code ConsulterReservation}.
 *           Si NOT_FOUND (Don & Stock n'a jamais vu la demande) : rejoue {@code VerifierEtReserver}
 *           avec le même {@code demandeId} (idempotent, R18).
 *           Si LIVREE : passe à SATISFAITE.
 *           Sinon applique le statut courant.</td></tr>
 *   <tr><td>APPROVISIONNEMENT_EN_COURS</td>
 *       <td>Appelle {@code ConsulterReservation}.
 *           Si LIVREE : passe à SATISFAITE et ferme les appels ouverts pour ce groupe/composant.</td></tr>
 * </table>
 *
 * <p>Si Don & Stock est toujours indisponible, la demande reste dans son statut ouvert
 * et le job réessaiera à la prochaine exécution.</p>
 */
@Component
public class ReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final DemandeRepository demandes;
    private final DonStockClient donStock;
    private final DemandeService demandeService;
    private final AppelDonService appelDonService;
    private final StockBridge stockBridge;
    private final TransactionTemplate transaction;

    public ReconciliationJob(DemandeRepository demandes,
                             DonStockClient donStock,
                             DemandeService demandeService,
                             AppelDonService appelDonService,
                             StockBridge stockBridge,
                             TransactionTemplate transaction) {
        this.demandes = demandes;
        this.donStock = donStock;
        this.demandeService = demandeService;
        this.appelDonService = appelDonService;
        this.stockBridge = stockBridge;
        this.transaction = transaction;
    }

    /**
     * Exécuté à intervalle fixe défini par {@code demandes.retry-jobs-interval-sec}.
     * {@code fixedDelayString} relit la propriété à chaque démarrage du contexte Spring ;
     * la valeur en ms est {@code RETRY_JOBS_INTERVAL_SEC * 1000}.
     */
    @Scheduled(fixedDelayString = "#{${demandes.retry-jobs-interval-sec:60} * 1000L}")
    public void reconcilier() {
        reconcilierDemandes();
        verifierAppelsPublics();
    }

    /**
     * Réconcilie les demandes EN_ATTENTE et APPROVISIONNEMENT_EN_COURS.
     */
    private void reconcilierDemandes() {
        List<Demande> aReconcilier = demandes.findByStatutIn(
                List.of(StatutDemande.EN_ATTENTE, StatutDemande.APPROVISIONNEMENT_EN_COURS));

        if (aReconcilier.isEmpty()) {
            return;
        }

        log.info("Réconciliation : {} demande(s) à traiter", aReconcilier.size());

        for (Demande demande : aReconcilier) {
            if (!demandeService.commencerReservation(demande.getId())) {
                log.debug("Demande {} en cours de réservation — ignorée", demande.getId());
                continue;
            }
            try {
                if (demandeService.estReconciliable(demande.getId())) {
                    traiterUne(demande);
                }
            } catch (Exception e) {
                // On ne laisse pas une erreur sur une demande bloquer les suivantes
                log.warn("Erreur lors de la réconciliation de la demande {} : {}", demande.getId(), e.getMessage());
            } finally {
                demandeService.terminerReservation(demande.getId());
            }
        }
    }

    /**
     * Vérifie périodiquement si les appels publics ouverts peuvent être fermés
     * maintenant que le stock s'est reconstitué.
     * 
     * <p>Appelé par le même scheduler que reconcilierDemandes() pour retry la fermeture
     * après qu'une demande SATISFAITE ait échoué à fermer l'appel (stock bas, stale,
     * ou bridge indisponible au moment de la transition). Respecte R16.</p>
     */
    private void verifierAppelsPublics() {
        try {
            // Récupérer tous les appels publics actuellement ouverts
            List<com.service_demandes.entity.AppelDon> appelsOuverts = 
                    appelDonService.lister(com.service_demandes.entity.StatutAppelDon.OUVERT);
            
            if (appelsOuverts.isEmpty()) {
                return;
            }

            log.debug("Vérification de {} appel(s) public(s) ouvert(s) pour fermeture éventuelle", 
                    appelsOuverts.size());

            for (com.service_demandes.entity.AppelDon appel : appelsOuverts) {
                try {
                    fermerAppelsSiStockSuffisant(appel.getGroupeSanguin(), appel.getComposant());
                } catch (Exception e) {
                    log.warn("Erreur lors de la vérification de l'appel {} {} : {}",
                            appel.getGroupeSanguin(), appel.getComposant(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("Erreur lors de la vérification des appels publics : {}", e.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Traitement d'une demande
    // -------------------------------------------------------------------------

    private void traiterUne(Demande demande) {
        // Ne pas traiter les demandes déjà terminées (annulées ou satisfaites)
        if (demande.getStatut() == StatutDemande.ANNULEE || demande.getStatut() == StatutDemande.SATISFAITE) {
            log.debug("Demande {} déjà terminée ({}), réconciliation ignorée", demande.getId(), demande.getStatut());
            return;
        }

        Optional<ConsultationResultat> optResultat;
        try {
            optResultat = donStock.consulterReservation(demande.getId());
        } catch (DonStockIndisponibleException e) {
            log.debug("Don & Stock indisponible pour demande {} — réessai plus tard", demande.getId());
            return;
        }

        if (optResultat.isEmpty()) {
            // NOT_FOUND : Don & Stock n'a jamais enregistré cette réservation
            // → rejouer VerifierEtReserver (R18 : idempotent par demandeId)
            rejouerVerification(demande);
            return;
        }

        ConsultationResultat consultation = optResultat.get();
        StatutReservation statutGrpc = consultation.statut();

        log.debug("Réconciliation demande {} : statut gRPC={}", demande.getId(), statutGrpc);

        switch (statutGrpc) {
            case LIVREE -> passerEnSatisfaite(demande);
            case RESERVEE_STOCK_LOCAL -> passerEnSatisfaite(demande);
            case APPROVISIONNEMENT_COMMANDE, EN_ATTENTE_CONFIRMATION -> {
                // Toujours en transit : mettre à jour la référence si elle manque
                if (demande.getReferenceApprovisionnement() == null
                        && consultation.reference() != null) {
                    transaction.execute(tx -> {
                        demandes.findByIdVerrouillee(demande.getId()).ifPresent(d -> {
                            d.setStatut(StatutDemande.APPROVISIONNEMENT_EN_COURS);
                            d.setReferenceApprovisionnement(consultation.reference());
                            demandes.save(d);
                        });
                        return null;
                    });
                }
            }
            case STOCK_INSUFFISANT_PARTOUT -> {
                // Toujours en pénurie : s'assurer que le statut local est EN_PENURIE
                if (demande.getStatut() != StatutDemande.EN_PENURIE) {
                    transaction.execute(tx -> {
                        demandes.findByIdVerrouillee(demande.getId()).ifPresent(d -> {
                            d.setStatut(StatutDemande.EN_PENURIE);
                        demandes.save(d);
                            appelDonService.ouvrirOuReutiliser(d);
                        });
                        return null;
                    });
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Rejouer VerifierEtReserver (NOT_FOUND dans ConsulterReservation)
    // -------------------------------------------------------------------------

    private void rejouerVerification(Demande demande) {
        log.info("Demande {} absente de Don & Stock — rejeu de VerifierEtReserver", demande.getId());
        ReservationResultat resultat;
        try {
            resultat = donStock.verifierEtReserver(new ReservationCommande(
                    demande.getId(),
                    demande.getHopitalId(),
                    demande.getGroupeSanguin(),
                    demande.getComposant(),
                    demande.getQuantitePoches(),
                    demande.getUrgence()));
        } catch (DonStockIndisponibleException e) {
            log.debug("Don & Stock indisponible lors du rejeu de la demande {} — réessai plus tard",
                    demande.getId());
            return;
        }

        transaction.execute(ignoree -> {
            demandeService.appliquerResultatReservation(demande.getId(), resultat);
            return null;
        });
    }

    // -------------------------------------------------------------------------
    // Passer une demande en SATISFAITE
    // -------------------------------------------------------------------------

    private void passerEnSatisfaite(Demande demande) {
        if (demande.getStatut() == StatutDemande.SATISFAITE) {
            return; // idempotent
        }

        transaction.execute(tx -> {
            demandes.findByIdVerrouillee(demande.getId()).ifPresent(d -> {
                if (d.getStatut() == StatutDemande.ANNULEE) {
                    log.info("Demande {} annulée — transition SATISFAITE ignorée", d.getId());
                    return;
                }

                // Récupérer la référence d'approvisionnement si elle manque encore (R18)
                if (d.getReferenceApprovisionnement() == null) {
                    try {
                        Optional<ConsultationResultat> optConsultation = donStock.consulterReservation(d.getId());
                        if (optConsultation.isPresent() && optConsultation.get().reference() != null) {
                            d.setReferenceApprovisionnement(optConsultation.get().reference());
                            log.debug("Référence d'approvisionnement persistée pour demande {} : {}",
                                    d.getId(), d.getReferenceApprovisionnement());
                        }
                    } catch (DonStockIndisponibleException e) {
                        log.warn("Impossible de récupérer la référence d'approvisionnement pour demande {} : Don & Stock indisponible",
                                d.getId());
                        // On continue la transition vers SATISFAITE même sans référence
                    }
                }

                d.setStatut(StatutDemande.SATISFAITE);
                demandes.save(d);
                log.info("Demande {} passée en SATISFAITE par le job de réconciliation", d.getId());

                // Fermer les appels publics ouverts pour ce groupe + composant si le stock est revenu
                // On vérifie d'abord que le stock est au-dessus du seuil d'alerte avant de fermer
                fermerAppelsSiStockSuffisant(d.getGroupeSanguin(), d.getComposant());
                // Fermer les appels publics ouverts pour ce groupe + composant UNIQUEMENT
                // si le stock est revenu au-dessus du seuil (évite de fermer prématurément)
                appelDonService.fermerAppelsSiStockRecupere(d.getGroupeSanguin(), d.getComposant());
            });
            return null;
        });
    }

    /**
     * Ferme les appels publics pour un groupe/composant donné SI AU MOINS UNE location
     * a un stock suffisant (niveau MOYEN ou HAUT) avec une observation fraîche.
     * 
     * <p>R16 : un appel reste ouvert seulement si PERSONNE ne peut fournir. Dès qu'au moins
     * une location a du stock frais et suffisant, l'appel peut fermer car le système peut
     * répondre aux futures demandes depuis cette location.</p>
     * 
     * <p>Si le stream gRPC s'est déconnecté après un update MOYEN/HAUT, le cache
     * peut encore contenir cette valeur pendant plusieurs minutes alors que le stock
     * réel est retombé BAS. On exige donc une observation récente (< 60 s).</p>
     */
    private void fermerAppelsSiStockSuffisant(
            com.service_demandes.entity.GroupeSanguin groupe,
            com.service_demandes.entity.Composant composant) {

        try {
            // Vérifier que le stream est connecté (cache pas vide ou stream actif)
            if (!stockBridge.estConnecte()) {
                log.debug("Stock bridge déconnecté — appels publics {} / {} maintenus ouverts",
                        groupe, composant);
                return;
            }

            // Consulter TOUS les niveaux pour ce groupe/composant (toutes locations)
            List<Map<String, Object>> niveaux = stockBridge.obtenirNiveaux(null, groupe.name());

            List<Map<String, Object>> niveauxCibles = niveaux.stream()
                    .filter(n -> groupe.name().equals(n.get("groupeSanguin")))
                    .filter(n -> composant.name().equals(n.get("composant")))
                    .toList();

            if (niveauxCibles.isEmpty()) {
                log.debug("Aucun niveau de stock trouvé pour {} / {} — appels maintenus ouverts",
                        groupe, composant);
                return;
            }

            // R16 : chercher AU MOINS UNE location avec stock suffisant ET frais
            java.time.Instant maintenant = java.time.Instant.now();
            boolean auMoinsUneLocationSuffisante = false;
            StringBuilder details = new StringBuilder();

            for (Map<String, Object> niveau : niveauxCibles) {
                String lieuId = (String) niveau.get("lieuId");
                String niveauStr = (String) niveau.get("niveau");
                String timestampStr = (String) niveau.get("timestamp");

                // Vérifier que l'observation est fraîche (< 60 secondes)
                java.time.Instant timestamp = java.time.Instant.parse(timestampStr);
                java.time.Duration age = java.time.Duration.between(timestamp, maintenant);
                
                boolean estFrais = age.getSeconds() <= 60;
                boolean estSuffisant = "MOYEN".equals(niveauStr) || "HAUT".equals(niveauStr);

                details.append(String.format("\n  - %s: %s (observé il y a %ds)%s%s",
                        lieuId, niveauStr, age.getSeconds(),
                        estFrais ? "" : " [STALE]",
                        (estFrais && estSuffisant) ? " ✓" : ""));

                if (estFrais && estSuffisant) {
                    auMoinsUneLocationSuffisante = true;
                    // Continue pour logger toutes les locations
                }
            }

            if (auMoinsUneLocationSuffisante) {
                log.info("Stock {} / {} suffisant dans au moins une location (sur {}):{} — fermeture des appels publics",
                        groupe, composant, niveauxCibles.size(), details);
                appelDonService.fermerAutomatiquement(groupe, composant);
            } else {
                log.debug("Stock {} / {} insuffisant ou stale dans toutes les {} location(s):{} — appels maintenus ouverts",
                        groupe, composant, niveauxCibles.size(), details);
            }
        } catch (Exception e) {
            // Si le stock bridge est indisponible, on ne ferme pas les appels par prudence
            log.warn("Impossible de vérifier le niveau de stock pour {} / {} : {} — appels maintenus ouverts",
                    groupe, composant, e.getMessage());
        }
    }
}
            // Si le stock bridge est indisponible, on ne ferme pas les appels par prudence
            log.warn("Impossible de vérifier le niveau de stock pour {} / {} : {} — appels maintenus ouverts",
                    groupe, composant, e.getMessage());
        }
    }
}
