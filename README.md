# Ledger · Digital banking simulator

What happens if two transfers try to spend the same balance? Ledger is a local Java project for exploring that problem with a real PostgreSQL database and virtual money.

![Three virtual accounts and their transaction history](docs/ledger.png)

Each demo user starts with €1,600 spread across Daily, Reserve and Travel. Move money between your own accounts, review the statement and use the browser’s print dialog to save a PDF. There are no bank connections, payments or external transfers.

## Local setup

Use JDK 21, Maven 3.9 and a **disposable** PostgreSQL database. For example, in a Bash terminal with Docker installed:

```sh
export DB_PASSWORD="$(openssl rand -hex 16)"
docker run -d --rm --name ledger-demo -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=ledger -e POSTGRES_USER=ledger \
  -e POSTGRES_PASSWORD="$DB_PASSWORD" postgres:17
until docker exec ledger-demo pg_isready -U ledger; do sleep 1; done
mvn verify
java -jar target/ledger-1.0.0.jar
```

Open http://127.0.0.1:8080, enter a fictional username and a unique test password (10–72 ASCII characters), then choose **Create demo account**. Stop Java with Ctrl+C. Running `docker stop ledger-demo` removes this disposable database and its data.

For an existing empty development database export the three variables from `.env.example` in your shell. Spring runs `schema.sql` at startup. This project does not load .env files automatically.

## Transfer contract

Requests that change state use POST with the header `X-Ledger: 1`. Use JSON for registration, login and transfers. The server reads the owner from the session, never from a submitted account ID.

| Route | Purpose |
| --- | --- |
| POST /api/register or /api/login | Set the session using username and password |
| GET /api/statement | Read all three balances and the user's history from one snapshot |
| POST /api/transfer | Apply a transfer or return its prior result |
| POST /api/logout | Invalidate the current session |

Example request body for €12.50:

```json
{"requestId":"d01f7622-5da7-4e06-82c9-93dd6e50c642","debit":"Daily","credit":"Travel","cents":1250}
```

Money is stored in integer cents. A new transfer returns `{"posted":true}`. Replaying it returns `{"posted":false}`. Changing the amount under an existing ID causes a 409. Insufficient funds return a 422. A failed transfer is rolled back and does not reserve its ID.

## Why lock both rows?

Two €900 requests can both read the initial €1,250 before either finishes. Instead, each transaction locks both pockets in name order. A competing transaction waits and then sees €350. Consistent ordering also avoids a cycle when transfers go in opposite directions. A unique database key on owner and request ID prevents duplicate debits. See `Ledger.java` and `LedgerTest.java`.

## Verification and limits

- Run `mvn verify` for five integration tests against PostgreSQL. They use new UUIDs and clean up their own accounts.
- With the app running, install Python Playwright in a virtual environment using `pip install playwright` and `python -m playwright install chromium --only-shell`. Run `python tests/browser.py`. This creates disposable users, exercises sessions and transfers, checks the phone width and writes the screenshot.
- This is a single-server, local teaching project. Sessions expire after 20 minutes of inactivity. There is no recovery service, rate limiter or persistent client retry queue. Refreshing the browser loses an unsent request ID. Always check the statement after an uncertain result.
- Learning exercise: add a fourth pocket with zero initial balance. Update the schema seed logic and verify the total remains the same after a round trip.

Built with Codex assistance using Spring Boot, Spring JDBC, Spring Security Crypto, PostgreSQL JDBC and plain browser JavaScript. The UI uses system fonts. All example data is synthetic.
