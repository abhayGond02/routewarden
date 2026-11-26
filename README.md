# RouteWarden: Multi-Tenant API Gateway Platform

RouteWarden is a small API gateway platform, built from scratch with Spring Boot. Products like Kong, AWS API Gateway and Apigee do the same job.

Several companies (**tenants**) can use one RouteWarden. Each company configures **routes** for its own backend APIs. All traffic then goes through the gateway, which:

- checks the caller's **API key**,
- enforces the **allowed HTTP methods**,
- applies a **rate limit** (Redis),
- makes retried `POST` requests **idempotent**,
- adds or removes **headers**,
- enforces a **timeout**,
- forwards the request to the company's real service,
- and reports every request to **analytics**.

```mermaid
flowchart LR
    admin([Admin in browser]) -->|routes, API keys| mgmt
    client([Client app]) -->|"GET /foodfast/orders/42<br/>X-API-Key: gk_..."| gw

    subgraph RouteWarden
        mgmt["api-management-service :8081<br/>control plane + admin UI"]
        gw["smart-gateway-service :8080<br/>data plane"]
        an["analytics-service :8082<br/>usage statistics"]
    end

    mgmt --- pg[(PostgreSQL)]
    mgmt -- "configuration changed" --> k{{Kafka}}
    k -- reload routes & keys --> gw
    gw -- "access event per request" --> k
    k --> an
    an --- mongo[(MongoDB)]
    gw --- redis[(Redis<br/>rate limits,<br/>idempotency)]
    gw -->|forward| backend([Company backend<br/>e.g. orders service])
```

## The three services

| Service | Port | Role | Storage |
|---|---|---|---|
| `api-management-service` | 8081 | **Control plane.** Organizations, tenant admins, routes (with version history and an audit log) and API keys. Issues JWT logins. Serves the admin UI. Publishes a Kafka event on every change. | PostgreSQL (Flyway migrations) |
| `smart-gateway-service` | 8080 | **Data plane.** Keeps an in-memory copy of all active routes and keys, reloaded on Kafka events. Checks and forwards every request. | Redis |
| `analytics-service` | 8082 | Reads one access event per request from Kafka and serves usage statistics (summary, per route, per minute, recent requests). | MongoDB |

### What happens to one request

`GET http://localhost:8080/foodfast/orders/42` with header `X-API-Key: gk_...`

1. **Route match:** the pattern `/foodfast/orders/**` matches → otherwise `404`.
2. **Method:** `GET` is allowed on this route → otherwise `405` with an `Allow` header.
3. **API key:** the key's SHA-256 hash must belong to FoodFast → otherwise `401`.
4. **Rate limit:** a Redis counter for this route and client must be under `requestsPerMinute` → otherwise `429` with `Retry-After`.
5. **Idempotency:** a `POST` with an `Idempotency-Key` that was already processed returns the stored response, and the backend is not called again.
6. **Forward:** the request goes to `targetBaseUrl + targetPathPrefix + /42`, with the route's header rules applied and `responseTimeoutMs` enforced → `504` if the backend is slow, `502` if it is down.
7. **Analytics:** an access event is published to Kafka asynchronously, so a slow or unavailable Kafka never delays the response.

## Tech stack

- **Backend:** Java 21, Spring Boot 4 (Web MVC, Security / OAuth2 resource server, Data JPA, Data Redis, Data MongoDB, Kafka)
- **Data:** PostgreSQL + Flyway, Redis, MongoDB, Apache Kafka (KRaft)
- **Frontend:** React 18, React Router, Vite (admin console in `admin-ui/`)
- **Tooling:** Docker Compose, JUnit 5, Mockito, MockMvc

## The admin console (React)

`admin-ui/` is a React single-page app. Platform admins manage organizations; organization admins manage routes, API keys and their activity log. Both can watch live traffic.

- **Routes are drawn as a "route strip":** the public path, then each check the gateway runs (API key, rate limit, safe retries, header rules, timeout), then the target service.
- **The route form shows a live preview** of where an example request will be forwarded.
- **Traffic page:** requests per minute, outcomes, busiest routes and the latest requests, all read from analytics-service.

**Development**, with hot reload on http://localhost:5173 (the services must be running):

```bash
cd admin-ui
npm install
npm run dev
```

`npm run build` compiles the app into `api-management-service/src/main/resources/static`, so the management service serves it on http://localhost:8081. `scripts\start-all.ps1 -Build` runs this step for you.

## Running it locally

**You need:** Java 21, Maven, Docker Desktop and PostgreSQL. MongoDB, Kafka and Redis run in Docker.

1. **Create the database** (it starts empty; Flyway creates the tables):
   ```sql
   CREATE DATABASE "RouteWarden";
   ```
2. **Set your database login** in `api-management-service/.env` (this file is git-ignored):
   ```properties
   DB_URL=jdbc:postgresql://localhost:5432/RouteWarden
   DB_USERNAME=postgres
   DB_PASSWORD=your-password
   ```
