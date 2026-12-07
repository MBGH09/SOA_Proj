# Testing the frontend against the live Gateway

Every screen of the app has a live path through the Gateway: the backend now
exposes eligibility, centres and slots, appointments, visits and reception,
deferrals, certificates, requests, appeals and stock (levels *and* thresholds).
There is no demo fallback any more — when a call fails, the screen shows its
error state and the message the Gateway returned.

This page is the manual test script: the endpoint table, how to start the
stack, the accounts, and a walk through the seven demo scenarios D1–D7.

## 1. What is live

Verified against the controllers (`service-donneurs`, `service-demandes`,
`service-don-stock`), not only the Gateway routes.

| Call | Role | Used by |
|---|---|---|
| `POST /api/v1/auth/login` | public | `/login` |
| `POST /api/v1/donneurs` | public | `/donor/register` |
| `GET /api/v1/donneurs` (`groupeSanguin`, `ville`, `cin`, page/size) | donor self, `STAFF_CENTRE`, `ADMIN` | donor id at login, staff CIN lookup |
| `GET /api/v1/donneurs/{id}` | owner, `STAFF_CENTRE`, `ADMIN` | donor profile |
| `PUT` / `DELETE /api/v1/donneurs/{id}` | owner, `ADMIN` | profile maintenance |
| `GET /api/v1/donneurs/{id}/eligibilite` | owner, `STAFF_CENTRE`, `ADMIN` | `/donor/eligibility` (R1–R4) |
| `GET /api/v1/centres`, `/centres/{id}`, `/centres/{id}/creneaux` | public | booking, staff day |
| `GET` / `POST /api/v1/creneaux`, `DELETE /api/v1/creneaux/{id}` | `STAFF_CENTRE`, `ADMIN` | C5 open slots (R21/R22) |
| `GET /api/v1/rendez-vous` (`donneurId`, `centreId`, `date`, `statut`) | owner, `STAFF_CENTRE`, `ADMIN` | `/donor/appointments`, C1 |
| `POST /api/v1/rendez-vous` | owner | booking (R21–R23) |
| `PATCH /api/v1/rendez-vous/{id}`, `PUT /{id}/annuler`, `DELETE /{id}` | owner, `STAFF_CENTRE`, `ADMIN` | reschedule, cancel |
| `POST /api/v1/rendez-vous/{id}/absence` | `STAFF_CENTRE`, `ADMIN` | C1 “no-show” |
| `GET /api/v1/dons` (`donneurId`, `centreId`, `date`, `etape`) | owner, `STAFF_CENTRE`, `ADMIN` | certificate list, C1 board |
| `POST /api/v1/dons` | `STAFF_CENTRE`, `ADMIN` | walk-in reception |
| `POST /api/v1/dons/{id}/reception` | `STAFF_CENTRE`, `ADMIN` | C2 reception (R6) |
| `POST /api/v1/dons/{id}/entretien` | `STAFF_CENTRE`, `ADMIN` | C3 interview (R7) |
| `POST /api/v1/dons/{id}/prelevement` | `STAFF_CENTRE`, `ADMIN` | C3 collection (R8) |
| `POST /api/v1/dons/{id}/repos` | `STAFF_CENTRE`, `ADMIN` | C4 rest (R9) |
| `GET /api/v1/dons/{id}/etapes`, `GET /api/v1/dons/{id}` | owner, `STAFF_CENTRE`, `ADMIN` | visit timeline |
| `GET /api/v1/dons/{id}/certificat` (JSON, `Accept: application/pdf` for the PDF) | owner, `STAFF_CENTRE`, `ADMIN` | `/donor/certificates` (R24–R27) |
| `GET /api/v1/certificats/{numero}` | public | certificate verification |
| `GET` / `POST /api/v1/donneurs/{id}/ajournements`, `DELETE /{ajournementId}` | `STAFF_CENTRE`, `ADMIN` | deferrals (R4) |
| `POST /api/v1/demandes` | `HOPITAL`, `ADMIN` | `/hospital/requests/new` (R11–R19) |
| `GET /api/v1/demandes` (`statut`, `hopitalId`) | `HOPITAL` (own hospital only), `ADMIN` | `/hospital/requests` |
| `GET /api/v1/demandes/{id}` | `HOPITAL` (own hospital only), `ADMIN` | request detail |
| `PATCH /api/v1/demandes/{id}` | `HOPITAL`, `ADMIN` | cancel / correct the counter |
| `POST` / `GET /api/v1/demandes/{id}/compensations` | `HOPITAL` (own hospital only), `ADMIN` | family certificate (R26) |
| `GET /api/v1/appels` (`statut`), `GET /api/v1/appels/{id}` | public | `/donor/appeals`, `/hospital/appeals` |
| `POST /api/v1/appels` | `HOPITAL`, `ADMIN` | open an appeal |
| `PATCH /api/v1/appels/{id}` | `HOPITAL`, `ADMIN` | close an appeal |
| `GET /api/v1/stock/niveaux` (`lieuId`, `groupeSanguin`) | `HOPITAL`, `STAFF_CENTRE`, `ADMIN` | `/hospital/stock`, `/admin/stock`, `/admin/thresholds` |
| `PUT /api/v1/stock/lieux/{lieuId}/seuils` | `ADMIN` | `/admin/thresholds` save |

