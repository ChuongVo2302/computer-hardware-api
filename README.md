# Computer Hardware Store API

[![CI](https://github.com/ChuongVo2302/computer-hardware-api/actions/workflows/ci.yml/badge.svg)](https://github.com/ChuongVo2302/computer-hardware-api/actions/workflows/ci.yml)

REST API for an online PC-parts shop: a product catalog (CPU, GPU, Motherboard, RAM, PSU, Case, Storage),
JWT authentication and a shopping cart.

Built with Spring Boot as a backend portfolio project. It covers the parts a real shop needs: secure login with
refresh tokens, product search with filters and paging, and a cart that respects stock limits.
It is tested end to end against a real PostgreSQL.

## Highlights
- **JWT auth with refresh-token rotation**: short-lived access tokens, single-use refresh tokens stored in the DB.
  Reusing an old refresh token is treated as theft and logs the user out everywhere.
- **Product search** with JPA Specifications: filter by category, brand, price range and text, with whitelisted sorting.
  Specs are stored as JSONB.
- **Shopping cart**: one cart per customer; adding a product again adds to its quantity, capped at 10 per product
  and never more than the stock.
- **Consistent JSON errors** for every failure (validation, 401/403, 404, 409 conflicts, bad parameters).
- **Tests**: unit tests for business rules, and integration tests over real HTTP and PostgreSQL (Testcontainers),
  including one test of the full shopping journey. JaCoCo enforces service-layer coverage.
- **Docker + CI**: multi-stage, layered image running as a non-root user with a healthcheck; GitHub Actions runs
  every test, then builds the image and calls the running app.

## Tech stack
Java 25 · Spring Boot 4.2 · Spring Security · Spring Data JPA (Hibernate) · PostgreSQL 18 · Flyway ·
jjwt · springdoc-openapi (Swagger UI) · JUnit 5 · Mockito · Testcontainers · JaCoCo · Docker Compose · GitHub Actions

## Quick start
### Everything in Docker (only Docker needed)
```bash
docker compose --profile app up -d --build    # PostgreSQL + the API, waits for the database first
docker compose --profile app down             # stop (add -v to also delete the data)
```

### For development (JDK 25 + Docker)
No Maven install is needed: use the included wrapper (`mvnw` / `mvnw.cmd`).
```bash
docker compose up -d              # PostgreSQL 18 only, on localhost:5433
./mvnw spring-boot:run            # Windows: .\mvnw.cmd spring-boot:run
```

Either way:
- API: http://localhost:8080/api/v1
- Swagger UI: http://localhost:8080/swagger-ui.html (use **Authorize** to paste an access token)
- Health check: http://localhost:8080/actuator/health

Flyway creates the schema and seeds 7 categories, 13 brands, 14 sample products and a development admin:
`admin@hardwarestore.local` / `Admin@12345` (change it before deploying anywhere).

### Try the whole flow
In Swagger UI or any HTTP client:
1. `POST /auth/register` → copy the `accessToken`
2. `GET /products?category=gpu&sort=price,asc` → pick a product id
3. `POST /cart/items` `{"productId": 1, "quantity": 1}`
4. `PATCH /cart/items/{id}` `{"quantity": 3}`, then `GET /cart` → see the items, total quantity and subtotal
5. `POST /auth/refresh` with the `refreshToken` → a new token pair; `POST /auth/logout` to end the session

## Configuration
All settings have local-dev defaults in `application.yml` and can be overridden with environment variables
(see `.env.example`).

| Variable | Default | Purpose |
|---|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` | `localhost`, `5433`, `hardwarestore`, ... | Database (matches `compose.yaml`) |
| `JWT_SECRET` | dev-only key | Base64 key, 64+ bytes. **Must be set** in any real environment |
| `JWT_ACCESS_TOKEN_TTL`, `JWT_REFRESH_TOKEN_TTL` | `15m`, `7d` | Token lifetimes |
| `SERVER_PORT` | `8080` | HTTP port (when run with `mvnw`) |
| `APP_PORT` | `8080` | Host port for the API container (`compose.yaml`) |

In Docker, `compose.yaml` passes `.env` to the app and points it at the `postgres` service itself.

## API overview
All endpoints are under `/api/v1`. Full request/response schemas are in Swagger UI.

| Area | Endpoints | Who |
|---|---|---|
| Auth | `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` | public |
| Profile | `GET`, `PUT /users/me` | logged in |
| Catalog | `GET /categories`, `/brands`, `/products` (search), `/products/{slug}` | public |
| Catalog admin | `POST/PUT/DELETE /categories`, `/brands`, `/products`; `PATCH /products/{id}/stock` | ADMIN |
| Cart | `GET /cart`, `POST /cart/items`, `PATCH`/`DELETE /cart/items/{id}`, `DELETE /cart` | CUSTOMER |
| Admin | `GET /admin/users` | ADMIN |

**Authentication:** send `Authorization: Bearer <accessToken>`. When it expires, call `/auth/refresh` with the
refresh token to get a new pair. Each refresh token works only once.

**Product search:** `GET /products?category=gpu&brand=nvidia&minPrice=300&maxPrice=700&q=rtx&sort=price,asc&page=0&size=20`.
`q` is split into words on spaces and hyphens, and every word must appear in the name or SKU, in any order
(`q=core i5 14600k` and `q=intel-core-i5` both find "Intel Core i5-14600K").
Sort by `name`, `price` or `createdAt`. Deleted products are hidden from the catalog but kept in the database.

**Cart rules:** one cart per customer. Adding a product again adds to its quantity, up to 10 per product and never
more than the stock. Prices in the cart are live, and adding to the cart does not reserve stock.

### Errors
Every error has the same shape:
```json
{
  "timestamp": "2026-12-08T10:15:30Z",
  "status": 409,
  "error": "Conflict",
  "message": "Only 2 of 'AMD Ryzen 7 7800X3D' left in stock",
  "path": "/api/v1/cart/items"
}
```
Validation errors (400) also list each bad field, e.g. `"fieldErrors": {"phone": "must be a valid phone number"}`.

## Tests
```bash
./mvnw test      # unit + integration tests; Docker must be running (Testcontainers starts a throwaway PostgreSQL)
./mvnw verify    # same, plus the coverage check
```
- **Unit tests** (`*Test`): service business rules with JUnit 5 + Mockito, with no Spring and no database.
- **Integration tests** (`*IT`): `@SpringBootTest` + MockMvc against a real PostgreSQL 18 in Testcontainers,
  covering security rules, product search, the cart and error responses.
- **End-to-end test**: [`BuyingJourneyIT`](src/test/java/com/example/hardwarestore/BuyingJourneyIT.java) follows
  one customer from sign-up through search and filling the cart to token refresh and logout.

Coverage report: `target/site/jacoco/index.html` (written by `./mvnw test`). `./mvnw verify` fails if any
service class drops below 70% line coverage.

### CI
[GitHub Actions](.github/workflows/ci.yml) runs on every push to `main` and every pull request:
1. **Build and test**: `./mvnw verify` (all tests + coverage check); the JaCoCo report is uploaded as an artifact.
2. **Docker image smoke test**: builds the image, starts it with PostgreSQL via `compose.yaml`, waits until both
   are healthy, then calls `/actuator/health` and the catalog.

## Project structure
Package by feature; each feature has `controller → service → repository`, and entities are never returned
directly (DTOs only).
```
src/main/java/com/example/hardwarestore
├── auth/       register/login/refresh/logout, JWT service + filter, security rules
├── user/       User entity, profile endpoints (/users/me), admin user list
├── category/   product categories (CPU, GPU, ...)
├── brand/      manufacturers (Intel, AMD, ASUS, ...)
├── product/    products, search filters (JPA Specifications), stock, soft delete
├── cart/       one cart per customer, quantity and stock rules
└── common/     base entity, error handling, paging DTO, slugs, config
src/main/resources
├── application.yml
└── db/migration/   Flyway migrations V1..V7 (schema + seed data)
Dockerfile          multi-stage build (JDK builds, JRE runs), layered jar, non-root, healthcheck
compose.yaml        PostgreSQL; plus the app with --profile app
.github/workflows/  CI
```
