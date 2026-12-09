package dev.adrianlopes.finlab.customer;

import dev.adrianlopes.finlab.account.Account;
import dev.adrianlopes.finlab.account.AccountRepository;
import dev.adrianlopes.finlab.account.OperationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Locale;

/**
 * Sign-up rules: who can open an account.
 */
@Service
public class CustomerService {

    private final CustomerRepository customers;
    private final AccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public CustomerService(CustomerRepository customers, AccountRepository accounts,
                           PasswordEncoder passwordEncoder, Clock clock) {
        this.customers = customers;
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /** Creates the customer and their account together: both exist, or neither does. */
    @Transactional
    public Customer signUp(String name, String cpfText, String emailText, String password) {
        String cpf = Cpf.normalize(cpfText);
        String email = emailText == null ? "" : emailText.trim().toLowerCase(Locale.ROOT);

        if (name == null || name.isBlank() || name.length() > 120) {
            throw new OperationException("Enter your full name.");
        } else if (!Cpf.isValid(cpf)) {
            throw new OperationException("Enter a valid CPF.");
        } else if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || email.length() > 160) {
            throw new OperationException("Enter a valid email.");
        } else if (password == null || password.length() < 8 || password.length() > 72) {
            throw new OperationException("The password must have 8 to 72 characters.");
        } else if (customers.existsByCpf(cpf)) {
            throw new OperationException("There is already an account for this CPF.");
        } else if (customers.existsByEmail(email)) {
            throw new OperationException("There is already an account for this email.");
        }

        Customer customer = customers.save(new Customer(name.trim(), cpf, email,
                passwordEncoder.encode(password), OffsetDateTime.now(clock)));
        accounts.save(new Account(customer.getId()));
        return customer;
    }
}
