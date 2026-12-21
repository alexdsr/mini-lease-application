package com.clicklease.leasedemoapp.mockbureau;

import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Deterministic score: SHA-256 of the Tax ID digits mapped to 300–850. Same Tax ID, same score. */
@Component
public class CreditScoreScorer {

    static final int MIN = 300;
    static final int MAX = 850;

    public int score(String taxId) {
        String digits = taxId.replaceAll("\\D", "");
        long hash = ByteBuffer.wrap(sha256(digits)).getLong();
        return MIN + (int) Long.remainderUnsigned(hash, MAX - MIN + 1);
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }
}
