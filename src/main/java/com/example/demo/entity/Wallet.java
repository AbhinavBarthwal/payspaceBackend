package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;

@Entity
@Table(name = "wallets")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Wallet {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private BigDecimal balance;

    @OneToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /**
     * NFR3 – Optimistic locking: prevents concurrent balance corruption.
     * JPA will auto-increment this version on every UPDATE.
     * If two threads read the same version and both try to save, one will get
     * an OptimisticLockException instead of silently overwriting the other.
     */
    @Version
    @Column(nullable = false)
    private Long version;
}