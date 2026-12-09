# FinLab 🏦

**A study fintech that evolves one version at a time, from a single working bank account into a well-built system. In public.**

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3-brightgreen)
![Oracle](https://img.shields.io/badge/Oracle%20Database-23ai%20Free-F80000)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED)
![Version](https://img.shields.io/badge/version-v1.3-blue)

---

## Why this project exists

Building four small projects in a month usually means learning the same basics four times.
FinLab does the opposite: **one project, improved continuously.**

Every version follows the same cycle:

1. **Review** the current code
2. **Identify** what can be improved
3. **Implement** the improvement the way a production system would
4. **Document** what changed and why

Each change brings new questions, and those become the next improvements. The git history is part of the project: every version is tagged, so you can check out any of them and see exactly where the code was at that point.

## What it does (v1.3)

A digital bank where each customer **signs up with their CPF**, signs in and gets **their own account**, used through an **ATM on the wall**. You see the machine from a distance; tap **Access** and the view zooms into the ATM screen, which is the only interactive part:

- Shows the current **balance**
- **Deposit** an amount
- **Withdraw** an amount
- Keeps a **statement**: every operation with date and time, type, amount and the balance after it
- **Sign-up** with name, CPF (check digits validated), email and password; **sign-in** with CPF or email
- Each customer only ever sees and moves **their own** account
- **Pix** to another customer, using their CPF or email as the key; both statements show the transfer
- **Pix limits**, in Brasília time: up to R$ 5.000,00 per day and R$ 1.000,00 at night (8 p.m. to 6 a.m.); the ATM shows how much can still be sent now
- **Monthly report** for the last 12 months: money in, money out, how the money out compares with the month before, number of operations and closing balance

Everything is stored in **Oracle Database**, so the balance and the history survive restarts.

Every amount is validated before touching the balance:

| Condition | Result |
|---|---|
| Missing or not a number (`abc`, `NaN`, `Infinity`) | rejected: *"Enter a valid amount, like 10.50."* |
| Zero or negative | rejected: *"Amount must be greater than zero."* |
| More than 2 decimal places (`10.005`) | rejected: *"Amount must have at most 2 decimal places."* |
| Above R$ 1.000.000,00 per operation | rejected: *"Amount must be at most R$ 1.000.000,00."* |

Then:

| Action | Condition | Result |
|---|---|---|
| Deposit | valid amount | added to the balance |
| Withdraw | amount > balance | rejected: *"Insufficient balance."* |
| Withdraw | otherwise | subtracted from the balance |

Money is stored as `BigDecimal`, so values like `0.10` are exact, and it's always shown in Brazilian format (`R$ 1.234,56`).

## How to run

**With Docker only** (no Java or Maven on the machine):

```bash
docker compose up --build   # builds the app image, starts Oracle, then the app once Oracle is healthy
```

The first start takes a few minutes: Oracle creates its files, and the app waits for its health check. `docker compose ps` shows both as `healthy` when the bank is ready.

**For development** (Java 21, Maven and Docker):

```bash
docker compose up -d oracle # only the database (port 1521)
mvn spring-boot:run         # starts the app; Flyway creates the tables on the first run
mvn test                    # runs the automated tests (starts its own Oracle in Docker)
```

Then open **http://localhost:8081**. The full statement is at **http://localhost:8081/statement** and the monthly report at **http://localhost:8081/report**.

> Port `8081` is set in `src/main/resources/application.properties`. The database connection can be changed with the `DB_URL`, `DB_USER` and `DB_PASSWORD` environment variables, and the Docker port with `DB_PORT`.

## Project structure

```
finlab/
├── pom.xml                                   # dependencies: web, thymeleaf, data-jpa, flyway, postgresql, test
├── Dockerfile                                # two stages: Maven builds the jar, a JRE-only image runs it
├── .dockerignore                             # what never goes into the image (target/, .git/, drafts/)
├── docker-compose.yml                        # the app + Oracle Database 23ai Free, with health checks
└── src/
    ├── main/
    │   ├── java/dev/adrianlopes/finlab/
    │   │   ├── FinlabApplication.java        # starts the app (nothing else)
    │   │   ├── TimeConfig.java               # the Clock used for "now" (tests replace it to travel in time)
    │   │   ├── customer/
    │   │   │   ├── Customer.java             # entity: a person who signed up (password as BCrypt hash)
    │   │   │   ├── CustomerService.java      # sign-up rules: valid CPF, unique CPF/email, password size
    │   │   │   ├── Cpf.java                  # CPF normalization and check-digit validation
    │   │   │   └── SignUpController.java     # /signup and /login pages
    │   │   ├── security/
    │   │   │   ├── SecurityConfig.java       # public vs protected pages, form login, logout, CSRF on
    │   │   │   ├── CustomerUserDetailsService.java  # finds the customer by CPF or email
    │   │   │   └── FinlabUser.java           # the signed-in customer kept in the session
    │   │   ├── pix/
    │   │   │   ├── PixService.java           # Pix rules: find the key, lock both accounts in id order, check limits, move the money
    │   │   │   ├── PixLimits.java            # daily and night limits, and when each window starts
    │   │   │   └── PixController.java        # POST /pix
    │   │   ├── report/
    │   │   │   ├── MonthlyReportRepository.java  # the monthly report: one Oracle SQL query (JdbcTemplate)
    │   │   │   ├── MonthlySummary.java       # one month, as the query returns it
    │   │   │   └── ReportController.java     # GET /report
    │   │   └── account/
    │   │       ├── AccountController.java    # HTTP: routes, messages, which page to show
    │   │       ├── AccountService.java       # business rules, one database transaction per operation
    │   │       ├── Account.java              # entity: the account row (balance)
    │   │       ├── Transaction.java          # entity: one row of the statement
    │   │       ├── TransactionType.java      # DEPOSIT, WITHDRAWAL, PIX_SENT, PIX_RECEIVED
    │   │       ├── AccountRepository.java    # database access for the account (with row lock)
    │   │       ├── TransactionRepository.java # database access for the statement
    │   │       ├── TransactionView.java      # a transaction formatted for the page
    │   │       ├── Money.java                # text -> money -> text (parse, validate, format)
    │   │       ├── OperationException.java   # a refused operation, with the reason
    │   │       └── DuplicateOperationException.java  # the same form arrived twice
    │   └── resources/
    │       ├── application.properties        # port, database and session settings
    │       ├── db/migration/
    │       │   └── V1__finlab_schema.sql     # customer, account, transactions (Oracle), created by Flyway
    │       ├── static/
    │       │   ├── css/atm.css               # the ATM scene (wall, machine, screen, receipt)
    │       │   └── js/atm.js                 # zoom into the screen, Exit, block double clicks
    │       └── templates/
    │           ├── layout.html               # the ATM machine around every screen (head + frame)
    │           ├── home.html                 # the ATM: welcome screen + account screen
    │           ├── login.html                # sign-in on the ATM screen
    │           ├── signup.html               # sign-up on the ATM screen
    │           ├── statement.html            # full statement, printed as a receipt
    │           ├── report.html               # monthly report, printed as a receipt
    │           ├── fragments.html            # transactions table, shared by both pages
    │           └── error.html                # error page on the ATM screen (404, 405, ...)
    └── test/java/dev/adrianlopes/finlab/
        ├── AccountFlowTest.java              # integration: uses the app like a browser, against a real Oracle Database
        ├── account/
        │   ├── AccountServiceTest.java       # unit (Mockito): deposit/withdraw rules, lock before duplicate check
        │   └── MoneyTest.java                # unit: parsing and formatting
        ├── customer/
        │   ├── CustomerServiceTest.java      # unit (Mockito): sign-up rules, only the hash is stored
        │   └── CpfTest.java                  # unit: CPF check digits
        └── pix/
            ├── PixServiceTest.java           # unit (Mockito): lock order, limits, nothing saved when refused
            └── PixLimitsTest.java            # unit: the day and night windows
```

Each layer only talks to the one below it:

```
browser ──HTTP──> AccountController ──> AccountService ──> AccountRepository ──┐
                        │                     │            TransactionRepository ┴──> Oracle
                   templates/*.html        Money (rules for amounts)
```

| Piece | What it does |
|---|---|
| `AccountController` | Receives the request, calls the service, puts the result message in a *flash attribute* and redirects |
| `AccountService` | Each operation runs in one `@Transactional` database transaction: lock the account row, check the form wasn't applied before, validate, update the balance, save the statement row |
| `Account` / `Transaction` | JPA entities: Java classes mapped to the `account` and `transactions` tables |
| `AccountRepository` / `TransactionRepository` | Spring Data interfaces; queries come from method names (`existsByRequestId`) or `@Query` |
| `findByIdForUpdate` | `SELECT ... FOR UPDATE`: the account row stays locked until the operation ends, so operations never overlap |
| `V1__finlab_schema.sql` | Flyway migration: the schema is versioned SQL; Hibernate only validates it (`ddl-auto=validate`) |
| `Money` | Turns typed text into a valid `BigDecimal` and formats it as `R$ 1.234,56` |
| `home.html` / `statement.html` / `error.html` | The pages, rendered by Thymeleaf |
| `SecurityConfig` | `/`, `/login`, `/signup` and static files are public; everything else needs a signed-in customer. CSRF tokens protect every form |
| `@AuthenticationPrincipal FinlabUser` | Controllers take the customer id from the session, never from a form field |
| `PixService` | One database transaction per Pix: lock both accounts (lower id first, so crossed Pix never deadlock), debit, credit, write both statement rows |
| `PixLimits` / `Clock` | The limit is checked while the payer's account is locked, by summing today's (and tonight's) `PIX_SENT` rows. "Now" comes from an injected `Clock`, so tests can set any date and hour |
| `MonthlyReportRepository` | The report is computed by the database in one query: `GROUP BY` month (in Brasília time), `KEEP (DENSE_RANK LAST ORDER BY id)` for the month's closing balance, `LAG` to compare with the month before, `FETCH FIRST 12 ROWS ONLY` |
| `Dockerfile` | Stage 1 (`maven`) compiles the jar; stage 2 (`eclipse-temurin:21-jre-alpine`) only runs it, as a non-root user. The jar is split into layers (dependencies, loader, application), so a code change rebuilds a layer of about 330 kB instead of 60 MB |
| `docker-compose.yml` | `app` starts only after `oracle` passes its health check (`depends_on: condition: service_healthy`) and reaches it by service name (`//oracle:1521`); the app's memory is capped and the JVM sizes its heap from that limit |
| `/actuator/health` | The only Actuator endpoint exposed, public and without details: Docker's `HEALTHCHECK` asks it whether the app is `UP` |
| `atm.css` / `atm.js` | The ATM look and the zoom; the open state lives in the URL (`/#atm`), so it survives the redirect after each operation |

Tests come in two kinds:

| Kind | Where | What it proves | Speed |
|---|---|---|---|
| Unit (JUnit 5 + Mockito) | `*ServiceTest`, `MoneyTest`, `CpfTest`, `PixLimitsTest` | One class alone: repositories are mocks and the clock is fixed, so each rule (and what must *not* happen, like saving after a refusal) is checked directly | milliseconds each |
| Integration | `AccountFlowTest` | The whole app over HTTP, with security, templates and a real Oracle Database in Docker (Testcontainers), including concurrent requests | a few minutes (most of it starting Oracle) |

The redirect after each `POST` follows the *Post/Redirect/Get* pattern: refreshing the page doesn't submit the operation again.

## Versions

Each version starts from a problem found in the previous one. Newest first.

### [v1.3](https://github.com/AdrianLopez001/FINLAB/tree/v1.3) — The app in a container

- **Problem:** only the database ran in Docker. Running the bank still needed Java 21 and Maven installed in the right versions, and nothing told Docker whether the app inside was actually working or just a running process.
- **Solution:** a two-stage `Dockerfile`: a Maven image builds the jar (dependencies downloaded in their own cached step) and a JRE-only Alpine image runs it as a non-root user, with the jar split into Spring Boot layers so a code change only rebuilds the small application layer. `docker compose up --build` starts the whole bank: the app waits for Oracle's health check, reaches it by service name, has a memory limit the JVM respects (`MaxRAMPercentage`), restarts if it stops and finishes the requests in progress on shutdown (`server.shutdown=graceful`). Spring Boot Actuator exposes only `/actuator/health`, public and without details, which the image's `HEALTHCHECK` uses; tests check it answers `UP` and that no other Actuator endpoint is reachable. 116 tests in total.

### [v1.2](https://github.com/AdrianLopez001/FINLAB/tree/v1.2) — Oracle Database and the monthly report

- **Problem:** the statement listed every operation one by one. To know how much came in and went out each month, a customer had to add it up by hand, and loading the whole statement into Java to do it would get slower with every new row.
- **Solution:** the database moved to Oracle Database 23ai Free (Docker locally, Testcontainers in the tests, `ojdbc11` driver), with the schema rewritten in Oracle SQL as a single Flyway migration: `NUMBER`, `VARCHAR2`, identity columns, a sequence for account ids, named constraints and `TIMESTAMP WITH TIME ZONE`. The new `/report` page shows the last 12 months, computed by one query: months follow Brasília time (`AT TIME ZONE 'America/Sao_Paulo'`), `SUM(CASE ...)` separates money in and out, `KEEP (DENSE_RANK LAST ORDER BY id)` takes the closing balance from each month's last operation, and `LAG` compares the money out with the month before, before `FETCH FIRST 12 ROWS ONLY` cuts the result. Java receives at most 12 finished rows. All the existing tests, the concurrent ones included, pass on Oracle unchanged; 114 tests in total.

### [v1.1](https://github.com/AdrianLopez001/FINLAB/tree/v1.1) — Unit tests with JUnit 5 and Mockito

- **Problem:** every rule was only tested through the whole app: HTTP, security, templates and a real database. Those tests are valuable but slow (about a minute), and they can't easily check what a service did *not* do, such as "a refused Pix saved nothing" or "the accounts were locked in id order".
- **Solution:** unit tests for `AccountService`, `CustomerService` and `PixService` with JUnit 5 and Mockito: repositories and the `PasswordEncoder` are mocks, the `Clock` is fixed, and `verify`, `InOrder`, `never()` and `ArgumentCaptor` check the calls themselves (lower account id locked first, no account loaded before the lock, nothing saved when a limit or a duplicate refuses the Pix, the password is never hashed for a taken CPF). Writing them found that the sign-up date used `OffsetDateTime.now()` instead of the injected `Clock`; it now uses the clock like every other date. Mockito's agent is loaded at JVM start (Surefire `-javaagent`), since recent JDKs warn about agents attached at runtime. 23 new unit tests run in about 2 seconds; 109 tests in total.

### [v1.0](https://github.com/AdrianLopez001/FINLAB/tree/v1.0) — Pix limits

- **Problem:** a Pix had no limit. Anyone with the password, or anyone holding the phone at night, could empty the account in a single transfer.
- **Solution:** limits like Brazilian banks apply: R$ 5.000,00 per day and R$ 1.000,00 at night (8 p.m. to 6 a.m.), always in Brasília time, wherever the server runs. The amount already sent is the sum of the `PIX_SENT` rows since the window started, and it is checked while the payer's account is locked, so two Pix at the same instant can't both see "limit available" and together go over it. The refusal says how much can still be sent, and the ATM shows the amount available now. "Now" comes from an injected `Clock`, so tests travel to 7:59 p.m., 8 p.m., midnight and the next day without waiting. 86 tests passing.

### [v0.9](https://github.com/AdrianLopez001/FINLAB/tree/v0.9) — Pix between customers

- **Problem:** each customer had their own account, but money could only go in and out of it. A bank where customers can't pay each other isn't much of a bank.
- **Solution:** Pix using the payee's CPF or email as the key. One database transaction debits the payer, credits the payee and writes two statement rows (`PIX_SENT` / `PIX_RECEIVED`, with the other side's name). Both accounts are locked with `SELECT ... FOR UPDATE` always in the same order (lower id first), so a Pix from A to B and one from B to A at the same instant never deadlock. The test for that case found a real bug: reading the accounts before locking them left a stale copy in Hibernate's first-level cache, and the locked read returned that copy, losing updates. Now only the ids are read before the lock. Flyway V3 extends the statement; 71 tests passing.

### [v0.8](https://github.com/AdrianLopez001/FINLAB/tree/v0.8) — Customers, sign-up and sign-in

- **Problem:** the whole app was one shared account. Anyone who opened the page saw and moved the same money, and there was no notion of who the customer was.
- **Solution:** customers sign up with name, CPF (check digits validated), email and a password stored only as a BCrypt hash, and each gets their own account. Spring Security handles sign-in (CPF or email), sign-out and CSRF protection on every form; controllers read the customer from the session (`@AuthenticationPrincipal`), never from the request. Flyway migration V2 adds the `customer` table and links accounts and statement rows to an owner, keeping the old data. Tests now sign up a fresh customer each, so balances never mix: 64 tests passing.

### [v0.7](https://github.com/AdrianLopez001/FINLAB/tree/v0.7) — ATM interface

- **Problem:** the app was a plain, unstyled HTML page, far from what a bank customer would use.
- **Solution:** the home page became a first-person scene with an ATM. Tapping *Access* zooms into the ATM screen, where the balance, the deposit/withdraw form and the latest transactions live; *Exit* zooms back out. The statement is printed as a receipt, and errors show on the ATM screen. CSS and JavaScript live in their own files under `static/`. While testing, the redirect URL showed the session id (`/;jsessionid=...#atm`); the session is now kept only in a cookie (`server.servlet.session.tracking-modes=cookie`).

### [v0.6](https://github.com/AdrianLopez001/FINLAB/tree/v0.6) — PostgreSQL and transaction history

- **Problem:** the balance lived in memory, so restarting the app erased the money, and there was no record of what happened or when. `synchronized` also only protected one running copy of the app.
- **Solution:** PostgreSQL runs in Docker (`docker-compose.yml`), Flyway creates the tables, and Spring Data JPA reads and writes them. Every applied operation becomes a row in `transactions` (type, amount, balance after, date and time), shown on the home page and in `/statement`. Each operation is one database transaction that locks the account row (`SELECT ... FOR UPDATE`), which replaces `synchronized` and works across app instances. `request_id` is `UNIQUE`, so a form can't be stored twice. Tests run against a real PostgreSQL started by Testcontainers.

### [v0.5](https://github.com/AdrianLopez001/FINLAB/tree/v0.5) — Layers, templates and tests

- **Problem:** one class did everything: started the app, built the HTML as strings, validated, stored the balance and handled errors. Every change touched the same file, and nothing proved the rules still worked after a change. The message on screen was also global, so one user could see another user's message.
- **Solution:** the code is split into layers inside `account/` (controller → service → repository), money rules moved to `Money`, and the pages became Thymeleaf templates. Before moving anything, 20 black-box tests were written against v0.4 (they use the app like a browser); the same tests pass after the refactor. Messages are now per user (*flash attributes*), and a repeated form is ignored silently, so only the first result is shown.

### [v0.4](https://github.com/AdrianLopez001/FINLAB/tree/v0.4) — One click, one operation

- **Problem:** clicking *Deposit* (or *Withdraw*) twice very fast sent the same form twice, and the server applied it twice: R$ 10,00 became R$ 20,00. `synchronized` only put the two requests in line; it didn't know they were the same operation.
- **Solution:** every form carries a unique `requestId` (a UUID). The server remembers the ids it has applied, and a second copy of the same form is ignored with *"This operation was already processed."* (idempotency). In the browser, the buttons are also disabled right after the first click.

### [v0.3](https://github.com/AdrianLopez001/FINLAB/tree/v0.3) — Concurrent operations

- **Problem:** 200 simultaneous deposits of R$ 1,00 raised the balance by only R$ 181,00. Two requests could read the same balance at the same time and one overwrote the other's update (*lost update*).
- **Solution:** the methods that read or change the balance (`home`, `deposit`, `withdraw`) are `synchronized`, so requests touch it one at a time. Verified with 600 simultaneous deposits (none lost) and 10 simultaneous withdrawals of R$ 80,00 from R$ 100,00 (only one approved).

### [v0.2](https://github.com/AdrianLopez001/FINLAB/tree/v0.2) — Exact money and validation

- **Problem:** money was a `double`, so R$ 0,30 − 0,10 − 0,10 became 0,0999… and a R$ 0,10 balance refused a R$ 0,10 withdrawal. `NaN` and `Infinity` passed the `amount <= 0` check and broke the balance for good. Opening `/deposit` in the browser showed Spring's default error page.
- **Solution:** money is a `BigDecimal`. Every amount is parsed and validated on the server (a number, greater than zero, at most 2 decimals, at most R$ 1.000.000,00). `GET /deposit` and `GET /withdraw` redirect home, and errors show a FinLab page.

### [v0.1](https://github.com/AdrianLopez001/FINLAB/tree/v0.1) — First working version

- Balance, deposit and withdrawal in the browser, in a single class.

## Follow along

Every version comes with a write-up on LinkedIn explaining what changed and what I learned along the way.
