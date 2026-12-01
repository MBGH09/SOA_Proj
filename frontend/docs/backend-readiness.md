# Backend readiness — what is usable today

**Findings from `develop`**

Prepared 30 November 2026 · Branch inspected: `develop` (`0bbab7e`) · Frontend: `feature/Frontend` (`1a96fb8`)

> This document only reports what is ready. It does not propose an integration plan.

---

## 1. Short answer

Pulling `develop` did not unlock anything new for the frontend. The only non-frontend commits are CNTS internals (R24 guard, simulation, XSD changes) plus deleting the empty `service-partenaire` stub.

Measured against the code in `develop`, not the OpenAPI files, only two backend surfaces are usable by the app:

- `POST /api/v1/donneurs` — implemented, public, works.
- Hospital requests, `POST/GET/GET{id}/PATCH /api/v1/demandes` — implemented, but they need a JWT that no screen currently obtains.

Everything else the frontend already has a live repository for is still mock-only: the endpoint is not implemented, is not routed, or uses a different path and payload.

---

## 2. The complete REST surface in `develop`

There are exactly three `@RestController` classes across the services, plus the gateway login controller.

| Service | Method and path | Gateway access | State |
|---|---|---|---|
| service-donneurs | `POST /api/v1/donneurs` | public | implemented |
| service-donneurs | `GET /api/v1/donneurs` | DONOR, STAFF, ADMIN | implemented, unused by the app |
| service-donneurs | `GET /api/eligibility/{cin}` | not routed (404) | implemented, different payload |
| service-demandes | `POST /api/v1/demandes` | HOPITAL, ADMIN | implemented |
| service-demandes | `GET /api/v1/demandes` | any authenticated | implemented |
| service-demandes | `GET /api/v1/demandes/{id}` | any authenticated | implemented |
| service-demandes | `PATCH /api/v1/demandes/{id}` | HOPITAL, ADMIN | implemented |
| gateway | `POST /api/v1/auth/login` | public | implemented, no screen calls it |

### Missing entirely

| Frontend need | Contract path | Controller in `develop` |
|---|---|---|
| Centres | `GET /api/v1/centres` | none |
| Slots | `GET/POST /api/v1/centres/{id}/creneaux` | none |
| Appointments | `GET/POST/PATCH /api/v1/rendez-vous` | none |
| Donation visits | `GET/POST /api/v1/dons` and steps | none |
| Deferrals | `POST /api/v1/donneurs/{id}/ajournements` | none |
| Certificate verification | `GET /api/v1/certificats/{numero}` | none |
| Certificate PDF | `GET /api/v1/dons/{id}/certificat` | none |
| Certificate list | no contract route | none |
| Stock levels | `GET /api/v1/stock/niveaux` | none, gRPC only |
| Stock stream | `GET /api/v1/stock/niveaux/flux` | none |
| Appeals | `GET/POST /api/v1/appels` | none |
| Compensations | `POST /api/v1/demandes/{id}/compensations` | none |

`service-don-stock` is gRPC-only on 9090 and `service-cnts` is SOAP-only on 8084. Neither can be called from the browser.

### The gateway file routes paths, it does not create endpoints

`gateway/src/main/resources/application.yml` declares 10 routes. None rewrites the path: each one forwards the request unchanged to the target service. The route exists even when the service has no matching controller, and the answer is then 404.

| Gateway route | Forwards to | Matching controller in `develop` | Result |
|---|---|---|---|
| `/api/v1/centres/{id}/creneaux` | donneurs | none | 404 |
| `/api/v1/centres/**` | donneurs | none | 404 |
| `/api/v1/donneurs/**` | donneurs | only `GET` and `POST` on `/api/v1/donneurs` | the two root calls work; `/{id}`, `/eligibilite` and `/ajournements` answer 404 |
| `/api/v1/rendez-vous/**` | donneurs | none | 404 |
| `/api/v1/dons/**` | donneurs | none | 404 |
| `/api/v1/certificats/**` | donneurs | none | 404 |
| `/api/v1/demandes/**` | demandes | `POST`, `GET`, `GET /{id}`, `PATCH /{id}` | works with a valid token |
| `/api/v1/appels/**` | demandes | none | 404 |
| `/api/v1/stock/niveaux/flux` | demandes | none | 404 |
| `/api/v1/stock/**` | demandes | none | 404 |

Two more gateway behaviours matter:

- Security runs before routing. `GET /api/v1/stock/**` requires HOPITAL, STAFF or ADMIN, so a donor token gets 403 even after the endpoint exists; `POST /api/v1/demandes` requires HOPITAL or ADMIN.
- `/api/eligibility/{cin}` is not in the route table at all, so the gateway answers 404 before the request reaches `service-donneurs`.

---

## 3. Screen readiness

| Screen / flow | Endpoint the app calls | State in `develop` |
|---|---|---|
| 01 Open blood appeals | no live repository | no appeal controller; mock only |
| 02 Register donor | `POST /api/v1/donneurs` | implemented, public, 8-digit CIN, 409 on duplicate |
| 03 Eligibility | `GET /api/v1/donneurs/{id}/eligibilite` | missing; service answers `/api/eligibility/{cin}` with another shape, not routed |
| 04 Book a slot | centres, slots | no controllers |
| 05 My appointments | rendez-vous | no controllers |
| 06 Move appointment | rendez-vous patch | no controllers |
| 07 My certificates | list, PDF | no controllers |
| 08 Verify certificate | `GET /api/v1/certificats/{numero}` | gateway allows it, service 404 |
| C1 Today at the centre | day agenda | no endpoint |
| C2 Donation board | board | no endpoint |
| C3 Donation visit | dons and steps | controller exists only on an unmerged branch |
| C4 Record a deferral | CIN lookup, ajournement | no lookup, no controller |
| C5 Slot management | centre slots | no controllers |
| H1 New request | `POST /demandes` and the stock side note | create works with a token; stock note 404 |
| H2 Requests list | `GET /demandes` | works with a token; empty until requests exist |
| H3 Request detail | `GET/PATCH /demandes/{id}` | read and correction work; add certificate 404 |
| H4 Stock dashboard | `GET /stock/niveaux` | no REST stock |
| A1 Stock thresholds | stock read, threshold write | no REST stock; no write in the contract |

---

## 4. Blockers that are easy to miss

- **Auth.** The gateway requires a JWT for `/api/v1/demandes/**` (HOPITAL or ADMIN) and `/api/v1/donneurs/**` (DONOR, STAFF or ADMIN). The app carries a token field but never calls `POST /api/v1/auth/login`. Only `POST /donneurs`, `GET /certificats/*`, `GET /centres*` and `GET /appels` are public.
- **One global switch.** `AppConfig.useMocks` swaps all seven live repositories at once. `USE_MOCKS=false` therefore breaks about 12 screens instead of demoing two.
- **Compose profile `demo`.** Demandes uses `DonStockClientNonConfigure`, so every created request stays `EN_ATTENTE` and answers 202. The `mock` profile simulates local stock, order and shortage instead.
- **Only the gateway is published.** Compose publishes 8080, 9090 (gRPC) and 8084 (CNTS). `service-donneurs` (8081) and `service-demandes` (8082) have no host port, so the browser cannot call them directly, even to reach `/api/eligibility`.
- **CORS.** The default allowed origin is `http://localhost:3000`; Flutter web must run with `--web-port=3000` or the origin must be added.
- **No Demandes seed.** H2 is empty on a fresh stack until requests are created.
- **Role matrix.** `GET /api/v1/stock/**` allows HOPITAL, STAFF and ADMIN but not DONOR, while the app also serves H4 under `/donor/stock`. That route would answer 403 with a donor token.
- **Path drift.** The in-flight donneurs branch serves `/api/centres`, `/api/creneaux` and `/api/ajournements`, while the gateway only routes `/api/v1/**` with no rewrite filter.

---

## 5. What is actually demoable today

- Register a donor from the live UI. It succeeds, but the eligibility screen immediately afterwards answers 404.
- H2 list, H3 detail and the H3 `PATCH` compensation correction, if a hospital or admin bearer token is supplied.
- `POST /api/v1/demandes` via curl or the app, which answers 202 `EN_ATTENTE`; the H1 stock side note fails on `/stock/niveaux`.
- Nothing else. Booking, appointments, visits, deferrals, certificates, stock, appeals and compensations have no endpoint in `develop`.

A global `--dart-define=USE_MOCKS=false` run is therefore not a viable demo today. Only a per-feature live boundary would be.

---

## 6. Conclusion

- The frontend code is not the constraint. The server surface is: three REST controllers, one of which is not routed.
- Two flows can be live: donor registration and hospital requests.
- Only registration and the hospital request screens are backed; the other fourteen screens are blocked or partial.
- The documentation that claims stock reads, certificate verification and visits are already live does not match `develop`.