The stock dashboard subscribes to `GET /api/v1/stock/niveaux/flux` with the
bearer token in the HTTP `Authorization` header. If the stream disconnects, it
polls `GET /api/v1/stock/niveaux` every five seconds while retrying the stream.
The donor area does not expose a stock route because `DONOR` is not authorized.

Two id mappings matter for the demo:

- `HOSPITAL_ID` must be a Don & Stock **place id**, not `HOP-SFX-01`. The
  default is `lieu-chu-hbs` (CHU Habib Bourguiba Sfax); the Demandes service
  forwards it to `VerifierEtReserver`.
- `CENTRES_STOCK_MAPPING` maps Donneurs centre ids to those places
  (`3:lieu-chu-hbs` for CHU Habib Bourguiba). Without it a collection is kept
  `A_SYNCHRONISER` and its certificate `A_EMETTRE`.

The app decides live vs fixtures per feature, not with one global switch:

```
USE_MOCKS=false LIVE_FEATURES=donors,appointments,visits,deferrals,certificates,requests,appeals,stock
```

That full list is the default of `LIVE_FEATURES`; a feature removed from it
falls back to the local fixtures (useful to isolate a service). Two role limits
to remember:

- stock is readable by every signed-in role (donors included, read-only);
  only `ADMIN` writes thresholds.
- appeals are readable by everyone, but opening and closing them needs
  `HOPITAL` or `ADMIN`.

## 2. Start the stack

### A. Docker + PostgreSQL (the supported path)

From `D:\Study\p\SOA_Proj`:

```powershell
Copy-Item .env.example .env
docker compose up -d --build
docker compose ps
Invoke-RestMethod http://localhost:8080/actuator/health
```

The `.env.example` values are enough for a local demo: the four demo passwords
are `change-me` and `JWT_SECRET` is long enough for the Gateway. If you change a
`DEMO_*_PASSWORD`, use the new value on the login page. These passwords cover
the four demo accounts only; a donor registered from the app signs in with its
CIN and the password it chose (stored as a BCrypt hash by `service-donneurs`).

The stock levels come from the gRPC stream of `service-don-stock`; the images
must be rebuilt after a pull (`--build`).

### B. No PostgreSQL: H2 in-memory (local development only)

`service-donneurs` and `service-demandes` ship H2 for their tests. The same
in-memory database can serve `spring-boot:run` through the test classpath, with
no pom change and no PostgreSQL. Use three terminals; environment variables are
set per terminal.

**Terminal 1 — Donneurs (H2):**

```powershell
cd D:\Study\p\SOA_Proj\service-donneurs
$env:SPRING_DATASOURCE_URL='jdbc:h2:mem:donneurs;MODE=PostgreSQL;DB_CLOSE_DELAY=-1'
$env:SPRING_DATASOURCE_USERNAME='sa'
$env:SPRING_DATASOURCE_PASSWORD=''
$env:SPRING_DATASOURCE_DRIVER_CLASS_NAME='org.h2.Driver'
$env:SPRING_JPA_HIBERNATE_DDL_AUTO='create-drop'
$env:SPRING_FLYWAY_ENABLED='false'
mvn spring-boot:run -Dspring-boot.run.useTestClasspath=true
```

**Terminal 2 — Demandes (H2):**

```powershell
cd D:\Study\p\SOA_Proj\service-demandes
$env:SPRING_DATASOURCE_URL='jdbc:h2:mem:demandes;MODE=PostgreSQL;DB_CLOSE_DELAY=-1'
$env:SPRING_DATASOURCE_USERNAME='sa'
$env:SPRING_DATASOURCE_PASSWORD=''
$env:SPRING_DATASOURCE_DRIVER_CLASS_NAME='org.h2.Driver'
$env:SPRING_JPA_HIBERNATE_DDL_AUTO='create-drop'
$env:SPRING_FLYWAY_ENABLED='false'
mvn spring-boot:run -Dspring-boot.run.useTestClasspath=true
```

**Terminal 3 — Gateway (no database):**

