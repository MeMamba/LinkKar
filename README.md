# LinkKar — Scalable URL Shortener
A Java 21 + Spring Boot link management application with a responsive same-origin dashboard, persistent links, click analytics, authentication and distributed rate limiting.

## Features
- Create random eight-character Base62 links or globally unique custom aliases (3–32 characters).
- HTTP 302 redirect with active/expiration check; disable links (HTTP 410).
- Registration/login with BCrypt and one-hour HS256 JWT; owner-scoped list, analytics and disable APIs.
- Redis cache-aside lookup (up to five minutes, bounded by expiration) and atomic fixed-window distributed rate limiting. Link validity is checked again in the database during each counted redirect.
- PostgreSQL with Flyway migrations, database uniqueness constraints and indexes; JDBC is used for straightforward atomic updates.
- Per-link click counts and UTC 7/30-day analytics. Public abuse-report endpoint stores reports for operator review.
- Responsive vanilla JavaScript frontend served directly by Spring Boot. No external scripts, fonts or frontend build step.
- Docker Compose, GitHub Actions tests and optional GitHub Container Registry workflow.

## Architecture
```mermaid
flowchart LR
  B[Browser / API client] --> S[Spring Boot API]
  S --> R[(Redis: destination cache and limits)]
  S --> P[(PostgreSQL: accounts, links, clicks, reports)]
  S --> B
```
For every redirect, a transaction performs an atomic conditional increment and inserts a click event. This keeps the counter accurate and prevents stale cached links from bypassing expiration or disablement. The database still receives a write per redirect; this is intentionally not a claim of unlimited scalability. Higher-volume deployments can move analytics to durable event queues and aggregate daily counts.

## Run locally (Java 21 and Maven 3.9+)
```bash
mvn clean verify
mvn spring-boot:run
```
Open http://localhost:8080 and create an account. The default development profile uses a persistent H2 database in `./data/` and bounded in-memory rate limits; Redis is disabled. A random development JWT key is generated on each restart unless supplied. Never expose the development profile publicly.

## Run PostgreSQL + Redis stack (Docker)
Install Docker Engine/Desktop with Compose. Copy `.env.example` to `.env`, set a strong unique DB password, and set `JWT_SECRET` to the output of `openssl rand -base64 32`. Keep it private. Then:
```bash
docker compose up --build -d
docker compose logs -f app
curl http://localhost:8080/actuator/health
```
Open http://localhost:8080. To stop without deleting stored data: `docker compose down`.

## API overview
| Method | Route | Authentication |
|---|---|---|
| POST | /api/v1/auth/register | Public |
| POST | /api/v1/auth/login | Public |
| POST | /api/v1/urls | Bearer token |
| GET | /api/v1/urls?page=0&size=25 | Bearer token |
| GET | /api/v1/urls/{id}/analytics?days=7 | Bearer token |
| DELETE | /api/v1/urls/{id} | Bearer token |
| GET | /r/{code} | Public |
| POST | /api/v1/reports | Public |
| GET | /actuator/health | Public |

```bash
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"name":"Demo","email":"demo@example.com","password":"use-a-unique-demo-password"}'
# Copy returned token into your local shell variable TOKEN. Do not commit it.
curl -X POST http://localhost:8080/api/v1/urls \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"originalUrl":"https://example.com","customAlias":"portfolio"}'
curl -i http://localhost:8080/r/portfolio
```
Optional `expiresAt` is ISO-8601 UTC, at most roughly one year in the future. Link codes are case-sensitive. Duplicate alias returns 409; invalid URL 400; unauthorized 401; inaccessible owner resource 404; expired/disabled 410; rate exceeded 429.

## GitHub & live hosting
GitHub repository hosting and the optional GHCR workflow publish source/container artifacts, not a running Java service. GitHub Pages cannot run a Spring Boot backend. To make LinkKar live, deploy the container on a backend-capable host (e.g. your own Linux VM) with persistent PostgreSQL and Redis.
1. Create an empty GitHub repository named LinkKar; use the commands below to push the code.
2. Enable the CI workflow and optionally run **Publish container** to build/push a GHCR image.
3. On a Linux VM with Docker Compose, clone the repository, create a private `.env`, set `PUBLIC_BASE_URL` to your HTTPS domain, and start Compose. The app port is bound to loopback only. Put a trusted HTTPS reverse proxy in front of it; expose only HTTPS (and certificate validation as needed). Do not expose the Redis/PostgreSQL ports.
4. Configure reverse-proxy request size and trusted client-IP rate limiting; app IP limits intentionally do not trust arbitrary forwarded headers. Behind a proxy they apply to the proxy address until that layer is configured. Use HTTPS only in public deployments.
5. Confirm health, registration, creation, redirect, analytics and disablement on the live domain before sharing it.

```bash
git init
git add .
git commit -m "Build LinkKar URL shortener"
git branch -M main
git remote add origin https://github.com/YOUR_USERNAME/LinkKar.git
git push -u origin main
```

## Limitations / next steps
- Public URL shorteners can be abused for phishing. HTTP(S) validation is not reputation screening. Abuse reports require operator review; add verified email, abuse moderation, destination reputation checks and retention/quotas before promoting a public deployment.
- The frontend stores short-lived bearer tokens in sessionStorage. No refresh token, external scripts or cookie credentials; stronger production authentication and account recovery can be added.
- No QR generator or admin UI in this first release. The dashboard summarizes the current page, not the entire user's link inventory.
- H2 integration tests are provided for core flows; CI also runs a real PostgreSQL/Redis stack smoke test. Both require execution and confirmation before claiming they pass. Fixed-window limits allow bursts across window boundaries. Test realistic loads before making throughput claims.
- Keep dependencies patched; perform security review, HTTPS setup, backup and monitoring before public launch.

## Resume (only after verifying)
Built a Spring Boot URL shortener implementing account-scoped REST APIs, collision-safe Base62 aliases, Redis caching and rate limiting, PostgreSQL migrations, click analytics, and Docker/GitHub Actions automation.
