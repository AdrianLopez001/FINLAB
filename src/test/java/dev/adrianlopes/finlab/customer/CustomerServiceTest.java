package dev.adrianlopes.finlab.customer;

import dev.adrianlopes.finlab.account.Account;
import dev.adrianlopes.finlab.account.AccountRepository;
import dev.adrianlopes.finlab.account.OperationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Sign-up rules with mocked repositories and a mocked PasswordEncoder:
 * the test controls what "already exists" and what the hash looks like.
 */
@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T18:00:00Z");

    @Mock CustomerRepository customers;
    @Mock AccountRepository accounts;
    @Mock PasswordEncoder passwordEncoder;

    private CustomerService service;

    @BeforeEach
    void setUp() {
        service = new CustomerService(customers, accounts, passwordEncoder, Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(passwordEncoder.encode("s3cret-pass")).thenReturn("$2a$10$hash");
        lenient().when(customers.save(any())).thenAnswer(call -> {
            Customer saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 42L); // what the database would do
            return saved;
        });
    }

    @Test
    void storesOnlyTheHashAndOpensTheAccountForTheNewCustomer() {
        service.signUp("  Adrian Lopes ", "695.508.961-70", " Adrian@FinLab.dev ", "s3cret-pass");

        ArgumentCaptor<Customer> customer = ArgumentCaptor.forClass(Customer.class);
        verify(customers).save(customer.capture());
        assertThat(customer.getValue().getName()).isEqualTo("Adrian Lopes");
        assertThat(customer.getValue().getCpf()).isEqualTo("69550896170");
        assertThat(customer.getValue().getEmail()).isEqualTo("adrian@finlab.dev");
        assertThat(customer.getValue().getPasswordHash()).isEqualTo("$2a$10$hash").doesNotContain("s3cret");

        ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
        verify(accounts).save(account.capture());
        assertThat(account.getValue().getCustomerId()).isEqualTo(42L);
    }

    @Test
    void theSignUpDateComesFromTheInjectedClock() {
        Customer customer = service.signUp("Adrian Lopes", "69550896170", "adrian@finlab.dev", "s3cret-pass");

        assertThat(customer.getCreatedAt().toInstant()).isEqualTo(NOW);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            " |69550896170|adrian@finlab.dev|s3cret-pass|Enter your full name.",
            "Adrian|12345678900|adrian@finlab.dev|s3cret-pass|Enter a valid CPF.",
            "Adrian|69550896170|adrian.finlab.dev|s3cret-pass|Enter a valid email.",
            "Adrian|69550896170|adrian@finlab.dev|short|The password must have 8 to 72 characters."
    })
    void invalidDataNeverReachesTheDatabaseNorTheEncoder(String name, String cpf, String email, String password, String message) {
        assertThatThrownBy(() -> service.signUp(name, cpf, email, password))
                .isInstanceOf(OperationException.class)
                .hasMessage(message);

        verifyNoInteractions(customers, accounts, passwordEncoder);
    }

    @Test
    void aTakenCpfStopsBeforeHashingThePassword() {
        when(customers.existsByCpf("69550896170")).thenReturn(true);

        assertThatThrownBy(() -> service.signUp("Adrian", "69550896170", "adrian@finlab.dev", "s3cret-pass"))
                .hasMessage("There is already an account for this CPF.");

        verify(passwordEncoder, never()).encode(any());
        verify(customers, never()).save(any());
        verifyNoInteractions(accounts);
    }

    @Test
    void aTakenEmailStopsBeforeHashingThePassword() {
        when(customers.existsByEmail("adrian@finlab.dev")).thenReturn(true);

        assertThatThrownBy(() -> service.signUp("Adrian", "69550896170", "adrian@finlab.dev", "s3cret-pass"))
                .hasMessage("There is already an account for this email.");

        verify(passwordEncoder, never()).encode(any());
        verifyNoInteractions(accounts);
    }
}
