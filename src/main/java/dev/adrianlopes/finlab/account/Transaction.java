package dev.adrianlopes.finlab.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * One applied operation: what happened, how much, the balance after it and when.
 * Rows are only inserted, never changed.
 */
@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    /** The form that created this row. Null on the payee's side of a Pix. */
    @Column(name = "request_id", unique = true)
    private String requestId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false)
    private BigDecimal balanceAfter;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    /** The other customer in a Pix; null for deposits and withdrawals. */
    @Column
    private String counterparty;

    protected Transaction() {
        // required by JPA
    }

    public Transaction(Long accountId, String requestId, TransactionType type, BigDecimal amount,
                       BigDecimal balanceAfter, OffsetDateTime createdAt) {
        this(accountId, requestId, type, amount, balanceAfter, createdAt, null);
    }

    public Transaction(Long accountId, String requestId, TransactionType type, BigDecimal amount,
                       BigDecimal balanceAfter, OffsetDateTime createdAt, String counterparty) {
        this.accountId = accountId;
        this.requestId = requestId;
        this.type = type;
        this.amount = amount;
        this.balanceAfter = balanceAfter;
        this.createdAt = createdAt;
        this.counterparty = counterparty;
    }

    public Long getAccountId() { return accountId; }
    public String getRequestId() { return requestId; }
    public TransactionType getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getBalanceAfter() { return balanceAfter; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public String getCounterparty() { return counterparty; }
}
