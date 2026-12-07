# BloodNet deployment guide

This document describes the repository as it is today, the Jenkins pipeline in `Jenkinsfile`, and the intended Render + Neon + local-backend deployment. Render and Neon are not deployed by the pipeline. Nothing in this file is a claim that a cloud deployment succeeded.

## A. Project architecture

BloodNet is a blood-donation system split into a Flutter web client, one HTTP gateway, four backend services, and four PostgreSQL databases. Each service has its own database. Services do not share a database.

| Piece | Role | Protocol and port | Database |
|---|---|---|---|
| `frontend` | Flutter web UI, static files served by Nginx | HTTP 3000 | none |
| `gateway` | Spring Boot API gateway, JWT login, routing, CORS | REST 8080 in Compose. The application default is 8090 when `SERVER_PORT` is unset | none |
| `service-donneurs` | Donors, centres, appointments, donation visits, certificates | REST 8081 | `donneurs` |
| `service-demandes` | Hospital requests, compensation, public appeals, stock HTTP facade | REST 8082 | `demandes` |
| `service-don-stock` | Stock and donation effects | HTTP actuator 8083, gRPC 9090 | `stock` |
| `service-cnts` | National blood centre | SOAP 8084, service path `/ws`, WSDL `/ws/cnts.wsdl` | `cnts` |

The browser talks only to the gateway. `API_BASE_URL` is compiled into the Flutter binary and must be an address the browser can reach (`http://localhost:8080` on a laptop, or the public gateway URL in a later cloud build). It must not be a Docker DNS name.

Allowed calls between services:

1. `service-demandes` calls `service-don-stock` with gRPC (`DON_STOCK_GRPC_TARGET`, default `static://service-don-stock:9090`).
2. `service-donneurs` calls `service-don-stock` with gRPC on the same target.
3. `service-don-stock` calls `service-cnts` with SOAP (`CNTS_URL`, default `http://service-cnts:8084/ws`).
4. `service-demandes` can call `service-donneurs` over REST (`DONNEURS_URL`, default `http://service-donneurs:8081`).

The gateway routes HTTP only. `/api/v1/donneurs/**`, `/api/v1/centres/**`, `/api/v1/rendez-vous/**`, `/api/v1/dons/**`, and `/api/v1/certificats/**` go to `DONNEURS_URL`. `/api/v1/demandes/**`, `/api/v1/appels/**`, and `/api/v1/stock/**` go to `DEMANDES_URL`. The gateway does not open gRPC 9090 or the SOAP port.

Java is 21. The Maven wrapper is not in the repository; the agent uses a system Maven 3.9. There are six `pom.xml` files. The pipeline and Compose use these five:

- `gateway/pom.xml`
- `service-donneurs/pom.xml`
- `service-demandes/pom.xml`
- `service-don-stock/pom.xml`
- `service-cnts/pom.xml`

`service-don-stock/service-don-stock/pom.xml` and its Dockerfile are a nested copy. They are not the modules Compose or this pipeline build.

Schema startup is not the same in every service:

- `service-donneurs`: Flyway on, Hibernate `ddl-auto: validate`. The `demo` profile adds `classpath:db/demo`.
- `service-cnts`: Flyway on (`classpath:db/migration`), Hibernate `ddl-auto: none`. `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` have no defaults. The `h2` profile turns Flyway off.
- `service-don-stock`: Flyway off by default, Hibernate `ddl-auto: update`. Compose sets `SPRING_PROFILES_ACTIVE=demo`, and the demo profile enables Flyway only for `classpath:db/demo`.
- `service-demandes`: Flyway off, Hibernate `ddl-auto: update`. `V1__init.sql` is in the tree and is not applied while Flyway stays off.

## B. Existing DevOps configuration

### Dockerfiles

