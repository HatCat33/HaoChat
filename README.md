# HaoChat

HaoChat is an enterprise instant messaging and collaboration system. The current M1 milestone delivers a browser-based internal testing version.

Project layout, module responsibilities and extension rules are documented in `STRUCTURE.md`.

## Prerequisites

- JDK 21
- Docker Desktop with Linux containers enabled

The project uses Maven Wrapper, so a global Maven installation is not required.

## Start local dependencies

```powershell
docker compose up -d
docker compose ps
```

PostgreSQL and Redis bind to localhost only. Credentials in `compose.yaml` are for local development and must not be reused in shared or production environments.

## Build and test

```powershell
.\mvnw.cmd verify
```

The database migration integration test runs when Docker is available and is skipped by Testcontainers when Docker is unavailable.

## Run the server

```powershell
.\mvnw.cmd spring-boot:run
```

Health endpoint: `http://localhost:8080/actuator/health`

Chat page: `http://localhost:8080/chat`

Versioned OpenAPI contract: `http://localhost:8080/openapi/haochat-v1.yaml`

For a packaged JAR, use the bounded review JVM settings from `docs/HAOCHAT_RUN_GUIDE.md`.

Stop local dependencies with `docker compose stop`. Use `docker compose down` to remove containers while keeping named data volumes.

## Automation and user review

Windows scheduled Codex development, WorkBuddy coordination, one-command review startup, IntelliJ setup and user approval steps are documented in `docs/HAOCHAT_AUTOMATION_AND_USER_REVIEW.md`.

For step-by-step startup, shutdown, health checks, logs and IntelliJ instructions, see `docs/HAOCHAT_RUN_GUIDE.md`.
