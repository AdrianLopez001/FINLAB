package dev.adrianlopes.finlab.pix;

import dev.adrianlopes.finlab.account.Account;
import dev.adrianlopes.finlab.account.AccountRepository;
import dev.adrianlopes.finlab.account.DuplicateOperationException;
import dev.adrianlopes.finlab.account.OperationException;
import dev.adrianlopes.finlab.account.Transaction;
import dev.adrianlopes.finlab.account.TransactionRepository;
import dev.adrianlopes.finlab.account.TransactionType;
import dev.adrianlopes.finlab.customer.Customer;
import dev.adrianlopes.finlab.customer.CustomerRepository;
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
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * PixService alone: the repositories are Mockito mocks and the clock is fixed.
 * No Spring, no database, so each rule is checked in milliseconds and the
 * tests can also prove what was NOT done (nothing saved, nothing locked).
 */
@ExtendWith(MockitoExtension.class)
class PixServiceTest {

    private static final long PAYER = 1L, PAYEE = 2L;
    private static final long PAYER_ACCOUNT = 2000L, PAYEE_ACCOUNT = 1000L; // payee has the lower id

    @Mock AccountRepository accounts;
    @Mock TransactionRepository transactions;
    @Mock CustomerRepository customers;

    private Account payerAccount;
    private Account payeeAccount;

    private PixService serviceAt(String brasiliaTime) {
        Clock clock = Clock.fixed(LocalDateTime.parse(brasiliaTime).atZone(PixLimits.BRAZIL).toInstant(), PixLimits.BRAZIL);
        return new PixService(accounts, transactions, customers, clock);
    }

    private static <T> T withId(T entity, long id) {
        ReflectionTestUtils.setField(entity, "id", id); // what the database would do on insert
        return entity;
    }

    @BeforeEach
    void twoCustomers() {
        Customer adrian = withId(new Customer("Adrian Lopes", "69550896170", "adrian@finlab.dev", "hash", null), PAYER);
        Customer maria = withId(new Customer("Maria Souza", "52998224725", "maria@finlab.dev", "hash", null), PAYEE);
        payerAccount = withId(new Account(PAYER), PAYER_ACCOUNT);
        payeeAccount = withId(new Account(PAYEE), PAYEE_ACCOUNT);
        payerAccount.deposit(new BigDecimal("3000.00"));

        lenient().when(customers.findByEmail("maria@finlab.dev")).thenReturn(Optional.of(maria));
        lenient().when(customers.findByEmail("adrian@finlab.dev")).thenReturn(Optional.of(adrian));
        lenient().when(customers.findById(PAYER)).thenReturn(Optional.of(adrian));
        lenient().when(accounts.findIdByCustomerId(PAYER)).thenReturn(Optional.of(PAYER_ACCOUNT));
        lenient().when(accounts.findIdByCustomerId(PAYEE)).thenReturn(Optional.of(PAYEE_ACCOUNT));
        lenient().when(accounts.findByIdForUpdate(PAYER_ACCOUNT)).thenReturn(Optional.of(payerAccount));
        lenient().when(accounts.findByIdForUpdate(PAYEE_ACCOUNT)).thenReturn(Optional.of(payeeAccount));
        lenient().when(transactions.sumSince(anyLong(), eq(TransactionType.PIX_SENT), any())).thenReturn(BigDecimal.ZERO);
    }

    @Test
    void movesTheMoneyAndWritesOneRowForEachSide() {
        PixService.Receipt receipt = serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "maria@finlab.dev", "250.00");

        assertThat(receipt.payeeName()).isEqualTo("Maria Souza");
        assertThat(payerAccount.getBalance()).isEqualByComparingTo("2750.00");
        assertThat(payeeAccount.getBalance()).isEqualByComparingTo("250.00");