```powershell
cd D:\Study\p\SOA_Proj\gateway
$env:DONNEURS_URL='http://localhost:8081'
$env:DEMANDES_URL='http://localhost:8082'
$env:JWT_SECRET='local-demo-secret-please-change-32chars'
$env:DEMO_DONOR_PASSWORD='change-me'
$env:DEMO_STAFF_PASSWORD='change-me'
$env:DEMO_HOPITAL_PASSWORD='change-me'
$env:DEMO_ADMIN_PASSWORD='change-me'
$env:CORS_ALLOWED_ORIGINS='http://localhost:3000'
mvn spring-boot:run
```

Then run the frontend exactly as in section 3. No `service-don-stock` is needed
for the request and visit flows: a new request stays `EN_ATTENTE` (202) and the
stock screens show their error state while its cache is empty.

Caveats: data disappears when a service stops; H2 is a test dependency, so do
not use this for the Docker demo or the defense.

### Smoke test

```powershell
$login = Invoke-RestMethod -Method Post `
  -Uri http://localhost:8080/api/v1/auth/login `
  -ContentType application/json `
  -Body '{"username":"hopital","password":"change-me"}'

$headers = @{ Authorization = "Bearer $($login.token)" }
Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/demandes' -Headers $headers
Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/appels' -Headers $headers
Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/stock/niveaux' -Headers $headers
```

## 3. Run the frontend

The build is live by default (`USE_MOCKS=false`, full `LIVE_FEATURES`), so only
the platform address changes:

```powershell
cd D:\Study\p\SOA_Proj\frontend
flutter pub get

# Web demo (CORS allows :3000)
flutter run -d chrome --web-port=3000

# Android emulator: the app defaults to http://10.0.2.2:8080
flutter run -d emulator-5554

# Physical phone on the same Wi-Fi (replace with the host's address)
flutter run -d <device-id> --dart-define=API_BASE_URL=http://192.168.1.20:8080
```

`--web-port=3000` is required for the browser: the Gateway's default CORS
origin is `http://localhost:3000`. `HOSPITAL_ID` already defaults to
`lieu-chu-hbs`, so the hospital token and the request payload agree; override it
only when the `.env` maps another place. Add `--dart-define=USE_MOCKS=true` to
run the offline fixtures instead.

### 3.1 Android emulator

- Start the Docker stack first (`docker compose up -d --build`) and check
  `http://localhost:8080/actuator/health` on the host.
- The emulator is a separate device: `localhost` is the phone itself, and
  `10.0.2.2` is the host. `AppConfig.apiBaseUrl` picks `10.0.2.2:8080` on
  Android automatically.
- The main manifest has the `INTERNET` permission and
  `android:usesCleartextTraffic="true"`; without the second one Android 9+
  refuses plain `http://` and every screen shows its 503/504 error state.
- Android Studio: open the `frontend` folder, pick a running emulator (Device
  Manager → any API 34 image), press Run. Terminal equivalent:
  `flutter devices` then `flutter run -d emulator-5554`.
- Sign in with `donor`, `staff`, `hopital` or `admin` and `change-me` (the
  `.env.example` password) once the stack is up. A donor you registered in the
  app signs in with its 8-digit CIN as username and the password chosen at
  sign-up — not with `change-me`.

In this mode `/login` is the only entry point. The JWT `role` claim chooses the
area, and a signed-in role may only open its own branch (admin keeps the full
demo). The role switcher is replaced by **Sign out**.

## 4. Accounts

| Username | Password (`.env.example`) | Lands on | Live screens |
|---|---|---|---|
| `donor` | `change-me` | `/donor/appeals` | registration, eligibility (R1–R4), booking, visits, certificates, deferrals |
| `staff` | `change-me` | `/centre/today` | visits board, reception, interview, collection, rest, CIN lookup, slots |
| `hopital` | `change-me` | `/hospital/requests` | requests, compensation list, appeals, stock |
| `admin` | `change-me` | `/admin/thresholds` | stock levels and **threshold save** |
| 8-digit CIN | chosen at sign-up | `/donor/appeals` | a registered donor (own password, verified by Donneurs): eligibility and booking; stock is not available to donors |

## 5. Demo scenarios D1–D7

### D1 — Donor registers, books, the four steps, certificate, stock rises

1. Sign in as `donor`, open **Register** (`/donor/register`): unique 8-digit
   CIN, date of birth between 18 and 70, at least 50 kg, and a password of 8+
   characters. Live registration signs you out and returns to `/login` with the
   CIN filled in; sign in again with that CIN and the password you chose to act
   as the new donor.
2. **Book** (`/donor/book`): pick a centre and a slot in the next seven days.
   The booking sends `canal = EN_LIGNE` and appears under `/donor/appointments`.
