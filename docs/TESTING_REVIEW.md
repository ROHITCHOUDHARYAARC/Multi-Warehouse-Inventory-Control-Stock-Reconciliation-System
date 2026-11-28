# Testing implementation and viva demonstration

The project has three different kinds of automated checks. They target selected important flows; they are not proof that every endpoint, browser screen, or service failure is covered.

| Type | What is checked | Location |
| --- | --- | --- |
| Unit tests | JWT signing and required claims, product service behavior, and outbox success/failure handling with mocked collaborators | `backend/src/test/java/com/rohit/inventory/security` and `service` |
| Integration tests | Real HTTP requests to the Spring application backed by a disposable PostgreSQL database. Checks authentication, category CRUD and persisted soft delete, validation, stock-in and insufficient-stock handling | `backend/src/test/java/com/rohit/inventory/integration/CategoryPersistenceIntegrationTest.java` |
| Consumer contract tests | Real HTTP responses compared to a versioned Postman collection's expected status codes, JSON schemas, error codes and CRUD behavior | `backend/postman/Inventory-API-Contract.postman_collection.json` |

The contract is a consumer-facing HTTP contract for the tested authentication and category operations. This is not a full contract for every service, and it does not test compatibility with a separate external consumer.

## Run all suites on Windows

Prerequisites: Docker Desktop running, Postman CLI available as `postman`, and network access to download the project's images and Maven dependencies on the first run. From the project root:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File scripts\run-test-suites.ps1
```

The script builds and starts `compose.testing.yaml` under the `inventory-automated-tests` Docker project, waits for its backend at `http://127.0.0.1:18082`, and runs Maven followed by the Postman collection. It uses a separate database named `inventory_test` with disposable test-only credentials. It does **not** use the application database shown in pgAdmin. The tests do write data to that test database.

If the isolated image is already built, use `-SkipBuild` to start it without rebuilding. Do not use `-SkipBuild` after backend source changes unless the image has been rebuilt.

The script checks that the integration test report exists and that its tests were not skipped. Maven writes individual reports to `backend/target/surefire-reports/`. Postman prints the number of requests, assertions and failures in its terminal summary.

The Postman CLI may print a sign-in message because the run is not published to a Postman cloud workspace. Sign-in is not required for this local collection; check the test summary and command exit code.

When finished, stop the isolated services without affecting the main application:

```powershell
docker compose -p inventory-automated-tests -f compose.testing.yaml stop
```

## Run just the contract collection

With the isolated test backend running and healthy:

```powershell
postman collection run backend/postman/Inventory-API-Contract.postman_collection.json --env-var 'password=Inventory@2026' --no-report-events
```

The password is only for the seeded account in the disposable test database. Do not run this write-capable collection against production or the faculty demonstration database.

## Present it to the faculty

1. Open the integration test file and explain that it starts the Spring application, sends HTTP requests, and checks the results directly in PostgreSQL. Point to the insufficient-stock case and its unchanged database quantity.
2. Run the script and show the Maven test results. A passing test run reports zero failures and errors; the integration test report must show three tests and zero skipped.
3. Open the contract collection in Postman or run the command above. Show the HTTP statuses, JSON schema assertions, and summary. Explain that a contract failure means the provider response no longer meets an expectation in the collection.
4. Show `.github/workflows/ci.yml`: it contains a separate CI job for PostgreSQL integration tests and the Postman contract. A workflow definition is not evidence of a successful GitHub Actions run until the job has actually run on GitHub.

The test setup does not yet cover every domain or test Kafka outages and all frontend user journeys. Existing Kafka/outbox tests are unit tests; earlier manual isolated event checks do not replace automated outage integration coverage.
