# Build progress

Keep this list current — one line per FigCraft screen.

## Review fixes (frontend review, current)

- [x] **P0 R1/R2** — age window is 18–70; the form sends `premierDon`; a
      first-time donor over 65 is `NON_ELIGIBLE` (`PREMIER_DON_APRES_65`) and a
      returning donor of the same age stays eligible.
- [x] **P1 slots** — `slot_days*.json` and `centre_slots.json` use `dayOffset`;
      the mock maps them to the next 7 days (staff: today + 6).
- [x] **P1 routes** — no placeholder route remains; stock is available only in
      the hospital, centre staff, and admin areas.
- [x] **P1 API layer** — shared `ApiClient` + `data/remote/` contract calls +
      `USE_MOCKS` switch; donor and appointment flows have a live path.
- [ ] **P1 React/Vite** — still a deviation (the app is Flutter); recorded in
      the README and awaiting either a port or an explicit acceptance.

## Review fixes, second pass

- [x] **P1 certificate check (S6-08)** — `addCompensation` verifies the number
      against the certificate service instead of accepting any `CERT-…` shape.
      A known but invalid certificate is refused (`CERTIFICATE_NOT_VALID`), and
      the answers follow `demandes.yaml` (400 for a number the service does not
      know, 503 when `service-donneurs` is down).
- [x] **P1 certificate counts once (R26)** — the check walks every request, so
      a number used on another request is a 409, not a second count.
- [x] **P1 critical ETA (R15)** — `RequestUrgency.deliveryMinutes(source)` gives
      a `CRITIQUE` request a shorter estimate than a normal one (and a closer
      supply source a shorter one still), instead of a single 45-minute
      constant.
- [x] **P1 staff slots are bookable (R21)** — `MockAppointmentRepository` keeps
      the created slots in one store and merges them into `days()`, so a slot
      opened in C5 appears on `/donor/book` and can be selected.
- [x] **P1 rest countdown (R9)** — C3 recomputes the minutes left from
      `restEndsAt` and a ticker while the screen is open; the mock anchors the
      rest window to the clock, so the visit can reach `TERMINE`. The seeded
      visits keep their old window, so `?state=rest` can be ended at once for a
      demo.
- [x] **P2 no false "live" claim (S1-06/S1-11)** — H4 shows
      `Updated HH:MM` (with the date when the snapshot is older) from
      `updatedAt` instead of an unconditional "Updating live" badge.
- [x] **P2 thresholds reach the board (A1 → H4)** — saving a threshold rewrites
      the cached stock snapshot (threshold, alert, below-threshold count) and
      A1 invalidates the board provider.

## Review fixes, third pass

- [x] **P1 live provider coverage (S1-02/S1-10, contract-first)** — hospital
      requests/stock, certificate verification/PDF, visits and deferrals now
      select Gateway-backed repositories when `USE_MOCKS=false`; mock mode is
      unchanged. The PDF route is wired, with the certificate identity gap below.
- [x] **P2 unknown appointment dates (S1-10, contract-first)** — an uncached
      `creneauId` no longer falls back to `clock.now()`. The UI says the date is
      unavailable; `lastDonation` omits undated entries while donation count
      still includes completed appointments.
- [ ] **Contract gaps remain explicit (S1-10)** — no donor certificate list,
      CIN lookup, centre-day/visit board or absent-appointment endpoint exists.
      Those operations return 501 instead of silently showing mock data.
      Deferral creation cannot resolve its required `donneurId` from the form's
      CIN. Stock thresholds are read-only in the contract. The visit-start/
      reception payload contract does not match the two-step UI flow.
- [ ] **Live PDF identity gap** — the certificate payload has no donation
      database id and the UI certificate list has no live endpoint; a
      `numeroDonNational` is not treated as a `donId`. A backend list/identity
      contract is still needed before certificate actions can be fully live.

## Foundation

