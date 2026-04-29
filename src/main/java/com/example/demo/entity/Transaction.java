package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "transactions")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private String type; // "CREDIT" or "DEBIT"

    @Column(nullable = false)
    private String category; // e.g. "Peer Transfer", "Top Up"

    @Column
    private String description;

    @Column(nullable = false)
    private LocalDateTime timestamp;

    // The wallet this transaction belongs to (the owner's perspective)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "wallet_id", nullable = false)
    private Wallet wallet;

    // Store counterparty email for display purposes
    @Column
    private String counterpartyEmail;

    // Balance after this transaction
    @Column
    private BigDecimal balanceAfter;
}