3. **Build and start everything** (on Windows, PowerShell):
   ```powershell
   powershell -ExecutionPolicy Bypass -File scripts\start-all.ps1 -Build
   ```
   This starts Kafka, MongoDB and Redis in Docker. Redis uses port 6380, so it never clashes with another Redis on the default port 6379. It then starts the three services one after another, waiting for each to be healthy, and finally starts a **demo backend** on port 9090. Logs are written to `logs/`.
4. Open **http://localhost:8081** and sign in as `platform-admin` / `platform123`.

Stop everything with `scripts\stop-all.ps1`; add `-Docker` to also stop the containers.

## Try it: a full demo in five minutes

1. **As platform admin:** create the organization *FoodFast* (slug `foodfast`), give it a tenant admin `foodfast-admin` / `foodfast123`, and set its status to **ACTIVE**.
2. **Sign in as `foodfast-admin`:**
   - **Routes → New route:**
     - Route ID `orders`
     - Path `/foodfast/orders/**`
     - Target `http://localhost:9090`, prefix `/v1/orders`
     - Methods `GET, POST`, 5 requests/minute
     - Header rule: Request → Add → `X-Tenant: foodfast`
     - Tick **Active**
   - **API keys → New API key** → copy the key, which is shown only once.
3. **Call the API through the gateway:**
   ```bash
   curl -i http://localhost:8080/foodfast/orders/42?expand=true -H "X-API-Key: gk_..."
   ```
   The demo backend replies with exactly what it received: path `/v1/orders/42`, the `X-Tenant` header, and no API key.
4. **Try the policies:**
   - Call the API 6 times within a minute → `429`.
   - Call it without the key → `401`.
   - Send `DELETE` → `405`.
5. Open **Analytics** to see the requests per minute, the outcome of each request and the slowest routes.

The demo backend also has `/slow?ms=3000` (to test the timeout) and `/status/503` (to test error passthrough).

## API overview

All management endpoints take `Authorization: Bearer <token>` from `POST /api/auth/login`.

| Who | Endpoints |
|---|---|
| Everyone | `POST /api/auth/login`, `GET /health` |
| Platform admin | `/api/platform/organizations` (CRUD, status, tenant admin) |
| Tenant admin | `/api/tenant/routes` (CRUD, activate), `/api/tenant/route-versions/{routeId}`, `/api/tenant/api-keys` (create, list, revoke), `/api/tenant/audit-records`, `/api/tenant/organization` |
| Gateway service account | `/api/gateway/routes`, `/api/gateway/api-keys` |
| Platform / tenant admin (port 8082) | `/api/analytics/summary`, `/routes`, `/timeline`, `/events` (tenants only ever see their own organization) |

## Design decisions worth knowing

- **Control plane / data plane split.** The gateway never queries the database on a request. It keeps the configuration in memory, as an immutable snapshot swapped in atomically, and reloads it when a Kafka event arrives. It also reloads every 30 seconds as a safety net.
- **Each gateway instance uses its own Kafka consumer group**, so every instance receives every configuration change (broadcast). With a shared group, only one instance would hear about each change.
- **API keys are stored as SHA-256 hashes.** The plain key is shown once. A revoked key stops working within seconds.
- **Rate limiting in Redis** uses an atomic Lua script (`INCR` plus `EXPIRE`), so the limit stays correct with several gateway instances.
- **Idempotency** uses Redis `SET NX` as a lock, and stores the response for 24 hours. Reusing the same key with a different body returns `422`.
- **Analytics is "at least once" but never counts twice:** the MongoDB document id is the event id. If MongoDB is down, the consumer retries instead of dropping events. A TTL index deletes events after 30 days.
- **Tenant isolation everywhere:**
  - route paths must start with the tenant's slug,
  - JWTs carry the `organizationId`,
  - API keys only work on their own organization's routes,
  - analytics filters every query by the caller's organization.

## Tests

```bash
cd api-management-service && mvn test   # REST flow with H2 + MockMvc (Kafka mocked)
cd smart-gateway-service && mvn test    # routing, headers, URL building, full proxy against a local HTTP server
cd analytics-service && mvn test        # tenant scoping and event consumption
```

## Project structure

```
RouteWarden/
├── admin-ui/                 React admin console (built into api-management-service)
├── api-management-service/   control plane; serves the admin console
├── smart-gateway-service/    the gateway
├── analytics-service/        usage statistics
├── demo-backend/             one-file Java server to try the gateway
├── scripts/                  start-all.ps1 / stop-all.ps1
├── notes/                    architecture notes (Excalidraw)
└── compose.yaml              Kafka, MongoDB, Redis (port 6380)
```

## Credits

The base of this project (the management service, and the gateway's route registry and rate limiter) comes from Aditya Tandon's *Spring Framework Full Course* (projects 05 and 06).

Built on top of that:
- the switch to PostgreSQL,
- request forwarding with header rules and timeouts,
- API keys and per-route API-key enforcement,
- Redis idempotency,
- the access-event pipeline and the complete analytics service,
- a new React admin console (replacing the original HTML page),
- the demo backend, start scripts and tests.
