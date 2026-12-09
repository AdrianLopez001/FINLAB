package dev.adrianlopes.finlab.account;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Deposit and withdrawal rules with mocked repositories.
 */
@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final long CUSTOMER = 7L;
    private static final Instant NOW = Instant.parse("2026-12-08T13:30:00Z");

    @Mock AccountRepository accounts;
    @Mock TransactionRepository transactions;

    private AccountService service;
    private Account account;

    @BeforeEach
    void setUp() {
        service = new AccountService(accounts, transactions, Clock.fixed(NOW, ZoneOffset.UTC));
        account = new Account(CUSTOMER);
        ReflectionTestUtils.setField(account, "id", 1000L);
        account.deposit(new BigDecimal("100.00"));
        lenient().when(accounts.findByCustomerIdForUpdate(CUSTOMER)).thenReturn(Optional.of(account));
    }

    @Test
    void depositLocksTheAccountBeforeCheckingTheRequestId() {
        service.deposit(CUSTOMER, "req-1", "25.50");

        // The duplicate check only means something while the row is locked.
        InOrder order = inOrder(accounts, transactions);
        order.verify(accounts).findByCustomerIdForUpdate(CUSTOMER);
        order.verify(transactions).existsByRequestId("req-1");
        order.verify(transactions).save(any());
    }

    @Test
    void depositWritesTheStatementRowWithTheNewBalanceAndTheClockTime() {
        service.deposit(CUSTOMER, "req-1", "25.50");

        ArgumentCaptor<Transaction> row = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions).save(row.capture());
        assertThat(row.getValue().getType()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(row.getValue().getAmount()).isEqualByComparingTo("25.50");
        assertThat(row.getValue().getBalanceAfter()).isEqualByComparingTo("125.50");
        assertThat(row.getValue().getCreatedAt().toInstant()).isEqualTo(NOW);
    }

    @Test
    void withdrawalAboveTheBalanceChangesNothing() {
        assertThatThrownBy(() -> service.withdraw(CUSTOMER, "req-1", "100.01"))
                .hasMessage("Insufficient balance.");

        verify(transactions, never()).save(any());
        assertThat(account.getBalance()).isEqualByComparingTo("100.00");
    }

    @Test
    void aRepeatedFormIsIgnored() {
        when(transactions.existsByRequestId("req-1")).thenReturn(true);

        assertThatThrownBy(() -> service.withdraw(CUSTOMER, "req-1", "10.00"))
                .isInstanceOf(DuplicateOperationException.class);

        verify(transactions, never()).save(any());
        assertThat(account.getBalance()).isEqualByComparingTo("100.00");
    }

    @Test
    void aMissingRequestIdIsRefusedBeforeLockingAnything() {
        assertThatThrownBy(() -> service.deposit(CUSTOMER, " ", "10.00"))
                .hasMessage("Invalid request. Please try again.");

        verify(accounts, never()).findByCustomerIdForUpdate(anyLong());
        verifyNoInteractions(transactions);
    }
}
