# API Gateway — projet SOA de gestion des dons de sang

Passerelle réactive (Spring Cloud Gateway, WebFlux) placée devant les
microservices. Elle route les requêtes `/api/v1/**`, applique la politique
CORS, ajoute un identifiant de requête, gère les timeouts, vérifie les jetons
JWT, applique les règles de rôle et limite le débit par adresse IP.

- Java 17, Spring Boot 3.3.13, Spring Cloud 2023.0.6, Spring Security 6.3.10.
- Port par défaut : `8090`, surchargeable via `SERVER_PORT` (le
  `docker-compose.yml` de Student 7 utilise `SERVER_PORT=8080`).
- Les rapports détaillés par étape sont dans `RAPPORT_S2-02.md` à
  `RAPPORT_S2-11.md`.

## Prérequis (S2-11)

| Outil | Version vérifiée | Usage |
| --- | --- | --- |
| JDK | 17 (`C:\Program Files\Java\jdk-17`) | Compilation et exécution |
| Maven | 3.9.x | `mvn clean verify`, `mvn spring-boot:run` |
| Docker (optionnel) | client 29.8.2, Compose v5.5.1 | Construction de l'image et Compose |
| `curl.exe` | Fourni avec Windows 10/11 | Appels API des exemples ci-dessous |

Tous les réglages sensibles et de déploiement sont lus depuis des variables
d'environnement (`application.yml`). Le fichier `.env.example` à la racine sert
de modèle : copiez-le vers `.env`, puis remplacez les valeurs d'exemple.
**Aucun secret réel n'est committé.**

## Démarrage

```powershell
$env:JWT_SECRET = "un-secret-de-32-caracteres-au-moins"
$env:DEMO_DONOR_PASSWORD = "..."
$env:DEMO_STAFF_PASSWORD = "..."
$env:DEMO_HOPITAL_PASSWORD = "..."
$env:DEMO_ADMIN_PASSWORD = "..."
# Facultatif : $env:SERVER_PORT = "8080"
mvn spring-boot:run
```

Sans microservices démarrés, les routes répondent `503` ou `504` ; la santé
`/actuator/health` reste disponible (voir la démo de panne plus bas).

### Conteneur Docker (S2-11)

Le `Dockerfile` est dérivé du modèle de Student 7. Le contexte de build est la
**racine du dépôt** (le Dockerfile référence `gateway/pom.xml` et `gateway/src`).

1. Créer le fichier de configuration local à partir du modèle. Après un nouveau
   clone, `.env` n'existe pas encore :

   ```powershell
   Copy-Item .env.example .env
   ```

2. Remplacer les valeurs d'exemple de `.env` par des valeurs locales. Le
   Gateway refuse de démarrer sans `JWT_SECRET` (au moins 32 caractères) ni
   sans les quatre `DEMO_*_PASSWORD` (`SecurityConfiguration` et
   `DemoUserService`). `.env` est ignoré par Git ; ne jamais y placer un secret
   réel ou de production.

3. Construire l'image, puis démarrer le conteneur en lui passant explicitement
   le fichier `.env` :

   ```powershell
   docker build -f gateway/Dockerfile -t soa-gateway:s2-11 .
   docker run --rm -p 8090:8090 --env-file .env soa-gateway:s2-11
   ```

Avec le `docker-compose.yml` de Student 7, le gateway est lancé avec
`SERVER_PORT=8080` et expose le port `8080`. Le build Docker n'a pas pu être
exécuté ici : le client est installé mais le démon Docker n'est pas démarré
(voir `RAPPORT_S2-11.md`).

Le modèle de Compose ne fournit que `SERVER_PORT` : avant un
`docker compose up`, ajoutez `JWT_SECRET` (≥ 32 caractères, exigé au démarrage),
les quatre `DEMO_*_PASSWORD`, ainsi que `DONNEURS_URL=http://service-donneurs:8081`
et `DEMANDES_URL=http://service-demandes:8082`. Sans ces deux URL, les défauts
`localhost:8081`/`8082` désigneraient le conteneur du Gateway lui-même.

