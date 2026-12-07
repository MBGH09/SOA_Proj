package com.service_demandes.service;

import com.service_demandes.client.DonStockGrpcClient;
import com.service_demandes.exception.ServiceIndisponibleException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tn.iit.blood.donstock.v1.NiveauStockMessage;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * S6-11 — Pont entre le stream gRPC {@code SuivreNiveauxStock} et le navigateur.
 *
 * <h3>Architecture</h3>
 * <ol>
 *   <li>Au démarrage ouvre un stream gRPC vers service-don-stock.</li>
 *   <li>Chaque {@link NiveauStockMessage} reçu est stocké dans un cache in-memory
 *       (clé : {@code lieuId|groupeSanguin|composant}) et poussé vers tous les
 *       {@link SseEmitter} connectés.</li>
 *   <li>Quand un client SSE se connecte il reçoit d'abord le snapshot complet du cache,
 *       puis les mises à jour en temps réel.</li>
 *   <li>Un commentaire SSE ({@code : keepalive}) est envoyé toutes les 15 s pour
 *       éviter que les proxies ferment la connexion.</li>
 *   <li>En cas d'erreur ou de fermeture du stream gRPC, une reconnexion est tentée
 *       avec backoff exponentiel (1 s → 2 s → 4 s → … plafonné à 60 s).</li>
 * </ol>
 *
 * <p>Ce bean n'est <em>pas</em> actif en profil {@code mock} où le cache reste vide
 * et le stock est lu via un stub séparé.</p>
 */
@Service
@Profile("!mock")
public class StockBridgeService implements StockBridge {

    private static final Logger log = LoggerFactory.getLogger(StockBridgeService.class);

    /** Délai minimum entre deux tentatives de reconnexion gRPC (ms). */
    private static final long BACKOFF_MIN_MS = 1_000L;
    /** Délai maximum entre deux tentatives de reconnexion gRPC (ms). */
    private static final long BACKOFF_MAX_MS = 60_000L;
    /** Intervalle du keepalive SSE (ms). */
    private static final long KEEPALIVE_INTERVAL_MS = 15_000L;
    /** Timeout par défaut d'un SseEmitter (0 = infini, géré par keepalive + reconnexion côté client). */
    private static final long SSE_TIMEOUT_MS = 0L;

    private final DonStockGrpcClient grpcClient;

    /** Entrée de cache : message proto + timestamp de réception. */
    private record CachedMessage(NiveauStockMessage message, Instant timestamp) {}

    /** Cache : clé = "lieuId|groupeSanguin|composant", valeur = dernier message reçu avec son timestamp. */
    private final Map<String, CachedMessage> cache = new ConcurrentHashMap<>();

    /** Clients SSE actuellement connectés avec leurs filtres. */
    private record EmitterEntry(SseEmitter emitter, String lieuId, String groupeSanguin) {}

