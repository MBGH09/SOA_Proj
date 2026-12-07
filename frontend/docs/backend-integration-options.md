# Backend integration — Option A and Option B

**What `develop` actually exposes, and two ways to connect the Flutter app**

Prepared 30 November 2026 · Branch inspected: `develop` (`0bbab7e`) · Frontend: `feature/Frontend` (`1a96fb8`)

> Scope: Option A changes only `frontend/`. Option B requires backend edits (branch merges, path and payload alignment) before the frontend can use them.

---

## 1. Verified backend surface

The OpenAPI files describe the intended API. The running code in `develop` exposes far less. There are exactly three `@RestController` classes across the services, plus the gateway login controller.

| Service | Method and path | Gateway access | In `develop` | Used by |
|---|---|---|---|---|
| service-donneurs | `POST /api/v1/donneurs` | public | yes | 02 Register donor |
| service-donneurs | `GET /api/v1/donneurs` | DONOR, STAFF, ADMIN | yes | no screen |
| service-donneurs | `GET /api/eligibility/{cin}` | not routed (404) | yes, different shape | 03 Eligibility (unreachable) |
| service-demandes | `POST /api/v1/demandes` | HOPITAL, ADMIN | yes | H1 New request |
| service-demandes | `GET /api/v1/demandes` | any authenticated | yes | H2 Requests list |
| service-demandes | `GET /api/v1/demandes/{id}` | any authenticated | yes | H3 Request detail |
| service-demandes | `PATCH /api/v1/demandes/{id}` | HOPITAL, ADMIN | yes | H3 Compensation correction |
| gateway | `POST /api/v1/auth/login` | public | yes | no screen calls it |

### What is missing entirely

| Area the frontend calls | Contract path | Controller in `develop` |
|---|---|---|
| Centres | `GET /api/v1/centres` | none |
| Slots | `GET/POST /api/v1/centres/{id}/creneaux` | none |
| Appointments | `GET/POST/PATCH /api/v1/rendez-vous` | none |
| Donation visits | `GET/POST /api/v1/dons` and steps | none |
| Deferrals | `POST /api/v1/donneurs/{id}/ajournements` | none |
| Certificate verification | `GET /api/v1/certificats/{numero}` | none |
| Certificate PDF | `GET /api/v1/dons/{id}/certificat` | none |
| Certificate list | no contract route | none |
| Stock levels | `GET /api/v1/stock/niveaux` | none (gRPC only) |
| Stock stream | `GET /api/v1/stock/niveaux/flux` | none |
| Appeals | `GET/POST /api/v1/appels` | none |
| Compensations | `POST /api/v1/demandes/{id}/compensations` | none |

### Operational facts that affect integration

- **One global switch.** `AppConfig.useMocks` swaps all seven live repositories at once. `USE_MOCKS=false` therefore breaks 12 screens instead of demoing two.
- **No auth in the app.** `ApiClient` carries a `token`, but nothing calls `/api/v1/auth/login`. Requests to `/demandes` will return 401, not data.
- **Only the gateway is published.** Compose publishes 8080 (gateway), 9090 (gRPC) and 8084 (CNTS). `service-donneurs` (8081) and `service-demandes` (8082) have no host port, so the browser cannot call them directly.
- **Compose profile `demo`.** Demandes uses `DonStockClientNonConfigure`, so every created request stays `EN_ATTENTE` and answers 202. The `mock` profile simulates local stock, order and shortage instead.
- **CORS default.** `CORS_ALLOWED_ORIGINS=http://localhost:3000`; Flutter web must run with `--web-port=3000` or the origin must be added.
- **No Demandes seed.** H2 is empty on a fresh stack until requests are created.

---

## 2. Readiness matrix today

