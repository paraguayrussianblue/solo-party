package com.soloparty.game;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 로그인 실패 횟수 제한. 휴대폰 뒷번호 4자리 무작위 대입을 막는다.
 * 파티장 와이파이처럼 여러 명이 같은 IP를 쓰므로 IP가 아니라 이름 기준으로 센다.
 */
@Component
public class LoginLimiter {

    private static final int MAX_FAILS = 10;
    private static final long WINDOW_MS = 10 * 60 * 1000;

    private record Window(int count, long until) {
    }

    private final Map<String, Window> fails = new HashMap<>();

    public synchronized void check(String key) {
        Window w = fails.get(key);
        if (w != null && w.until() > System.currentTimeMillis() && w.count() >= MAX_FAILS) {
            throw new ApiException(429, "로그인 시도가 너무 많아요. 10분 뒤에 다시 시도해 주세요.");
        }
    }

    public synchronized void fail(String key) {
        long now = System.currentTimeMillis();
        Window w = fails.get(key);
        if (w == null || w.until() < now) w = new Window(0, now + WINDOW_MS);
        fails.put(key, new Window(w.count() + 1, w.until()));
    }

    public synchronized void clear(String key) {
        fails.remove(key);
    }
}
