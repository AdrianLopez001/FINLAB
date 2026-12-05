package dev.adrianlopes.finlab.pix;

import dev.adrianlopes.finlab.account.Account;
import dev.adrianlopes.finlab.account.AccountRepository;
import dev.adrianlopes.finlab.account.DuplicateOperationException;
import dev.adrianlopes.finlab.account.Money;
import dev.adrianlopes.finlab.account.OperationException;
import dev.adrianlopes.finlab.account.Transaction;
import dev.adrianlopes.finlab.account.TransactionRepository;
import dev.adrianlopes.finlab.account.TransactionType;
import dev.adrianlopes.finlab.customer.Cpf;
import dev.adrianlopes.finlab.customer.Customer;
import dev.adrianlopes.finlab.customer.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;

/**
 * Pix: moves money from the signed-in customer's account to the account behind a Pix key
 * (the payee's CPF or email). Both sides change in one database transaction.
 */
@Service
public class PixService {

    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final CustomerRepository customers;
    private final Clock clock;

    public PixService(AccountRepository accounts, TransactionRepository transactions,
                      CustomerRepository customers, Clock clock) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.customers = customers;
        this.clock = clock;
    }

    public record Receipt(BigDecimal amount, String payeeName) {
    }

    @Transactional
    public Receipt send(long payerCustomerId, String requestId, String key, String amountText) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 64) {
            throw new OperationException("Invalid request. Please try again.");
        }
        BigDecimal amount = Money.parse(amountText);
        Customer payee = findByKey(key)
                .orElseThrow(() -> new OperationException("No account found for this Pix key."));
        if (payee.getId() == payerCustomerId) {
            throw new OperationException("You can't send a Pix to yourself.");
        }
        Customer payer = customers.findById(payerCustomerId).orElseThrow();
        // Ids only: loading the accounts here would cache a stale balance (see findIdByCustomerId).
        long payerAccountId = accounts.findIdByCustomerId(payerCustomerId).orElseThrow();
        long payeeAccountId = accounts.findIdByCustomerId(payee.getId()).orElseThrow();

        // Always lock the lower account id first. If A pays B while B pays A, both
        // transactions ask for the locks in the same order, so neither waits for the
        // other forever (no deadlock).
        Account first = accounts.findByIdForUpdate(Math.min(payerAccountId, payeeAccountId)).orElseThrow();
        Account second = accounts.findByIdForUpdate(Math.max(payerAccountId, payeeAccountId)).orElseThrow();
        Account from = first.getId() == payerAccountId ? first : second;
        Account to = from == first ? second : first;

        if (transactions.existsByRequestId(requestId)) {
            throw new DuplicateOperationException();
        }

        // Checked while the payer's account is locked: two Pix at the same instant
        // can't both see "limit available" and together go over it.
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (amount.compareTo(availableFor(from.getId(), now.toInstant())) > 0) {
            throw new OperationException(limitMessage(from.getId(), now.toInstant()));
        }

        from.withdraw(amount); // throws "Insufficient balance." and nothing changes
        to.deposit(amount);
        transactions.save(new Transaction(from.getId(), requestId, TransactionType.PIX_SENT, amount,
                from.getBalance(), now, payee.getName()));
        transactions.save(new Transaction(to.getId(), null, TransactionType.PIX_RECEIVED, amount,
                to.getBalance(), now, payer.getName()));
        return new Receipt(amount, payee.getName());
    }

    /** How much the customer can still send by Pix right now (the smaller of the two limits). */
    @Transactional(readOnly = true)
    public BigDecimal available(long customerId) {
        long accountId = accounts.findIdByCustomerId(customerId).orElseThrow();
        return availableFor(accountId, clock.instant());
    }

    private BigDecimal availableFor(long accountId, Instant now) {
        BigDecimal leftToday = leftToday(accountId, now);
        return leftTonight(accountId, now).map(leftToday::min).orElse(leftToday);
    }

    private BigDecimal leftToday(long accountId, Instant now) {
        BigDecimal sentToday = transactions.sumSince(accountId, TransactionType.PIX_SENT, PixLimits.startOfDay(now));
        return PixLimits.DAILY.subtract(sentToday).max(BigDecimal.ZERO);
    }

    private Optional<BigDecimal> leftTonight(long accountId, Instant now) {
        return PixLimits.startOfNight(now).map(start -> PixLimits.NIGHT
                .subtract(transactions.sumSince(accountId, TransactionType.PIX_SENT, start))
                .max(BigDecimal.ZERO));
    }

    private String limitMessage(long accountId, Instant now) {
        Optional<BigDecimal> leftTonight = leftTonight(accountId, now);
        BigDecimal leftToday = leftToday(accountId, now);
        if (leftTonight.isPresent() && leftTonight.get().compareTo(leftToday) < 0) {
            return "Night Pix limit (8 p.m. to 6 a.m.) is " + Money.format(PixLimits.NIGHT)
                    + ". You can still send " + Money.format(leftTonight.get()) + " tonight.";
        }
        return "Daily Pix limit is " + Money.format(PixLimits.DAILY)
                + ". You can still send " + Money.format(leftToday) + " today.";
    }

    /** A Pix key is an email (has "@") or a CPF (digits, with or without punctuation). */
    private Optional<Customer> findByKey(String key) {
        String text = key == null ? "" : key.trim();
        if (text.contains("@")) {
            return customers.findByEmail(text.toLowerCase(Locale.ROOT));
        }
        String cpf = Cpf.normalize(text);
        return Cpf.isValid(cpf) ? customers.findByCpf(cpf) : Optional.empty();
    }
}