- [x] Flutter project (Android / iOS / Web), dependencies, folder structure
- [x] Colour tokens + `ColorScheme` (24 tokens, accessibility values)
- [x] Type scale (Inter S1–S10, tabular figures) + spacing / radii / breakpoint
- [x] `AppTheme` (Material 3, no elevation, hairline outlines)
- [x] `color.primary` lightened `#26201D → #3B3430` (12.2:1 on white)
- [x] Role-aware shell: `AppNavigationRail` (all roles) + `MobileNavBar`, route decides the role
- [x] `RoleSwitcher` backed by a `SessionRepository` instead of a bare role provider
- [x] Routing (`go_router`) for all 28 screens + shell
- [x] Core helpers: `Clock`, `AppFormatters`, `ApiError` + `apiMessageFor`, `MockScenario`
- [x] Shared widgets: page header, text field, chip, list tile, data table, divider,
      stat card, stock cell, step indicator, empty / error / loading state,
      confirm dialog, snack bar
- [x] Mock data layer (`AppealRepository` + JSON fixtures)
- [x] Tests: appeal model, navigation, formatters, API errors, shell

## Screens

### Donor

- [x] 01 · Open blood appeals — mobile + web
- [x] 02 · Register donor — mobile + web
- [x] 03 · Eligibility — mobile + web (eligible / deferred / not eligible)
- [x] 04 · Book a slot — mobile + web (centre → time → confirm)
- [x] 05 · My appointments — mobile + web (upcoming / past, cancel)
- [x] 06 · Move appointment — mobile + web
- [x] 07 · My certificates — mobile + web (issued / preparing / empty)
- [x] 08 · Verify a certificate — mobile + web (empty / valid / not valid / not found)

### Centre staff

- [x] C1 · Today at the centre — web + mobile (quiet day, 503)
- [x] C2 · Donation board — web + mobile (5 columns, empty board)
- [x] C3 · Donation visit — web + mobile (reception → interview → collection → rest)
- [x] C4 · Record a deferral — web + mobile (lookup, invalid range)
- [x] C5 · Slot management — web + mobile (per-day summary, create slots, overlap 409)

### Hospital

- [x] H1 · New request — web + mobile (local stock side card, shortage / invalid / 503)
- [x] H2 · Requests list — web + mobile (All / Open / Reserved / In delivery / Delivered / Critical, search)
- [x] H3 · Request detail — web + mobile (reservation, order, delivery, compensation + certificate)
- [x] H4 · Stock dashboard — web + mobile (3 places, 8 × 3 board, legend, below-threshold list)

### Admin

- [x] A1 · Stock thresholds — web + mobile (steppers, Save / Reset, audit trail, all 24 rules)

## Known follow-ups

- The registration body now sends `premierDon`, but `DonneurRequest` in
  `donneurs.yaml` does not declare it. Add it to the request contract, otherwise
  a returning donor's answer cannot reach the service (and every POST looks like
  a first donation).
- `RendezVous` carries `creneauId`, not the slot start. The live appointment
  list resolves it from the slots it has seen (a window around today); add
  `debut`/`fin` to `RendezVous` or a `GET /creneaux/{id}` so a cold page load can
  show the real date.

- 02 · Register adds a **National ID (CIN)** field that is not in the FigCraft frame. The
  contract needs it: a duplicate CIN is the 409 case (rule R5). Mock CIN `12345678` always
  returns 409, so the conflict state can be reviewed by hand.
- 03 · Eligibility can be reviewed in each outcome with `?state=eligible` and
  `?state=not-eligible` (default is the donor's real result, the deferred frame).
- 04 · Book and 06 · Move read the contract failures from `?state=` too
  (`slot-full`, `day-taken`, `deferred` → 409).
- 04 · Book is one screen with the three steps the frame names (Centre · Time · Confirm); the
  FigCraft frame captures step 2. It opens on the day/time shown in the frame (Thu 12 · 14:00)
  and on the nearest centre, so the first view matches the design.
- 06 · Move's design frame labels 18 Nov "THU"; 18 Nov 2026 is a Wednesday, so the app prints
  "Wed 18" / "WED 18 NOV" from the real date.
- 05 · My appointments on mobile keeps both lists in the default "Upcoming" view (matching the
  frame) and the "Past" chip filters to history only. Web shows both columns at once.
- Bundle Inter Regular / Italic / SemiBold / Bold in `assets/fonts` (system fallback until then).
- The design's staff rail lists five items (Today · Slots · Visits · Deferrals · Board). There is
  no Visits list route in the screen map, so the rail ships Today · Board · Slots · Deferrals and
  a visit is opened from Today or the Board. Revisit if a Visits list screen is added.
- `MockScenario` models the transport outcomes the contract returns (400, 404, 409, 503,
  accepted). The screens' named demo states (`?state=empty`, `?state=shortage`, …) stay
  screen-specific: they describe a data situation, not an HTTP status, and a repository maps
  them to the same `ApiError`s the Gateway will produce. Do not replace one with the other.
- Add loading / empty / error states per screen as they land.
- Every data provider opts out of Riverpod 3's automatic retry (`noRetry` in
  `core/providers/core_providers.dart`). Riverpod 3 retries a failed provider ten times with a
  backoff, which hid the contract answers behind a restarting spinner: a 400, 404 or 409 is
  final and must be shown once. Retry and backoff for the transient 503/504 answers belong to
  the Gateway client (study §8), so revisit this when the API is wired.
