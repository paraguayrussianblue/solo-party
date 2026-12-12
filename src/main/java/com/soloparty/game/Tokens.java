package com.soloparty.game;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

final class Tokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Tokens() {
    }

    /** URL에 넣을 수 있는 무작위 토큰 */
    static String random(int bytes) {
        byte[] buf = new byte[bytes];
        RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    static String id(String prefix) {
        byte[] buf = new byte[5];
        RANDOM.nextBytes(buf);
        return prefix + HexFormat.of().formatHex(buf);
    }

    static int nextInt(int bound) {
        return RANDOM.nextInt(bound);
    }
}
