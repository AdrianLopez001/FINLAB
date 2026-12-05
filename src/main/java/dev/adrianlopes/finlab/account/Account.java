package dev.adrianlopes.finlab.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/**
 * A customer's account. The balance only changes through deposit() and
 * withdraw(), which keep it valid.
 */
@Entity
@Table(name = "account")
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "account_seq")
    @SequenceGenerator(name = "account_seq", sequenceName = "account_id_seq", allocationSize = 1)
    private Long id;

    @Column(name = "customer_id", unique = true)
    private Long customerId;

    @Column(nullable = false)
    private BigDecimal balance;

    protected Account() {
        // required by JPA
    }

    public Account(Long customerId) {
        this.customerId = customerId;
        this.balance = BigDecimal.ZERO;
    }

    public Long getId() {
        return id;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public void deposit(BigDecimal amount) {
        balance = balance.add(amount);
    }

    public void withdraw(BigDecimal amount) {
        if (amount.compareTo(balance) > 0) {
            throw new OperationException("Insufficient balance.");
        }
        balance = balance.subtract(amount);
    }
}
