# Second review: demonstration guide

## What is implemented

The gateway and discovery server run as separate Spring applications. The gateway routes `/api/v1/**` to the inventory application using Eureka and Spring Cloud LoadBalancer. Two inventory instances can share the inventory database. The inventory application currently contains authentication, catalog, transfers and other business functions in one deployment. The `identity-service`, `catalog-service` and `transfer-service` directories are extraction shells, not completed business microservices.

The independently running notification service consumes stock events from Kafka and stores a deduplicated projection in its own PostgreSQL database. It flags events whose available quantity is zero or below for attention. This projection does not currently send email or SMS or replace the notification screens in the main application. The backend source includes a transactional outbox: stock changes and events commit together, and the dispatcher retries pending events. Delivery is at least once, so consumers must deduplicate event IDs.

## Start the review environment

From the repository root, after setting `POSTGRES_PASSWORD` and a `JWT_SECRET` of at least 32 bytes in `.env`:

```powershell
docker compose -f compose.yaml -f compose.local-runtime.yaml -f compose.review.yaml up -d --build
```

On this machine the gateway uses port **8082** because another application uses 8080. The inventory frontend is at `http://localhost:5173`; start it in another terminal with `cd frontend` and `npm run dev` if it is not already running. Set `VITE_API_BASE_URL=http://localhost:8082/api/v1` in `frontend/.env` so browser requests go through the gateway. The Eureka dashboard is at `http://localhost:8761`. Initial builds and service registration may take several minutes.

The development migration seeds `admin@inventory.local` / `Inventory@2026` only when the users table is empty. Use the existing credentials if the database was already provisioned. These credentials are for a disposable local demonstration.

## Show authentication, CRUD and load balancing

In PowerShell at the repository root run:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\review-check.ps1 -RequireTwoInstances
```

Enter the administrator password when prompted. The script shows the two instance IDs returned through the gateway, checks missing and modified tokens are rejected and a valid token is accepted, then creates, reads, updates and soft-deletes a uniquely named category. The inactive category and its audit history remain in the database. The test establishes this specific category CRUD flow; it does not establish every CRUD endpoint.

You can also show Eureka and run:

```powershell
1..12 | ForEach-Object { (Invoke-RestMethod http://localhost:8082/api/v1/health).data.instanceId }
```

Explain that the backend verifies the JWT signature, issuer and expiration, reloads the user's current authorities, and checks permissions at endpoints. Logout is stateless: the client discards its token; there is no token revocation list.

## Show the separate notification service

```powershell
docker compose -f compose.yaml -f compose.local-runtime.yaml -f compose.review.yaml ps
docker compose -f compose.yaml -f compose.local-runtime.yaml -f compose.review.yaml logs --tail=50 notification-service
docker compose -f compose.yaml -f compose.local-runtime.yaml -f compose.review.yaml exec -T notification-db psql -U notification_app -d notification_db -c "select event_id, operation, available_quantity, requires_attention from inventory_event_projection order by received_at desc limit 10"
```

The row with operation `REVIEW_TEST`, if present, is a synthetic event used during verification. Sending the same event twice produced one row because its event ID is unique. Other rows represent stock events consumed from Kafka. The separate `notification-data` Docker volume stores this projection.

## Remaining work for full microservice implementation

Identity, catalog, inventory and transfer need actual extraction with service-owned data, API contracts and migration of their callers. The notification workflow needs user-facing delivery, recovery handling and further integration tests. The current system should not be described as a complete database-per-service microservice architecture.