    private final List<EmitterEntry> emitters = new ArrayList<>();

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "stock-bridge-scheduler");
        t.setDaemon(true);
        return t;
    });

    private final AtomicBoolean streamOuvert = new AtomicBoolean(false);
    private volatile long backoffMs = BACKOFF_MIN_MS;

    public StockBridgeService(DonStockGrpcClient grpcClient) {
        this.grpcClient = grpcClient;
    }

    // -------------------------------------------------------------------------
    // Cycle de vie
    // -------------------------------------------------------------------------

    @PostConstruct
    void demarrer() {
        connecterStream();
        // Keepalive SSE toutes les 15 s
        scheduler.scheduleAtFixedRate(this::envoyerKeepalive,
                KEEPALIVE_INTERVAL_MS, KEEPALIVE_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void arreter() {
        streamOuvert.set(false);
        scheduler.shutdownNow();
        synchronized (emitters) {
            emitters.forEach(e -> e.emitter().complete());
            emitters.clear();
        }
    }

    // -------------------------------------------------------------------------
    // Stream gRPC
    // -------------------------------------------------------------------------

    private void connecterStream() {
        log.info("Connexion au stream gRPC SuivreNiveauxStock (backoff={}ms)", backoffMs);
        streamOuvert.set(true);
        grpcClient.ouvrirStreamNiveauxStock(
                null,                     // pas de filtre lieuId → snapshot complet
                this::surMessage,
                this::surErreurStream);
    }

    private void surMessage(NiveauStockMessage msg) {
        String cle = cle(msg);
        Instant maintenant = Instant.now();
        backoffMs = BACKOFF_MIN_MS;   // reset backoff après un message réussi
        
        // Écriture cache + diffusion sous le même verrou pour éviter qu'un snapshot
        // intercale entre les deux et lise la nouvelle valeur avant que le broadcast
        // ne soit envoyé, causant une duplication côté client (S6-11)
        synchronized (emitters) {
            cache.put(cle, new CachedMessage(msg, maintenant));
            diffuserAuxClientsInternal(msg, maintenant);
        }
    }

    private void surErreurStream(Throwable t) {
        streamOuvert.set(false);
        if ("stream-completed".equals(t.getMessage())) {
            log.info("Stream SuivreNiveauxStock terminé normalement — reconnexion dans {}ms", backoffMs);
        } else {
            log.warn("Erreur stream SuivreNiveauxStock : {} — reconnexion dans {}ms", t.getMessage(), backoffMs);
        }
        long delai = backoffMs;
        backoffMs = Math.min(backoffMs * 2, BACKOFF_MAX_MS);
        scheduler.schedule(this::connecterStream, delai, TimeUnit.MILLISECONDS);
    }

    // -------------------------------------------------------------------------
    // SSE — souscription d'un nouveau client
    // -------------------------------------------------------------------------

    /**
     * Crée un {@link SseEmitter} pour un client HTTP.
     * Envoie d'abord le snapshot complet du cache filtré, puis les changements en temps réel.
     * 
     * <p>L'enregistrement de l'abonné ET l'envoi du snapshot se font sous le même verrou
     * pour garantir l'ordre : si un message gRPC arrive pendant l'envoi du snapshot, il sera
     * mis en attente et ne sera diffusé qu'après. Cela évite qu'un client reçoive une mise à jour
     * live avant d'avoir reçu la valeur initiale correspondante (S6-11, ordering).</p>
     *
     * @param lieuId        filtre optionnel (null = tout)
     * @param groupeSanguin filtre optionnel par groupe sanguin (null = tout)
     * @return l'émetteur SSE à retourner dans le contrôleur
     * @throws com.service_demandes.exception.RequeteInvalideException si groupeSanguin est invalide (R10)
     */
    public SseEmitter souscrire(String lieuId, String groupeSanguin) {
        // R10 : valider groupeSanguin dès l'entrée pour rejeter les valeurs inconnues avec 400
        if (groupeSanguin != null && !groupeSanguin.isBlank()) {
            try {
                com.service_demandes.entity.GroupeSanguin.valueOf(groupeSanguin.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new com.service_demandes.exception.RequeteInvalideException(
                        "Groupe sanguin inconnu : '" + groupeSanguin
                        + "'. Valeurs acceptées : A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG");
            }
        }

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        EmitterEntry entry = new EmitterEntry(emitter, lieuId, groupeSanguin);

        emitter.onCompletion(() -> retirer(emitter));
        emitter.onTimeout(() -> retirer(emitter));
        emitter.onError(e -> retirer(emitter));

        // Enregistrement + snapshot sous le même verrou pour garantir l'ordre
        synchronized (emitters) {
            emitters.add(entry);

            // Snapshot initial du cache filtré
            List<CachedMessage> snapshot = obtenirCache(lieuId, groupeSanguin);
            try {
                for (CachedMessage cached : snapshot) {
                    emitter.send(SseEmitter.event()
                            .name("niveau")
                            .data(niveauStockVersMap(cached.message(), cached.timestamp())));
                }
            } catch (IOException e) {
                emitters.remove(entry);
                log.debug("Échec d'envoi du snapshot SSE, client retiré");
            }
        }

        return emitter;
    }

    // -------------------------------------------------------------------------
    // REST — lecture du cache (GET /api/v1/stock/niveaux)
    // -------------------------------------------------------------------------

    /**
     * Retourne le contenu actuel du cache.
     *
     * @param lieuId     filtre optionnel (null = tout)
     * @param groupeStr  filtre optionnel sur le groupe sanguin (null = tout)
     * @return liste des niveaux de stock, triée par lieu puis groupe puis composant
     * @throws ServiceIndisponibleException si le cache est vide et le stream est down
     */
    public List<Map<String, Object>> obtenirNiveaux(String lieuId, String groupeStr) {
        // R10 : valider groupeStr AVANT le check de disponibilité du cache.
        // Si la validation vient après, un cache vide + stream down retourne 503
        // pour un paramètre invalide au lieu de 400, masquant l'erreur client.
        if (groupeStr != null && !groupeStr.isBlank()) {
            try {
                com.service_demandes.entity.GroupeSanguin.valueOf(groupeStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new com.service_demandes.exception.RequeteInvalideException(
                        "Groupe sanguin inconnu : '" + groupeStr
                        + "'. Valeurs acceptées : A_POS, A_NEG, B_POS, B_NEG, AB_POS, AB_NEG, O_POS, O_NEG");
            }
        }

        if (cache.isEmpty() && !streamOuvert.get()) {
            throw new ServiceIndisponibleException(
                    "Le service de stock est temporairement indisponible (stream gRPC déconnecté)");
        }

        return cache.values().stream()
                .filter(cached -> lieuId == null || lieuId.isBlank() || lieuId.equals(cached.message().getLieuId()))
                .filter(cached -> groupeStr == null || groupeStr.isBlank()
                        || groupeStr.equalsIgnoreCase(cached.message().getGroupeSanguin().name()))
                .sorted(java.util.Comparator
                        .comparing((CachedMessage c) -> c.message().getLieuId())
                        .thenComparing(c -> c.message().getGroupeSanguin().name())
                        .thenComparing(c -> c.message().getComposant().name()))
                .map(cached -> niveauStockVersMap(cached.message(), cached.timestamp()))
                .toList();
    }

    /** Indique si le cache contient au moins une entrée (stream fonctionnel). */
    public boolean estConnecte() {
        return streamOuvert.get() || !cache.isEmpty();
    }

    // -------------------------------------------------------------------------
    // REST — écriture des seuils (PUT /api/v1/stock/lieux/{lieuId}/seuils)
    // -------------------------------------------------------------------------

    @Override
    public List<Map<String, Object>> mettreAJourSeuils(
            String lieuId,
            List<com.service_demandes.dto.SeuilAlerteRequest> seuils) {

        if (lieuId == null || lieuId.isBlank() || seuils == null || seuils.isEmpty()) {
            throw new com.service_demandes.exception.RequeteInvalideException(
                    "lieuId et au moins un seuil sont obligatoires");
        }

        List<NiveauStockMessage> recalcules =
                grpcClient.mettreAJourSeuils(lieuId, seuils);

        Instant maintenant = Instant.now();
        synchronized (emitters) {
            for (NiveauStockMessage msg : recalcules) {
                cache.put(cle(msg), new CachedMessage(msg, maintenant));
                diffuserAuxClientsInternal(msg, maintenant);
            }
        }

        return recalcules.stream()
                .map(msg -> niveauStockVersMap(msg, maintenant))
                .toList();
    }

    // -------------------------------------------------------------------------
    // Helpers privés
    // -------------------------------------------------------------------------

    private List<CachedMessage> obtenirCache(String lieuId, String groupeSanguin) {
        return cache.values().stream()
                .filter(cached -> lieuId == null || lieuId.isBlank() || lieuId.equals(cached.message().getLieuId()))
                .filter(cached -> groupeSanguin == null || groupeSanguin.isBlank()
                        || groupeSanguin.equalsIgnoreCase(cached.message().getGroupeSanguin().name()))
                .toList();
    }

    private void diffuserAuxClientsInternal(NiveauStockMessage msg, Instant timestamp) {
        // ATTENTION : cette méthode doit être appelée sous synchronized(emitters)
        List<EmitterEntry> mortes = new ArrayList<>();
        for (EmitterEntry entry : emitters) {
            // Appliquer les filtres propres à chaque abonné SSE
            if (entry.lieuId() != null && !entry.lieuId().isBlank()
                    && !entry.lieuId().equals(msg.getLieuId())) {
                continue;
            }
            if (entry.groupeSanguin() != null && !entry.groupeSanguin().isBlank()
                    && !entry.groupeSanguin().equalsIgnoreCase(msg.getGroupeSanguin().name())) {
                continue;
            }
            try {
                entry.emitter().send(SseEmitter.event()
                        .name("niveau")
                        .data(niveauStockVersMap(msg, timestamp)));
            } catch (IOException e) {
                mortes.add(entry);
            }
        }
        emitters.removeAll(mortes);
        if (!mortes.isEmpty()) {
            log.debug("{} client(s) SSE déconnecté(s) retiré(s)", mortes.size());
        }
    }

    private void envoyerKeepalive() {
        List<EmitterEntry> mortes = new ArrayList<>();
        synchronized (emitters) {
            for (EmitterEntry entry : emitters) {
                try {
                    // Un commentaire SSE (ligne commençant par ":") maintient la connexion
                    entry.emitter().send(SseEmitter.event().comment("keepalive"));
                } catch (IOException e) {
                    mortes.add(entry);
                }
            }
            emitters.removeAll(mortes);
        }
    }

    private void retirer(SseEmitter emitter) {
        synchronized (emitters) {
            emitters.removeIf(e -> e.emitter() == emitter);
        }
    }

    private static String cle(NiveauStockMessage msg) {
        return msg.getLieuId() + "|" + msg.getGroupeSanguin().name() + "|" + msg.getComposant().name();
    }

    /**
     * Convertit un {@link NiveauStockMessage} proto en {@code Map<String, Object>}
     * dont les clés correspondent au schéma OpenAPI {@code NiveauStock} :
     * {@code lieuId, lieuNom, groupeSanguin, composant, quantite, seuilAlerte, niveau, timestamp}.
     * <p>
     * Le {@code seuilAlerte} provient directement du proto (champ configuré dans service-don-stock).
     * {@code timestamp} est l'instant de réception du message par ce pont.
     * </p>
     *
     * @param msg       le message proto reçu du stream gRPC
     * @param timestamp l'instant de réception du message (préservé depuis le cache)
     */
    private Map<String, Object> niveauStockVersMap(NiveauStockMessage msg, Instant timestamp) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lieuId",        msg.getLieuId());
        map.put("lieuNom",       msg.getLieuNom());
        map.put("groupeSanguin", msg.getGroupeSanguin().name());
        map.put("composant",     msg.getComposant().name());
        map.put("quantite",      msg.getDisponible());
        map.put("reserve",       msg.getReserve());
        map.put("enTransit",     msg.getEnTransit());
        map.put("enQualification", msg.getEnQualification());
        map.put("seuilAlerte",   msg.getSeuilAlerte());
        map.put("niveau",        msg.getNiveau().name());
        map.put("timestamp",     timestamp.toString());
        return map;
    }
}
