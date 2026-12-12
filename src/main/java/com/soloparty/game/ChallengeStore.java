package com.soloparty.game;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 인증 QR (메모리에만 보관). 짧게 살아 있다 사라지는 값이라 DB에 넣지 않는다.
 * 서버를 여러 대로 늘리면 공유 저장소가 필요하지만, 이 파티 규모에서는 서버 1대로 충분하다.
 */
@Component
public class ChallengeStore {

    /** SAME_GENDER: 동성이 스캔해서 거절된 QR. 요청자 화면에도 거절 팝업을 띄우고, 이 QR은 더 쓰지 않는다. */
    public enum Status { PENDING, DONE, SAME_GENDER }

    public static final class Challenge {
        private final String participantId;
        private final String missionId;
        private final long expiresAt;
        private volatile Status status = Status.PENDING;
        private volatile String verifierId;

        Challenge(String participantId, String missionId, long expiresAt) {
            this.participantId = participantId;
            this.missionId = missionId;
            this.expiresAt = expiresAt;
        }

        public String participantId() { return participantId; }
        public String missionId() { return missionId; }
        public Status status() { return status; }
        public String verifierId() { return verifierId; }
        public boolean isExpired(long now) { return now > expiresAt; }

        void complete(String verifierId) {
            this.verifierId = verifierId;
            this.status = Status.DONE;
        }

        void rejectSameGender(String verifierId) {
            this.verifierId = verifierId;
            this.status = Status.SAME_GENDER;
        }
    }

    private static final long KEEP_AFTER_EXPIRY_MS = 10 * 60 * 1000;

    private final Map<String, Challenge> challenges = new ConcurrentHashMap<>();

    /** 새 QR을 만든다. 한 사람당 대기 중인 QR은 하나만 유효하다. */
    public String create(String participantId, String missionId, long ttlMs) {
        long now = System.currentTimeMillis();
        challenges.values().removeIf(c -> c.expiresAt + KEEP_AFTER_EXPIRY_MS < now
                || (c.participantId.equals(participantId) && c.status == Status.PENDING));
        String token = Tokens.random(9);
        challenges.put(token, new Challenge(participantId, missionId, now + ttlMs));
        return token;
    }

    public Challenge get(String token) {
        return token == null ? null : challenges.get(token);
    }

    public void cancel(String token, String participantId) {
        Challenge c = get(token);
        if (c != null && c.participantId.equals(participantId) && c.status == Status.PENDING) {
            challenges.remove(token);
        }
    }

    public void clear() {
        challenges.clear();
    }
}