| Screen / flow | Endpoint the app calls | Result in `develop` | Status |
|---|---|---|---|
| 01 Open blood appeals | no live repository | no appeal controller | mock only |
| 02 Register donor | `POST /api/v1/donneurs` | implemented, public, 8-digit CIN, 409 on duplicate | live |
| 03 Eligibility | `GET /api/v1/donneurs/{id}/eligibilite` | not implemented; service answers `/api/eligibility/{cin}` with another shape, not routed | blocked |
| 04 Book a slot | centres, slots | no controllers | blocked |
| 05 My appointments | rendez-vous | no controllers | blocked |
| 06 Move appointment | rendez-vous patch | no controllers | blocked |
| 07 My certificates | list, PDF | no controllers | blocked |
| 08 Verify certificate | `GET /api/v1/certificats/{numero}` | gateway allows, service 404 | blocked |
| C1 Today at the centre | day agenda | no endpoint | blocked |
| C2 Donation board | board | no endpoint | blocked |
| C3 Donation visit | dons and steps | `DonController` only on an unmerged branch | blocked |
| C4 Record a deferral | CIN lookup, ajournement | no lookup, no controller | blocked |
| C5 Slot management | centre slots | no controllers | blocked |
| H1 New request | `POST /demandes`, stock side note | create works with token; stock note 404 | partial |
| H2 Requests list | `GET /demandes` | works with token; empty until seeded | partial |
| H3 Request detail | `GET/PATCH /demandes/{id}` | read and correction work; add certificate 404 | partial |
| H4 Stock dashboard | `GET /stock/niveaux` | no REST stock | blocked |
| A1 Stock thresholds | stock read, threshold write | no REST stock; no write in contract | blocked |

---

## 3. Option A — frontend-only, per-feature live mode

### 3.1 Result

All 28 screens stay. The app goes live only for the endpoints that exist, keeps mocks everywhere else, and says so on screen. No backend file is touched.

The live demo becomes:

- register a donor for real, with the duplicate-CIN 409;
- create, list and read hospital requests with a hospital token;
- correct the received compensation with `PATCH`;
- everything else runs on the demo fixtures, clearly labelled.

### 3.2 Frontend changes

| Area | File | Change |
|---|---|---|
| Capability flags | `lib/core/config/app_config.dart` | Add `LIVE_FEATURES` (comma list) and `isLive(feature)`; default live set is `donors,requests`; replace the single `useMocks` test |
| Auth API | `lib/core/network/auth_api.dart` (new) | `POST /api/v1/auth/login`, returns the token |
| Auth session | `lib/core/session/auth_session.dart` (new) | Per-role token store, login once, re-login on 401 while the token is available |
| Role-scoped clients | `lib/core/network/network_providers.dart` | Separate `ApiClient` per role so donor and hospital tokens do not overwrite each other |
| Repository selection | `donor_providers.dart`, `hospital_providers.dart`, `appointment_providers.dart`, `certificate_providers.dart`, `centre_providers.dart` | Choose live or mock per feature, not globally |
| Eligibility fallback | `donor_providers.dart` | Keep mock eligibility; enable `/eligibility` only when a gateway route and the contract shape exist |
| Stock fallback | `hospital_providers.dart` | In live mode the stock repository stays mock so H1's side note and H4/A1 keep working |
| H3 certificate action | `request_detail_screen.dart` plus repository | Keep the 501 message for `POST /compensations`; `PATCH` stays live |
| Honesty badge | `lib/shared/widgets/data_source_badge.dart` (new) | "Demo data" on screens still served by fixtures; no "live" claim on a static read |
| Documentation | `frontend/README.md`, `docs/architecture.md`, `docs/progress.md` | Correct the claim that stock, certificates and visits are already live |

### 3.3 Auth design

- Credentials come from `--dart-define=DEMO_DONOR_USERNAME`, `DEMO_DONOR_PASSWORD`, `DEMO_HOSPITAL_USERNAME`, `DEMO_HOSPITAL_PASSWORD`, and so on. No default password is compiled in.
- Each role gets its own client. The donor flow uses the donor token; H1–H3 use the hospital token; staff screens would use the staff token.
- A missing credential in live mode is a visible configuration error, not a silent fallback.
- The token lives one hour; a 401 triggers one re-login and then a readable error state.

### 3.4 Live and mock after Option A

| Screen | Source |
|---|---|
| 02 Register | live |
| 03 Eligibility | mock (badge) |
| 04–06 Booking and appointments | mock |
| 07–08 Certificates | mock |
| C1–C5 Centre staff | mock |
| H1 New request | live create; stock note from mock |
| H2 Requests list | live |
| H3 Request detail | live read and correction; add certificate disabled with the contract-gap message |
| H4 / A1 Stock | mock |

### 3.5 Verification

```powershell
docker compose up -d --build --wait
$login = Invoke-RestMethod -Method Post http://localhost:8080/api/v1/auth/login `
  -ContentType 'application/json' -Body '{"username":"hopital","password":"<demo>"}'
