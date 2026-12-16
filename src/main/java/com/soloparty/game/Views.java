package com.soloparty.game;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/** API 응답 모양 (프론트엔드가 그대로 사용하는 JSON) */
public final class Views {

    private Views() {
    }

    public record Ok(boolean ok) {
        public static final Ok OK = new Ok(true);
    }

    public record Token(String token) {
    }

    public record Party(String title, String date) {
    }

    /* ───────────── 참가자 화면 ───────────── */

    /** open=false 면 참가자 화면은 대기 페이지만 보여 준다 */
    public record ParticipantState(boolean open, Me me, Party party, Seating seating, BingoView bingo,
                                   List<MissionView> missions, LotteryView lottery, Survey survey) {
    }

    /** 3라운드 이후 참여 조사. open: 응답을 받는 중, join: 내 응답 (null = 아직 안 함) */
    public record Survey(boolean open, Boolean join) {
    }

    public record Me(String id, String name, String gender) {
    }

    /** myTable: 조 번호, 0 = 이번 라운드 불참, null = 미배정 */
    public record Seating(int currentRound, int roundCount, RoundView round, Integer myTable,
                          List<HistoryItem> history) {
    }

    public record RoundView(int no, String label, String time, List<TableView> tables) {
    }

    public record TableView(int no, List<PersonView> men, List<PersonView> women) {
    }

    public record PersonView(String name, String gender, @JsonProperty("isMe") boolean isMe) {
    }

    public record HistoryItem(int no, String label, String time, Integer table) {
    }

    public record BingoView(List<String> layout, List<Integer> marked, List<List<Integer>> lines, int count,
                            Map<String, Integer> pending, Map<String, Integer> available, boolean locked) {
    }

    public record MissionView(String id, String level, String text, boolean together, boolean done, String verifierName) {
    }

    public record LotteryView(boolean started, boolean done, List<Integer> prizes,
                              int myTickets, int totalTickets, List<ResultView> results) {
    }

    public record ResultView(int rank, String name, @JsonProperty("isMe") boolean isMe) {
    }

    /* ───────────── 미션 인증 ───────────── */

    public record VerifyRequest(String token, String url, String qrSvg, long ttlMs) {
    }

    /** status: pending · done · failed · expired · invalid. failed 일 때 code/message 에 사유가 들어간다 */
    /** partnerCell: done 일 때, 인증해 준 상대도 함께 칸을 받았는지 */
    public record VerifyStatus(String status, String verifierName, String code, String message, boolean partnerCell) {
    }

    /** together: 함께 인증 미션인지, myCell: 그래서 인증해 준 나도 칸을 하나 받았는지 */
    public record VerifyConfirm(String requesterName, String missionText, String level, boolean together, boolean myCell) {
    }

    public record MarkResult(int bingo, int newLines) {
    }

    /* ───────────── 관리자 화면 ───────────── */

    public record AdminState(SettingsView settings, List<String> board, List<String> levels, List<Integer> prizes,
                             List<ParticipantRow> participants, List<MissionRow> missions, List<RoundRow> rounds,
                             List<BingoRow> bingo, AdminLottery lottery, Stats stats, String publicUrl,
                             AdminSurvey survey) {
    }

    public record SettingsView(String title, String date, int tableCount, int currentRound,
                               boolean bingoLocked, boolean partyOpen, boolean surveyOpen) {
    }

    /** 3라운드 이후 참여 조사: 참여 · 불참 · 미응답 명단 */
    public record AdminSurvey(boolean open, List<PersonRef> join, List<PersonRef> skip, List<PersonRef> none) {
    }

    public record PersonRef(String name, String gender) {
    }

    public record ParticipantRow(String id, String name, String gender, String phone4) {
    }

    public record MissionRow(String id, String level, String text, boolean together) {
    }

    /** seats: 참가자 id → 조 번호 (0 = 불참) */
    public record RoundRow(String label, String time, int tableCount, Map<String, Integer> seats) {
    }

    public record BingoRow(String id, String name, String gender, int count, List<Integer> marked,
                           Map<String, Integer> pending, List<VerificationRow> verifications) {
    }

    public record VerificationRow(String id, String level, String missionText, String verifierName, long at, Integer cell) {
    }

    public record AdminLottery(boolean started, boolean done, Integer nextRank,
                               List<PoolRow> pool, List<DrawRow> draws) {
    }

    public record PoolRow(String participantId, String name, String gender, int tickets, int remaining) {
    }

    public record DrawRow(int rank, String name, long at) {
    }

    public record Stats(int participants, int men, int women, int loggedIn, int verifications, int totalBingo) {
    }

    public record SimulateResult(int participants, int withBingo, int totalTickets) {
    }

    public record DrawResult(Winner draw, List<String> candidates, long revealInMs) {
    }

    public record Winner(int rank, String name) {
    }

    public record Svg(String svg) {
    }
}
