# Flutter web build, then a static Nginx server.
# Build context is the frontend directory:
#   docker build -f frontend/Dockerfile frontend
#
# The SDK revision is the one recorded in frontend/.metadata.
# API_BASE_URL is the Gateway address the browser uses (the published host port),
# not the Docker DNS name. USE_MOCKS is compiled in by --dart-define.
FROM debian:bookworm-slim AS build

RUN apt-get update && apt-get install -y --no-install-recommends \
        ca-certificates curl git unzip xz-utils zip \
    && rm -rf /var/lib/apt/lists/*

ENV FLUTTER_HOME=/opt/flutter
ENV PATH="${FLUTTER_HOME}/bin:${PATH}"
ENV PUB_CACHE=/root/.pub-cache

RUN git clone --depth 1 --branch 3.44.4 https://github.com/flutter/flutter.git "$FLUTTER_HOME" \
    && git config --global --add safe.directory "$FLUTTER_HOME" \
    && flutter config --no-analytics --enable-web \
    && flutter precache --web

WORKDIR /app

COPY pubspec.yaml pubspec.lock ./
RUN flutter pub get

COPY . .

ARG USE_MOCKS=false
ARG API_BASE_URL=http://localhost:8080
ARG LIVE_FEATURES=donors,appointments,visits,deferrals,certificates,requests,appeals,stock
ARG HOSPITAL_ID=lieu-chu-hbs
ARG HOSPITAL_NAME=CHU Habib Bourguiba Sfax
ARG CENTRE_ID=1

RUN flutter pub get \
    && flutter build web --release \
        --dart-define=USE_MOCKS=${USE_MOCKS} \
        --dart-define=API_BASE_URL=${API_BASE_URL} \
        --dart-define=LIVE_FEATURES=${LIVE_FEATURES} \
        --dart-define=HOSPITAL_ID=${HOSPITAL_ID} \
        --dart-define=HOSPITAL_NAME="${HOSPITAL_NAME}" \
        --dart-define=CENTRE_ID=${CENTRE_ID}

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/build/web /usr/share/nginx/html
EXPOSE 3000
HEALTHCHECK --interval=10s --timeout=3s --start-period=10s --retries=6 \
  CMD wget -q -O - http://127.0.0.1:3000/ | grep -q html