| Image | Dockerfile | Build context | Runtime |
|---|---|---|---|
| Gateway | `gateway/Dockerfile` | repository root | `eclipse-temurin:21-jre-alpine`, user `app`, wget healthcheck on `${SERVER_PORT:-8080}` |
| Donors | `service-donneurs/Dockerfile` | repository root | user `app`, healthcheck on port 8081 |
| Requests | `service-demandes/Dockerfile` | repository root | user `app`, healthcheck on port 8082 |
| Don and stock | `service-don-stock/Dockerfile` | repository root | user `app`, healthcheck on port 8083 |
| CNTS | `service-cnts/Dockerfile` | repository root | user `app`, healthcheck on port 8084 |
| Frontend | `frontend/Dockerfile` | `frontend/` | Flutter 3.44.4 build, then `nginx:1.27-alpine` listening on 3000 |

Build the Java images from the repository root, for example `docker build -f gateway/Dockerfile .`. Build the frontend with `docker build -f frontend/Dockerfile frontend`. Do not build `service-don-stock/service-don-stock/Dockerfile`.

The Java Dockerfiles are multi-stage: `maven:3.9-eclipse-temurin-21` (the gateway pins `maven:3.9.9-eclipse-temurin-21`) compiles the module, then a JRE image runs it as `app`. The frontend image clones Flutter during `docker build`. `USE_MOCKS`, `API_BASE_URL`, `HOSPITAL_ID`, `HOSPITAL_NAME`, and `CENTRE_ID` are build arguments, so a URL change requires a new image.

`frontend/nginx.conf` listens on port 3000 and uses `try_files` so the Flutter router can reload a deep link. The root `.dockerignore` excludes `.env`, `target/`, and Git metadata from the Java build context. `frontend/.dockerignore` applies only to the frontend context.

### Docker Compose

`docker-compose.yml` is the stack definition. `docker-compose.dev.yml` is an optional overlay that publishes the four database ports on the host. The default Compose file does not publish PostgreSQL.

Network: one user-defined network, `bloodnet`.

Volumes, all on PostgreSQL 18 at `/var/lib/postgresql`:

- `donneurs-db-data`
- `demandes-db-data`
- `stock-db-data`
- `cnts-db-data`

`POSTGRES_USER` and `POSTGRES_PASSWORD` are required (`:?`). `docker compose` refuses to start, and `docker compose config` refuses to render, until both are set. Application containers use `restart: unless-stopped`. Database containers rely on Compose healthchecks and have no restart policy.

Host ports published by `docker-compose.yml`:

| Host | Container | Service |
|---|---|---|
| `FRONTEND_PORT` (3000) | 3000 | frontend |
| `SERVER_PORT_GATEWAY` (8080) | same | gateway |
| `SERVER_PORT_CNTS` (8084) | same | service-cnts |
| `GRPC_PORT` (9090) | same | service-don-stock gRPC |

`service-donneurs` (8081), `service-demandes` (8082), and the Don & Stock actuator (8083) are reachable only on `bloodnet`. The four databases are reachable only on `bloodnet` at port 5432.

`docker-compose.dev.yml` adds host ports 5433, 5435, 5436, and 5434. Use it only on a trusted machine. Do not publish those ports on a public interface.

### GitHub Actions

`.github/workflows/ci.yml` runs on `main`, `develop`, and pull requests. It packages, tests, and runs `docker build -f <service>/Dockerfile .` for the five Java services. It does not build `frontend/Dockerfile`. A smoke job runs `scripts/smoke.sh` when the change filter asks for it. Jenkins does not replace this workflow.

### Jenkins

`Jenkinsfile` is the declarative pipeline described in section C. The shell commands live in `ci/jenkins/`. The pipeline does not deploy.

## C. Jenkins pipeline

### Required Jenkins environment

Install on the agent, not as Jenkins plugins:

- Git
- JDK 21, and `JAVA_HOME` pointing at it
- Apache Maven 3.9, with that JDK first on `PATH` (`mvn -version` must report Java 21)
- Docker Engine
- Docker Compose v2 (`docker compose`, including `docker compose config --quiet`)

The operating-system user that runs the agent must be allowed to use the Docker daemon. Membership of the `docker` group, or an equivalent Docker Desktop permission, is an agent setup step. The pipeline checks `docker info` and stops if that access is missing. Do not assume a fresh Jenkins install has it.

