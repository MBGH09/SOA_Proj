# Testing the frontend against the live Gateway

This page is the manual test script for the only backend surface that exists in
`develop` today. Everything else stays on the local demo fixtures on purpose.

## 1. What is actually live

Verified against the controllers, not the gateway routes:

| Call | Role | Used by |
|---|---|---|
| `POST /api/v1/auth/login` | public | `/login` |
| `POST /api/v1/donneurs` | public | `/donor/register` |
| `GET /api/v1/donneurs` | `DONOR`, `STAFF_CENTRE`, `ADMIN` | not called by a screen |
| `POST /api/v1/demandes` | `HOPITAL`, `ADMIN` | `/hospital/requests/new` |
| `GET /api/v1/demandes` (`statut`, `hopitalId`) | any valid token | `/hospital/requests` |
| `GET /api/v1/demandes/{id}` | any valid token | `/hospital/requests/{id}` |
| `PATCH /api/v1/demandes/{id}` | `HOPITAL`, `ADMIN` | "Correct the number by hand" |

Not live, even though the Gateway has a route for them:

- `GET /api/eligibility/{cin}` exists in `service-donneurs` but is **not routed**
  by the Gateway (`/api/v1/donneurs/**` only). Eligibility therefore keeps using
  the local rule engine, fed with the donor the Gateway just created.
- centres, slots, appointments, donation visits, deferrals, certificates, stock
  reads. The routes exist; the controllers do not.

The app decides this per feature, not with one global switch:

```
USE_MOCKS=false LIVE_FEATURES=donors,requests
```

`LIVE_FEATURES` defaults to `donors,requests`. Do not add `appointments`,
`certificates`, `stock`, `visits` or `deferrals` until their controllers exist;
those screens would show a 404 instead of the demo.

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
`DEMO_*_PASSWORD`, use the new value on the login page.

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

Then run the frontend exactly as in section 3. No `service-don-stock` is needed:
a new request stays `EN_ATTENTE` (202) and stock screens remain on fixtures.

Caveats: data disappears when a service stops; H2 is a test dependency, so do
not use this for the Docker demo or the defense. The H2 profile has been run
end-to-end here: login, donor registration, request creation (202
`EN_ATTENTE`) and request list all answered.

### Smoke test

```powershell
$login = Invoke-RestMethod -Method Post `
  -Uri http://localhost:8080/api/v1/auth/login `
  -ContentType application/json `
  -Body '{"username":"hopital","password":"change-me"}'

$headers = @{ Authorization = "Bearer $($login.token)" }
Invoke-RestMethod -Uri 'http://localhost:8080/api/v1/demandes' -Headers $headers
```

## 3. Run the frontend

```powershell
cd D:\Study\p\SOA_Proj\frontend
flutter pub get
flutter run -d chrome --web-port=3000 `
  --dart-define=USE_MOCKS=false `
  --dart-define=LIVE_FEATURES=donors,requests `
  --dart-define=API_BASE_URL=http://localhost:8080
```

`--web-port=3000` is required: the Gateway's default CORS origin is
`http://localhost:3000`.

In this mode `/login` is the only entry point. The JWT `role` claim chooses the
area, and a signed-in role may only open its own branch (admin keeps the full
demo). The role switcher is replaced by **Sign out**.

## 4. Accounts

| Username | Password (`.env.example`) | Lands on | Live screens |
|---|---|---|---|
| `donor` | `change-me` | `/donor/appeals` | registration, eligibility (local rule engine) |
| `staff` | `change-me` | `/centre/today` | none, demo fixtures |
| `hopital` | `change-me` | `/hospital/requests` | requests list, new request, detail, correction |
| `admin` | `change-me` | `/admin/thresholds` | demo fixtures |

## 5. Manual test script

### A. Login

1. Open `http://localhost:3000`; the app redirects to `/login`.
2. Submit empty fields: both field errors appear, no call is made.
3. `hopital` / `wrong`: "Wrong username or password." and no token.
4. `hopital` / `change-me`: the hospital request list opens.
5. Paste `/centre/today` in the address bar: the router sends you back to
   `/hospital/requests` (role guard).
6. **Sign out**: the token is dropped and `/login` returns.

### B. Hospital request (the main live flow)

1. **New request**: choose a group, component, reason, urgency, quantity and
   (optionally) 2 or 3 family donors.
2. Submit. A 201 means the stock answered immediately (`SATISFAITE`); a 202 is
   the normal demo answer (`EN_ATTENTE` or `APPROVISIONNEMENT_EN_COURS`).
3. The new request appears in **Requests**; open it and check the fields.
4. If the counter is above zero, **Correct the number by hand** sends
   `PATCH /api/v1/demandes/{id}` and the value sticks after a refresh.
5. Refresh the browser: the request is still there (Postgres), which proves it
   is not a fixture.

"Add a certificate" is hidden in live mode: `POST /demandes/{id}/compensations`
is not implemented. The card explains this instead of showing a button that
would 404.

### C. Donor registration

1. Sign out, sign in as `donor`.
2. **Register** (`/donor/register`): use a unique 8-digit CIN, a date of birth
   between 18 and 70, at least 50 kg, and tick *first donation* when relevant.
3. Success goes to eligibility. The answer is computed locally from the donor
   you just created, because the eligibility route is not exposed.
4. Register the same CIN again: the Gateway's 409 is shown as "This ID number is
   already registered."

### D. Everything else

Stock, appointments, certificates, visits, deferrals and appeals still show the
demo fixtures. That is expected with the default `LIVE_FEATURES`; they are not
part of this test.

## 6. If a call fails

| Symptom | Usual cause |
|---|---|
| Browser CORS error | app not on port 3000, or `CORS_ALLOWED_ORIGINS` changed |
| 401 on every call after login | `JWT_SECRET` empty/too short, Gateway restarted, or token expired (1 h) |
| 403 on `POST /demandes` | signed in as `donor`/`staff`, not `hopital`/`admin` |
| 404 on eligibility/stock/appointments | feature not implemented; remove it from `LIVE_FEATURES` |
| Gateway container restarts | `.env` missing `POSTGRES_USER`/`POSTGRES_PASSWORD`/`JWT_SECRET` |
