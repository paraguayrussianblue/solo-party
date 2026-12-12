package com.soloparty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 참가자 로그인 토큰 */
@Entity
@Table(name = "user_session")
public class UserSession {

    @Id
    private String token;

    @Column(nullable = false)
    private String participantId;

    private long createdAt;

    protected UserSession() {
    }

    public UserSession(String token, String participantId, long createdAt) {
        this.token = token;
        this.participantId = participantId;
        this.createdAt = createdAt;
    }

    public String getToken() { return token; }
    public String getParticipantId() { return participantId; }
    public long getCreatedAt() { return createdAt; }
}
