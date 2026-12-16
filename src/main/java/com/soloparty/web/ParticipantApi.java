package com.soloparty.web;

import com.soloparty.domain.Participant;
import com.soloparty.game.GameService;
import com.soloparty.game.Inputs;
import com.soloparty.game.Views;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 참가자 API */
@RestController
@RequestMapping("/api")
public class ParticipantApi {

    private final GameService game;
    private final PublicUrl publicUrl;

    public ParticipantApi(GameService game, PublicUrl publicUrl) {
        this.game = game;
        this.publicUrl = publicUrl;
    }

    @GetMapping("/public")
    public Views.Party publicInfo() {
        return game.publicInfo();
    }

    @PostMapping("/login")
    public Views.Token login(@RequestBody Inputs.Login body) {
        return game.login(body);
    }

    @PostMapping("/logout")
    public Views.Ok logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        game.requireUser(auth);
        game.logout(auth);
        return Views.Ok.OK;
    }

    @GetMapping("/state")
    public Views.ParticipantState state(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        return game.state(game.requireUser(auth));
    }

    /** 인증받기: QR 생성 */
    @PostMapping("/verify/request")
    public Views.VerifyRequest requestVerification(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                   @RequestBody Inputs.MissionId body) {
        Participant me = game.requireUser(auth);
        return game.requestVerification(me, body.missionId(), publicUrl.current());
    }

    @GetMapping("/verify/status/{token}")
    public Views.VerifyStatus verificationStatus(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                 @PathVariable String token) {
        return game.verificationStatus(game.requireUser(auth), token);
    }

    @PostMapping("/verify/cancel")
    public Views.Ok cancelVerification(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                       @RequestBody Inputs.ChallengeToken body) {
        game.cancelVerification(game.requireUser(auth), body.token());
        return Views.Ok.OK;
    }

    /** 인증해주기: 상대의 QR을 스캔한 사람이 호출 */
    @PostMapping("/verify/confirm")
    public Views.VerifyConfirm confirmVerification(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                                   @RequestBody Inputs.ChallengeToken body) {
        return game.confirmVerification(game.requireUser(auth), body.token());
    }

    /** 3라운드 이후 참여 조사 응답 */
    @PostMapping("/survey")
    public Views.Ok answerSurvey(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                 @RequestBody Inputs.SurveyAnswer body) {
        game.answerSurvey(game.requireUser(auth), body);
        return Views.Ok.OK;
    }

    @PostMapping("/bingo/mark")
    public Views.MarkResult mark(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                                 @RequestBody Inputs.Cell body) {
        return game.mark(game.requireUser(auth), body.cell());
    }
}
