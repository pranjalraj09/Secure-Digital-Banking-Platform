package com.fincore.nexus.repository;

import com.fincore.nexus.entity.Transaction;
import com.fincore.nexus.entity.TransactionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    Page<Transaction> findByAccountIdOrderByTimestampDesc(UUID accountId, Pageable pageable);

    List<Transaction> findByAccountIdAndTimestampBetweenOrderByTimestampDesc(UUID accountId, Instant start, Instant end);

    Page<Transaction> findByAccountIdAndTimestampBetweenOrderByTimestampDescIdDesc(
            UUID accountId, Instant start, Instant end, Pageable pageable);

    Optional<Transaction> findFirstByAccountIdAndStatusAndTimestampBeforeOrderByTimestampDescIdDesc(
            UUID accountId, TransactionStatus status, Instant start);

    Optional<Transaction> findFirstByAccountIdAndStatusOrderByTimestampAscIdAsc(UUID accountId, TransactionStatus status);

    @Query("""
            select sum(case when t.resultingBalance > t.previousBalance
                            then t.resultingBalance - t.previousBalance else 0 end) as credits,
                   sum(case when t.resultingBalance < t.previousBalance
                            then t.previousBalance - t.resultingBalance else 0 end) as debits
            from Transaction t
            where t.account.id = :accountId and t.status = :status and t.timestamp between :start and :end
            """)
    StatementTotals summarizeStatement(@Param("accountId") UUID accountId, @Param("status") TransactionStatus status,
                                       @Param("start") Instant start, @Param("end") Instant end);

    Optional<Transaction> findByReferenceId(String referenceId);

    interface StatementTotals {
        Optional<BigDecimal> getCredits();

        Optional<BigDecimal> getDebits();
    }
}
