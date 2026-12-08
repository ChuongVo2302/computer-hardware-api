package com.example.hardwarestore.order;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Generates order codes like {@code HS-261209-7KQ2MX9P}: date + 8 random characters.
 * <p>
 * Not the database id: a sequential number would tell anyone how many orders the shop gets.
 * The alphabet leaves out 0/O and 1/I so codes can be read out on the phone.
 * 32^8 (about 10^12) codes per day make a clash practically impossible; the unique index catches it anyway.
 */
final class OrderCodes {

    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int RANDOM_LENGTH = 8;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyMMdd").withZone(ZoneOffset.UTC);
    private static final SecureRandom RANDOM = new SecureRandom();

    private OrderCodes() {
    }

    static String generate() {
        StringBuilder code = new StringBuilder("HS-").append(DATE.format(Instant.now())).append('-');
        for (int i = 0; i < RANDOM_LENGTH; i++) {
            code.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }
        return code.toString();
    }
}
