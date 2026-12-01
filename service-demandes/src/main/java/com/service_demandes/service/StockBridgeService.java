package com.service_demandes.service;

import com.service_demandes.client.DonStockGrpcClient;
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
import java.util.Collection;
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
    /** Cache : clé = "lieuId|groupeSanguin|composant", valeur = dernier message reçu avec son horodatage. */
    private final Map<String, NiveauStockMessage> cache = new ConcurrentHashMap<>();

    /**
     * Horodatage de la dernière réception de chaque entrée du cache.
     * Clé identique à {@link #cache}.  Stocké séparément car {@link NiveauStockMessage}
     * ne porte pas de champ timestamp dans le proto.
     */
    private final Map<String, java.time.Instant> cacheTimestamps = new ConcurrentHashMap<>();

    /**
     * Entrée dans le registre SSE : couple (emitter, filtre lieuId optionnel).
     * Conserver le filtre ici permet de l'appliquer lors des diffusions live
     * et pas seulement lors de l'envoi du snapshot initial (#3).
     */
    private record AbonneSse(SseEmitter emitter, String lieuId) {}

    /** Clients SSE actuellement connectés avec leur filtre. */
    private final List<AbonneSse> abonnes = new ArrayList<>();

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
        synchronized (abonnes) {
            abonnes.forEach(a -> a.emitter().complete());
            abonnes.clear();
        }
    }

    // -------------------------------------------------------------------------
    // Stream gRPC
    // -------------------------------------------------------------------------

    private void connecterStream() {
        log.info("Connexion au stream gRPC SuivreNiveauxStock (backoff={}ms)", backoffMs);
        streamOuvert.set(true);
        grpcClient.ouvrirStreamNiveauxStock(
                null,              // pas de filtre → snapshot complet de tous les lieux
                this::surMessage,
                this::surErreurStream);
    }

    private void surMessage(NiveauStockMessage msg) {
        String cle = cle(msg);
        Instant maintenant = Instant.now();
        cache.put(cle, new CachedMessage(msg, maintenant));
        cache.put(cle, msg);
        // Enregistrer l'horodatage de réception du message gRPC.
        // C'est cet instant qui sera émis comme "timestamp" dans REST et SSE,
        // et non Instant.now() au moment de la sérialisation qui remplacerait
        // l'horodatage réel par l'heure de lecture (stale cache issue).
        cacheTimestamps.put(cle, java.time.Instant.now());
        backoffMs = BACKOFF_MIN_MS;   // reset backoff après un message réussi
        diffuserAuxClients(msg, maintenant);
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
     * @param lieuId        filtre optionnel (null = tout)
     * @param groupeSanguin filtre optionnel par groupe sanguin (null = tout)
     * @return l'émetteur SSE à retourner dans le contrôleur
     */
    public SseEmitter souscrire(String lieuId, String groupeSanguin) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        EmitterEntry entry = new EmitterEntry(emitter, lieuId, groupeSanguin);

        synchronized (emitters) {
            emitters.add(entry);
        }

        emitter.onCompletion(() -> retirer(emitter));
        emitter.onTimeout(() -> retirer(emitter));
        emitter.onError(e -> retirer(emitter));

        // Snapshot initial du cache
        List<CachedMessage> snapshot = obtenirCache(lieuId, groupeSanguin);
        try {
            for (CachedMessage cached : snapshot) {
                emitter.send(SseEmitter.event()
                        .name("niveau")
                        .data(niveauStockVersMap(cached.message(), cached.timestamp())));
        AbonneSse abonne = new AbonneSse(emitter, lieuId);

        // Fix #2 : enregistrer l'abonné ET envoyer le snapshot sous le même verrou.
        // Sans ce verrou, une mise à jour live peut arriver entre l'ajout dans abonnes
        // et l'envoi du snapshot, et le client reçoit l'update avant les données
        // initiales, laissant des lignes obsolètes sur le dashboard.
        synchronized (abonnes) {
            abonnes.add(abonne);

            // Snapshot initial du cache (filtré) envoyé sous le verrou
            List<NiveauStockMessage> snapshot = obtenirCache(lieuId);
            try {
                for (NiveauStockMessage msg : snapshot) {
                    emitter.send(SseEmitter.event()
                            .name("niveau")
                            .data(niveauStockVersMap(msg)));
                }
            } catch (IOException e) {
                abonnes.remove(abonne);
                return emitter;
            }
        }

        emitter.onCompletion(() -> retirerAbonne(abonne));
        emitter.onTimeout(() -> retirerAbonne(abonne));
        emitter.onError(e -> retirerAbonne(abonne));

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
    // Helpers privés
    // -------------------------------------------------------------------------

    private List<CachedMessage> obtenirCache(String lieuId, String groupeSanguin) {
        return cache.values().stream()
                .filter(cached -> lieuId == null || lieuId.isBlank() || lieuId.equals(cached.message().getLieuId()))
                .filter(cached -> groupeSanguin == null || groupeSanguin.isBlank()
                        || groupeSanguin.equalsIgnoreCase(cached.message().getGroupeSanguin().name()))
                .toList();
    }

    private void diffuserAuxClients(NiveauStockMessage msg, Instant timestamp) {
        List<EmitterEntry> mortes = new ArrayList<>();
        synchronized (emitters) {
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
    private void diffuserAuxClients(NiveauStockMessage msg) {
        List<AbonneSse> morts = new ArrayList<>();
        // Fix #3 : appliquer le filtre lieuId de chaque abonné lors des diffusions live.
        // Sans ce filtre, un client souscrit avec ?lieuId=X recevait aussi les messages
        // des autres lieux après le snapshot initial.
        synchronized (abonnes) {
            for (AbonneSse abonne : abonnes) {
                if (abonne.lieuId() != null && !abonne.lieuId().isBlank()
                        && !abonne.lieuId().equals(msg.getLieuId())) {
                    continue; // ce message ne concerne pas ce client
                }
                try {
                    abonne.emitter().send(SseEmitter.event()
                            .name("niveau")
                            .data(niveauStockVersMap(msg)));
                } catch (IOException e) {
                    morts.add(abonne);
                }
            }
            abonnes.removeAll(morts);
        }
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
        List<AbonneSse> morts = new ArrayList<>();
        synchronized (abonnes) {
            for (AbonneSse abonne : abonnes) {
                try {
                    abonne.emitter().send(SseEmitter.event().comment("keepalive"));
                } catch (IOException e) {
                    morts.add(abonne);
                }
            }
            abonnes.removeAll(morts);
        }
    }

    private void retirerAbonne(AbonneSse abonne) {
        synchronized (abonnes) {
            abonnes.remove(abonne);
        }
    }

    private static String cle(NiveauStockMessage msg) {
        return msg.getLieuId() + "|" + msg.getGroupeSanguin().name() + "|" + msg.getComposant().name();
    }

    /**
     * Convertit un {@link NiveauStockMessage} proto en {@code Map<String, Object>}
     * dont les clés correspondent au schéma OpenAPI {@code NiveauStock} :
     * {@code lieuId, groupeSanguin, composant, quantite, seuilAlerte, niveau, timestamp}.
     * <p>
     * Le proto ne transporte pas {@code seuilAlerte}. On l'estime à partir du {@code niveau}
     * et du {@code disponible} en utilisant la règle de calcul inverse :
     * <ul>
     *   <li>BAS : disponible ≤ seuil → seuil = max(disponible, 5)</li>
     *   <li>MOYEN : disponible ≤ 2×seuil → seuil = disponible / 2</li>
     *   <li>HAUT : disponible > 2×seuil → seuil = disponible / 3</li>
     * </ul>
     * Cette estimation permet au frontend d'afficher une jauge cohérente.
     * L'ajout du seuil réel au proto {@code NiveauStockMessage} est une évolution future.
     * {@code timestamp} est l'instant de réception du message par ce pont.
     * </p>
     *
     * @param msg       le message proto reçu du stream gRPC
     * @param timestamp l'instant de réception du message (préservé depuis le cache)
     */
    private Map<String, Object> niveauStockVersMap(NiveauStockMessage msg, Instant timestamp) {
        // Estimation du seuil d'alerte basée sur le niveau et la quantité disponible
        int disponible = msg.getDisponible();
        int seuilEstime;
        switch (msg.getNiveau()) {
            case BAS:
                // Si BAS : disponible ≤ seuil, donc seuil >= disponible
                seuilEstime = Math.max(disponible, 5); // minimum 5 pour cohérence
                break;
            case MOYEN:
                // Si MOYEN : seuil < disponible ≤ 2×seuil, donc seuil ≈ disponible/2
                seuilEstime = Math.max(disponible / 2, 5);
                break;
            case HAUT:
            default:
                // Si HAUT : disponible > 2×seuil, donc seuil ≈ disponible/3
                seuilEstime = Math.max(disponible / 3, 5);
                break;
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lieuId",        msg.getLieuId());
        map.put("lieuNom",       msg.getLieuNom());
        map.put("groupeSanguin", msg.getGroupeSanguin().name());
        map.put("composant",     msg.getComposant().name());
        map.put("quantite",      disponible);
        map.put("seuilAlerte",   seuilEstime);
        map.put("seuilAlerteEstime", true);  // Indique que seuilAlerte est une estimation, pas la valeur réelle
        map.put("niveau",        msg.getNiveau().name());
        map.put("timestamp",     timestamp.toString());
        return map;
    private Map<String, Object> niveauStockVersMap(NiveauStockMessage msg) {
        // Les champs obligatoires du schéma NiveauStock (contrat OpenAPI) sont :
        // lieuId, groupeSanguin, composant, quantite, seuilAlerte, niveau, timestamp.
        // "disponible" n'est pas dans le schéma ; on utilise "quantite" à la place.
        // Le timestamp est celui de la réception du message gRPC, pas Instant.now() :
        // un cache vieux de plusieurs secondes ne doit pas être présenté comme "frais".
        String cle = cle(msg);
        java.time.Instant ts = cacheTimestamps.getOrDefault(cle, java.time.Instant.now());
        return Map.of(
                "lieuId",        msg.getLieuId(),
                "groupeSanguin", msg.getGroupeSanguin().name(),
                "composant",     msg.getComposant().name(),
                "quantite",      msg.getDisponible(),
                "seuilAlerte",   msg.getSeuilAlerte(),
                "niveau",        msg.getNiveau().name(),
                "timestamp",     ts.toString()
        );
    }
}
