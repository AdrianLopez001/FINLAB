package dev.adrianlopes.finlab.security;

import dev.adrianlopes.finlab.customer.Cpf;
import dev.adrianlopes.finlab.customer.Customer;
import dev.adrianlopes.finlab.customer.CustomerRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

/**
 * Tells Spring Security how to find a customer: by CPF (digits) or by email.
 */
@Service
public class CustomerUserDetailsService implements UserDetailsService {

    private final CustomerRepository customers;

    public CustomerUserDetailsService(CustomerRepository customers) {
        this.customers = customers;
    }

    @Override
    public UserDetails loadUserByUsername(String login) {
        String text = login == null ? "" : login.trim();
        Optional<Customer> customer = text.contains("@")
                ? customers.findByEmail(text.toLowerCase(Locale.ROOT))
                : customers.findByCpf(Cpf.normalize(text));
        return customer
                .map(c -> new FinlabUser(c.getId(), c.getFirstName(), text, c.getPasswordHash()))
                .orElseThrow(() -> new UsernameNotFoundException("Unknown customer"));
    }
}