The controller needs these plugins:

- Pipeline (Declarative Pipeline)
- Git (for `checkout scm`)
- JUnit (test report publisher)
- Credentials Binding (not used by the current stages; required before any later stage reads a secret)

Docker Pipeline is not required. The Jenkinsfile calls the `docker` binary.

The job must be a Pipeline job whose script comes from SCM, with script path `Jenkinsfile`. `checkout scm` is the Checkout stage. A pasted script with no SCM connection cannot complete that stage.

Each stage runs `bash ci/jenkins/<script>.sh`. Those scripts use bash (`set -o pipefail` and `[[ ]]`). The agent must have bash on `PATH`. The Jenkinsfile does not use Windows `bat` steps. On this workstation the shell is PowerShell, so a full Jenkins replay needs a Linux agent, or an agent container, that can run bash and Docker. The shell scripts are the commands for the stages; the Jenkinsfile only orders them and publishes JUnit and the image report.

No credential, JWT secret, Neon URL, or database password is stored in the Jenkinsfile. `docker compose config` still needs `POSTGRES_USER` and `POSTGRES_PASSWORD` because of the `:?` placeholders. If those variables are unset, the Validate stage exports the literal `compose-validate` for that process only. That value is not a credential and is not used to start PostgreSQL. When a later stage needs a real secret, bind a Jenkins credential. Do not commit the secret.

### Stages

**1. Checkout.** Runs `ci/jenkins/show-revision.sh`. `checkout scm`, then `git rev-parse` for the branch and the full commit SHA. The log shows the branch, the Jenkins branch variables, the SHA, and `git log -1`. A failed checkout fails the build.

**2. Validate Docker Configuration.** Runs `ci/jenkins/validate-docker.sh`. `docker info` confirms daemon access. The stage checks the six Dockerfiles listed above and prints a note when the unused nested Don & Stock Dockerfile is present. It then runs `docker compose config --quiet`. Invalid Compose, a missing Dockerfile, or a daemon permission error fails the build before Maven or image builds start. The rendered Compose file is not printed, because a real password in the environment would otherwise appear in the log.

**3. Build and Test Backend.** Runs `ci/jenkins/test-backend.sh`. The stage rejects the build unless `mvn -version` reports Java 21 and Apache Maven 3.9. It runs `mvn -f <module>/pom.xml -B -ntp test` for the five live modules, in order. Surefire writes JUnit XML under each module's `target/surefire-reports/`. The JUnit plugin publishes those five paths even when the stage fails. `gateway`, `service-donneurs`, `service-demandes`, and `service-cnts` must produce at least one XML report. The live `service-don-stock` module has no tests; the nested copy is not compiled. A missing report for that one module is a note, not a failure.

**4. Build Frontend.** Runs `ci/jenkins/build-frontend.sh`. `docker build -f frontend/Dockerfile` with context `frontend/`. Build arguments default to the same public values as the Dockerfile (`USE_MOCKS=false`, `API_BASE_URL=http://localhost:8080`, and the hospital and centre identifiers). The tag is `bloodnet/frontend:<commit>`. This stage clones Flutter and is expected to take many minutes.

**5. Build Backend Docker Images.** Runs `ci/jenkins/build-backend-images.sh`. For each of the five Java services, `docker build -f <module>/Dockerfile -t bloodnet/<module>:<commit> .` from the repository root. The nested Dockerfile is not selected.

**6. Docker Image Validation.** Runs `ci/jenkins/validate-images.sh`. `docker image inspect` checks that all six tags exist and that each has a `HEALTHCHECK`. The five Java images must have runtime user `app`. The frontend image is `nginx:1.27-alpine`; its user is reported and is not required to be `app`, because the existing Dockerfile does not add one. The report is `image-validation.txt`, archived on the build.

