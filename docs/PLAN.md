# Computer Hardware Store API — Project Plan

## Context
A fresher-level Java backend portfolio project: a REST API for an online PC-parts shop.
Required features: JWT register/login, products, categories (CPU, GPU, Motherboard, RAM, PSU, Case, Storage),
shopping cart, orders, payment.
The goal is a clean, realistic project that shows standard Spring Boot skills and is easy to explain in interviews.

## Progress
- [x] Phase 1 — skeleton (Spring Boot 4.2 project, Postgres 18 in Docker on port 5433, Flyway, error handling, Swagger, base security)
- [x] Phase 2 — auth (register/login/refresh/logout, JWT filter, refresh-token rotation with reuse detection,
  GET/PUT /users/me, ADMIN-only GET /admin/users, seeded admin `admin@hardwarestore.local` / `Admin@12345`)
- [x] Phase 3 — categories, brands, products (public GET / ADMIN writes, slugs generated from names,
  product search with JPA Specifications: category/brand slug, price range, text, whitelisted sort;
  JSONB specs, image URLs, soft delete, PATCH stock, @Version on Product, seed catalog in V6)
- [x] Phase 4 — cart (CUSTOMER-only, one cart per user created on first add, re-adding merges quantity,
  max 10 per product and never above stock, live prices (snapshot at checkout), unavailable items flagged, V7)
- [x] Phase 5 — orders/checkout (CUSTOMER-only /orders, checkout in one transaction: all cart problems reported
  at once (409), stock decremented under Product @Version, name/SKU/price snapshot, cart cleared;
  random order codes `HS-yyMMdd-XXXXXXXX`; status machine in OrderStatus, @Version on Order;
  cancel only while PENDING_PAYMENT (restores stock); admin list/filter/detail and PATCH status,
  PAID only via payment (Phase 6); shipping address embedded in the order, V8)
- [x] Phase 6 — payment (mock) (`PaymentProvider` interface + `MockPaymentProvider`, one payment per order,
  amount always taken from the order; CUSTOMER-only POST /payments and GET /payments/{orderCode};
  public POST /payments/webhook checked by the provider (mock: `X-Webhook-Secret` header), repeated webhooks ignored;
  success → PAID, failure → CANCELLED + stock back; unpaid orders auto-cancelled after `app.orders.payment-timeout`
  (30m, scheduled job); `OrderPaidEvent` / `OrderCancelledEvent` + AFTER_COMMIT listener (mock email log), V9)
- [x] Phase 7 — end-to-end test, coverage report, README polish (`BuyingJourneyIT`: admin stocks the shop →
  customer registers, logs in, searches, fills cart, refreshes token, checks out, pays, webhook → PAID → admin ships
  → DELIVERED → logout; JaCoCo 0.8.16: report on `mvnw test`, `mvnw verify` fails if any `*Service` < 70% lines;
  gaps filled: `BrandServiceTest`, `GlobalExceptionHandlerTest`, `ErrorResponseIT`; Mockito loaded as a `-javaagent`
  (JDK 25 warns about self-attach); README rewritten for the full API. ~97% line / ~92% branch coverage overall)
- [x] Phase 8 — Docker + CI (multi-stage `Dockerfile`: JDK 25 build → JRE 25 runtime, layered jar extract,
  non-root user, `HEALTHCHECK` on `/actuator/health`; Actuator added with only `health` exposed (public, no details,
  liveness/readiness probes) + `HealthCheckIT`; `compose.yaml` gains an `app` service behind the `app` profile
  (`docker compose up -d` is still DB-only), it reads `.env` and overrides DB host/port for the Docker network;
  graceful shutdown; GitHub Actions `ci.yml`: `mvnw verify` + JaCoCo artifact, then build image, `compose up --wait`
  and curl health + catalog)

## Tech stack
- Java 25, Spring Boot 4.2, Maven (via Maven Wrapper `mvnw`, no global Maven install needed)
- Spring Web MVC, Spring Data JPA (Hibernate), Spring Security + JWT (jjwt)
- PostgreSQL 18 via Docker Compose (`compose.yaml`); Flyway for schema migrations
- Bean Validation (jakarta.validation), Lombok
- DTO mapping: hand-written static `from()` factory methods on the response records (no MapStruct, see Decisions)
- springdoc-openapi (Swagger UI) for API docs
- Testing: JUnit 5, Mockito, Spring Boot Test, Testcontainers (PostgreSQL)

## Package layout (package-by-feature)
```
com.example.hardwarestore
  ├─ auth/        (register, login, refresh, JwtService, JwtAuthFilter, SecurityConfig)
  ├─ user/        (User entity, Role enum, profile endpoints)
  ├─ category/
  ├─ product/     (Product, ProductImage, specs, search/filter)
  ├─ cart/        (Cart, CartItem)
  ├─ order/       (Order, OrderItem, OrderStatus)
  ├─ payment/     (Payment, PaymentStatus, provider abstraction)
  └─ common/      (exception handling, ApiResponse/ErrorResponse, PageResponse, auditing BaseEntity)
```
Each feature: `controller -> service -> repository`, entities never returned directly (DTOs only).