3. Sign in as `staff`; open **Today** (`/centre/today`). The booked donor is in
   the agenda. Walk through **Reception → Interview → Collection → Rest**; the
   card only offers the next step (R6), collection refuses anything but 450 ml
   (R8), and the visit ends after `REPOS_MIN_MINUTES` of rest (R9, 15 minutes by
   default; set `REPOS_MIN_MINUTES=1` in `.env` and recreate `service-donneurs`
   for a short rehearsal).
4. Back as `donor`, open **Certificates** (`/donor/certificates`): the finished
   visit shows its certificate; the PDF downloads from
   `GET /dons/{id}/certificat`.
5. Watch the stock board (as `staff`): the level rises once the pouch is
   qualified (`en_qualification` moves to `disponible` after
   `DELAI_QUALIFICATION_SEC`).

### D2 — A 48 kg donor refused, a donor with a recent tattoo deferred

1. As `donor`, register a donor of 48 kg: eligibility answers `NON_ELIGIBLE`
   with the weight reason (R3).
2. Register a donor whose CIN has an active deferral, or add one from the
   staff area (`POST /donneurs/{id}/ajournements`): eligibility answers
   `AJOURNE_TEMPORAIREMENT` until `dateFin` (R4).

### D3 — Hospital with a bank: 3 pouches, local reservation, 201

1. Sign in as `hopital`, **New request**: group, component, reason, urgency,
   quantity 3, and 2–3 family donors (R17).
2. A centre with a blood bank (`CHU Habib Bourguiba`, `CHU Hedi Chaker`) uses
   its local stock first (R13); the request answers 201 `SATISFAITE` and the
   stock of that place drops by 3.

### D4 — Clinic without a bank: central order, 202, delivery, `SATISFAITE`

1. Request at a place typed `CLINIQUE_SANS_STOCK`: it always goes to the central
   system (R12). The answer is 202 and the request stays
   `APPROVISIONNEMENT_EN_COURS`.
2. The central supply tries the regional CRTS first, then the CNTS (R14); once
   the delivery is confirmed the request becomes `SATISFAITE`.

### D5 — Nobody has the blood: `EN_PENURIE`, public appeal, a donor books

1. Request a group/component the stock has nowhere: the request is
   `EN_PENURIE`, answer 202, and a public appeal opens (R16).
2. As `donor`, **Appeals** (`/donor/appeals`) lists the new appeal; booking from
   it fills the slot (R21).
3. As `hopital`, **Appeals** (`/hospital/appeals`) can open a manual appeal and
   close the automatic one.

### D6 — Failures (resilience)

Run `scripts/demo-resilience.ps1` (Windows) or `scripts/demo-resilience.sh`:

1. **Don & Stock stopped**: a new request stays `EN_ATTENTE`, answers 202, the
   breaker opens and the reconciliation job retries.
2. **CNTS slow**: recreate `service-cnts` with `CNTS_LATENCY_MS=5000` and watch
   the retries in its logs (`SOAP_TIMEOUT_MS`, 3 retries with backoff).
3. **Same call twice**: the gRPC `VerifierEtReserver` returns the same effect
   for the same `demande_id` (R18).
4. **CNTS down at the end of a visit**: the donation is `A_SYNCHRONISER` or the
   certificate `A_EMETTRE`; the retry job finishes it once CNTS is back.

### D7 — A family certificate number counted once

1. As `hopital`, open a request that asked for family donors and add a
   certificate number (`POST /demandes/{id}/compensations`). The service checks
   the number with `GET /certificats/{numero}` first.
2. Add the same number again: 409 (R26). A number on another request is refused
   too.

## 6. If a call fails

| Symptom | Usual cause |
|---|---|
| Browser CORS error | app not on port 3000, or `CORS_ALLOWED_ORIGINS` changed |
| 401 on every call after login | `JWT_SECRET` empty/too short, Gateway restarted, or token expired (1 h) |
| 403 on `POST /demandes` | signed in as `donor`/`staff`, not `hopital`/`admin` |
| 403 on `PUT /stock/lieux/{id}/seuils` | signed in as `donor`/`staff`/`hopital`; only `admin` writes thresholds |
| 404 `STOCK_SITE_NOT_FOUND` | the place published no level; a real answer, shown as-is |
| 503 on `/stock/niveaux` | `service-don-stock` down or its gRPC stream has no snapshot yet |
| Gateway container restarts | `.env` missing `POSTGRES_USER`/`POSTGRES_PASSWORD`/`JWT_SECRET` |

### Limitation of this environment

The Docker daemon is not available in the environment this branch was built in
(`npipe:////./pipe/dockerDesktopLinuxEngine` unreachable), so the live D1–D7
run could not be executed here. The backend suites (`gateway`,
`service-donneurs`, `service-demandes`, `service-don-stock`) and the frontend
`flutter analyze` / `flutter test` all pass; D1–D7 must be replayed once Docker
is available.