**7. Pipeline Summary.** Runs `ci/jenkins/summary.sh`. On the success path this stage prints the SHA, the branch, the modules that were tested, and the six image tags. If an earlier stage fails, Jenkins does not enter this stage. The `post` block still prints the SHA, the branch, and `currentBuild.currentResult`, then `ci/jenkins/cleanup-images.sh` deletes the six `bloodnet/*:<commit>` tags. Compose images named by the project are left in place. The build log states that Render and Neon were not deployed.

### Run it locally without a full Jenkins job

The stage scripts can run without Jenkins. From the repository root, with bash (Git Bash on this machine):

```text
export JAVA_HOME="/c/Program Files/Java/jdk-21.0.11"
export PATH="$JAVA_HOME/bin:$PATH"
export POSTGRES_USER=compose-validate
export POSTGRES_PASSWORD=compose-validate
export GIT_COMMIT="$(git rev-parse HEAD)"
export GIT_BRANCH_NAME="$(git rev-parse --abbrev-ref HEAD)"
bash ci/jenkins/show-revision.sh
bash ci/jenkins/validate-docker.sh
bash ci/jenkins/test-backend.sh
```

Image stages, still without Jenkins:

```text
bash ci/jenkins/build-frontend.sh
bash ci/jenkins/build-backend-images.sh
bash ci/jenkins/validate-images.sh
bash ci/jenkins/summary.sh
bash ci/jenkins/cleanup-images.sh
```

The same checks in PowerShell, without the bash scripts:

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.11"
$env:Path = "$env:JAVA_HOME\bin;" + $env:Path
java -version
& "C:\Maven\apache-maven-3.9.14\bin\mvn.cmd" -version

$env:POSTGRES_USER = "compose-validate"
$env:POSTGRES_PASSWORD = "compose-validate"
docker info
docker compose version
docker compose config --quiet

$files = @(
  "gateway/Dockerfile",
  "service-donneurs/Dockerfile",
  "service-demandes/Dockerfile",
  "service-don-stock/Dockerfile",
  "service-cnts/Dockerfile",
  "frontend/Dockerfile"
)
$files | ForEach-Object { if (-not (Test-Path $_)) { throw "Missing $_" } }

foreach ($module in @("gateway","service-donneurs","service-demandes","service-don-stock","service-cnts")) {
  & "C:\Maven\apache-maven-3.9.14\bin\mvn.cmd" -f "$module/pom.xml" -B -ntp test
}
```

Set `JAVA_HOME` to the JDK 21 install on that machine if the path above differs. Maven must print `Java version: 21`.

A frontend image build, from the repository root:

```powershell
docker build -f frontend/Dockerfile `
  --build-arg USE_MOCKS=false `
  --build-arg API_BASE_URL=http://localhost:8080 `
  --build-arg HOSPITAL_ID=lieu-chu-hbs `
  --build-arg "HOSPITAL_NAME=CHU Habib Bourguiba Sfax" `
  --build-arg CENTRE_ID=1 `
  -t bloodnet/frontend:local `
  frontend
```

Java images:

```powershell
foreach ($module in @("gateway","service-donneurs","service-demandes","service-don-stock","service-cnts")) {
  docker build -f "$module/Dockerfile" -t "bloodnet/${module}:local" .
}
```

### Run it in Jenkins

1. Install the tools and plugins listed above. Confirm `docker info` works as the agent user.
2. Create a Pipeline job, or a multibranch job, that loads `Jenkinsfile` from this repository.
3. Run the job. A green build means compile, unit tests, Compose validation, and image builds passed. It does not mean Render or Neon is live.
4. When the controller has the CLI and the job's Jenkins is reachable, the syntax check is:

```text
java -jar jenkins-cli.jar -s <jenkins-url> declarative-linter < Jenkinsfile
```

That command needs a running Jenkins with the Declarative Pipeline plugin. It is not part of the repository.

## D. Deployment architecture

The target is a hybrid layout. Only the public HTTP edge is hosted on Render. The four backend services stay in Docker Compose on one machine so REST, gRPC, and SOAP keep using the `bloodnet` network. Neon holds the four databases, one Neon project, four database names. PostgreSQL ports are never published to the internet.

```mermaid
flowchart LR
  browser[Browser]
  subgraph render [Render]
    fe[Flutter Nginx frontend]
    gw[Spring Boot gateway]
  end
  subgraph local [Local Docker Compose on bloodnet]
    don[service-donneurs REST 8081]
    dem[service-demandes REST 8082]
    stock[service-don-stock HTTP 8083 and gRPC 9090]
    cnts[service-cnts SOAP 8084]
  end
  subgraph neon [Neon one project]
    db1[(donneurs)]
    db2[(demandes)]
    db3[(stock)]
    db4[(cnts)]
  end
  browser -->|HTTPS| fe
  browser -->|HTTPS| gw
  gw -->|Cloudflare Tunnel HTTPS| don
  gw -->|Cloudflare Tunnel HTTPS| dem
  don -->|gRPC on bloodnet| stock
  dem -->|gRPC on bloodnet| stock
  dem -->|REST on bloodnet| don
  stock -->|SOAP on bloodnet| cnts
  don --> db1
  dem --> db2
  stock --> db3
  cnts --> db4