## Configuration

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `SERVER_PORT` | `8090` | Port d'écoute du Gateway (`8080` dans le Compose Student 7) |
| `DONNEURS_URL` | `http://localhost:8081` | Cible du service Donneurs |
| `DEMANDES_URL` | `http://localhost:8082` | Cible du service Demandes |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Origines autorisées (séparées par des virgules) |
| `GATEWAY_CONNECT_TIMEOUT_MS` | `2000` | Timeout de connexion HTTP |
| `GATEWAY_RESPONSE_TIMEOUT_MS` | `10000` | Timeout de réponse HTTP (hors flux SSE) |
| `JWT_SECRET` | — (obligatoire) | Secret HMAC HS256, au moins 32 caractères |
| `DEMO_*_USERNAME` | `donor`, `staff`, `hopital`, `admin` | Identifiants des quatre comptes de démonstration |
| `DEMO_*_PASSWORD` | — (obligatoires) | Mots de passe des quatre comptes ; un mot de passe vide bloque le démarrage |
| `RATE_LIMIT_ENABLED` | `true` | Active la limitation de débit |
| `RATE_LIMIT_PER_MIN` | `120` | Requêtes autorisées par IP et par minute |

## Routes

Le tableau ci-dessous reprend **les 10 définitions de routes** présentes dans
`src/main/resources/application.yml` (section `spring.cloud.gateway.routes`).
Il décrit la configuration du Gateway, pas le comportement observé des
microservices : la vérification contre les vrais services (Docker Compose)
reste à faire.

| `id` | Prédicat `Path` | Cible (variable, défaut) | `order` | Particularités | À confirmer avec les vrais services |
| --- | --- | --- | --- | --- | --- |
| `donneurs-centres-creneaux` | `/api/v1/centres/{id}/creneaux` | Donneurs — `DONNEURS_URL`, `http://localhost:8081` | `-1` | Déclarée avant `/api/v1/centres/**` et traitée en premier ; `{id}` est un segment du prédicat, le chemin est transmis inchangé | Méthodes acceptées et endpoint réel des créneaux |
| `donneurs-centres` | `/api/v1/centres/**` | Donneurs — `DONNEURS_URL`, `http://localhost:8081` | défaut | Reprend les sous-chemins de `/api/v1/centres` non couverts par la route des créneaux | Endpoints et méthodes réellement exposés sous `/api/v1/centres` |
| `donneurs-donneurs` | `/api/v1/donneurs/**` | Donneurs — `DONNEURS_URL`, `http://localhost:8081` | défaut | — | Endpoints et méthodes réellement exposés sous `/api/v1/donneurs` |
| `donneurs-rendez-vous` | `/api/v1/rendez-vous/**` | Donneurs — `DONNEURS_URL`, `http://localhost:8081` | défaut | — | Endpoints et méthodes réellement exposés sous `/api/v1/rendez-vous` |
| `donneurs-dons` | `/api/v1/dons/**` | Donneurs — `DONNEURS_URL`, `http://localhost:8081` | défaut | — | Endpoints et méthodes réellement exposés sous `/api/v1/dons` |
| `donneurs-certificats` | `/api/v1/certificats/**` | Donneurs — `DONNEURS_URL`, `http://localhost:8081` | défaut | — | Endpoints et méthodes réellement exposés sous `/api/v1/certificats` |
| `demandes-demandes` | `/api/v1/demandes/**` | Demandes — `DEMANDES_URL`, `http://localhost:8082` | défaut | — | Endpoints et méthodes réellement exposés sous `/api/v1/demandes` |
| `demandes-appels` | `/api/v1/appels/**` | Demandes — `DEMANDES_URL`, `http://localhost:8082` | défaut | — | Endpoints et méthodes réellement exposés sous `/api/v1/appels` |
| `demandes-stock-flux` | `/api/v1/stock/niveaux/flux` | Demandes — `DEMANDES_URL`, `http://localhost:8082` | `-1` | Flux SSE : `metadata.response-timeout: -1` (aucun timeout de réponse) ; route plus spécifique que `/api/v1/stock/**` | Format réel des événements SSE, fréquence d'émission et `Content-Type` du service |
| `demandes-stock` | `/api/v1/stock/**` | Demandes — `DEMANDES_URL`, `http://localhost:8082` | défaut | Route générale du stock ; ne s'applique pas au flux SSE, traité par la route précédente | Endpoints et méthodes réellement exposés sous `/api/v1/stock` |

