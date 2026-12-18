package com.soloparty.game;

import java.util.List;
import java.util.Map;

/** API 요청 본문 */
public final class Inputs {

    private Inputs() {
    }

    public record Login(String name, String phone4) {
    }

    public record AdminLogin(String password) {
    }

    public record MissionId(String missionId) {
    }

    public record ChallengeToken(String token) {
    }

    public record Cell(Integer cell) {
    }

    public record ParticipantList(List<ParticipantInput> participants) {
    }

    public record ParticipantInput(String id, String name, String gender, String phone4) {
    }

    public record MissionList(List<MissionInput> missions) {
    }

    /** together 를 빼고 보내면 함께 인증(true) */
    public record MissionInput(String id, String level, String text, Boolean together) {
    }

    /** tableCount: 기본 조 개수 (조 개수를 따로 정하지 않은 라운드에 쓴다) */
    public record RoundList(Integer tableCount, List<RoundInput> rounds) {
    }

    /** tableCount: 이 라운드의 조 개수 (없으면 기본값). seats: 참가자 id → 조 번호 (0 = 불참). 빠진 참가자는 미배정 */
    public record RoundInput(String label, String time, Integer tableCount, Map<String, Integer> seats) {
    }

    /** 관리자 설정 변경. 보낸 항목만 바뀐다. */
    public record SettingsPatch(String title, String date, Integer currentRound, Boolean bingoLocked, Boolean partyOpen,
                                Boolean surveyOpen) {
    }

    /** drawn: 관리자 화면이 알고 있는 지금까지의 추첨 횟수. 서버와 다르면 뽑지 않는다 (없으면 확인하지 않음) */
    public record DrawRequest(Integer drawn) {
    }

    /** 3라운드 이후 참여 조사 응답 */
    public record SurveyAnswer(Boolean join) {
    }
}