```

Render services to create later, each from its existing Dockerfile:

- Frontend: Docker web service, build context `frontend`, Dockerfile `frontend/Dockerfile`. Build arguments include the public gateway URL and `USE_MOCKS=false`.
- Gateway: Docker web service, build context repository root, Dockerfile `gateway/Dockerfile`.

Do not create Render services for the four backends. Render cannot run this Compose file as one service, and five Spring Boot JVMs are not a realistic Render Free target.

Neon, later:

- One project.
- Databases `donneurs`, `demandes`, `stock`, and `cnts`.
- JDBC URLs with `sslmode=require`, preferably the pooled Neon host.
- A small Hikari limit per service, for example `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=5`, so four services do not open the default pool of about ten connections each.

Local machine, later:

- `docker compose up` for the four backends and, while the databases are still local, the four Postgres containers.
- When a service is pointed at Neon, its `SPRING_DATASOURCE_URL` changes and that local Postgres container is no longer required for that service. The service containers themselves stay on `bloodnet`.
- gRPC `9090` and SOAP `8084` stay on that network. They are not routed through Render.

Cloudflare Tunnel is the candidate path from the Render gateway to the local HTTP services. Run `cloudflared` on the `bloodnet` network so it can resolve `service-donneurs` and `service-demandes`. That does not require publishing 8081 or 8082 on the host, and it does not publish PostgreSQL. Two public hostnames are enough: one for donors, one for requests. The gateway's `DONNEURS_URL` and `DEMANDES_URL` become those `https://` origins.

gRPC does not fit that HTTP tunnel. The clients are configured as `static://service-don-stock:9090` (plaintext gRPC on the Docker network). A Cloudflare public hostname is HTTPS on port 443. It does not expose container port 9090, and a normal HTTP ingress does not carry this plaintext gRPC. The hybrid layout avoids that problem: `service-donneurs` and `service-demandes` stay on the same machine as `service-don-stock`, so gRPC never leaves `bloodnet`. SOAP from Don & Stock to CNTS stays on `bloodnet` for the same reason. If a later design moves a gRPC client off the machine, the workable options are a private network such as WireGuard or Tailscale, or a paid TCP proxy. Either option needs a new `DON_STOCK_GRPC_TARGET` and a test. Neither option is implemented here. Do not merge services to avoid the port.

## E. Environment variables and secrets

Names only. Values live outside Git. `.env` is gitignored. `.env.example` lists local placeholders and is not a production secret store.

### Jenkins

Current stages need no Jenkins credential. The Validate stage may see `POSTGRES_USER` and `POSTGRES_PASSWORD` in the process environment. Leave them unset in Jenkins so the stage uses the non-secret interpolation stub, or bind them from a Jenkins credential if you do not want that stub. Do not put `JWT_SECRET`, demo passwords, or Neon URLs in the job configuration as plain text.

Future deploy steps, not present in this Jenkinsfile, should use Credentials Binding for any Render deploy hook. Prefer a deploy hook over a Render API token. The hook URL is a secret.

