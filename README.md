# Fatafat — Backend

The Spring Boot API behind **Fatafat**, a multi-role food-delivery platform. One service powers five web apps: customers order food, restaurants onboard and run their kitchen, riders pick up and deliver, and admins approve restaurants and riders.

The frontends (landing, customer, restaurant, admin, rider PWA) live in [fatafat-ui](https://github.com/Ashraf439/fatafat-ui).

## Tech stack

| Area | Choice |
| --- | --- |
| Language / framework | Java 25, Spring Boot 4.1 (Web MVC, WebSocket) |
| Persistence | Spring Data JPA, MySQL 8 (TiDB-compatible dialect) |
| Cache, geo, rate limiting | Redis |
| Security | Spring Security, JWT (JJWT 0.12) in httpOnly cookies |
| Real time | STOMP over WebSocket (`/ws`) |
| Payments | Razorpay: order payments, refunds, restaurant onboarding fee, webhooks |
| Media | Cloudinary (restaurant and menu images) |
| Email | Spring Mail over SMTP |
| Routing | OSRM (rider route on the map) |
| Other | Bean Validation, AspectJ, OpenCSV (menu import), OpenPDF (invoices), Lombok, Actuator |

## Features

**Accounts and security**
- Sign-up for customers, restaurants and riders, email verification, login, refresh, logout, forgot/set password.
- Short-lived access token plus a rotating 30-day refresh token, both in httpOnly, `SameSite=Strict` cookies. Refresh tokens are stored hashed. Reusing a revoked refresh token revokes all of that user's sessions.
- Role-based access with per-role and per-user permissions, seeded on startup (see [Roles and permissions](#roles-and-permissions)).
- Redis-backed `@RateLimit` on sensitive auth endpoints.

**Customers**
- Browse and search restaurants by city, view menus and opening hours.
- Saved addresses, wishlist, profile.
- Server-side price quote, place order with **cash on delivery** or **online payment** (Razorpay), cancel, track the rider live, download a PDF invoice.

**Restaurants**
- Onboarding application → admin approval → Razorpay onboarding fee → live.
- CSV menu upload, item and restaurant images, opening hours, open/closed toggle.
- Staff accounts with fine-grained permissions; one owner can run several restaurants (selected with the `X-Restaurant-Id` header).
- Accept, prepare, dispatch or cancel orders; see the assigned rider.

**Riders**
- Sign-up with vehicle and documents → admin verification.
- Go online with a GPS fix; live location pings over WebSocket, stored in Redis geo sets.
- **Dispatch:** online riders see open orders in their city and the first to claim wins. Orders still unclaimed after the claim window are auto-assigned to the nearest rider, searching outward in rings.
- Delivery status updates, OTP for high-value orders, cash confirmation for COD, a 150 m proximity check at handoff, OSRM route, delivery history.

**Admins**
- Review, approve and reject restaurant applications and rider verifications.

**Background jobs**

| Job | Every | What it does |
| --- | --- | --- |
| `PendingPaymentExpiryJob` | 60 s | Cancels online orders left unpaid for 15 min |
| `OrderAcceptanceTimeoutJob` | 60 s | Cancels and refunds paid orders a restaurant hasn't accepted in 10 min |
| `RiderAssignmentRetryJob` | 15 s | Auto-assigns dispatched orders nobody claimed |
| `RefundRetryJob` | 120 s | Retries refunds that never reached Razorpay and reconciles ones with no webhook yet |

**Money is computed only on the server** from database prices; amounts sent by clients are ignored. Payments are confirmed by verifying Razorpay's signature, and by webhooks (`payment.captured`, `payment.failed`, `refund.processed`, `refund.failed`).

## Project layout

```
src/main/java/com/ashraf/
  auth/         login, registration, refresh tokens, email, password flows
  core/         users, roles, permissions, restaurant resolution
  customer/     profile, addresses, wishlist, orders, pricing, invoices, payment expiry
  restaurant/
    core/       menu, orders, timings, discovery, acceptance timeout
    onboarding/ applications and onboarding fee
    staff/      staff accounts and permissions
  rider/        profile, availability, location, open orders, matching, deliveries, history, routing
  payment/      Razorpay orders, verification, webhooks, refunds
  admin/        approval endpoints and admin profile
  commerce/     ratings, complaints, bank details (entities only, no API yet)
  config/       security, JWT filter, CORS, WebSocket auth, seeders, production safety check
  shared/       exceptions, rate limiting, image storage, utilities, data backfills
  seed/         demo restaurant generator
```

## Getting started

### Prerequisites

- JDK 25 (or just Docker, see below)
- MySQL 8 with an empty database named `fatafat`
- Redis
- Razorpay (test mode), Cloudinary and an SMTP account (Gmail app password by default)

### Environment variables

Read from the environment or from a `.env` file in the project root (loaded with `dotenv-java`; keep it out of git). Copy [`.env.example`](./.env.example) to start.

**Always required**

| Variable | Purpose |
| --- | --- |
| `MYSQL_USER`, `MYSQL_PASSWORD` | Database credentials |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Super admin created on first start |
| `MAIL_USERNAME`, `MAIL_APP_PASSWORD` | SMTP login |
| `RAZOR_API`, `RAZOR_SECRET` | Razorpay key id and secret |
| `RAZOR_WEBHOOK_SECRET` | Razorpay webhook signing secret (webhooks are rejected without it) |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | Image storage |

**Production only** (`SPRING_PROFILES_ACTIVE=prod`; the dev profile supplies local values)

| Variable | Purpose |
| --- | --- |
| `JWT_SECRET` | Token signing key, 32+ random bytes (`openssl rand -base64 48`) |
| `DB_URL` | JDBC URL (default `jdbc:mysql://localhost:3306/fatafat`) |
| `REDIS_URL` | e.g. `rediss://default:PASSWORD@HOST:6379` for managed Redis. Without it, `REDIS_HOST` / `REDIS_PORT` (default `localhost:6379`) |
| `CORS_ALLOWED_ORIGINS` | Comma-separated HTTPS origins of the web apps (also the WebSocket allow-list) |
| `BACKEND_URL` | Public HTTPS URL of this API, used in emailed links |
| `FRONTEND_CUSTOMER_URL`, `FRONTEND_RESTAURANT_URL`, `FRONTEND_RIDER_URL` | Public app URLs for email redirects |

### Profiles

- **dev** (default): localhost URLs and CORS for ports 5173–5177, a local JWT key, security `DEBUG` logging, emailed links printed to the log, wider rider search radius.
- **prod**: `ProductionSafetyCheck` refuses to start if the JWT key is weak or a placeholder, emailed links would be logged, cookies aren't `Secure`, or any public URL is localhost or plain `http`.

In production the API runs behind an HTTPS reverse proxy (`server.forward-headers-strategy=framework`), so rate limits see the real client IP. The apps and the API must share one registrable domain because the cookies are `SameSite=Strict`.

### Run locally

```bash
# Start Redis (and create the MySQL database "fatafat" yourself)
docker compose up redis -d

# Run the API on http://localhost:8080
./mvnw spring-boot:run
```

Schema is managed by Hibernate (`ddl-auto=update`). On first start the app seeds roles, permissions and the super admin. With the dev profile, verification and password-reset links appear in the log, so you can test flows without an inbox.

Health check: `GET /actuator/health`.

### Docker: the whole platform

[`docker-compose.yml`](./docker-compose.yml) runs MySQL, Redis, the API and all five web apps. It expects the frontend repository next to this one (`../frontend`; override with `FRONTEND_DIR`).

```bash
cp .env.example .env    # fill in DB, mail, Razorpay, Cloudinary and admin values
docker compose up --build
```

| Service | URL |
| --- | --- |
| Landing | http://localhost:5177 |
| Customer | http://localhost:5174 |
| Restaurant | http://localhost:5173 |
| Admin | http://localhost:5175 |
| Rider PWA | http://localhost:5176 |
| API | http://localhost:8080 |

MySQL and Redis are published on host ports 3307 and 6380 so they don't clash with local installs. Data lives in the `mysql-data` volume (`docker compose down -v` wipes it). The stack uses the dev profile, so emailed links show in `docker compose logs api`.

### Demo data

Set `seed.demo.enabled=true` (or `SEED_DEMO_ENABLED=true` with Docker Compose) to generate sample restaurants (`seed.demo.restaurants`, default 100) with menus from `src/main/resources/seed/menu-catalog.csv`. A CSV report of the generated owner accounts is written to `seed-output/demo-restaurants.csv`. Set `seed.demo.images=false` to skip image uploads.

## Deployment

The [`Dockerfile`](./Dockerfile) builds a small JRE 25 image that runs as a non-root user with the **prod** profile. Give it `DB_URL`, `REDIS_URL` and the production variables above.

```bash
docker build -t fatafat-api .
```

[`.github/workflows/deploy-azure.yml`](./.github/workflows/deploy-azure.yml) deploys on every push to `master`: it builds the image, pushes it to GitHub Container Registry, and points the Azure App Service at it. It needs the repository secrets `AZURE_WEBAPP_NAME` and `AZURE_WEBAPP_PUBLISH_PROFILE`.

## Configuration reference

| Property | Default | Notes |
| --- | --- | --- |
| `jwt.expiration-ms` | `86400000` | Access token lifetime |
| `cookie.secure` | `true` | `false` only for plain-http local development |
| `onboarding.fee.amount` | `1000` | Restaurant onboarding fee (INR) |
| `order.pricing.delivery-fee` | `40` | Waived above `free-delivery-above` (`499`) |
| `order.pricing.tax-rate` | `0.05` | |
| `order.pricing.max-quantity-per-item` | `20` | |
| `order.pricing.allowed-payment-methods` | `CASH,ONLINE` | |
| `order.payment.expiry-minutes` | `15` | Unpaid online orders are cancelled after this |
| `order.accept-timeout-minutes` | `10` | Unaccepted paid orders are cancelled and refunded after this |
| `delivery.claim-window-minutes` | `3` | Time riders get to claim before auto-assignment |
| `delivery.match-radii-km` | `2,5,10` | Auto-assign search rings, nearest first |
| `delivery.high-value-otp-threshold` | `1000` | High-value orders need the customer's OTP at handoff |
| `delivery.max-handoff-distance-meters` | `150` | Rider must be this close to complete a delivery |
| `osrm.base-url` | `https://router.project-osrm.org` | Routing server |
| `spring.servlet.multipart.max-file-size` | `5MB` | Image uploads |

## API overview

All REST routes are under `/api` and authenticate by cookie, so clients must send credentials.

**Auth** — `/api/auth` (public unless noted)
- `POST register/customer`, `register/restaurant`, `register/rider`
- `POST login`, `refresh`, `logout`, `resend-verification`, `forgot-password`, `set-password`
- `GET verify?token=`, `GET me` (signed in)

**Customer** — `CUSTOMER` role; `/api/customer/restaurants/**` is public
- `GET /customer/restaurants`, `/restaurants/cities`, `/restaurants/{id}`, `/restaurants/{id}/menu`
- `GET|PATCH /customer/me/profile`
- `GET|POST /customer/addresses`, `PUT /{id}`, `PATCH /{id}/default`, `DELETE /{id}`
- `GET /customer/wishlist`, `PUT|DELETE /customer/wishlist/{menuId}`
- `POST /customer/orders/quote`, `POST /customer/orders`, `GET /customer/orders`, `GET /customer/orders/{id}`
- `PATCH /customer/orders/{id}/cancel`, `GET /{id}/invoice`, `GET /{id}/delivery`
- `POST /customer/orders/{id}/payment`, `POST /{id}/payment/verify`

**Restaurant** — owner and staff roles, checked against permissions
- Onboarding: `POST /restaurant/onboarding/applications`, `GET /applications/me`, `GET /entitlement`, `POST /applications/{id}/payment-order`, `POST /payments/verify`
- Restaurants: `GET /restaurant/mine`, `GET|PATCH /restaurant/me/profile`, `GET /restaurant/me/permissions`, `GET|PATCH /restaurant/status`, `POST /restaurant/image`
- Menu: `POST /restaurant/menu-upload`, `GET /restaurant/menu`, `DELETE /restaurant/menu/{id}`, `POST /restaurant/menu/{id}/image`
- Timings: `GET|PUT|POST /restaurant/timings`, `PATCH|DELETE /restaurant/timings/{id}`
- Orders: `GET /restaurant/orders?view=`, `PATCH /{id}/status`, `PATCH /{id}/cancel`, `GET /{id}/delivery`
- Staff: `GET|POST /restaurant/staff`, `DELETE /restaurant/staff/{userId}`, `PATCH /restaurant/staff/{userId}/permissions`

**Rider** — `RIDER` role
- `GET /rider/profile`, `PUT /rider/profile/city`, `GET /rider/cities`
- `POST /rider/availability`
- `GET /rider/orders/open`, `POST /rider/orders/{id}/claim`
- `GET /rider/deliveries/active`, `GET /history`, `GET /{orderId}/route`, `PATCH /{orderId}/status`

**Admin** — `ADMIN` or `SUPER_ADMIN`
- `GET /admin/restaurant-applications?status=`, `PATCH /{id}/approve`, `PATCH /{id}/reject`
- `GET /admin/riders?status=`, `PATCH /admin/riders/{id}/approve`, `PATCH /{id}/reject`
- `GET /admin/me/profile`

**Payments** — `POST /api/payments/webhook` (public, verified by signature)

**WebSocket** — STOMP endpoint `/ws` (cookie-authenticated; subscriptions are checked per topic)

| Destination | Direction | Purpose |
| --- | --- | --- |
| `/app/rider/location` | rider → server | Location ping while on shift |
| `/topic/rider/{riderId}/jobs` | server → rider | New job assigned |
| `/topic/riders/open-orders` | server → riders | Open orders changed |
| `/topic/delivery/{orderId}/location` | server → customer / restaurant | Live rider position |

## Domain flows

**Restaurant onboarding:** `UNDER_REVIEW` → (admin approves) `APPROVED_PENDING_PAYMENT` → (fee paid) `LIVE`. A rejected application (`REJECTED`) can be resubmitted.

**Order:** `PENDING_PAYMENT` (online only) → `PLACED` → `ACCEPTED` → `PREPARING` → `OUT_FOR_DELIVERY` → `DELIVERED`, or `CANCELLED`. Customers can cancel only while `PLACED`. Cancelling a paid order refunds it automatically.

**Delivery:** `PENDING` → `PICKED_UP` → `ON_THE_WAY` → `DELIVERED`, or `CANCELLED`. Riders can claim as soon as the restaurant accepts; pickup waits for dispatch.

**Rider verification:** `PENDING_REVIEW` → `APPROVED` or `REJECTED`.

**Account:** `PENDING_VERIFICATION` → `ACTIVE` (email verified), or `SUSPENDED`.

## Roles and permissions

| Role | Permissions |
| --- | --- |
| `CUSTOMER` | `RATING_ADD`, `COMPLAINT_ADD` |
| `RESTAURANT` (owner) | `MENU_ITEM_ADD`, `MENU_ITEM_REMOVE`, `ORDER_ACCEPT`, `ORDER_CANCEL`, `STAFF_ADD`, `STAFF_REMOVE`, `STAFF_MANAGE_PERMISSIONS`, `RESTAURANT_EDIT` |
| `RESTAURANT_MANAGER` | `MENU_ITEM_ADD`, `MENU_ITEM_REMOVE`, `ORDER_ACCEPT`, `ORDER_CANCEL`, `STAFF_ADD`, `RESTAURANT_EDIT` |
| `RESTAURANT_STAFF` | `ORDER_ACCEPT`, `ORDER_CANCEL` |
| `RESTAURANT_CASHIER` | `ORDER_ACCEPT` |
| `RIDER` | `DELIVERY_ACCEPT`, `DELIVERY_CANCEL` |
| `ADMIN` | `RESTAURANT_APPROVE`, `RIDER_APPROVE`, `RESTAURANT_REMOVE`, `RIDER_REMOVE` |
| `SUPER_ADMIN` | `ROLE_ASSIGN`, `ADMIN_ADD`, `ADMIN_REMOVE` |

Owners can grant or revoke individual permissions per staff member.

## Not built yet

- Ratings and complaints APIs (the entities exist).
- Automated tests beyond the context-load test.

## License

No license has been chosen yet.

---

Built by [Shaik Ashraf](https://github.com/Ashraf439).
