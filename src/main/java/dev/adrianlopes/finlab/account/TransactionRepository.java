package dev.adrianlopes.finlab.account;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Database access for the statement. Spring Data builds each query from the method name.
 */
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    boolean existsByRequestId(String requestId);

    List<Transaction> findTop10ByAccountIdOrderByIdDesc(Long accountId);

    List<Transaction> findAllByAccountIdOrderByIdDesc(Long accountId);

    /** Total of one kind of transaction since a moment: used for the Pix limits. */
    @Query("select coalesce(sum(t.amount), 0) from Transaction t"
            + " where t.accountId = :accountId and t.type = :type and t.createdAt >= :since")
    BigDecimal sumSince(@Param("accountId") Long accountId,
                        @Param("type") TransactionType type,
                        @Param("since") OffsetDateTime since);
}
