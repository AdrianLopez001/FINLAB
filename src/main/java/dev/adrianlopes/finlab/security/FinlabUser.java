package dev.adrianlopes.finlab.security;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

/**
 * The signed-in customer, as Spring Security keeps it in the session.
 * Carries the customer id so controllers never trust an id sent by the browser.
 */
public class FinlabUser extends User {

    private final long customerId;
    private final String firstName;

    public FinlabUser(long customerId, String firstName, String username, String passwordHash) {
        super(username, passwordHash, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        this.customerId = customerId;
        this.firstName = firstName;
    }

    public long getCustomerId() { return customerId; }
    public String getFirstName() { return firstName; }
}
