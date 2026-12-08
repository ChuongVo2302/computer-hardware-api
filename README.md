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

## Run tests
```bash
./mvnw test                   # Docker must be running (Testcontainers starts a throwaway PostgreSQL)
```

## Project structure
```
src/main/java/com/example/hardwarestore
├── auth/       security config (JWT login comes in Phase 2)
└── common/     shared code: base entity, error handling, paging DTO, config
src/main/resources
├── application.yml
└── db/migration/   Flyway SQL migrations (V1__..., V2__...)
```
