# FINCORE Nexus — Frontend Demo

Local demo for the FINCORE Nexus Digital Banking Platform. Run it with the Spring Boot backend and PostgreSQL, or use the standalone frontend demo.

## Included

- Connected customer and admin sign-in, profile updates, staff onboarding and account opening, transactions, and PDF statements.
- Loan applications, staff decisions and disbursement, EMI schedules and repayments, and overdue collections.
- Simulated IMPS, NEFT, and UPI payments, beneficiaries, fraud review, settlement, reconciliation, and notification history.
- KYC document submission with sample files, manual staff review, and backend audit logs.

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

In a second terminal, run `npm ci` and `npm run dev`. Open [the frontend](http://127.0.0.1:5173/) or [Swagger UI](http://127.0.0.1:8080/swagger-ui.html). Flyway applies any new database migrations on startup.

## Demo logins

Spring Boot creates the sample customer and accounts on startup.

- Customer login `demo@fincore.test` / `Demo@1234`
- Admin login `admin@fincore.test` / `Admin@1234`

## Demo limitations

- Use [standalone demo mode](http://127.0.0.1:5173/?mode=demo) to explore the frontend without the backend. Changes reset on refresh. Use the connected app for loan applications shared between customer and admin sessions.
- Connected mode stores sample transactions and KYC submissions in PostgreSQL. Payment rails and notification delivery are simulated. KYC verification uses manual staff review.