Précisions vérifiables dans le fichier de configuration :

- **Aucun filtre de réécriture** (`StripPrefix`, `RewritePath`) n'est
  configuré : les chemins sont transmis tels quels. Les tests de routage
  S2-02 et S2-10 le vérifient côté Gateway.
- **Priorité** : `order: -1` place `donneurs-centres-creneaux` et
  `demandes-stock-flux` avant les routes génériques correspondantes. À `order`
  égal (valeur par défaut), l'ordre de déclaration du fichier est conservé.
- **Méthodes HTTP et endpoints métier** : `application.yml` ne contient que
  des prédicats `Path`. Aucune méthode ni aucun endpoint métier n'est déduit
  ici. Les règles d'accès (routes publiques, 401, 403) sont définies dans
  `SecurityConfiguration.java` et couvertes par les tests S2-08.
- Ces routes sont simulées avec WireMock dans les tests S2-10 ; elles n'ont
  pas été validées contre les microservices réels, absents du dépôt.

## Limitation de débit (S2-09)

Le filtre est inséré dans la chaîne Spring Security, après le traitement CORS
et avant l'authentification. Il s'applique donc aussi à `/api/v1/auth/login` et
aux requêtes anonymes.

- **Clé** : adresse distante de la connexion (socket). L'en-tête
  `X-Forwarded-For` n'est **pas** utilisé : il est fourni par le client et
  falsifiable tant qu'aucun proxy de confiance n'est configuré.
- **Fenêtre fixe** de 60 secondes. Au-delà de `RATE_LIMIT_PER_MIN` requêtes dans
  la fenêtre, la réponse est un **429** JSON :
  `timestamp`, `status`, `error`, `message`, `path`, `requestId`, avec
  `Retry-After` (secondes restantes), `X-Request-Id` et les en-têtes CORS.
- **Exclusions** : `/actuator/health` et ses sous-routes, exactement
  `/api/v1/stock/niveaux/flux` (flux SSE, jamais compté ni transformé), et les
  preflights `OPTIONS`.
- Une fois le quota épuisé, le 429 est produit **avant** l'authentification :
  il peut donc précéder un 401 ou un 403. C'est le comportement attendu d'une
  protection d'entrée.

### Limites d'un compteur en mémoire

> **La limite est locale à chaque instance du Gateway. Elle n'est pas partagée
> entre plusieurs instances.** Avec N instances derrière un répartiteur de
> charge, un client peut consommer jusqu'à N × `RATE_LIMIT_PER_MIN` requêtes
> par minute, et un redémarrage remet tous les compteurs à zéro.

Autres limites assumées :

- **Fenêtre fixe** : autour d'une frontière de minute, un client peut envoyer
  jusqu'à deux fois la limite en peu de temps.
- **NAT / proxy** : tous les clients derrière une même adresse IP publique
  partagent un seul quota.
- **Mémoire** : les fenêtres expirées sont purgées lorsque la carte dépasse
  10 000 clés, mais un afflux d'IP distinctes dans une même minute peut
  dépasser temporairement ce seuil.
- **Portée** : ce mécanisme protège l'entrée contre des rafales ou des boucles
  simples ; il ne remplace ni une authentification, ni un quota métier par
  utilisateur, ni une protection distribuée (Redis, API management).

