package com.soloparty.game;

import java.util.List;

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

    public record ParticipantInput(String id, String name, String gender, String phone4, Integer team) {
    }

    public record MissionList(List<MissionInput> missions) {
    }

    /** together 를 빼고 보내면 함께 인증(true) */
    public record MissionInput(String id, String level, String text, Boolean together) {
    }

    public record RoundList(Integer teamCount, List<RoundInput> rounds) {
    }

    public record RoundInput(String label, String time, List<TableInput> tables) {
    }

    public record TableInput(Integer men, Integer women) {
    }

    /** 관리자 설정 변경. 보낸 항목만 바뀐다. */
    public record SettingsPatch(String title, String date, Integer currentRound, Boolean bingoLocked, Boolean partyOpen) {
    }
}
