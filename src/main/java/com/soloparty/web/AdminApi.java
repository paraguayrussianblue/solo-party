package com.soloparty.web;

import com.soloparty.game.GameService;
import com.soloparty.game.Inputs;
import com.soloparty.game.Views;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 API. login 을 제외한 모든 요청에 관리자 토큰이 필요하다. */
@RestController
@RequestMapping("/api/admin")
public class AdminApi {

    private final GameService game;

    public AdminApi(GameService game) {
        this.game = game;
    }

    @PostMapping("/login")
    public Views.Token login(@RequestBody Inputs.AdminLogin body) {
        return game.adminLogin(body);
    }

    @PostMapping("/logout")
    public Views.Ok logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireAdmin(auth);
        game.adminLogout(auth);
        return Views.Ok.OK;
    }

    @GetMapping("/state")
    public Views.AdminState state(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireAdmin(auth);
        return game.adminState();
    }

    @GetMapping("/qr")
    public Views.Svg qr(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                        @RequestParam(required = false) String text) {
        game.requireAdmin(auth);
        return game.qrSvg(text);
    }

    @PutMapping("/settings")
    public Views.Ok settings(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                             @RequestBody Inputs.SettingsPatch body) {
        game.requireAdmin(auth);
        game.updateSettings(body);
        return Views.Ok.OK;
    }

    @PutMapping("/participants")
    public Views.Ok participants(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                 @RequestBody Inputs.ParticipantList body) {
        game.requireAdmin(auth);
        game.saveParticipants(body);
        return Views.Ok.OK;
    }

    @PutMapping("/missions")
    public Views.Ok missions(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                             @RequestBody Inputs.MissionList body) {
        game.requireAdmin(auth);
        game.saveMissions(body);
        return Views.Ok.OK;
    }

    @PutMapping("/rounds")
    public Views.Ok rounds(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                           @RequestBody Inputs.RoundList body) {
        game.requireAdmin(auth);
        game.saveRounds(body);
        return Views.Ok.OK;
    }

    @DeleteMapping("/verifications/{id}")
    public Views.Ok deleteVerification(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                       @PathVariable String id) {
        game.requireAdmin(auth);
        game.deleteVerification(id);
        return Views.Ok.OK;
    }

    @PostMapping("/lottery/draw")
    public Views.DrawResult draw(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireAdmin(auth);
        return game.draw();
    }

    @PostMapping("/lottery/reset")
    public Views.Ok resetLottery(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireAdmin(auth);
        game.resetLottery();
        return Views.Ok.OK;
    }

    /** 참여 조사 응답을 모두 지우고 조사를 닫는다 (테스트용) */
    @PostMapping("/survey/reset")
    public Views.Ok resetSurvey(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireAdmin(auth);
        game.resetSurvey();
        return Views.Ok.OK;
    }

    /** 리허설 기록 지우기 */
    @PostMapping("/simulate-bingo")
    public Views.SimulateResult simulateBingo(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireAdmin(auth);
        return game.simulateBingo();
    }

    @PostMapping("/reset-game")
    public Views.Ok resetGame(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireAdmin(auth);
        game.resetGame();
        return Views.Ok.OK;
    }
}
