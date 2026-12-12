package com.soloparty.web;

import com.soloparty.AppProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * QR에 넣을 외부 주소. PUBLIC_URL 이 있으면 그 값을, 없으면 현재 요청의 주소를 쓴다.
 * (server.forward-headers-strategy=framework 설정으로 cloudflared·로드밸런서 뒤에서도 https 주소가 나온다)
 */
@Component
public class PublicUrl {

    private final AppProperties props;

    public PublicUrl(AppProperties props) {
        this.props = props;
    }

    public String current() {
        String configured = props.normalizedPublicUrl();
        if (!configured.isEmpty()) return configured;
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString().replaceAll("/+$", "");
    }
}
