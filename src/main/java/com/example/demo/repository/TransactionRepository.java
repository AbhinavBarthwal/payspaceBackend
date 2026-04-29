package com.example.demo.repository;

import com.example.demo.entity.Transaction;
import com.example.demo.entity.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    // All transactions for a wallet, newest first
    List<Transaction> findByWalletOrderByTimestampDesc(Wallet wallet);

    // Transactions in a date range for a wallet
    List<Transaction> findByWalletAndTimestampBetweenOrderByTimestampDesc(
            Wallet wallet, LocalDateTime start, LocalDateTime end);

    // Sum of debits by category for monthly analytics
    @Query("SELECT t.category, SUM(t.amount) FROM Transaction t " +
           "WHERE t.wallet = :wallet AND t.type = 'DEBIT' " +
           "AND t.timestamp BETWEEN :start AND :end " +
           "GROUP BY t.category")
    List<Object[]> sumDebitsByCategory(@Param("wallet") Wallet wallet,
                                       @Param("start") LocalDateTime start,
                                       @Param("end") LocalDateTime end);

    // Total credits for a month
    @Query("SELECT COALESCE(SUM(t.amount), 0) FROM Transaction t " +
           "WHERE t.wallet = :wallet AND t.type = 'CREDIT' " +
           "AND t.timestamp BETWEEN :start AND :end")
    BigDecimal totalCredits(@Param("wallet") Wallet wallet,
                            @Param("start") LocalDateTime start,
                            @Param("end") LocalDateTime end);

    // Total debits for a month
    @Query("SELECT COALESCE(SUM(t.amount), 0) FROM Transaction t " +
           "WHERE t.wallet = :wallet AND t.type = 'DEBIT' " +
           "AND t.timestamp BETWEEN :start AND :end")
    BigDecimal totalDebits(@Param("wallet") Wallet wallet,
                           @Param("start") LocalDateTime start,
                           @Param("end") LocalDateTime end);
}