Invoke-RestMethod http://localhost:8080/api/v1/demandes -Headers @{ Authorization = "Bearer $($login.token)" }

cd frontend
flutter run -d chrome --web-port=3000 `
  --dart-define=USE_MOCKS=false `
  --dart-define=LIVE_FEATURES=donors,requests `
  --dart-define=DEMO_HOSPITAL_USERNAME=hopital `
  --dart-define=DEMO_HOSPITAL_PASSWORD=<demo>
flutter test
```

### 3.6 Limits

- The live part is small: registration plus hospital requests. No live booking, stock, certificates or staff board.
- H1's "who will supply" note is demo data even in live mode, and must be labelled.
- The demo needs a JWT; without credentials the live screens stop at the configuration error.
- This option deliberately leaves the contract-shaped calls in place, so Option B only flips flags and adjusts mappings.

---

## 4. Option B — merge and align the backend branches, then go wider live

### 4.1 Result

Two unmerged branches already contain most of the missing controllers. After merging them and aligning paths and payloads, the frontend can go live for booking, appointments, visits, deferrals, stock and compensations — while certificates, the staff board and the day agenda still have no endpoint.

Option B is not "everything live". It moves the live boundary from 2 flows to roughly 8, and it requires backend work plus contract updates.

### 4.2 What the branches add

| Branch | Controllers and endpoints | Issue to fix before the frontend can use it |
|---|---|---|
| `service/donneurs/s3-05-s3-06-s3-07-management` | `CentreController` at `/api/centres`; `CreneauController` at `/api/creneaux` and `/api/centres/{id}/creneaux`; `RendezVousController` at `/api/v1/rendez-vous`; `DonController` at `/api/v1/dons`; `AjournementController` at `/api/ajournements` and `/api/donneurs/{id}/ajournements`; donor `GET /{id}` | Most paths are `/api/...`, not `/api/v1/...`. The gateway has no rewrite filter, so these return 404 through 8080 |
| `service/demandes/s6-phase3-implementation` | `AppelDonController` at `/api/v1/appels`; `CompensationController` at `/api/v1/demandes/{id}/compensations`; `StockController` at `/api/v1/stock/niveaux` and `/flux`; real `DonStockGrpcClient`, `DonneursClient`, `StockBridge` | Stock JSON uses `disponible`, `reserve`, `enTransit`, `lieuNom` instead of the contract's `quantite`, `seuilAlerte`, `timestamp` |

Eligibility is still served at `/api/eligibility/{cin}` with `eligible` and `motif`, while the contract and the app expect `statut`, `raisons` and `dateFin`.

### 4.3 Required backend changes

1. Align the new paths to `/api/v1/...` or add explicit gateway routes. Affected: centres, creneaux, ajournements, eligibility.
2. Make eligibility match the contract shape, or ask the contract owner to approve a different shape and update every consumer.
3. Make the stock payload match `NiveauStock` (`quantite`, `seuilAlerte`, `timestamp`), or accept a frontend-only mapping.
4. Run Demandes with the real gRPC client after merge, and verify the deadline, circuit breaker and 202 fallback from the resilience table.
5. Add a Demandes demo seed; H2 and H3 otherwise open empty.
6. Update the OpenAPI and proto files for any changed API (contract-first).
7. The role matrix is enforced: `GET /api/v1/stock/**` allows HOPITAL, STAFF and ADMIN, never DONOR; hospital demand reads and compensation are scoped to the hospital claim forwarded by the Gateway.
8. Verify R22, R23 and R6 in the merged controllers, not only in the mocks: slot capacity, one active appointment per donor per day, and visit step order.

### 4.4 Frontend changes

Option B includes everything in Option A, plus:

| Area | File | Change |
|---|---|---|
| Paths | `lib/data/remote/donneurs_api.dart` | Final paths for centres, slots, appointments, deferrals and eligibility |
| Slot and appointment mapping | `lib/data/remote/live_appointment_repository.dart` | Match the real DTO field names and id types |
| Visits | `lib/data/remote/live_visit_repository.dart` | Live `GET /dons/{id}` and the interview, collection and rest steps; keep 501 for the board, the day agenda and absence |
| Deferrals | `lib/data/remote/live_deferral_repository.dart` | Replace the 501 lookup with the merged endpoint if it resolves CIN; otherwise keep the gap |
| Stock | `lib/data/remote/live_stock_repository.dart` | Map the stock contract and subscribe to `/flux` with bearer auth; poll every five seconds as a fallback; thresholds stay read-only |
| Appeals | new live repository and provider | `GET /api/v1/appels` for screen 01 |
| Providers | feature providers | Enable `appointments`, `visits`, `stock`, `appeals` in `LIVE_FEATURES`; use a staff or hospital token for stock |
| Certificates | unchanged | List and PDF remain 501 until the backend adds them |

### 4.5 Live and mock after Option B

| Screen | Source after merge and fixes |
|---|---|
| 01 Appeals | live `GET /appels` |
| 02 Register | live |
| 03 Eligibility | live, after the shape fix |
| 04–06 Booking and appointments | live |
| 07 My certificates | mock or 501 (no list, no PDF) |
| 08 Verify certificate | mock or 501 (no endpoint) |
| C1 Today | mock (no agenda endpoint) |
| C2 Board | mock (no board endpoint) |
| C3 Visit | partial: read and steps live; reception and absence gaps |
| C4 Deferral | partial: needs a CIN lookup |
| C5 Slots | live for read and create, with the staff token |
| H1–H3 Requests | live, including compensations |
| H4 Stock | live read for hospital and admin; donor access removed to match the role matrix |
| A1 Thresholds | read live, write still absent from the contract |

### 4.6 Verification

- Merge both branches into `develop`, then run each service test suite and the gateway tests.
- Start the full stack with the real gRPC client and confirm `GET /stock/niveaux` has data and `/flux` emits events.
- Log in as donor, staff, hospital and admin; verify the 200 and 403 matrix for every screen that goes live.
- Run `flutter test`, then a manual pass over each live screen and its error states.

### 4.7 Risks

- Both branches are unreviewed and several commits are informal; merging them may bring style, test or rule gaps that the review will flag.
- The path drift means a merge alone does not fix the frontend; a second backend pass is required.
- The stock payload and eligibility shape diverge from the contract; changing them needs consumer approval.
- Donor stock access is intentionally blocked in the role matrix and the `/donor/stock` route has been removed.
- Certificates remain the largest untouched feature; Option B does not close 07, 08 or the PDF.
- The scope is no longer frontend-only, so it needs backend owners and a review cycle.

---

## 5. Comparison

| Criterion | Option A | Option B |
|---|---|---|
| Backend edits | none | merge two branches, fix paths and payloads, seed data, update contracts |
| Frontend edits | flags, auth, fallbacks, badges, docs | Option A plus paths, mappings, SSE and an appeals repository |
| Screens fully live | 1 (register) plus partial H1–H3 | about 8, plus partial C3, C4 and A1 |
| Demo quality | honest demo: real registration and real request tracking | real booking, visits, stock and compensation |
| Risk | low: no server change | medium to high: unreviewed code, path and shape drift, role changes |
| Effort | small to medium | large, with a backend review cycle |
| Contract impact | none | contract edits and consumer approval required |
| Reversible | yes, one flag per feature | harder, because data and mappings change |

---

## 6. Recommendation

1. **Do Option A now.** It makes the live boundary explicit, removes the all-or-nothing switch, adds the missing login, and keeps every screen demonstrable. It is also the prerequisite for Option B.
2. **Start Option B in parallel on the backend.** Merge the two branches, align paths, shapes and roles, and add the Demandes seed. Do not flip the frontend flags until each endpoint passes a manual check through the gateway.
3. **Keep certificates out of both scopes for now.** Screens 07 and 08, and the PDF route, need a backend contract addition before they can be live.
4. **Record the split in the docs.** `frontend/docs/backend-integration-options.md` and the progress file should state which screens are live, which are demo, and why.

## 7. Appendix — current endpoint inventory

```
service-donneurs
  POST /api/v1/donneurs
  GET  /api/v1/donneurs
  GET  /api/eligibility/{cin}

service-demandes
  POST  /api/v1/demandes
  GET   /api/v1/demandes
  GET   /api/v1/demandes/{id}
  PATCH /api/v1/demandes/{id}

gateway
  POST /api/v1/auth/login
```

Everything else in `contracts/openapi/donneurs.yaml` and `contracts/openapi/demandes.yaml` is a specification, not an implementation in `develop`.
