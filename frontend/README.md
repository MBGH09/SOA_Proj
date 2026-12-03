# National Blood Network — Flutter frontend

**Status: all 28 screens are routed and implemented; every screen runs live.**
The five findings of the frontend review are addressed: the 18–70 age rule with
`premierDon` (R1/R2), booking slots for the next seven days, no placeholder
routes, and a shared Gateway client with a mock-to-live switch. The live
backend now exposes every feature the app needs (eligibility, centres and slots,
appointments, visits and reception, deferrals, certificates, requests, appeals,
stock and thresholds), so no screen falls back to the demo fixtures.
The React/Vite deviation is recorded at the bottom of this file.

Design source of truth: `../out/project.figcraft` (exported PNGs in `../out/`).
Design tokens: [`docs/tokens.md`](docs/tokens.md).

---

## Stack

| Concern | Choice | Version |
|---|---|---|
| SDK | Flutter stable / Dart | 3.44.4 / 3.12.2 |
| UI | Material 3 | — |
| State | `flutter_riverpod` | 3.5.0 |
| Routing | `go_router` | 18.1.4 |
| HTTP | `dio` | 5.11.1 |
| Formatting | `intl` | 0.20.2 |

The backend is consumed per feature, but every feature is now live: only the
switches below choose between the Gateway and the local demo fixtures. The
switch is `--dart-define=USE_MOCKS=false` plus `LIVE_FEATURES` — no screen
changes.

## Run

```powershell
cd D:\Study\p\SOA_Proj\frontend
flutter pub get

# Mocks (default): no backend needed
flutter run -d chrome --web-port=3000 --dart-define=USE_MOCKS=true

# Gateway: the whole stack must be up (Compose), CORS allows :3000
flutter run -d chrome --web-port=3000 `
  --dart-define=USE_MOCKS=false `
  --dart-define=LIVE_FEATURES=donors,appointments,visits,deferrals,certificates,requests,appeals,stock `
  --dart-define=HOSPITAL_ID=lieu-chu-hbs `
  --dart-define=API_BASE_URL=http://localhost:8080
```

Live mode opens `/login`; the JWT role decides the area and the role switcher
becomes **Sign out**. The accounts and the full manual script are in
[`docs/live-backend-test.md`](docs/live-backend-test.md). That page also has a
**no-PostgreSQL** option: the two live services can run on their H2 test
database (`spring-boot:run -Dspring-boot.run.useTestClasspath=true`).

The login page links to donor registration. Donor registration creates a donor
record, **not login credentials**: the Gateway currently authenticates only
its four configured demo users (`donor`, `staff`, `hopital`, `admin`). In mock
mode, the login form is an offline demo and accepts one of those usernames with
any non-empty password.

Android: `flutter run -d <device-id>`. The 1440-wide web design is the primary demo target;
the 390-wide mobile design is the same screens through a breakpoint.

### Mock-to-live switch (S1-02/S1-10)

Both values are read at build time from `--dart-define`; no URL is compiled into a screen.

| Flag | Default | Meaning |
|---|---|---|
| `USE_MOCKS` | `true` | Serve every call from `lib/data/mock`. |
| `LIVE_FEATURES` | `donors,appointments,visits,deferrals,certificates,requests,appeals,stock` | Comma-separated features that use the Gateway when `USE_MOCKS=false`: `donors` (registration + eligibility), `appointments` (centres, slots, booking, cancel, absence), `visits` (staff board, reception, interview, collection, rest, refusal), `deferrals` (CIN lookup + record), `certificates` (list + PDF + verification), `requests` (hospital requests + compensation list), `appeals` (public appeals, hospital open/close), `stock` (levels and thresholds, read and write). |
| `API_BASE_URL` | `http://localhost:8080` | Gateway only — never a service directly. |
| `HOSPITAL_ID` / `HOSPITAL_NAME` | `HOP-SFX-01` / `CHU Habib Bourguiba Sfax` | Live hospital identity. In live mode `HOSPITAL_ID` must be a Don & Stock **place id** (`lieu-chu-hbs`); the Docker image and root `.env` set that, and a local live run adds `--dart-define=HOSPITAL_ID=lieu-chu-hbs`. `CENTRES_STOCK_MAPPING` maps Donneurs centre ids to places. |
| `CENTRE_ID` | `1` | Live staff centre identity. |

The shared client is `lib/core/network/api_client.dart` (Dio, connect/receive
timeouts, bearer token, standard error JSON → `ApiError`). `lib/data/remote/`
holds the contract calls and the live repositories. Every feature is live:
`POST /api/v1/auth/login`, donor registration and `GET /donneurs/{id}/eligibilite`,
centres and slots, booking and cancellation, the staff visits (reception,
interview, collection, rest, absence), deferrals, the certificate list, PDF and
verification, the hospital requests with their compensation list, the public
appeals and the stock levels with the admin threshold write. The table in
[`docs/live-backend-test.md`](docs/live-backend-test.md) is the verified list.

## Layout

