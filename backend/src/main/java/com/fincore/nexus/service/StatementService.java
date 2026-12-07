package com.fincore.nexus.service;

import com.fincore.nexus.dto.response.AccountStatementResponse;
import com.fincore.nexus.dto.response.TransactionResponse;
import com.fincore.nexus.entity.Account;
import com.fincore.nexus.entity.Transaction;
import com.fincore.nexus.entity.TransactionStatus;
import com.fincore.nexus.exception.ResourceNotFoundException;
import com.fincore.nexus.repository.AccountRepository;
import com.fincore.nexus.repository.TransactionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class StatementService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;

    public StatementService(AccountRepository accountRepository, TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountStatementResponse generateStatement(UUID accountId, Instant startDate, Instant endDate, Pageable pageable) {
        Account account = accountRepository.findById(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with ID: " + accountId));

        Instant effectiveEnd = endDate != null ? endDate : Instant.now();
        Instant effectiveStart = startDate != null ? startDate : effectiveEnd.minus(30, ChronoUnit.DAYS);

        if (effectiveStart.isAfter(effectiveEnd)) {
            throw new IllegalArgumentException("startDate cannot be after endDate.");
        }

        Page<Transaction> txnPage = transactionRepository.findByAccountIdAndTimestampBetweenOrderByTimestampDescIdDesc(
                accountId, effectiveStart, effectiveEnd, pageable);

        List<TransactionResponse> txnResponses = txnPage.getContent().stream()
                .map(TransactionResponse::fromEntity)
                .toList();

        TransactionStatus posted = TransactionStatus.COMPLETED;
        var totals = transactionRepository.summarizeStatement(accountId, posted, effectiveStart, effectiveEnd);
        BigDecimal totalDeposits = totals.getCredits().orElse(BigDecimal.ZERO);
        BigDecimal totalWithdrawals = totals.getDebits().orElse(BigDecimal.ZERO);
        BigDecimal openingBalance = transactionRepository
                .findFirstByAccountIdAndStatusAndTimestampBeforeOrderByTimestampDescIdDesc(accountId, posted, effectiveStart)
                .map(Transaction::getResultingBalance)
                .orElseGet(() -> transactionRepository.findFirstByAccountIdAndStatusOrderByTimestampAscIdAsc(accountId, posted)
                        .map(Transaction::getPreviousBalance)
                        .orElse(account.getBalance()));
        BigDecimal closingBalance = openingBalance.add(totalDeposits).subtract(totalWithdrawals);

        return new AccountStatementResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getCustomer() != null ? account.getCustomer().getFullName() : "N/A",
                effectiveStart,
                effectiveEnd,
                openingBalance.setScale(2, RoundingMode.HALF_EVEN),
                closingBalance.setScale(2, RoundingMode.HALF_EVEN),
                totalDeposits.setScale(2, RoundingMode.HALF_EVEN),
                totalWithdrawals.setScale(2, RoundingMode.HALF_EVEN),
                (int) txnPage.getTotalElements(),
                txnResponses,
                Instant.now()
        );
    }
}
