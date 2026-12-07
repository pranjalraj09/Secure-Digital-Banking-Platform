# FINCORE Nexus — Frontend Demo

Local demo for the FINCORE Nexus Digital Banking Platform. Run it with the Spring Boot backend and PostgreSQL, or use the standalone frontend demo.

## Included

- Connected customer and admin sign-in, accounts, deposits, withdrawals, transfers, transaction history, and PDF statements.
- Backend-backed audit logs, customer KYC status, and staff KYC review.
- Fixed statement totals across pages and due EMI processing. A failed EMI creates a collection, and a successful retry resolves it.

## Run locally

You’ll need Node.js, npm, Maven, JDK 23, and PostgreSQL. On macOS with Homebrew, start PostgreSQL and create the database user and database once.

```sh
brew services start postgresql@16
createuser --pwprompt fincore_local
createdb --owner=fincore_local fincore_db
```

Start Spring Boot from the project root. Use the password you chose for `fincore_local`.

```zsh
export DB_URL=jdbc:postgresql://127.0.0.1:5432/fincore_db
export DB_USERNAME=fincore_local BANKING_DEMO_ENABLED=true
read -rs 'DB_PASSWORD?Database password: '
echo
export DB_PASSWORD
mvn -f backend/pom.xml spring-boot:run -Dspring-boot.run.arguments=--server.address=127.0.0.1
```

In a second terminal, run `npm ci` and `npm run dev`. Open [the frontend](http://127.0.0.1:5173/) or [Swagger UI](http://127.0.0.1:8080/swagger-ui.html).

## Demo logins

Spring Boot creates the sample customer and accounts on startup.

- Customer login `demo@fincore.test` / `Demo@1234`
- Admin login `admin@fincore.test` / `Admin@1234`

## Demo limitations

- Use [standalone demo mode](http://127.0.0.1:5173/?mode=demo) to explore the frontend without the backend. Changes reset on refresh.
- Loan and payment screens still use demo data. KYC document upload and verification still need backend support.