### Render

Frontend build arguments (they are fixed at image build, not read at container start):

- `USE_MOCKS`
- `API_BASE_URL` (public gateway origin)
- `HOSPITAL_ID`
- `HOSPITAL_NAME`
- `CENTRE_ID`

Gateway runtime environment:

- `SERVER_PORT` (must be the port Render routes to; Render injects `PORT`, and this image listens on `SERVER_PORT`)
- `DONNEURS_URL`
- `DEMANDES_URL`
- `GATEWAY_CONNECT_TIMEOUT_MS`
- `GATEWAY_RESPONSE_TIMEOUT`
- `CORS_ALLOWED_ORIGINS` (the public frontend origin)
- `JWT_SECRET`
- `DEMO_DONOR_USER`, `DEMO_DONOR_PASSWORD`
- `DEMO_STAFF_USER`, `DEMO_STAFF_PASSWORD`
- `DEMO_HOPITAL_USER`, `DEMO_HOPITAL_PASSWORD`
- `DEMO_ADMIN_USER`, `DEMO_ADMIN_PASSWORD`

`DEMO_*_USERNAME` overrides `DEMO_*_USER` when both are set. An empty demo password prevents the gateway from starting.

### Neon

For each of the four services, replace the Compose host (`donneurs-db`, `demandes-db`, `stock-db`, `cnts-db`) with that service's Neon URL:

- `SPRING_DATASOURCE_URL` ending in `?sslmode=require`
- `SPRING_DATASOURCE_USERNAME`
- `SPRING_DATASOURCE_PASSWORD`
- `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE`

Database names: `DONNEURS_DB_NAME`, `DEMANDES_DB_NAME`, `STOCK_DB_NAME`, `CNTS_DB_NAME`.

### Docker Compose

Copy `.env.example` to `.env` for a local stack. Compose reads that file. The frontend build arguments come from the root `.env`, not from `frontend/.env`.

Shared and service variables used by the current Compose file:

- `POSTGRES_USER`, `POSTGRES_PASSWORD`
- `DONNEURS_DB_NAME`, `DEMANDES_DB_NAME`, `STOCK_DB_NAME`, `CNTS_DB_NAME`
- `SPRING_PROFILES_ACTIVE`
- `SERVER_PORT_GATEWAY`, `SERVER_PORT_DONNEURS`, `SERVER_PORT_DEMANDES`, `SERVER_PORT_DON_STOCK`, `SERVER_PORT_CNTS`, `GRPC_PORT`
- `DONNEURS_URL`, `DEMANDES_URL`, `DON_STOCK_GRPC_TARGET`, `CNTS_URL`
- `GATEWAY_CONNECT_TIMEOUT_MS`, `GATEWAY_RESPONSE_TIMEOUT`, `CORS_ALLOWED_ORIGINS`, `JWT_SECRET`
- `GRPC_DEADLINE_MS`, `SOAP_TIMEOUT_MS`, `RETRY_JOBS_INTERVAL_SEC`
- `CNTS_LATENCY_MS`, `CNTS_FAIL_RATE`
- `AGE_MIN`, `AGE_MAX`, `AGE_PREMIER_DON_MAX`, `POIDS_MIN_KG`, `VOLUME_PRELEVEMENT_ML`, `REPOS_MIN_MINUTES`, `CRENEAU_CAPACITE_DEFAUT`
- `COMPENSATION_MIN`, `COMPENSATION_MAX`
- `DELAI_QUALIFICATION_SEC`, `DELAI_LIVRAISON_SEC`
- `FRONTEND_PORT`, `USE_MOCKS`, `API_BASE_URL`, `HOSPITAL_ID`, `HOSPITAL_NAME`, `CENTRE_ID`
- `DEMO_DONOR_USER`, `DEMO_DONOR_PASSWORD`, `DEMO_STAFF_USER`, `DEMO_STAFF_PASSWORD`, `DEMO_HOPITAL_USER`, `DEMO_HOPITAL_PASSWORD`, `DEMO_ADMIN_USER`, `DEMO_ADMIN_PASSWORD`