- 07 · My certificates lists what `certificates.json` holds: the frame's two cards (one issued,
  one preparing). The older certificate numbers named by 05's past visits are not repeated in
  that fixture; the real service returns every certificate of the donor.
- 07 · Download PDF and Print go through the new `CertificatePdfService`. The mock answers with
  the file name the endpoint will produce (`GET /dons/{id}/certificat`, `Accept:
  application/pdf`) and writes nothing, so the screen confirms "Requested CERT-….pdf" until the
  backend is connected. A pending certificate has no file: its Download PDF is disabled and
  Print explains that the number is still being prepared.
- 08 · Verify's not-found frame prints a second copy of the field inside the answer card. The
  app puts that error on the real field (red outline + "No certificate found with this number.")
  and keeps the "Not found" badge and the explanation in the answer card, so nothing is read
  twice.
- 08 · `valide = false` is handled as a "Not valid" answer (critical badge, "cannot be counted
  for compensation"). The contract allows it, the frames do not show it.
- 08 · The answer prints ISSUING AUTHORITY from an optional `autorite` field: the contract's
  `CertificatVerification` carries `valide`, `date` and `centre` only. Either the contract owner
  adds it or the row is dropped.
- 08 · `?state=valid|invalid|not-found|unavailable` is a demo control that prefills the number
  of the frame and short-circuits the lookup.
- The donor and appointment repositories already switch to the Gateway with
  `--dart-define=USE_MOCKS=false`. The other repositories stay on the mock until
  their contracts carry the fields the screens use: staff board/today, CIN
  lookup, appeal labels, stock places and thresholds. File them as
  `contract-gap` issues (S1-10) and move each provider across once fixed.
- C1 · The contract records reception when the visit is created (`POST /dons`), which is
  `VisitRepository.start`. A walk-in that is already sitting at `ACCUEIL` is completed by the
  extra `recordReception(visitId, cin, questionnaire)`, which moves it to
  `ENTRETIEN_MEDICAL`. Either the contract gains that call or reception has to be part of
  `POST /dons`; agree with the contract owner before wiring the API.
- C1 · Close (an appointment the donor never attended) calls `VisitRepository.markAbsent`.
  The contract has no endpoint for it; the mock moves the appointment to `ABSENT` and removes
  it from the day. Needs a contract endpoint.
- C1 · `CentreDayStats.inInterview` is carried explicitly instead of derived, so the frame's
  "3 / 1 unfit so far" stays true. The real service must return it or the card computes it
  from the visits of the day.
- C2 · The board shows five columns (Reception, Interview, Collection, Rest, **Done**). The
  frame draws four; `TERMINE` visits stay on the board until the day closes.
- C3 · 450 ml and the 15-minute rest are enforced by the mock as 400 `INVALID_VOLUME` (R8) and
  409 `REST_NOT_FINISHED` (R9); the step order is 409 `WRONG_STEP` (R6). These numbers will
  come from `VOLUME_PRELEVEMENT_ML` / `REPOS_MIN_MINUTES` once a config endpoint exists.
- C4 · Reasons are the five contract values (`TATOUAGE`, `PIERCING`, `CHIRURGIE`,
  `ANTIBIOTIQUES`, `INFECTION`). The end date is derived from start + duration and cannot be
  before the start (`INVALID_RANGE`, 400).
- C5 · `SlotRepeat` (single / daily / weekly) is a staff convenience: the contract creates one
  slot per `CreneauRequest`, so a run is several requests. The mock merges them into its
  in-memory day so the table and the summary update.
- C1–C5 · `?state=quiet|empty|unavailable|unknown|wrong-step|rest-not-finished|overlap|
  invalid-capacity` are demo controls.
- `TypeCentre` in `donneurs.yaml` (`CNTS`, `CRTS`, `BANQUE_HOPITAL`, `CLINIQUE_SANS_STOCK`,
  `COLLECTE_MOBILE`) does not match the app's `CentreKind` (`CENTRE_PERMANENT`,
  `BANQUE_HOSPITALIERE`, `COLLECTE_MOBILE`) used by `fixtures/centres.json`. Reconcile before
  the centres are wired to the real API.

