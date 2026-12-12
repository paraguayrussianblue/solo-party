package com.soloparty.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** 화면 경로 → 정적 HTML (static/index.html, static/admin.html) */
@Controller
public class PageController {

    @GetMapping({"/admin", "/admin/"})
    public String admin() {
        return "forward:/admin.html";
    }

    /** 휴대폰 기본 카메라로 인증 QR을 찍으면 열리는 주소. 참가자 앱이 토큰을 읽어 인증한다. */
    @GetMapping("/v/{token}")
    public String verifyLink(@PathVariable String token) {
        return "forward:/index.html";
    }
}
