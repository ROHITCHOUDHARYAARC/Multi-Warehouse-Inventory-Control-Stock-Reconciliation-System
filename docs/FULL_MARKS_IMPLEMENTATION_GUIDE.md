# Full-marks implementation and demonstration guide

> Current status: the API gateway, load-balanced inventory instances and a separate notification event processor are implemented, but identity, catalog and transfer business logic is still in the inventory application. This is not yet a complete microservice extraction. For the currently verified review steps and ports, use [SECOND_REVIEW_DEMO.md](SECOND_REVIEW_DEMO.md).

Use this sequence during the project review. The public API is the gateway at `http://localhost:8080`; do not use the backend port for the demonstration.

## 1. Start the platform with load balancing

1. Copy `.env.example` to `.env` and set a strong `POSTGRES_PASSWORD` and `JWT_SECRET` of at least 32 bytes.
2. Start Eureka, PostgreSQL, Kafka, Config Server, two backend instances, and the gateway:

   ```powershell
   docker compose up --build --scale backend=2
   ```

3. Open `http://localhost:8761` and confirm two `INVENTORY-COMMAND-CENTER` instances are registered.
4. Call the public health endpoint several times:

   ```powershell
   1..10 | ForEach-Object { (Invoke-RestMethod http://localhost:8080/api/v1/health).data.instanceId }
   ```

   Different `instanceId` values prove that the gateway is routing through Eureka and Spring Cloud LoadBalancer.

## 2. Demonstrate JWT authentication

1. Log in through the gateway:

   ```http
   POST http://localhost:8080/api/v1/auth/login
   Content-Type: application/json

   {"email":"admin@inventory.local","password":"Inventory@2026"}
   ```

2. Save `data.accessToken` from the response and send it as `Authorization: Bearer <token>` on every protected request.
3. Show that a request without the header returns `401`.
4. Show that a valid token can call `GET /api/v1/auth/me`.
5. Wait for expiry or use a tampered token and show that the backend returns `401`; the token signature, issuer, and expiration are validated.
6. Use `POST /api/v1/auth/logout`, then remove the token from the client. JWT logout is stateless by design; sensitive access is also controlled by the user status and permission checks.

## 3. Demonstrate complete CRUD

Use the admin token and run these operations through `http://localhost:8080/api/v1`:

| Resource | Create | Read | Update | Delete |
| --- | --- | --- | --- | --- |
| Warehouses | `POST /warehouses` | `GET /warehouses`, `GET /warehouses/{id}` | `PUT /warehouses/{id}` | `DELETE /warehouses/{id}` |
| Zones | `POST /warehouses/{id}/zones` | `GET /warehouses/{id}/zones`, `GET /warehouses/{warehouseId}/zones/{zoneId}` | `PUT /warehouses/{warehouseId}/zones/{zoneId}` | `DELETE /warehouses/{warehouseId}/zones/{zoneId}` |
| Products | `POST /products` | `GET /products`, `GET /products/{id}` | `PUT /products/{id}` | `DELETE /products/{id}` |
| Categories | `POST /categories` | `GET /categories`, `GET /categories/{id}` | `PUT /categories/{id}` | `DELETE /categories/{id}` |
| Suppliers | `POST /suppliers` | `GET /suppliers`, `GET /suppliers/{id}` | `PUT /suppliers/{id}` | `DELETE /suppliers/{id}` |
| Users | `POST /users` | `GET /users`, `GET /users/{id}` | `PUT /users/{id}` | `DELETE /users/{id}` |
| Transfers | `POST /transfers` | `GET /transfers`, `GET /transfers/{id}` | workflow actions such as approve/dispatch/receive | cancel with `POST /transfers/{id}/cancel` |

Deletes are safe soft deletes: the record remains available for audit/history and is marked `INACTIVE`. This prevents foreign-key failures and preserves stock reconciliation history.

## 4. Evidence for the evaluator

- `SecurityConfig` enforces stateless JWT authentication and method-level permissions.
- `JwtService` requires a strong secret, issuer, issue time, and expiration.
- Every write endpoint uses validation, permission checks, audit logging, and consistent error responses.
- Inventory movement uses database row locking and optimistic versioning so concurrent replica requests cannot silently overwrite stock.
- The gateway route is `lb://inventory-command-center`, and the backend is registered with Eureka.
