package com.example.demo.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * FR5 – Fraud Detection Service
 *
 * Rules (Redis-backed in production; in-memory for dev/demo):
 *  1. LARGE_AMOUNT    – single transfer > ₹50,000 → flagged; > ₹100,000 → blocked
 *  2. VELOCITY        – > 3 txns in 60 seconds → flagged; > 6 → blocked
 *  3. UNUSUAL_HOUR    – between 01:00–04:00 → flagged
 *  4. REPEAT_RECIPIENT – same recipient within 90 seconds → flagged
 */
@Slf4j
@Service
public class FraudDetectionService {

    // ── thresholds ──────────────────────────────────────────────────────────
    private static final BigDecimal FLAG_AMOUNT   = new BigDecimal("50000");
    private static final BigDecimal BLOCK_AMOUNT  = new BigDecimal("100000");
    private static final int FLAG_TXN_PER_MIN     = 3;
    private static final int BLOCK_TXN_PER_MIN    = 6;
    private static final int UNUSUAL_HOUR_START   = 1;
    private static final int UNUSUAL_HOUR_END     = 4;
    private static final long REPEAT_WINDOW_SEC   = 90;

    // ── in-memory stores (swap with RedisTemplate for production) ──────────
    private final Map<String, List<LocalDateTime>> velocityLog  = new ConcurrentHashMap<>();
    private final Map<String, Map<String, LocalDateTime>> recipientLog = new ConcurrentHashMap<>();

    // ── public API ──────────────────────────────────────────────────────────

    public FraudResult evaluate(String senderEmail, String receiverEmail, BigDecimal amount) {
        List<String> flags   = new ArrayList<>();
        boolean      blocked = false;

        // Rule 1 – amount
        if (amount.compareTo(BLOCK_AMOUNT) > 0) {
            flags.add("BLOCK_LARGE_AMOUNT: ₹" + amount + " exceeds max limit of ₹" + BLOCK_AMOUNT);
            blocked = true;
            log.warn("[FRAUD-BLOCK] {} → {} ₹{} – BLOCK_LARGE_AMOUNT", senderEmail, receiverEmail, amount);
        } else if (amount.compareTo(FLAG_AMOUNT) > 0) {
            flags.add("FLAG_LARGE_AMOUNT: ₹" + amount + " exceeds flagging threshold ₹" + FLAG_AMOUNT);
            log.warn("[FRAUD-FLAG]  {} → {} ₹{} – FLAG_LARGE_AMOUNT", senderEmail, receiverEmail, amount);
        }

        // Rule 2 – velocity
        int recentCount = getRecentTxnCount(senderEmail);
        if (recentCount >= BLOCK_TXN_PER_MIN) {
            flags.add("BLOCK_VELOCITY: " + recentCount + " transactions in last 60 s");
            blocked = true;
            log.warn("[FRAUD-BLOCK] {} – BLOCK_VELOCITY ({})", senderEmail, recentCount);
        } else if (recentCount >= FLAG_TXN_PER_MIN) {
            flags.add("FLAG_VELOCITY: " + recentCount + " transactions in last 60 s");
            log.warn("[FRAUD-FLAG]  {} – FLAG_VELOCITY ({})", senderEmail, recentCount);
        }

        // Rule 3 – unusual hours
        int hour = LocalDateTime.now().getHour();
        if (hour >= UNUSUAL_HOUR_START && hour <= UNUSUAL_HOUR_END) {
            flags.add("FLAG_UNUSUAL_HOUR: transaction at " + hour + ":00");
            log.info("[FRAUD-FLAG]  {} – FLAG_UNUSUAL_HOUR ({}:00)", senderEmail, hour);
        }

        // Rule 4 – repeated recipient
        LocalDateTime lastSent = getLastSentTime(senderEmail, receiverEmail);
        if (lastSent != null) {
            long secAgo = java.time.Duration.between(lastSent, LocalDateTime.now()).toSeconds();
            if (secAgo < REPEAT_WINDOW_SEC) {
                flags.add("FLAG_REPEAT_RECIPIENT: already sent to " + receiverEmail + " " + secAgo + "s ago");
                log.warn("[FRAUD-FLAG]  {} – FLAG_REPEAT_RECIPIENT ({} s ago)", senderEmail, secAgo);
            }
        }

        boolean suspicious = !flags.isEmpty();
        return new FraudResult(suspicious, blocked, flags);
    }

    /** Call AFTER a transaction is committed successfully. */
    public void recordTransaction(String senderEmail, String receiverEmail) {
        velocityLog.computeIfAbsent(senderEmail, k -> Collections.synchronizedList(new ArrayList<>()))
                   .add(LocalDateTime.now());
        recipientLog.computeIfAbsent(senderEmail, k -> new ConcurrentHashMap<>())
                    .put(receiverEmail, LocalDateTime.now());
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private int getRecentTxnCount(String email) {
        List<LocalDateTime> ts = velocityLog.get(email);
        if (ts == null) return 0;
        LocalDateTime cutoff = LocalDateTime.now().minusSeconds(60);
        synchronized (ts) {
            ts.removeIf(t -> t.isBefore(cutoff));
            return ts.size();
        }
    }

    private LocalDateTime getLastSentTime(String senderEmail, String receiverEmail) {
        Map<String, LocalDateTime> m = recipientLog.get(senderEmail);
        return m != null ? m.get(receiverEmail) : null;
    }

    // ── result record ────────────────────────────────────────────────────────

    public record FraudResult(boolean suspicious, boolean blocked, List<String> flags) {
        public String summary() {
            return String.join(" | ", flags);
        }
    }
}