`VITE_API_BASE_URL` and `VITE_USE_MOCKS` remain in `.env.example` for older notes. The Flutter image reads the Docker build arguments, not those `VITE_` names.

## F. Known limitations and risks

### Verified in this repository

- Compose will not render without `POSTGRES_USER` and `POSTGRES_PASSWORD`.
- Default Compose does not publish 8081, 8082, 8083, or any database port. gRPC 9090, SOAP 8084, the gateway, and the frontend are published.
- `docker-compose.dev.yml` publishes the four database ports on the host.
- The gateway application listens on `SERVER_PORT`, and its YAML default is 8090 when that variable is absent. Compose sets 8080.
- Nginx in `frontend/nginx.conf` listens on 3000 only.
- `API_BASE_URL` and `USE_MOCKS` are Docker build arguments.
- Java image healthchecks for donors, requests, Don & Stock, and CNTS use fixed ports 8081, 8082, 8083, and 8084. The gateway image healthcheck uses `SERVER_PORT`.
- Flyway and Hibernate settings differ across the four services, as listed in section A.
- GitHub Actions builds the five Java images and does not build the frontend.
- The live Don & Stock Maven module has no unit tests. Tests under `service-don-stock/service-don-stock/` belong to the unused nested tree.
- The gateway routes HTTP to donors and requests only. gRPC and SOAP targets are Docker DNS names inside Compose.
- Demo gateway users fail startup when their password is empty.

### Platform limits to confirm on the account

These are product constraints to plan for. They have not been exercised against a BloodNet Render or Neon account in this task.

- Render Free web services are documented at 512 MB RAM and spin down after inactivity. The first request after sleep is a cold start.
- Render Free does not provide a private network between services.
- Render runs one container per web service. It does not run this Compose project as a single service.
- A Render web service proxies one HTTP port. Don & Stock's second listener, gRPC 9090, cannot be that same proxied port.
- Render injects `PORT`. The Spring images do not read `PORT`.
- A free workspace has a monthly instance-hour allowance. Five JVMs plus a frontend would spend it quickly and would not fit 512 MB each in a useful way.
- Neon requires TLS. The JDBC URL must include `sslmode=require`. Free compute also limits connections, so the pools must be capped.
- Cloudflare Tunnel public hostnames terminate HTTPS on 443. They are not a raw publish of port 9090. Whether this plaintext gRPC server can be placed behind a Tunnel HTTP/2 origin is untested, and the hybrid plan does not do that.

### Not solved in this task, and why

- Frontend on Render must listen on Render's `PORT`, while Nginx is fixed at 3000. A later change can template `nginx.conf` with `envsubst` and leave the Flutter application untouched. That change is not made here because this task stops at the pipeline and the written plan.
- Gateway on Render must set `SERVER_PORT` to the port Render routes to. A start command such as `sh -c 'SERVER_PORT="$PORT" java -jar /app/app.jar'` is a Render setting, not an application change. It is untested.
- Pointing the four JDBC URLs at Neon is an environment change. It is not done here. Migration behavior on a fresh Neon database still has to be tested, especially `service-demandes` with Flyway off and Hibernate `update`, and Don & Stock demo Flyway versus a non-demo profile.
- Adding `cloudflared` to Compose is a later DevOps change. The current Compose file is unchanged.

## G. Deployment roadmap

