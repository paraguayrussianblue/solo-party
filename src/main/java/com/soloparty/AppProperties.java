package com.soloparty;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.properties 의 app.* 설정.
 *
 * @param adminPassword  관리자 비밀번호 (환경변수 ADMIN_PASSWORD)
 * @param publicUrl      QR에 들어갈 외부 주소. 비어 있으면 요청 주소를 사용 (환경변수 PUBLIC_URL)
 * @param challengeTtlMs 인증 QR 유효 시간
 * @param revealDelayMs  추첨 후 참가자 화면에 결과가 공개되기까지의 시간 (관리자 화면 연출 시간)
 */
@ConfigurationProperties("app")
public record AppProperties(String adminPassword, String publicUrl, long challengeTtlMs, long revealDelayMs) {

    public static final String DEFAULT_ADMIN_PASSWORD = "admin1219";

    public String normalizedPublicUrl() {
        return publicUrl == null ? "" : publicUrl.trim().replaceAll("/+$", "");
    }
}