## Data model (core entities)
- **User**: id, email (unique), passwordHash (BCrypt), fullName, phone, role (CUSTOMER / ADMIN), createdAt, updatedAt
- **Address** (optional, could be embedded in Order instead): user, line, city, ...
- **Category**: id, name, slug (cpu, gpu, ...), description
- **Brand**: id, name (Intel, AMD, NVIDIA, ASUS, Corsair...)
- **Product**: id, sku, name, slug, description, price (BigDecimal), stockQuantity, category, brand,
  specs (JSONB key/value — e.g. CPU: socket, cores; RAM: type DDR5, capacity), active flag, createdAt
- **ProductImage**: product, url, sortOrder
- **Cart**: one per user; **CartItem**: cart, product, quantity
- **Order**: id, orderCode, user, status, totalAmount, shipping info snapshot, createdAt
- **OrderItem**: order, product, productName snapshot, unitPrice snapshot, quantity
- **Payment**: order, method, amount, status, providerTransactionId, paidAt
- **RefreshToken** (if refresh tokens are used): token, user, expiresAt, revoked

Key rule: OrderItem copies the price/name at checkout so later price changes do not alter past orders.

## Order & payment flow
1. Customer adds items to cart (stock checked, quantity limits).
2. `POST /orders/checkout` — in one @Transactional: validate cart, lock/decrement stock
   (optimistic locking via @Version on Product), create Order(PENDING_PAYMENT) + OrderItems, clear cart.
3. `POST /payments` for that order → provider returns success/redirect URL.
4. Payment callback/webhook → Payment SUCCESS → Order PAID. Failure/timeout → Order CANCELLED, stock restored.
5. Admin moves order: PAID → SHIPPING → DELIVERED. Customer can cancel while PENDING_PAYMENT.

Order status enum: PENDING_PAYMENT, PAID, SHIPPING, DELIVERED, CANCELLED.

## Endpoints (v1, prefix /api/v1)
Auth (public): POST /auth/register, POST /auth/login, POST /auth/refresh, POST /auth/logout
User: GET/PUT /users/me
Categories: GET /categories (public); POST/PUT/DELETE (ADMIN)
Brands: GET /brands (public); POST/PUT/DELETE (ADMIN)
Products: GET /products?category=gpu&brand=&minPrice=&maxPrice=&q=&sort=price,asc&page=0&size=20 (public)
          GET /products/{slug} (public); POST/PUT/DELETE, PATCH stock (ADMIN)
Cart (CUSTOMER): GET /cart, POST /cart/items, PATCH /cart/items/{id}, DELETE /cart/items/{id}, DELETE /cart
Orders: POST /orders/checkout, GET /orders (mine, paged), GET /orders/{code}, POST /orders/{code}/cancel
        ADMIN: GET /admin/orders, PATCH /admin/orders/{code}/status
Payments: POST /payments (create for order), POST /payments/webhook (provider callback), GET /payments/{orderCode}

## Cross-cutting
- Global exception handler (@RestControllerAdvice) with consistent error JSON + validation errors
- Pagination/sorting via Spring Pageable, wrapped in PageResponse DTO
- JPA auditing (createdAt/updatedAt), soft delete for products (active=false)
- Seed data via Flyway (categories, a few brands/products, one admin user)
- Config via application.yml + profiles (dev, test); secrets from env vars

## Build phases (suggested order)
Every phase from 2 to 6 ships **with its own tests** (see "Testing strategy"). A phase is done only when `mvnw test` passes.
1. Project skeleton, Docker Compose Postgres, Flyway, common error handling, Swagger
2. Auth: User, register/login, JWT filter, role-based security
3. Categories, brands, products (CRUD + filtering/search + specs)
4. Cart
5. Orders/checkout (transactions, stock, status machine)
6. Payment with MockPaymentProvider
7. Full end-to-end test of the buying journey, JaCoCo coverage report, fill test gaps, README polish
8. Dockerfile + docker-compose (app + db) + GitHub Actions CI
9. (Later) StripePaymentProvider in test mode
10. (Optional stretch) RabbitMQ for the order-confirmation email

## Testing strategy
Write tests **in the same phase as the feature**, not all at the end. Don't test every function — test behaviour that matters.

Two kinds of tests per feature:
- **Unit tests** (`*Test`): JUnit 5 + Mockito, for service-layer business logic. No Spring, no database, fast.
- **Integration tests** (`*IT`): `@SpringBootTest` + MockMvc + Testcontainers PostgreSQL. Real HTTP calls, real DB.