1. Complete `Jenkinsfile`. Done in this repository. It has not been executed on a Jenkins controller as part of this task.
2. Run the pipeline checks locally with the PowerShell commands in section C, then a Linux agent if one is available.
3. Run the pipeline in Jenkins until the build is green and the JUnit report is published.
4. Create one Neon project.
5. Create the four databases `donneurs`, `demandes`, `stock`, and `cnts`.
6. Configure the four JDBC URLs with `sslmode=require`, distinct users or the Neon role, and a Hikari maximum of 5 or lower.
7. Point one local backend at Neon and confirm it becomes healthy. Repeat for the other three. Do not open PostgreSQL to the internet.
8. Configure the Render frontend service from `frontend/Dockerfile`, with `API_BASE_URL` set to the public gateway and `USE_MOCKS=false`. Resolve the Nginx `PORT` mismatch before expecting a healthy service.
9. Configure the Render gateway service from `gateway/Dockerfile`. Set `SERVER_PORT` from Render's `PORT`, set CORS to the frontend origin, and set `DONNEURS_URL` and `DEMANDES_URL` to the tunnel hostnames.
10. Run Cloudflare Tunnel on `bloodnet` for HTTP 8081 and HTTP 8082 only. Leave gRPC 9090 and SOAP on the local network. Do not publish database ports.
11. Verify REST through the gateway, gRPC between the local services, and SOAP from Don & Stock to CNTS.
12. Execute the acceptance list in section H.
13. Rehearse the defense-day procedure in section I on the same machine that will be used for the demonstration.

## H. Acceptance testing

- [ ] Jenkins job loads `Jenkinsfile` from SCM and finishes green.
- [ ] Maven tests for the five live modules finish, and the JUnit publisher shows the reports that exist.
- [ ] `bloodnet/frontend:<sha>` and the five `bloodnet/<service>:<sha>` images are created, then removed by the pipeline `post` block.
- [ ] `docker compose config --quiet` succeeds with `POSTGRES_USER` and `POSTGRES_PASSWORD` set.
- [ ] Frontend answers on port 3000.
- [ ] Gateway health answers on its published port.
- [ ] A REST call through the gateway reaches donors and requests.
- [ ] gRPC on 9090 stays inside `bloodnet` and a client call from donors or requests succeeds.
- [ ] SOAP from Don & Stock reaches `http://service-cnts:8084/ws`.
- [ ] Each service connects only to its own database.
- [ ] Data written before a restart is still present after the service and the database come back.
- [ ] After a Render idle sleep, the next frontend and gateway request recovers without a manual restart.
- [ ] After the local backends are restarted, the tunnel hostnames answer again and the gateway can route.
- [ ] The tunnel process is up before the demonstration, and no PostgreSQL port is reachable from outside the machine.

Items that depend on Render, Neon, or the tunnel cannot be checked until those steps are actually performed.

## I. Defense-day procedure

Do this on the demonstration machine before the jury arrives. Do not treat a green Jenkins build as a running production system.

1. Confirm `.env` exists and is not committed. `POSTGRES_USER`, `POSTGRES_PASSWORD`, `JWT_SECRET`, and the four `DEMO_*_PASSWORD` values are set. `API_BASE_URL` is `http://localhost:8080` for a fully local demo, or the public gateway URL if the jury uses Render.
2. Start the local stack from the repository root: `docker compose up -d --wait`. Do not add `docker-compose.dev.yml` on a network other people can reach.
3. Check `docker compose ps`. The four databases, four backends, gateway, and frontend should be healthy for a fully local demo. If the databases are Neon, the matching local database container can be stopped, and the backend containers must still be healthy.
4. Start the Cloudflare Tunnel only if the gateway is the Render instance. The tunnel must publish donors and requests, and nothing else. Skip the tunnel when the browser and the gateway are both on localhost.
5. Open the frontend. For a local demo that is `http://localhost:3000`. For Render, open the Render frontend URL.
6. Open gateway health: `http://localhost:8080/actuator/health` locally, or the Render gateway URL plus `/actuator/health`. Expect a healthy status.
7. Log in with a demo user, load a donor page, and confirm the gateway is not returning 503.
8. If the jury will watch stock or a donation write, confirm `service-don-stock` and `service-cnts` are healthy on `bloodnet`. Port 9090 is gRPC; a browser request to it is not a health check.
9. Keep the machine awake. Render Free sleeps when idle, so open the Render URLs a few minutes before the demonstration if those services are in use.
10. If a local container is unhealthy, `docker compose logs <service>` and restart that service. Do not rebuild the Flutter image during the demonstration unless `API_BASE_URL` is wrong: that value is baked into the image.
