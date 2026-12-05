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

    public PixService(AccountRepository accounts, TransactionRepository transactions, CustomerRepository customers) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.customers = customers;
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

        from.withdraw(amount); // throws "Insufficient balance." and nothing changes
        to.deposit(amount);
        transactions.save(new Transaction(from.getId(), requestId, TransactionType.PIX_SENT, amount,
                from.getBalance(), payee.getName()));
        transactions.save(new Transaction(to.getId(), null, TransactionType.PIX_RECEIVED, amount,
                to.getBalance(), payer.getName()));
        return new Receipt(amount, payee.getName());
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
