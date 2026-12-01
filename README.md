# Wallet API — Java / Spring Boot

A small wallet service built with Codex using Java, Spring Boot 3.5.16, Spring JDBC, and H2. Accounts start at zero and hold **integer paise** (100 paise = INR 1).

## Run with one command

Requires **JDK 25 (LTS)** on `PATH` or configured through `JAVA_HOME`. The Maven Wrapper downloads Maven and dependencies on the first run.

Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

macOS / Linux:

```sh
sh mvnw spring-boot:run
```

The API listens on `http://127.0.0.1:3000`. Stop it with Ctrl+C. No Node.js, standalone Maven installation, or external database server is required.

## Tests

Windows: `.\mvnw.cmd test`

macOS / Linux: `sh mvnw test`

The suite has ten integration tests: successful and refused transfers, competing transfers, opposite-direction transfers, concurrent deposits, invalid input, missing accounts and self transfers, overflow, HTTP errors, and persistence across application restarts. HTTP tests use an isolated in-memory H2 database. The persistence test closes and reopens two Spring application contexts against a temporary file database. Tests do not touch your normal wallet data.

## API

Send JSON for deposits and transfers with `Content-Type: application/json`. Spring also accepts `application/*+json` media types. The server generates account UUIDs.

| Method | Path | Request body | Success |
| --- | --- | --- | --- |
| POST | `/accounts` | No body | 201: account with zero balance |
| GET | `/accounts/{id}` | No body | 200: account and current balance |
| POST | `/accounts/{id}/deposits` | `{"amount":1000}` | 200: updated account |
| POST | `/transfers` | `{"fromAccountId":"...","toAccountId":"...","amount":375}` | 200: updated `from`, `to`, and `amount` |

An account response:

```json
{"id":"a-generated-uuid","balance":1000,"currency":"INR","unit":"paise"}
```

A complete PowerShell example, while the service is running:

```powershell
$base = 'http://127.0.0.1:3000'
$from = Invoke-RestMethod "$base/accounts" -Method Post
$to = Invoke-RestMethod "$base/accounts" -Method Post
Invoke-RestMethod "$base/accounts/$($from.id)/deposits" -Method Post -ContentType 'application/json' -Body '{"amount":1000}'
$transfer = @{ fromAccountId = $from.id; toAccountId = $to.id; amount = 375 } | ConvertTo-Json
Invoke-RestMethod "$base/transfers" -Method Post -ContentType 'application/json' -Body $transfer
Invoke-RestMethod "$base/accounts/$($from.id)" # balance: 625 paise
Invoke-RestMethod "$base/accounts/$($to.id)"   # balance: 375 paise
```

Using curl in macOS / Linux:

```sh
curl -X POST http://127.0.0.1:3000/accounts
curl -X POST http://127.0.0.1:3000/accounts
# Replace FROM_ID and TO_ID with the returned UUIDs.
curl -X POST http://127.0.0.1:3000/accounts/FROM_ID/deposits \
  -H 'Content-Type: application/json' -d '{"amount":1000}'
curl -X POST http://127.0.0.1:3000/transfers \
  -H 'Content-Type: application/json' \
  -d '{"fromAccountId":"FROM_ID","toAccountId":"TO_ID","amount":375}'
curl http://127.0.0.1:3000/accounts/FROM_ID
```

Errors have a stable envelope:

```json
{"error":{"code":"INSUFFICIENT_FUNDS","message":"Source account has insufficient funds."}}
```

| Status | Meaning |
| --- | --- |
| 400 | Invalid JSON, invalid/missing UUID or amount, or self transfer |
| 404 | Account or route not found |
| 405 | HTTP method not supported for the route |
| 409 | Insufficient funds or resulting balance above the limit |
| 415 | Deposits/transfers sent without a supported JSON content type |
| 500 | Unexpected server/database failure, with details logged on the server |

Amounts must be positive JSON integers. Numeric strings, booleans, fractional values (including `1.0`), and missing/null amounts are rejected. Balances and individual amounts are capped at `9007199254740991` paise so JSON clients can represent them exactly. Java uses `long` throughout; no floating-point arithmetic is used for money.

## How money stays correct

`WalletService` uses Spring `@Transactional` methods. A deposit locks its account with `SELECT ... FOR UPDATE` before reading and updating its balance. A transfer locks both rows in a consistent UUID order, checks funds and destination capacity, then debits and credits inside the same database transaction. Other writers wait for those locks; failed transfers roll back. Database constraints independently prevent negative and out-of-range balances.

The competing-request test sends 40 transfers of 75 paise against a 1,000-paise source. It checks that exactly 13 succeed and 27 are refused, leaving 25 and 975 paise. Separate tests send opposite-direction transfers and concurrent deposits through the real HTTP server and database connection pool.

## Persistence and configuration

By default, H2 stores data in `data/wallet.mv.db`. Keep that file to preserve balances across restarts. Run one application instance per database file. H2's file lock prevents two processes from opening the same file in this configuration. Back up or copy the database only while the application is stopped.

| Environment variable | Default |
| --- | --- |
| `PORT` | `3000` |
| `HOST` | `127.0.0.1` |
| `WALLET_DB_URL` | `jdbc:h2:file:./data/wallet;DB_CLOSE_ON_EXIT=FALSE;LOCK_TIMEOUT=10000` |

The H2 URL sets a ten-second row-lock timeout. A lock timeout returns a generic server error. The API is intended for local use because it has no authentication or account ownership checks. Git ignores runtime databases, build output, and local environment files.

## One thing I'd change

I’d add idempotency keys to deposits and transfers. Storing the request fingerprint and response in the same transaction as the balance updates would let a client safely retry after a timeout without moving money twice.

## Code map and Codex usage

- [Model](src/main/java/com/example/wallet/model) holds the account, request, transfer result, and error response records.
- [WalletController](src/main/java/com/example/wallet/controller/WalletController.java) defines the HTTP endpoints and validates requests.
- [WalletService](src/main/java/com/example/wallet/service/WalletService.java) applies balance rules and manages transaction boundaries.
- [AccountRepository](src/main/java/com/example/wallet/repository/AccountRepository.java) runs SQL and acquires row locks.
- [ApiExceptionHandler](src/main/java/com/example/wallet/controller/ApiExceptionHandler.java) maps exceptions to JSON responses.
- [WalletApiTest](src/test/java/com/example/wallet/WalletApiTest.java): HTTP and concurrency checks.
- [WalletPersistenceTest](src/test/java/com/example/wallet/WalletPersistenceTest.java): restart persistence check.

I used Codex to implement the brief and switched from Node.js to Java and Spring Boot. I asked it to simplify the controller mappings, review the transfer logic, and verify the API with integration tests.
