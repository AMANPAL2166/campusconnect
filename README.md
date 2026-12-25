# CampusConnect Backend

![CI](https://github.com/<AMANPAL2166>/campusconnect-backend/actions/workflows/ci.yml/badge.svg)

A campus collaboration platform: discover people by **skills**, post project ideas, and run a
**request → accept → team** workflow. Modular monolith: Spring Boot 3, MySQL 8, Flyway, MinIO (S3 API), Nginx.

## Quick start (Docker only, no Java needed)
```bash
git clone https://github.com/<user>/campusconnect-backend && cd campusconnect-backend
bash scripts/init-env.sh                           # creates .env with a generated JWT secret
docker compose --profile full up -d --build        # MySQL + MinIO + app + Nginx
bash scripts/smoke.sh                              # (set REQUIRE_EMAIL_VERIFICATION=false in .env for this)
```
API at `http://localhost:8081/api/v1`, health at `/healthz`.
With verification on (default), the link is printed in the logs:
`docker compose logs app | grep "DEV EMAIL"` (no real SMTP yet).

## Develop
```bash
docker compose up -d              # MySQL + MinIO only
./mvnw spring-boot:run            # app on :8080
./mvnw verify                     # unit + integration tests (needs Docker: real MySQL via Testcontainers)
```

## Architecture
```mermaid
flowchart LR
    C[Client] --> N[Nginx] --> A[Spring Boot app]
    A --> D[(MySQL)]
    A --> S[(MinIO / S3)]
    C -- image GET --> S
```
Modules: `auth`, `profile`, `social`, `collaboration`, `notification`, `search`, plus `common`.
Boundaries are enforced by an ArchUnit test (`ModuleBoundaryTest`), not by convention.

## What is implemented
| Area | Status |
|---|---|
| Auth: register, email verification, login, refresh rotation + reuse detection, logout | ✅ |
| Profiles, skills (controlled vocabulary) | ✅ |
| Posts (+ image), campus feed, following feed, cursor pagination | ✅ |
| Follow, likes, comments | ✅ |
| Collaboration requests (race-safe state machine) | ✅ |
| Notifications (after-commit events, capped unread poll) | ✅ |
| Search (skills AND, FULLTEXT) | ✅ |
| Messaging, projects/tasks, WebSocket | ❌ planned (V2) |
| Real SMTP sender, TLS, frontend | ❌ not built yet |

## How to verify the claims
| Claim | Check |
|---|---|
| Duplicate follow/like/request is impossible under concurrency | `*ApiIT` tests fire 20 parallel requests at real MySQL |
| Accept vs cancel race has exactly one winner | `CollaborationApiIT#acceptRacingWithCancel...` |
| No N+1 on feed/search pages | statement-count assertions in `PostApiIT`, `SearchApiIT` |
| Uploaded images are sanitized (EXIF dropped) | `ImageSanitizerTest` |
| Module boundaries hold | `ModuleBoundaryTest` |

No throughput or latency numbers are claimed: none have been measured yet.

## Backup and restore (do a restore drill once, an untested backup is not a backup)
```bash
docker compose exec -T mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction --routines campusconnect' | gzip > backup-$(date +%F).sql.gz
gunzip -c backup-YYYY-MM-DD.sql.gz | docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" campusconnect'
```
Images live in the MinIO volume (`minio_data`), back it up separately.

## Known limitations
Dev email mode (logs only), no TLS, no request-id logging, MySQL 8.0 only tested,
`prod` profile deliberately refuses to start until a real mail sender exists.
