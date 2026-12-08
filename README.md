# Computer Hardware Store API

[![CI](https://github.com/ChuongVo2302/computer-hardware-api/actions/workflows/ci.yml/badge.svg)](https://github.com/ChuongVo2302/computer-hardware-api/actions/workflows/ci.yml)

REST API for an online PC-parts shop: a product catalog (CPU, GPU, Motherboard, RAM, PSU, Case, Storage),
JWT authentication, shopping cart, checkout and payments.

Built with Spring Boot as a backend portfolio project. It covers the parts a real shop needs: stock that never
goes negative, prices fixed at checkout, an order life cycle, and a payment webhook that is safe to call twice.
It is tested end to end against a real PostgreSQL.

## Highlights
- **JWT auth with refresh-token rotation**: short-lived access tokens, single-use refresh tokens stored in the DB.
  Reusing an old refresh token is treated as theft and logs the user out everywhere.
- **Product search** with JPA Specifications: filter by category, brand, price range and text, with whitelisted sorting.
  Specs are stored as JSONB.
- **Checkout in one transaction**: validates the whole cart (every problem reported at once), takes stock under
  optimistic locking (`@Version`), copies name/SKU/price into the order, and empties the cart.
- **Order state machine**: `PENDING_PAYMENT → PAID → SHIPPING → DELIVERED`, or `CANCELLED` with stock given back.
  Only a confirmed payment can set `PAID`.
- **Payments behind a `PaymentProvider` interface** (mock provider for now). The webhook is authenticated and
  idempotent, and unpaid orders are cancelled automatically by a scheduled job.
- **Domain events**: `OrderPaidEvent` / `OrderCancelledEvent` are handled only after the transaction commits
  (mock confirmation email).
- **Consistent JSON errors** for every failure (validation, 401/403, 404, 409 conflicts, bad parameters).
- **Tests**: unit tests for business rules, and integration tests over real HTTP and PostgreSQL (Testcontainers),
  including one test of the full buying journey. JaCoCo enforces service-layer coverage.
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
4. `POST /orders/checkout` with a shipping address → note the `orderCode` (status `PENDING_PAYMENT`)
5. `POST /payments` `{"orderCode": "...", "method": "CARD"}` → note the `transactionId`
6. Play the payment provider and confirm the payment:
   ```bash
   curl -X POST http://localhost:8080/api/v1/payments/webhook \
     -H "Content-Type: application/json" -H "X-Webhook-Secret: dev-webhook-secret" \
     -d '{"transactionId": "MOCK-...", "status": "SUCCEEDED"}'
   ```
7. `GET /orders/{orderCode}` → `PAID`. As the admin, `PATCH /admin/orders/{orderCode}/status` to `SHIPPING`, then `DELIVERED`.

## Configuration
All settings have local-dev defaults in `application.yml` and can be overridden with environment variables
(see `.env.example`).

| Variable | Default | Purpose |
|---|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` | `localhost`, `5433`, `hardwarestore`, ... | Database (matches `compose.yaml`) |
| `JWT_SECRET` | dev-only key | Base64 key, 64+ bytes. **Must be set** in any real environment |
| `JWT_ACCESS_TOKEN_TTL`, `JWT_REFRESH_TOKEN_TTL` | `15m`, `7d` | Token lifetimes |
| `ORDER_PAYMENT_TIMEOUT` | `30m` | Unpaid orders older than this are cancelled |
| `ORDER_EXPIRY_CHECK_INTERVAL` | `1m` | How often the expiry job runs |
| `MOCK_PAYMENT_WEBHOOK_SECRET` | `dev-webhook-secret` | Required `X-Webhook-Secret` header on the webhook. **Must be set** in any real environment |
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
| Orders | `POST /orders/checkout`, `GET /orders`, `GET /orders/{code}`, `POST /orders/{code}/cancel` | CUSTOMER |
| Payments | `POST /payments`, `GET /payments/{orderCode}` | CUSTOMER |
| Payment webhook | `POST /payments/webhook` (checked with `X-Webhook-Secret`) | payment provider |
| Admin | `GET /admin/users`, `GET /admin/orders?status=`, `GET /admin/orders/{code}`, `PATCH /admin/orders/{code}/status` | ADMIN |

**Authentication:** send `Authorization: Bearer <accessToken>`. When it expires, call `/auth/refresh` with the
refresh token to get a new pair. Each refresh token works only once.

**Product search:** `GET /products?category=gpu&brand=nvidia&minPrice=300&maxPrice=700&q=rtx&sort=price,asc&page=0&size=20`.
Sort by `name`, `price` or `createdAt`. Deleted products are hidden but kept, because past orders refer to them.

**Cart rules:** one cart per customer. Adding a product again adds to its quantity, up to 10 per product and never
more than the stock. Prices in the cart are live; they are fixed only at checkout.

### Order life cycle
```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: checkout (stock taken)
    PENDING_PAYMENT --> PAID: payment webhook SUCCEEDED
    PENDING_PAYMENT --> CANCELLED: customer/admin cancels,\npayment FAILED or 30 min timeout\n(stock given back)
    PAID --> SHIPPING: admin
    SHIPPING --> DELIVERED: admin
```
- `PAID` is never set by hand, only by a confirmed payment. A paid order cannot be cancelled (that would need a refund).
- One payment per order, and the amount always comes from the order, never from the client.
- The webhook may be delivered more than once: repeats are ignored. A success that arrives after the order
  expired is recorded and logged for a manual refund; the order stays cancelled.

### Errors
Every error has the same shape:
```json
{
  "timestamp": "2026-12-08T10:15:30Z",
  "status": 409,
  "error": "Conflict",
  "message": "Some items in your cart cannot be ordered: only 2 of 'AMD Ryzen 7 7800X3D' left in stock",
  "path": "/api/v1/orders/checkout"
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
  covering security rules, checkout, payments, webhooks and the order-expiry job.
- **End-to-end test**: [`BuyingJourneyIT`](src/test/java/com/example/hardwarestore/BuyingJourneyIT.java) follows
  one customer from sign-up through search, cart, checkout, payment and webhook to delivery and logout.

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
├── order/      checkout, order status machine, admin order management, expiry job, order events
├── payment/    payments, webhook, PaymentProvider interface + mock provider
└── common/     base entity, error handling, paging DTO, slugs, config
src/main/resources
├── application.yml
└── db/migration/   Flyway migrations V1..V9 (schema + seed data)
Dockerfile          multi-stage build (JDK builds, JRE runs), layered jar, non-root, healthcheck
compose.yaml        PostgreSQL; plus the app with --profile app
.github/workflows/  CI
```

## Design notes
The full plan, progress and the reasoning behind decisions (no MapStruct, no message broker in v1, how payments
and cancellations interact) are in [docs/PLAN.md](docs/PLAN.md).

## Roadmap
- Stripe payment provider (test mode) behind the same `PaymentProvider` interface
- Optional: RabbitMQ for confirmation emails, PC-build compatibility check, Redis caching