```
lib/
  main.dart                    # bootstrap (template for now)
  app/
    app.dart                   # root MaterialApp.router
    router/                    # go_router config, role branches, redirects
    theme/
      app_theme.dart           # ThemeData built from tokens
      tokens/                  # colors, typography, spacing, shape (from tokens.md)
  core/
    constants/                 # app constants, API paths
    errors/                    # ApiError, Failure, message mapping
    network/                   # dio client, interceptors, result type
    utils/                     # date/number/reference formatters (tnum)
    validation/                # form validators (CIN, phone, weight, ...)
  data/
    models/                    # DTOs / domain entities (API enums kept intact)
    repositories/              # abstract repository contracts
    mock/
      mock_api.dart            # in-memory fake backend
      fixtures/                # seed JSON (5 places, donors, slots, requests, stock)
  features/
    donor/                     # domain · data · presentation/{screens,widgets}
    centre/                    # staff area (C1–C5)
    hospital/                  # H1–H4
    admin/                     # A1
  shared/
    layouts/                   # AppShell, RoleSwitcher, rails, NavigationBar
    widgets/                   # design-system widgets (Badge, Chip, Field, DataTable, ...)
  l10n/                        # copy / localization
assets/
  fonts/                       # drop Inter .ttf files here (see assets/fonts/README.md)
  images/  icons/
test/
  unit/  widget/  fixtures/
integration_test/
docs/
  architecture.md              # layers, rules, mock plan, theming
  screen-map.md                # every FigCraft frame → route + file
  tokens.md                    # exported design tokens
```

## Conventions

- **Feature-first.** A screen owns its widgets; cross-feature UI lives in `lib/shared`.
- **One screen widget per FigCraft frame.** Mobile and web are one responsive widget with a
  single breakpoint (900 dp), not two files. The FigCraft frames are the two layouts.
- **Layer names mirror Flutter widgets** (`AppBar`, `NavigationRail`, `FilledButton`,
  `ListTile`, `Chip`, `DataTable`, …) so the design file and the code read the same.
- **Tokens only.** No hard-coded colours or sizes in feature code; everything resolves
  through `app/theme`. Red (`color.error`) is reserved for critical states.
- **Plain-language copy.** API enums (`EN_ATTENTE`, `APPROVISIONNEMENT_EN_COURS`, …) stay in
  the models; the presentation layer maps them to human labels. No technical codes on screen.
- **Tabular figures** for references, times and quantities.
- **No direct `dio` calls in widgets.** Screen → provider → repository → API.

## Review fixes

| Finding | Fix |
|---|---|
| **P0** age rule + `premierDon` | `DonorValidators.dateOfBirth` now accepts 18–70 (R1). The registration form has a *This is my first donation* field sent as `premierDon`. Eligibility returns `NON_ELIGIBLE` / `PREMIER_DON_APRES_65` for a first-time donor over 65 (R2), while a returning donor of the same age stays eligible. |
| **P1** past-dated slots | The booking fixtures use `dayOffset`; `MockAppointmentRepository` maps them to the next seven days from the app clock, so no demo week can go stale. The staff table starts today. |
| **P1** placeholder routes | `/donor/stock` renders the real stock dashboard; there is no placeholder branch left in `app_router.dart`. |
| **P1** React/Vite | Not changed in this iteration — see the deviation below. |
| **P1** Gateway layer + switch | `ApiClient` (Dio, timeouts, bearer token, error mapping), contract calls in `lib/data/remote/`, live donor + appointment repositories, and `USE_MOCKS` switching in `donor_providers.dart` / `appointment_providers.dart`. |

## Review fixes, second pass

| Finding | Fix |
|---|---|
| **P1** certificate counted without a check (S6-08) | `MockRequestRepository.addCompensation` asks the certificate service for the number. An unknown number is a 400 (`CERTIFICATE_NOT_FOUND`), a known but invalid one a 400 (`CERTIFICATE_NOT_VALID`), and a 503 when the service is down. |
| **P1** a number reused on another request (R26) | The "already counted" check reads the certificates of every request, not only the selected one. |
| **P1** critical request got the normal delay (R15) | `RequestUrgency.deliveryMinutes(source)` shortens the estimate for `CRITIQUE` (15 min vs 45) and by supply source, replacing the fixed 45. |
| **P1** staff slots never reached donor booking (R21) | Created slots live in one store that both `centreDays()` and `days()` read, so a slot opened in C5 is offered and bookable on `/donor/book`. |
| **P1** rest countdown never advanced (R9) | C3 recomputes the minutes left from `restEndsAt` with a 15-second ticker; the mock anchors the rest window to the clock, so `TERMINE` is reachable. |
| **P2** "Updating live" on a static read (S1-06/S1-11) | H4 shows `Updated HH:MM` from the snapshot (date included when it is older); the badge no longer claims a stream that does not exist. |
| **P2** saved thresholds did not reach H4 (A1) | `saveThresholds` rewrites the cached snapshot (threshold, alert, below-threshold count) and A1 invalidates the board provider. |

## Known deviation — React/Vite (review P1)

The study v2.1 and the engineer guide assign **Student 1 a Vite + React app**;
this branch is a Flutter app. The team decided to keep Flutter for this
iteration, so the deliverable is still a mismatch with section 11 of the study
and step S1-01 of the guide. The behavior, screens, mocks and tests match the
guide, and the API layer keeps the Gateway as the only backend, but the
framework itself remains an open item:

- Either port the screens to Vite/React (the guide's `npm create vite@latest
  frontend -- --template react` baseline), or
- Get the deviation accepted explicitly by the reviewer before the defense.

Do not treat this file as proof that S1-01 is complete: the React switch is
still missing.

## Next steps

1. Wire the SSE stock stream (`/api/v1/stock/niveaux/flux`) so H4 can replace
   the snapshot-only read in `stockSnapshotProvider`. A browser `EventSource`
   cannot send the bearer token, so the polling read stays until the stream is
   authenticated another way.
2. Give the stock place a stable link to the Donneurs centre (the two services
   seed different ids), so a staff centre picks its place without a name match.
3. Port to React/Vite or get the deviation accepted (see above).

See [`docs/architecture.md`](docs/architecture.md) and [`docs/screen-map.md`](docs/screen-map.md).