Test:
- Business rules in services (not enough stock, invalid status change, duplicate email, cart quantity math)
- Security rules (no token → 401, wrong role → 403, expired/revoked refresh token rejected)
- Main flows end to end (register → login → protected call; checkout → pay → PAID)
- Custom repository queries (product filtering by category/brand/price)

Don't test: getters/setters, Lombok/record code, Spring framework behaviour, thin controllers already covered by ITs.

Target: ~70–80% coverage on the service layer (measured by JaCoCo in Phase 7), not 100%.

Examples per phase:
- Phase 2: `AuthServiceTest` (duplicate email → 409, wrong password, refresh token rotation), `AuthControllerIT`
- Phase 3: `ProductServiceTest`, `ProductControllerIT` (filters, ADMIN-only writes)
- Phase 4: `CartServiceTest` (add same product twice merges quantity, stock limit)
- Phase 5: `OrderServiceTest` (stock decrement, price snapshot, cancel restores stock), `CheckoutIT`
- Phase 6: `PaymentServiceTest` (success → PAID, failure → CANCELLED), `PaymentWebhookIT`

## Optional extras (later, nice for portfolio)
- PC build compatibility check (CPU socket vs motherboard socket, RAM type, PSU wattage)
- Product reviews/ratings, wishlist
- Image upload (local storage / S3 / Cloudinary)
- Email on order confirmation, rate limiting on login

## After the project is finished
- Redis caching for the product list / product detail (Spring Cache `@Cacheable` + Redis in compose.yaml)

## Verification
- `docker compose up -d` then `.\mvnw.cmd spring-boot:run`; exercise flows in Swagger UI:
  register → login → browse products → add to cart → checkout → pay (mock) → order becomes PAID
- `.\mvnw.cmd test` — unit + integration tests (Docker must be running for Testcontainers)

## Decisions (confirmed with user)
- Database: **PostgreSQL 18** (Docker Compose locally, Testcontainers in tests; volume mounted at /var/lib/postgresql)
- Payment: **`PaymentProvider` interface**; `MockPaymentProvider` first (simulated success/failure via webhook endpoint),
  `StripePaymentProvider` (test mode, PaymentIntent + webhook signature check) added as a later phase
- Product specs: **JSONB column** on Product (`Map<String,Object>` mapped with Hibernate 6 `@JdbcTypeCode(SqlTypes.JSON)`)
- In scope for v1: **refresh tokens** (access ~15 min, refresh ~7 days stored in DB, rotation on refresh, revoke on logout)
  and **Docker + CI** (multi-stage Dockerfile, docker-compose with app + db, GitHub Actions running `mvn verify`)
- Deferred: PC build compatibility check, reviews/ratings
- **No MapStruct.** DTOs are small, and request → entity mapping contains business logic (trimming, slug generation,
  SKU normalization, category/brand lookups that fail with 400), which belongs in the service, not in a mapper.
  Entity → DTO mapping uses static `XxxResponse.from(entity)` methods. Revisit if DTOs grow large or repetitive;
  MapStruct can then replace the `from()` methods one at a time. (Re-checked in Phase 5: order DTOs stayed small.)
- **Orders: PAID is never set by hand.** Admin can move PAID → SHIPPING → DELIVERED or cancel an unpaid order;
  only a successful payment (Phase 6) sets PAID. A paid order cannot be cancelled (would need a refund).
  `OrderCancelledEvent` / `OrderPaidEvent` are added in Phase 6 together with the payment flow.
- **Payments (Phase 6):** one payment per order; a failed payment cancels the order (no retry on the same order).
  The mock webhook is authenticated with a shared-secret header (compared in constant time), enough for a mock;
  Stripe will verify its signed payload through the same `PaymentProvider.readWebhook(rawBody, headers)`.
  A success that arrives after the order was cancelled/expired is recorded on the payment, the order stays
  CANCELLED and a warning is logged for a manual refund (refunds are out of scope).
  The expiry job cancels in one transaction; a clash with a concurrent payment rolls the batch back and the next run retries.
- **Coverage gate (Phase 7):** enforced per service class (70% lines), not on the whole project, so a CI failure
  points at the class that lost its tests. Controllers, DTOs and config are covered by the ITs but not gated.
- **Docker (Phase 8):** tests are not run inside `docker build` (they need Docker themselves for Testcontainers);
  CI runs them first and builds the image only after they pass. The image is not pushed to a registry yet.
  The app container is behind a compose profile so day-to-day development keeps the DB-only workflow.
- **No message broker in v1.** Use Spring application events instead: publish `OrderPaidEvent` / `OrderCancelledEvent`,
  handle them with `@TransactionalEventListener(phase = AFTER_COMMIT)` (e.g. log + mock confirmation email).
  A real message queue (RabbitMQ, with a consumer that sends emails, retries and a dead-letter queue) is an optional stretch phase.
