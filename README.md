# Computer Hardware Store API

REST API for an online PC-parts shop: products and categories (CPU, GPU, Motherboard, RAM, PSU, Case, Storage),
JWT authentication, shopping cart, orders and payments.

> Work in progress. See [docs/PLAN.md](docs/PLAN.md) for the full plan and progress.

## Tech stack
Java 25 · Spring Boot 4.2 · Spring Security · Spring Data JPA · PostgreSQL 18 · Flyway · springdoc (Swagger) · Testcontainers · Docker

## Requirements
- JDK 25
- Docker Desktop (for the database and the tests)
- No Maven install needed: use the included Maven Wrapper (`mvnw` / `mvnw.cmd`)

## Run locally
```bash
# 1. Start PostgreSQL (exposed on localhost:5433)
docker compose up -d

# 2. Start the API
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```
- API: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html

Database settings come from environment variables (`DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`).
Defaults match `compose.yaml`; see `.env.example`.
`JWT_SECRET` (Base64, 64+ bytes) has a dev-only default and must be set in any real environment.

## Authentication
1. `POST /api/v1/auth/register` or `POST /api/v1/auth/login` → returns `accessToken` (15 min) and `refreshToken` (7 days).
2. Send `Authorization: Bearer <accessToken>` on every request (in Swagger UI: the **Authorize** button).
3. When the access token expires, `POST /api/v1/auth/refresh` with the refresh token. Each refresh token works
   only once; reusing an old one logs the user out everywhere.
4. `POST /api/v1/auth/logout` revokes the refresh token.

A development admin is created by Flyway: `admin@hardwarestore.local` / `Admin@12345`. Change it before deploying.

## Run tests
```bash
./mvnw test                   # Docker must be running (Testcontainers starts a throwaway PostgreSQL)
```

## Project structure
```
src/main/java/com/example/hardwarestore
├── auth/       register/login/refresh/logout, JWT service + filter, security rules
├── user/       User entity, profile endpoints (/users/me), admin user list
└── common/     shared code: base entity, error handling, paging DTO, config
src/main/resources
├── application.yml
└── db/migration/   Flyway SQL migrations (V1__..., V2__...)
```
