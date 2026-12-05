package dev.adrianlopes.finlab.account;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Business rules: validates every operation, changes the balance and records it
 * in the statement. Each operation runs in one database transaction: it all
 * happens, or none of it does.
 * Every method receives the signed-in customer's id, never an id from the browser.
 */
@Service
public class AccountService {

    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final Clock clock;

    public AccountService(AccountRepository accounts, TransactionRepository transactions, Clock clock) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BigDecimal getBalance(long customerId) {
        return accountOf(customerId).getBalance();
    }

    @Transactional(readOnly = true)
    public List<Transaction> recentTransactions(long customerId) {
        return transactions.findTop10ByAccountIdOrderByIdDesc(accountOf(customerId).getId());
    }

    @Transactional(readOnly = true)
    public List<Transaction> allTransactions(long customerId) {
        return transactions.findAllByAccountIdOrderByIdDesc(accountOf(customerId).getId());
    }

    @Transactional
    public BigDecimal deposit(long customerId, String requestId, String amountText) {
        Account account = lockAccountFor(customerId, requestId);
        BigDecimal amount = Money.parse(amountText);
        account.deposit(amount);
        transactions.save(new Transaction(account.getId(), requestId, TransactionType.DEPOSIT, amount,
                account.getBalance(), OffsetDateTime.now(clock)));
        return amount;
    }

    @Transactional
    public BigDecimal withdraw(long customerId, String requestId, String amountText) {
        Account account = lockAccountFor(customerId, requestId);
        BigDecimal amount = Money.parse(amountText);
        account.withdraw(amount);
        transactions.save(new Transaction(account.getId(), requestId, TransactionType.WITHDRAWAL, amount,
                account.getBalance(), OffsetDateTime.now(clock)));
        return amount;
    }

    private Account accountOf(long customerId) {
        return accounts.findByCustomerId(customerId).orElseThrow();
    }

    /**
     * Checks the request id, locks the customer's account row and makes sure
     * this form wasn't applied before. While the lock is held, no other
     * operation can read or change that balance.
     */
    private Account lockAccountFor(long customerId, String requestId) {
        if (requestId == null || requestId.isBlank() || requestId.length() > 64) {
            throw new OperationException("Invalid request. Please try again.");
        }
        Account account = accounts.findByCustomerIdForUpdate(customerId).orElseThrow();
        if (transactions.existsByRequestId(requestId)) {
            throw new DuplicateOperationException();
        }
        return account;
    }
}
