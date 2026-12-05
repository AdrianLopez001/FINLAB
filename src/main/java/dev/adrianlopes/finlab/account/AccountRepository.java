package dev.adrianlopes.finlab.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/**
 * Database access for accounts. Spring Data writes the implementation.
 */
public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByCustomerId(Long customerId);

    /**
     * Only the id, without loading the Account entity. Pix uses it before locking:
     * an entity loaded here would stay in Hibernate's first-level cache, and the
     * locked read later would hand back that stale copy instead of fresh data.
     */
    @Query("select a.id from Account a where a.customerId = :customerId")
    Optional<Long> findIdByCustomerId(@Param("customerId") Long customerId);

    /**
     * Reads the customer's account and locks its row until the transaction ends
     * (SELECT ... FOR UPDATE). Any other request that wants the same row waits.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.customerId = :customerId")
    Optional<Account> findByCustomerIdForUpdate(@Param("customerId") Long customerId);

    /** Same lock, by account id: used by Pix to lock two accounts in a fixed order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);
}