## Tests

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
mvn -B -ntp clean verify
mvn -B -ntp test -Dtest="GatewayWireMock*"
```

Résultats exécutés sur cette branche :

| Commande | Tests | Échecs / erreurs / ignorés | Sortie |
| --- | --- | --- | --- |
| `mvn -B -ntp clean verify` | **182** | 0 / 0 / 0 | `BUILD SUCCESS`, code `0` |
| `mvn -B -ntp test -Dtest="GatewayWireMock*"` | **19** | 0 / 0 / 0 | `BUILD SUCCESS`, code `0` |

Les 159 tests antérieurs (S2-02 à S2-09) sont conservés ; les 19 tests WireMock
couvrent les 10 routes, CORS, 401/403/200, 503, 504, `X-Request-Id` et le flux
SSE. Les tests du correctif `RequestIdFilter` vérifient aussi la propagation par
le Reactor Context, la concurrence et la non-fuite du MDC.

La limitation est désactivée dans `src/test/resources/application.properties`
pour ne pas modifier les suites S2-02 à S2-08 ; les tests S2-09 l'activent
explicitement avec une limite basse. Les tests unitaires du compteur utilisent
une horloge contrôlée et n'attendent jamais 60 secondes.

## Utilisation de l'API (S2-11)

Un token est obtenu auprès du Gateway, puis envoyé en `Bearer` sur une route
proxifiée. Exemple avec le port local par défaut :

```powershell
$GATEWAY = "http://localhost:8090"
$json = '{"username":"staff","password":"<mot-de-passe-staff>"}'
$TOKEN = ($json | curl.exe -s -X POST "$GATEWAY/api/v1/auth/login" `
  -H "Content-Type: application/json" -d "@-" | ConvertFrom-Json).token
curl.exe -H "Authorization: Bearer $TOKEN" "$GATEWAY/api/v1/rendez-vous"
```

Sous Windows PowerShell 5.1, `curl` est un alias de `Invoke-WebRequest` :
utilisez explicitement `curl.exe`. Le JSON est envoyé par l'entrée standard
(`-d "@-"`) pour éviter la perte des guillemets dans les arguments natifs de
PowerShell 5.1. Variante PowerShell native, sans `curl.exe` ni `jq` :

```powershell
$GATEWAY = "http://localhost:8090"
$body = @{ username = "staff"; password = "<mot-de-passe-staff>" } | ConvertTo-Json -Compress
$login = Invoke-RestMethod -Method Post -Uri "$GATEWAY/api/v1/auth/login" `
  -ContentType "application/json" -Body $body
$headers = @{ Authorization = "Bearer $($login.token)" }
Invoke-RestMethod -Method Get -Uri "$GATEWAY/api/v1/rendez-vous" -Headers $headers
```

Les quatre comptes de démonstration (`donor`, `staff`, `hopital`, `admin`) sont
configurés par `DEMO_*_USERNAME` / `DEMO_*_PASSWORD` (modèle dans
`.env.example`) ; aucun mot de passe n'a de valeur par défaut : le Gateway
refuse de démarrer si l'un est vide. Sous le quota S2-09, une requête sans token
répond `401`, un rôle insuffisant répond `403`.

Pour Student 7 : exposer le token dans une variable Postman **`{{token}}`**
et l'utiliser comme `Authorization: Bearer {{token}}`. Les rôles et la matrice
d'accès sont détaillés dans `RAPPORT_S2-08.md` et dans le rapport final
`RAPPORT_S2-11.md`.

## Démo de panne : 503 JSON propre (S2-11)

Sans microservice démarré (ou après l'arrêt d'un service), le Gateway répond un
JSON structuré plutôt qu'une page HTML :

```powershell
curl.exe -i http://localhost:8090/api/v1/centres
# HTTP/1.1 503 Service Unavailable
# {"timestamp":"...","status":503,"error":"Service Unavailable",
#  "message":"...","path":"/api/v1/centres","requestId":"..."}
```

Ce comportement est couvert automatiquement par
`GatewayWireMockBackendDownIntegrationTest` (arrêt réel du backend WireMock,
puis redémarrage sur le même port avec retour à `200`). La démo contre les vrais
services reste à faire : `docker-compose.yml` est vide dans cette branche.
