package com.soloparty.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 관리자 로그인 토큰 */
@Entity
@Table(name = "admin_session")
public class AdminSession {

    @Id
    private String token;

    private long createdAt;

    protected AdminSession() {
    }

    public AdminSession(String token, long createdAt) {
        this.token = token;
        this.createdAt = createdAt;
    }

    public String getToken() { return token; }
    public long getCreatedAt() { return createdAt; }
}