## Hospital and admin follow-ups (Parts 3–5)

- H1 · The frame prints `P-2026-0442`, but `patientRef` is constrained to `^[A-Za-z0-9]+$`
  (no dash), so the form opens on `P20260442` and the helper explains the anonymous reference.
  A server 400 still maps `quantitePoches` back to the units field.
- H1 · The pink Critical note is shown when Critical is selected. The frame also draws it while
  High is selected, which contradicts its own copy; the app follows the rule (R15).
- H1 · Compensation is not part of the frame's form, so a request created here sends no
  `compensationDemandee` (R17 is optional). The seeded requests still show the 2-of-3 flow on H3.
- H1 · The side note reads all three stock snapshots (This hospital, CRTS Sfax, CNTS national)
  to say who will supply. The create answer still comes from the service (201 satisfied, 202
  supplying / shortage), as the contract table requires.
- H2 · The frame's "Reserved" filter has no matching `StatutDemande`. It maps to `SATISFAITE`
  + delivery stage `Reserved`; no seeded request is at that stage, so the filter shows the
  empty state. Ask the contract owner for a reservation status instead of inventing one.
- H2 · The four figures are service-level summaries (`RequestSummary`), not sums of the visible
  rows: the frame prints 2 in delivery while the visible table has one.
- H3 · `suppliedBy`, ETA, tracking, delivery stage, reservation status and the certificate list
  go beyond `Demande` in `demandes.yaml` (the contract carries `referenceApprovisionnement` and
  the compensation counter). They are optional mock-only fields on the detail screen; keep them
  as UI state until the service exposes them.
- H3 · "Correct the number by hand" uses the real `PATCH /demandes/{id}` (`compensationRecue`)
  shape. Adding a certificate uses `POST /demandes/{id}/compensations`; a repeated number is
  the 409 of R26.
- H4 · `belowThreshold` is computed from the levels (6 at This hospital). The frame prints 3
  and marks five low cells, so the frame itself is inconsistent; the app shows the data truth.
- H4 · `NiveauAlerte` names the height, not the danger: `HAUT` → "In stock", `MOYEN` → "Near",
  `BAS` → "Low". Low keeps the reserved red; near uses amber.
- A1 · There is no contract endpoint for updating an alert threshold. `saveThresholds` changes
  the in-memory rules and appends the audit line; the screen can swap to the endpoint once the
  contract adds it.
- A1 · All 24 rules are editable. The table orders them by last change, so the eight changed
  rows (the frame's eight) are first and the never-changed rows follow. Current values come from
  `stock.json`, so they cannot match the frame's invented 12 / 5 / 18 figures and stay
  consistent with H4.
- A1 · The frame's rail shows the hospital items while the role is Admin. The app keeps the
  admin rail (`Thresholds · Stock`); `/admin/stock` reuses H4 under the admin shell.
- H1–A1 · Demo controls: `?state=shortage|invalid|unavailable` (H1), `empty|unavailable` (H2),
  `not-found|unavailable` on the detail id (H3), `unavailable` (H4, A1).
- H4 · The shared `shared/widgets/stock_cell.dart` remains the donor stock cell; the denser
  8 × 3 board and its semantics live in
  `features/hospital/presentation/widgets/stock_board.dart`.
