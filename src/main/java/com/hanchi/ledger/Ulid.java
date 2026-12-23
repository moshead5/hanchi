package com.hanchi.ledger;

import java.security.SecureRandom;

/** 앞 10자는 밀리초 시각, 뒤 16자는 난수인 26자 식별자(ULID). */
final class Ulid {

    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final int TIME_LENGTH = 10;
    private static final int LENGTH = 26;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Ulid() {
    }

    static String next(long epochMillis) {
        char[] ulid = new char[LENGTH];
        long time = epochMillis;
        for (int i = TIME_LENGTH - 1; i >= 0; i--) {
            ulid[i] = ALPHABET[(int) (time & 31)];
            time >>>= 5;
        }
        for (int i = TIME_LENGTH; i < LENGTH; i++) {
            ulid[i] = ALPHABET[RANDOM.nextInt(ALPHABET.length)];
        }
        return new String(ulid);
    }
}