        ArgumentCaptor<Transaction> rows = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions, times(2)).save(rows.capture());
        Transaction sent = rows.getAllValues().get(0);
        Transaction received = rows.getAllValues().get(1);
        assertThat(sent.getType()).isEqualTo(TransactionType.PIX_SENT);
        assertThat(sent.getCounterparty()).isEqualTo("Maria Souza");
        assertThat(sent.getRequestId()).isEqualTo("req-1");
        assertThat(received.getType()).isEqualTo(TransactionType.PIX_RECEIVED);
        assertThat(received.getCounterparty()).isEqualTo("Adrian Lopes");
        assertThat(received.getRequestId()).isNull();
    }

    @Test
    void locksTheLowerAccountIdFirstEvenWhenItIsThePayee() {
        serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "maria@finlab.dev", "10.00");

        InOrder order = inOrder(accounts);
        order.verify(accounts).findByIdForUpdate(PAYEE_ACCOUNT); // 1000
        order.verify(accounts).findByIdForUpdate(PAYER_ACCOUNT); // 2000
    }

    @Test
    void neverLoadsAnAccountBeforeLockingIt() {
        serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "maria@finlab.dev", "10.00");

        // Only ids before the lock: a loaded entity would sit stale in Hibernate's cache (v0.9 bug).
        verify(accounts, never()).findByCustomerId(anyLong());
        verify(accounts, never()).findById(anyLong());
    }

    @Test
    void pixToYourselfIsRefusedBeforeTouchingAnyAccount() {
        assertThatThrownBy(() -> serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "adrian@finlab.dev", "10.00"))
                .isInstanceOf(OperationException.class)
                .hasMessage("You can't send a Pix to yourself.");

        verifyNoInteractions(accounts, transactions);
    }

    @Test
    void unknownKeyIsRefusedBeforeTouchingAnyAccount() {
        assertThatThrownBy(() -> serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "nobody@finlab.dev", "10.00"))
                .hasMessage("No account found for this Pix key.");

        verifyNoInteractions(accounts, transactions);
    }

    @Test
    void anInvalidCpfKeyIsNotEvenLookedUp() {
        assertThatThrownBy(() -> serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "123.456.789-00", "10.00"))
                .hasMessage("No account found for this Pix key.");

        verify(customers, never()).findByCpf(anyString());
    }

    @Test
    void aRepeatedFormIsIgnoredAndMovesNothing() {
        when(transactions.existsByRequestId("req-1")).thenReturn(true);

        assertThatThrownBy(() -> serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "maria@finlab.dev", "10.00"))
                .isInstanceOf(DuplicateOperationException.class);

        verify(transactions, never()).save(any());
        assertThat(payerAccount.getBalance()).isEqualByComparingTo("3000.00");
    }

    @Test
    void overTheDailyLimitNothingIsSavedAndTheMessageSaysWhatIsLeft() {
        when(transactions.sumSince(eq(PAYER_ACCOUNT), eq(TransactionType.PIX_SENT), any())).thenReturn(new BigDecimal("4800.00"));

        assertThatThrownBy(() -> serviceAt("2026-12-08T15:00").send(PAYER, "req-1", "maria@finlab.dev", "300.00"))
                .hasMessage("Daily Pix limit is R$ 5.000,00. You can still send R$ 200,00 today.");

        verify(transactions, never()).save(any());
        assertThat(payerAccount.getBalance()).isEqualByComparingTo("3000.00");
    }

    @Test
    void atNightTheLimitCountsFromEightPm() {
        OffsetDateTime eightPm = LocalDateTime.parse("2026-12-08T20:00").atZone(PixLimits.BRAZIL).toOffsetDateTime();
        when(transactions.sumSince(PAYER_ACCOUNT, TransactionType.PIX_SENT, eightPm)).thenReturn(new BigDecimal("900.00"));

        assertThatThrownBy(() -> serviceAt("2026-12-08T22:30").send(PAYER, "req-1", "maria@finlab.dev", "150.00"))
                .hasMessage("Night Pix limit (8 p.m. to 6 a.m.) is R$ 1.000,00. You can still send R$ 100,00 tonight.");

        verify(transactions, never()).save(any());
    }

    @Test
    void theStatementRowsUseTheInjectedClock() {
        serviceAt("2026-12-08T23:59").send(PAYER, "req-1", "maria@finlab.dev", "10.00");

        ArgumentCaptor<Transaction> rows = ArgumentCaptor.forClass(Transaction.class);
        verify(transactions, times(2)).save(rows.capture());
        assertThat(rows.getAllValues()).allSatisfy(row -> assertThat(row.getCreatedAt().toLocalDateTime())
                .isEqualTo(LocalDateTime.parse("2026-12-08T23:59")));
    }
}
