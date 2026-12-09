package dev.adrianlopes.finlab;

import dev.adrianlopes.finlab.customer.CustomerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.oracle.OracleContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Black-box tests: they use the app like a browser does (HTTP + cookies + CSRF token),
 * so they keep working no matter how the code is organized inside.
 * A real Oracle Database runs in a throwaway Docker container (Testcontainers).
 * Every test signs up its own customer, so balances never leak between tests.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountFlowTest {

    @Container
    @ServiceConnection
    static OracleContainer oracle = new OracleContainer("gvenzl/oracle-free:23-slim-faststart")
            .withStartupTimeout(java.time.Duration.ofMinutes(15)); // Oracle takes minutes to open on a small Docker VM

    /** Non-breaking space: Java puts it between "R$" and the number in pt-BR. */
    private static final String NBSP = " ";
    private static final String PASSWORD = "s3cret-pass";

    @LocalServerPort
    private int port;

    @Autowired
    private CustomerRepository customers;

    /** The app's clock, replaced by one the tests can move (see TestClockConfig). */
    @Autowired
    private MutableClock clock;

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(brasilia("2026-12-02T15:00"));
        }
    }

    /** A Clock whose "now" the test sets. */
    static class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant instant) {
            this.now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static Instant brasilia(String localDateTime) {
        return LocalDateTime.parse(localDateTime).atZone(ZoneId.of("America/Sao_Paulo")).toInstant();
    }

    /** The signed-in customer most tests act as. */
    private Browser me;

    @BeforeEach
    void signUpAndSignIn() throws Exception {
        clock.set(brasilia("2026-12-02T15:00")); // a weekday afternoon, unless a test says otherwise
        me = newCustomer();
    }

    // ---------- money ----------

    @Test
    void newAccountStartsWithZero() throws Exception {
        assertThat(balance(me.home())).isEqualByComparingTo("0");
    }

    @Test
    void depositAddsToBalance() throws Exception {
        String page = me.submit("/deposit", newRequestId(), "150.50");

        assertThat(balance(page)).isEqualByComparingTo("150.50");
        assertThat(message(page)).contains("Deposited");
    }

    @Test
    void withdrawalSubtractsFromBalance() throws Exception {
        me.submit("/deposit", newRequestId(), "100.00");

        String page = me.submit("/withdraw", newRequestId(), "30.25");

        assertThat(balance(page)).isEqualByComparingTo("69.75");
        assertThat(message(page)).contains("Withdrew");
    }

    @Test
    void withdrawalAboveBalanceIsRejected() throws Exception {
        me.submit("/deposit", newRequestId(), "10.00");

        String page = me.submit("/withdraw", newRequestId(), "10.01");

        assertThat(balance(page)).isEqualByComparingTo("10.00");
        assertThat(message(page)).isEqualTo("Insufficient balance.");
    }

    @Test
    void moneyIsExact() throws Exception {
        me.submit("/deposit", newRequestId(), "0.30");
        me.submit("/withdraw", newRequestId(), "0.10");
        me.submit("/withdraw", newRequestId(), "0.10");
        String page = me.submit("/withdraw", newRequestId(), "0.10");

        assertThat(balance(page)).isEqualByComparingTo("0");
        assertThat(message(page)).contains("Withdrew");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NaN", "Infinity", "abc", "", "0", "-5", "10.005", "1e308", "1000000.01"})
    void invalidAmountsAreRejected(String amount) throws Exception {
        String page = me.submit("/deposit", newRequestId(), amount);

        assertThat(balance(page)).isEqualByComparingTo("0");
        assertThat(message(page)).isNotEmpty().doesNotContain("Deposited");
    }

    // ---------- idempotency and concurrency ----------

    @Test
    void sameFormSentTwiceIsAppliedOnce() throws Exception {
        String requestId = token(me.home());

        me.submit("/deposit", requestId, "5.00");
        String page = me.submit("/deposit", requestId, "5.00");

        assertThat(balance(page)).isEqualByComparingTo("5.00");
        assertThat(message(page)).as("the copy is ignored silently").isEmpty();
    }

    @Test
    void doubleClickAtTheSameInstantIsAppliedOnce() throws Exception {
        String requestId = token(me.home());

        runAtTheSameTime(2, () -> me.post("/deposit", form("requestId", requestId, "amount", "10.00")));

        String page = me.home();
        assertThat(balance(page)).isEqualByComparingTo("10.00");
        assertThat(message(page)).isEqualTo("Deposited R$" + NBSP + "10,00");
        assertThat(message(me.home())).as("no leftover message on the next page").isEmpty();
    }

    @Test
    void requestWithoutRequestIdIsRejected() throws Exception {
        me.post("/deposit", form("amount", "1.00"));
        String page = me.home();

        assertThat(balance(page)).isEqualByComparingTo("0");
        assertThat(message(page)).isEqualTo("Invalid request. Please try again.");
    }

    @Test
    void simultaneousDepositsAreNeverLost() throws Exception {
        runAtTheSameTime(100, () -> me.post("/deposit", form("requestId", newRequestId(), "amount", "1.00")));

        assertThat(balance(me.home())).isEqualByComparingTo("100.00");
    }

    @Test
    void simultaneousWithdrawalsNeverOverdraw() throws Exception {
        me.submit("/deposit", newRequestId(), "100.00");
        int before = me.statementRows();

        runAtTheSameTime(10, () -> me.post("/withdraw", form("requestId", newRequestId(), "amount", "80.00")));

        assertThat(balance(me.home())).isEqualByComparingTo("20.00");
        assertThat(me.statementRows()).isEqualTo(before + 1);
    }

    // ---------- statement ----------

    @Test
    void everyOperationIsRecordedWithDateTimeAndBalance() throws Exception {
        String page = me.submit("/deposit", newRequestId(), "12.34");

        assertThat(page).contains("Recent transactions");
        String firstRow = find(page, "<tr>\\s*<td>(.*?)</tr>");
        assertThat(stripTags(firstRow))
                .matches("(?s).*\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2}.*")
                .contains("Deposit")
                .contains("+ R$" + NBSP + "12,34");
    }

    @Test
    void onlyAppliedOperationsAreRecorded() throws Exception {
        String requestId = newRequestId();

        me.submit("/deposit", requestId, "1.00");
        me.submit("/deposit", requestId, "1.00");          // same form again
        me.submit("/deposit", newRequestId(), "abc");      // invalid amount
        me.submit("/withdraw", newRequestId(), "99999999"); // above the limit

        assertThat(me.statementRows()).isEqualTo(1);
    }

    // ---------- customers and security (v0.8) ----------

    @Test
    void eachCustomerSeesOnlyTheirOwnMoney() throws Exception {
        me.submit("/deposit", newRequestId(), "70.00");
        Browser other = newCustomer();
        other.submit("/deposit", newRequestId(), "5.00");

        assertThat(balance(me.home())).isEqualByComparingTo("70.00");
        assertThat(balance(other.home())).isEqualByComparingTo("5.00");
        assertThat(other.statementRows()).isEqualTo(1);
    }

    @Test
    void anonymousVisitorOnlySeesTheWelcomeScreen() throws Exception {
        String page = new Browser().get("/").body();

        assertThat(page).contains("href=\"/login\"").doesNotContain("id=\"balance\"");
    }

    @Test
    void anonymousVisitorIsSentToSignIn() throws Exception {
        HttpResponse<String> response = new Browser().get("/statement");

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login"));
    }

    @Test
    void formWithoutCsrfTokenIsRefused() throws Exception {
        HttpResponse<String> response = me.postWithoutCsrf("/deposit", form("requestId", newRequestId(), "amount", "1.00"));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(balance(me.home())).isEqualByComparingTo("0");
    }

    @Test
    void signInWithCpfAlsoWorks() throws Exception {
        Browser browser = new Browser();
        String cpf = validCpf();
        browser.signUp("Maria Souza", cpf, uniqueEmail());

        HttpResponse<String> response = browser.signIn(cpf, PASSWORD);

        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/#atm"));
        assertThat(browser.home()).contains("Hello, Maria");
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        Browser browser = new Browser();
        String email = uniqueEmail();
        browser.signUp("João Lima", validCpf(), email);

        HttpResponse<String> response = browser.signIn(email, "not-the-password");

        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login?error"));
        assertThat(browser.get("/login?error").body()).contains("Wrong CPF/email or password.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"123.456.789-00", "111.111.111-11", "1234", ""})
    void signUpRejectsInvalidCpf(String cpf) throws Exception {
        String page = new Browser().signUp("Ana Reis", cpf, uniqueEmail()).body();

        assertThat(message(page)).isEqualTo("Enter a valid CPF.");
    }

    @Test
    void signUpRejectsDuplicateCpfAndEmail() throws Exception {
        String cpf = validCpf();
        String email = uniqueEmail();
        new Browser().signUp("Ana Reis", cpf, email);

        assertThat(message(new Browser().signUp("Ana Reis", cpf, uniqueEmail()).body()))
                .isEqualTo("There is already an account for this CPF.");
        assertThat(message(new Browser().signUp("Ana Reis", validCpf(), email).body()))
                .isEqualTo("There is already an account for this email.");
    }

    @Test
    void signUpRejectsShortPassword() throws Exception {
        Browser browser = new Browser();
        browser.get("/signup");
        String page = browser.post("/signup", form("name", "Ana Reis", "cpf", validCpf(),
                "email", uniqueEmail(), "password", "short")).body();

        assertThat(message(page)).isEqualTo("The password must have 8 to 72 characters.");
    }

    @Test
    void passwordIsStoredOnlyAsBcryptHash() throws Exception {
        String email = uniqueEmail();
        new Browser().signUp("Rafa Dias", validCpf(), email);

        String hash = customers.findByEmail(email).orElseThrow().getPasswordHash();
        assertThat(hash).startsWith("$2a$").doesNotContain(PASSWORD);
    }

    @Test
    void exitSignsOut() throws Exception {
        me.post("/logout", Map.of());

        assertThat(me.get("/statement").statusCode()).isEqualTo(302);
        assertThat(me.get("/").body()).doesNotContain("id=\"balance\"");
    }

    // ---------- Pix (v0.9) ----------

    @Test
    void pixMovesMoneyBetweenCustomers() throws Exception {
        me.submit("/deposit", newRequestId(), "100.00");
        Browser maria = newCustomer();

        String page = pix(me, maria.email, "30.00");

        assertThat(balance(page)).isEqualByComparingTo("70.00");
        assertThat(message(page)).isEqualTo("Pix of R$" + NBSP + "30,00 sent to Adrian Lopes.");
        assertThat(balance(maria.home())).isEqualByComparingTo("30.00");
        assertThat(me.get("/statement").body()).contains("Pix to Adrian Lopes");
        assertThat(maria.get("/statement").body()).contains("Pix from Adrian Lopes");
    }

    @Test
    void pixKeyCanBeTheCpfWithPunctuation() throws Exception {
        me.submit("/deposit", newRequestId(), "10.00");
        Browser other = newCustomer();
        String formatted = other.cpf.replaceAll("(\\d{3})(\\d{3})(\\d{3})(\\d{2})", "$1.$2.$3-$4");

        pix(me, formatted, "4.00");

        assertThat(balance(other.home())).isEqualByComparingTo("4.00");
    }

    @Test
    void pixToUnknownKeyIsRejected() throws Exception {
        me.submit("/deposit", newRequestId(), "10.00");

        String page = pix(me, "nobody@finlab.test", "1.00");

        assertThat(balance(page)).isEqualByComparingTo("10.00");
        assertThat(message(page)).isEqualTo("No account found for this Pix key.");
    }

    @Test
    void pixToYourselfIsRejected() throws Exception {
        me.submit("/deposit", newRequestId(), "10.00");

        String page = pix(me, me.email, "1.00");

        assertThat(balance(page)).isEqualByComparingTo("10.00");
        assertThat(message(page)).isEqualTo("You can't send a Pix to yourself.");
    }

    @Test
    void pixAboveBalanceMovesNothing() throws Exception {
        me.submit("/deposit", newRequestId(), "10.00");
        Browser other = newCustomer();

        String page = pix(me, other.email, "10.01");

        assertThat(message(page)).isEqualTo("Insufficient balance.");
        assertThat(balance(page)).isEqualByComparingTo("10.00");
        assertThat(other.statementRows()).isZero();
    }

    @Test
    void pixFormSentTwiceIsAppliedOnce() throws Exception {
        me.submit("/deposit", newRequestId(), "10.00");
        Browser other = newCustomer();
        String requestId = newRequestId();

        runAtTheSameTime(2, () -> me.post("/pix", form("requestId", requestId, "key", other.email, "amount", "3.00")));

        assertThat(balance(me.home())).isEqualByComparingTo("7.00");
        assertThat(balance(other.home())).isEqualByComparingTo("3.00");
    }

    @Test
    void crossPixAtTheSameTimeNeverDeadlocksNorLosesMoney() throws Exception {
        Browser other = newCustomer();
        me.submit("/deposit", newRequestId(), "100.00");
        other.submit("/deposit", newRequestId(), "100.00");

        // 20 Pix from me to other and 20 from other to me, all released at the same instant.
        java.util.Queue<String> answers = new java.util.concurrent.ConcurrentLinkedQueue<>();
        runAtTheSameTime(40, new Action() {
            private final java.util.concurrent.atomic.AtomicInteger turn = new java.util.concurrent.atomic.AtomicInteger();
            @Override
            public void run() throws Exception {
                boolean mine = turn.getAndIncrement() % 2 == 0;
                Browser from = mine ? me : other;
                Browser to = mine ? other : me;
                HttpResponse<String> response = from.post("/pix", form("requestId", newRequestId(), "key", to.email, "amount", "1.00"));
                answers.add(response.statusCode() + " " + response.headers().firstValue("Location").orElse("-"));
            }
        });

        assertThat(answers).hasSize(40).allSatisfy(a -> assertThat(a).isEqualTo("302 http://localhost:" + port + "/#atm"));
        BigDecimal mine = balance(me.home());
        BigDecimal theirs = balance(other.home());
        assertThat(mine.add(theirs)).as("no money created or lost").isEqualByComparingTo("200.00");
        assertThat(mine).isEqualByComparingTo("100.00");
        assertThat(me.statementRows()).isEqualTo(1 + 40); // deposit + 20 sent + 20 received
    }

    // ---------- Pix limits (v1.0) ----------

    @Test
    void dailyPixLimitIsFiveThousand() throws Exception {
        me.submit("/deposit", newRequestId(), "6000.00");
        Browser other = newCustomer();

        pix(me, other.email, "3000.00");
        pix(me, other.email, "2000.00");
        String page = pix(me, other.email, "0.01");

        assertThat(message(page)).isEqualTo("Daily Pix limit is R$" + NBSP + "5.000,00. You can still send R$" + NBSP + "0,00 today.");
        assertThat(balance(page)).isEqualByComparingTo("1000.00");
        assertThat(balance(other.home())).isEqualByComparingTo("5000.00");
    }

    @Test
    void dailyLimitStartsAgainTheNextDay() throws Exception {
        me.submit("/deposit", newRequestId(), "6000.00");
        Browser other = newCustomer();
        pix(me, other.email, "5000.00");

        clock.set(brasilia("2026-12-03T09:00"));
        String page = pix(me, other.email, "100.00");

        assertThat(message(page)).contains("sent to");
        assertThat(balance(page)).isEqualByComparingTo("900.00");
    }

    @Test
    void nightPixLimitIsOneThousand() throws Exception {
        clock.set(brasilia("2026-12-02T21:00"));
        me.submit("/deposit", newRequestId(), "3000.00");
        Browser other = newCustomer();

        pix(me, other.email, "1000.00");
        String page = pix(me, other.email, "0.01");

        assertThat(message(page)).isEqualTo("Night Pix limit (8 p.m. to 6 a.m.) is R$" + NBSP
                + "1.000,00. You can still send R$" + NBSP + "0,00 tonight.");
        assertThat(balance(page)).isEqualByComparingTo("2000.00");

        clock.set(brasilia("2026-12-03T06:00")); // morning: the night limit is over
        assertThat(message(pix(me, other.email, "500.00"))).contains("sent to");
    }

    @Test
    void theNightLimitCountsAcrossMidnight() throws Exception {
        me.submit("/deposit", newRequestId(), "3000.00");
        Browser other = newCustomer();

        clock.set(brasilia("2026-12-02T23:00"));
        pix(me, other.email, "600.00");
        clock.set(brasilia("2026-12-03T01:00")); // new day, same night
        String page = pix(me, other.email, "500.00");

        assertThat(message(page)).endsWith("You can still send R$" + NBSP + "400,00 tonight.");
        assertThat(message(pix(me, other.email, "400.00"))).contains("sent to");
    }

    @Test
    void atmShowsHowMuchPixIsAvailableNow() throws Exception {
        me.submit("/deposit", newRequestId(), "2000.00");
        Browser other = newCustomer();
        pix(me, other.email, "1200.00");

        assertThat(pixAvailable(me.home())).isEqualTo("R$" + NBSP + "3.800,00");

        clock.set(brasilia("2026-12-02T21:00"));
        assertThat(pixAvailable(other.home())).isEqualTo("R$" + NBSP + "1.000,00");
    }

    @Test
    void simultaneousPixCannotGoOverTheDailyLimit() throws Exception {
        me.submit("/deposit", newRequestId(), "20000.00");
        Browser other = newCustomer();

        runAtTheSameTime(10, () -> me.post("/pix", form("requestId", newRequestId(), "key", other.email, "amount", "1000.00")));

        assertThat(balance(other.home())).as("only 5 of the 10 fit in the daily limit").isEqualByComparingTo("5000.00");
        assertThat(balance(me.home())).isEqualByComparingTo("15000.00");
    }

    // ---------- monthly report (v1.2, Oracle SQL) ----------

    @Test
    void monthlyReportGroupsByMonthAndComparesWhatWentOut() throws Exception {
        Browser other = newCustomer();
        clock.set(brasilia("2026-10-05T10:00"));
        me.submit("/deposit", newRequestId(), "1000.00");
        me.submit("/withdraw", newRequestId(), "100.00");
        clock.set(brasilia("2026-11-10T10:00"));
        me.submit("/withdraw", newRequestId(), "150.00");
        pix(me, other.email, "50.00");
        clock.set(brasilia("2026-12-01T10:00"));
        me.submit("/deposit", newRequestId(), "20.00");

        String report = me.get("/report").body();

        assertThat(reportRow(report, "2026-12")).containsExactly("R$" + NBSP + "20,00", "R$" + NBSP + "0,00", "-100%", "1", "R$" + NBSP + "720,00");
        assertThat(reportRow(report, "2026-11")).containsExactly("R$" + NBSP + "0,00", "R$" + NBSP + "200,00", "+100%", "2", "R$" + NBSP + "700,00");
        assertThat(reportRow(report, "2026-10")).containsExactly("R$" + NBSP + "1.000,00", "R$" + NBSP + "100,00", "-", "2", "R$" + NBSP + "900,00");
        assertThat(report.indexOf("data-month=\"2026-12\"")).as("newest month first")
                .isLessThan(report.indexOf("data-month=\"2026-10\""));
    }

    @Test
    void aPixReceivedCountsAsMoneyInForThePayee() throws Exception {
        Browser other = newCustomer();
        me.submit("/deposit", newRequestId(), "300.00");
        pix(me, other.email, "120.00");

        assertThat(reportRow(other.get("/report").body(), "2026-12"))
                .containsExactly("R$" + NBSP + "120,00", "R$" + NBSP + "0,00", "-", "1", "R$" + NBSP + "120,00");
    }

    @Test
    void theMonthFollowsBrasiliaTimeNotUtc() throws Exception {
        // 23:30 on Nov 30 in Brasília is already 02:30 on Dec 1 in UTC.
        clock.set(brasilia("2026-11-30T23:30"));
        me.submit("/deposit", newRequestId(), "10.00");

        String report = me.get("/report").body();

        assertThat(report).contains("data-month=\"2026-11\"").doesNotContain("data-month=\"2026-12\"");
    }

    @Test
    void theReportOnlyShowsTheSignedInCustomersAccount() throws Exception {
        Browser other = newCustomer();
        other.submit("/deposit", newRequestId(), "999.00");

        assertThat(me.get("/report").body()).contains("No transactions yet.").doesNotContain("999,00");
    }

    @Test
    void theReportNeedsASignedInCustomer() throws Exception {
        HttpResponse<String> response = new Browser().get("/report");

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/login"));
    }

    /** The cells of one month in the report: in, out, out vs. last month, ops, closing balance. */
    private static List<String> reportRow(String html, String month) {
        Matcher row = Pattern.compile("<tr data-month=\"" + month + "\">(.*?)</tr>", Pattern.DOTALL).matcher(html);
        assertThat(row.find()).as("report has a row for " + month).isTrue();
        Matcher cell = Pattern.compile("<td class=\"\\w+\">([^<]*)</td>").matcher(row.group(1));
        List<String> cells = new java.util.ArrayList<>();
        while (cell.find()) {
            cells.add(cell.group(1));
        }
        return cells;
    }

    // ---------- container health check (v1.3) ----------

    @Test
    void healthCheckIsPublicAndSaysUp() throws Exception {
        // Called like Docker's health check does: no session, no "Accept: text/html"
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health")).build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}"); // no details about the database
    }

    @Test
    void noOtherActuatorEndpointIsExposed() throws Exception {
        for (String path : List.of("/actuator/env", "/actuator/beans", "/actuator/configprops")) {
            assertThat(me.get(path).statusCode()).as(path).isEqualTo(404);
        }
    }

    // ---------- pages and HTTP ----------

    @Test
    void openingDepositInTheAddressBarRedirectsHome() throws Exception {
        assertThat(me.get("/deposit").statusCode()).isEqualTo(302);
    }

    @Test
    void unknownPageShowsFinLabNotFoundPage() throws Exception {
        HttpResponse<String> response = me.get("/unknown");

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("FinLab").contains("Page not found.").doesNotContain("Whitelabel");
    }

    @Test
    void wrongMethodShowsFinLabErrorPage() throws Exception {
        HttpResponse<String> response = me.send(me.request("/")
                .header("X-CSRF-TOKEN", me.csrf)
                .PUT(HttpRequest.BodyPublishers.noBody()).build());

        assertThat(response.statusCode()).isEqualTo(405);
        assertThat(response.body()).contains("FinLab").doesNotContain("Whitelabel");
    }

    @Test
    void afterAnOperationTheAtmScreenStaysOpen() throws Exception {
        HttpResponse<String> response = me.post("/deposit", form("requestId", newRequestId(), "amount", "1.00"));

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/#atm"));
    }

    @Test
    void atmStylesAndScriptAreServed() throws Exception {
        Browser anonymous = new Browser();
        assertThat(anonymous.get("/css/atm.css").statusCode()).isEqualTo(200);
        assertThat(anonymous.get("/js/atm.js").statusCode()).isEqualTo(200);
    }

    // ---------- helpers ----------

    /** Signs up a brand-new customer and returns a browser already signed in as them. */
    private Browser newCustomer() throws Exception {
        Browser browser = new Browser();
        String email = uniqueEmail();
        String cpf = validCpf();
        browser.email = email;
        browser.cpf = cpf;
        HttpResponse<String> signUp = browser.signUp("Adrian Lopes", cpf, email);
        assertThat(signUp.statusCode()).as("sign-up redirects to sign-in").isEqualTo(302);
        HttpResponse<String> signIn = browser.signIn(email, PASSWORD);
        assertThat(signIn.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/#atm"));
        browser.home(); // picks up the CSRF token of the new session
        return browser;
    }

    /** One browser = one cookie jar = one session. */
    private class Browser {
        private final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        private String csrf = "";
        private String email;
        private String cpf;

        HttpResponse<String> get(String path) throws Exception {
            HttpResponse<String> response = send(request(path).GET().build());
            Matcher m = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(response.body());
            if (m.find()) {
                csrf = m.group(1);
            }
            return response;
        }

        String home() throws Exception {
            return get("/").body();
        }

        HttpResponse<String> post(String path, Map<String, String> fields) throws Exception {
            Map<String, String> withToken = new LinkedHashMap<>(fields);
            withToken.put("_csrf", csrf);
            return postWithoutCsrf(path, withToken);
        }

        HttpResponse<String> postWithoutCsrf(String path, Map<String, String> fields) throws Exception {
            String body = fields.entrySet().stream()
                    .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                    .collect(Collectors.joining("&"));
            return send(request(path)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build());
        }

        /** Sends the form, then opens the page the redirect points to, like a browser. */
        String submit(String path, String requestId, String amount) throws Exception {
            post(path, form("requestId", requestId, "amount", amount));
            return home();
        }

        HttpResponse<String> signUp(String name, String cpf, String email) throws Exception {
            get("/signup");
            return post("/signup", form("name", name, "cpf", cpf, "email", email, "password", PASSWORD));
        }

        HttpResponse<String> signIn(String login, String password) throws Exception {
            get("/login");
            return post("/login", form("username", login, "password", password));
        }

        int statementRows() throws Exception {
            String page = get("/statement").body();
            return Math.max(0, page.split("<tr>").length - 2); // minus the text before the table and the header row
        }

        /** Browsers always ask for HTML; Spring answers errors in JSON to clients that don't. */
        HttpRequest.Builder request(String path) {
            return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Accept", "text/html");
        }

        HttpResponse<String> send(HttpRequest request) throws Exception {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    private String pix(Browser from, String key, String amount) throws Exception {
        from.post("/pix", form("requestId", newRequestId(), "key", key, "amount", amount));
        return from.home();
    }

    private static Map<String, String> form(String... keyValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String newRequestId() {
        return UUID.randomUUID().toString();
    }

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@finlab.test";
    }

    /** A random CPF with correct check digits. */
    static String validCpf() {
        int[] d = new int[11];
        for (int i = 0; i < 9; i++) {
            d[i] = ThreadLocalRandom.current().nextInt(10);
        }
        for (int length = 9; length <= 10; length++) {
            int sum = 0;
            for (int i = 0; i < length; i++) {
                sum += d[i] * (length + 1 - i);
            }
            int rest = (sum * 10) % 11;
            d[length] = rest == 10 ? 0 : rest;
        }
        StringBuilder cpf = new StringBuilder();
        for (int digit : d) {
            cpf.append(digit);
        }
        return cpf.chars().distinct().count() == 1 ? validCpf() : cpf.toString();
    }

    private static BigDecimal balance(String html) {
        String text = stripTags(find(html, "id=\"balance\"[^>]*>(.*?)</"));
        String digits = text.replace("R$", "").replace(NBSP, "").replace(" ", "")
                .replace(".", "").replace(",", ".");
        return new BigDecimal(digits);
    }

    private static String message(String html) {
        return stripTags(find(html, "id=\"message\"[^>]*>(.*?)</p>")).trim()
                .replace("&#39;", "'").replace("&quot;", "\"").replace("&amp;", "&"); // HTML-escaped by Thymeleaf
    }

    private static String pixAvailable(String html) {
        return stripTags(find(html, "id=\"pix-available\"[^>]*>(.*?)</span>")).trim();
    }

    private static String token(String html) {
        return find(html, "name=[\"']requestId[\"'][^>]*value=[\"']([^\"']+)");
    }

    private static String find(String html, String regex) {
        Matcher matcher = Pattern.compile(regex, Pattern.DOTALL).matcher(html);
        assertThat(matcher.find()).as("pattern %s in page", regex).isTrue();
        return matcher.group(1);
    }

    private static String stripTags(String html) {
        return html.replaceAll("<[^>]+>", "");
    }

    private interface Action {
        void run() throws Exception;
    }

    /** Starts n threads that wait for each other and then fire at the same instant. */
    private static void runAtTheSameTime(int n, Action action) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(n);
        List<Thread> threads = new ArrayList<>();
        List<Exception> errors = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Thread thread = new Thread(() -> {
                try {
                    barrier.await();
                    action.run();
                } catch (Exception e) {
                    synchronized (errors) {
                        errors.add(e);
                    }
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertThat(errors).isEmpty();
    }
}
