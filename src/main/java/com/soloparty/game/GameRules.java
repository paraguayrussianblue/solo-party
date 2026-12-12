package com.soloparty.game;

import com.soloparty.domain.SeatTable;
import com.soloparty.domain.Verification;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** 빙고 · 자리 순환 · 추첨 규칙 (DB와 무관한 순수 함수) */
public final class GameRules {

    private GameRules() {
    }

    public static final List<String> LEVELS = List.of("하", "중", "상");

    /** 최고 난이도 (애프터 잡기). 이 미션은 인증해 준 사람도 같은 칸을 하나 받는다 */
    public static final String TOP_LEVEL = "상";

    /**
     * 3x3 빙고판의 칸별 난이도 (왼쪽 위부터).
     * <pre>
     *   중 하 중
     *   하 상 하
     *   중 하 중
     * </pre>
     */
    public static final List<String> BOARD = List.of("중", "하", "중", "하", "상", "하", "중", "하", "중");

    /** 가로 3 + 세로 3 + 대각선 2 = 최대 8빙고 */
    public static final List<List<Integer>> LINES = List.of(
            List.of(0, 1, 2), List.of(3, 4, 5), List.of(6, 7, 8),
            List.of(0, 3, 6), List.of(1, 4, 7), List.of(2, 5, 8),
            List.of(0, 4, 8), List.of(2, 4, 6));

    /**
     * 빙고 개수 → 추첨권 수. 빙고가 없어도 1장은 받는다.
     * 0빙고 1장 · 1~2빙고 2장 · 3~7빙고 3장 · 8빙고(올빙고) 5장.
     * 참가자 화면(app.js TICKET_TIERS)에도 같은 표가 있으니 함께 고칠 것.
     */
    public static int ticketsFor(int bingo) {
        if (bingo >= 8) return 5;
        if (bingo >= 3) return 3;
        if (bingo >= 1) return 2;
        return 1;
    }

    /** 추첨 순서: 3등 3회 → 2등 2회 → 1등 1회 */
    public static final List<Integer> PRIZES = List.of(3, 3, 3, 2, 2, 1);

    public static final String TEAM_LETTERS = "ABCDEFGHIJ";
    public static final int MAX_TEAMS = TEAM_LETTERS.length();

    public static final String MODE_PERSON = "person";
    public static final String MODE_TICKET = "ticket";

    public static boolean isCell(Integer cell) {
        return cell != null && cell >= 0 && cell < BOARD.size();
    }

    /** 로그인 비교용 이름: 유니코드 정규화 + 공백 제거 */
    public static String normName(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFC).replaceAll("\\s+", "");
    }

    public static String teamLabel(String gender, Integer team) {
        if (team == null) return "미배정";
        return ("M".equals(gender) ? "남자 " : "여자 ") + TEAM_LETTERS.charAt(team - 1) + "팀";
    }

    /* ───────────── 빙고 ───────────── */

    public record Board(List<Integer> marked, List<List<Integer>> lines, int count,
                        Map<String, Integer> pending, Map<String, Integer> available,
                        List<Verification> verifications) {
    }

    /**
     * 참가자의 빙고 상태.
     * pending   = 인증은 받았지만 아직 칸을 고르지 않은 수 (난이도별)
     * available = 앞으로 더 인증받아 지울 수 있는 칸 수 = 빈 칸 - pending
     */
    public static Board boardOf(List<Verification> all, String participantId) {
        List<Verification> mine = all.stream().filter(v -> v.getParticipantId().equals(participantId)).toList();
        List<Integer> marked = mine.stream().map(Verification::getCell).filter(GameRules::isCell).sorted().toList();
        Set<Integer> markedSet = new HashSet<>(marked);
        List<List<Integer>> lines = LINES.stream().filter(markedSet::containsAll).toList();

        Map<String, Integer> pending = new LinkedHashMap<>();
        LEVELS.forEach(lv -> pending.put(lv, 0));
        for (Verification v : mine) {
            if (!isCell(v.getCell())) pending.merge(v.getLevel(), 1, Integer::sum);
        }

        Map<String, Integer> available = new LinkedHashMap<>();
        for (String lv : LEVELS) {
            long free = IntStream.range(0, BOARD.size())
                    .filter(i -> BOARD.get(i).equals(lv) && !markedSet.contains(i))
                    .count();
            available.put(lv, (int) free - pending.get(lv));
        }
        return new Board(marked, lines, lines.size(), pending, available, mine);
    }

    /* ───────────── 자리 ───────────── */

    /**
     * 기본 순환 배치: 여자팀은 자기 번호의 조에 머물고, 남자팀이 라운드마다 다음 조로 한 칸씩 이동.
     * (남자 i팀은 r 라운드에 (i + r)조)
     */
    public static List<SeatTable> rotationTables(int teamCount, int roundIndex) {
        List<SeatTable> tables = new ArrayList<>();
        for (int t = 0; t < teamCount; t++) {
            tables.add(new SeatTable(Math.floorMod(t - roundIndex, teamCount) + 1, t + 1));
        }
        return tables;
    }

    public record RoundPlan(String label, List<SeatTable> tables) {
    }

    /** 모든 라운드에서 남자팀/여자팀이 정확히 한 번씩 배치되었는지 검사. 문제가 있으면 메시지, 없으면 null */
    public static String validateRounds(List<RoundPlan> rounds, int teamCount) {
        if (teamCount < 1 || teamCount > MAX_TEAMS) return "조 개수는 1~" + MAX_TEAMS + " 사이여야 해요.";
        if (rounds == null || rounds.isEmpty()) return "라운드가 최소 1개 있어야 해요.";
        for (int r = 0; r < rounds.size(); r++) {
            RoundPlan round = rounds.get(r);
            String name = round.label() == null || round.label().isBlank() ? (r + 1) + "라운드" : round.label();
            if (round.tables() == null || round.tables().size() != teamCount) {
                return name + ": 조가 " + teamCount + "개여야 해요.";
            }
            for (boolean male : new boolean[]{true, false}) {
                Set<Integer> seen = new HashSet<>();
                for (SeatTable t : round.tables()) {
                    int team = t.teamOf(male);
                    if (team < 1 || team > teamCount) return name + ": 비어 있거나 잘못된 팀이 있어요.";
                    if (!seen.add(team)) {
                        return name + ": " + (male ? "남자 " : "여자 ") + TEAM_LETTERS.charAt(team - 1) + "팀이 두 번 배치되었어요.";
                    }
                }
            }
        }
        return null;
    }

    /** 이 라운드에서 해당 성별·팀이 앉는 조 번호 (1부터). 없으면 null */
    public static Integer tableNoFor(List<SeatTable> tables, boolean male, Integer team) {
        if (tables == null || team == null) return null;
        for (int i = 0; i < tables.size(); i++) {
            if (tables.get(i).teamOf(male) == team) return i + 1;
        }
        return null;
    }

    /* ───────────── 추첨 ───────────── */

    public record PoolEntry(String participantId, int tickets) {
    }

    /**
     * 지금까지의 당첨 결과를 반영한 참가자별 남은 추첨권.
     * person 방식: 당첨되면 남은 추첨권 전부 제거 / ticket 방식: 뽑힌 1장만 제거.
     */
    public static LinkedHashMap<String, Integer> remainingTickets(List<PoolEntry> pool, List<String> winners, String mode) {
        LinkedHashMap<String, Integer> remaining = new LinkedHashMap<>();
        pool.forEach(e -> remaining.put(e.participantId(), e.tickets()));
        for (String w : winners) {
            remaining.computeIfPresent(w, (id, t) -> MODE_TICKET.equals(mode) ? Math.max(0, t - 1) : 0);
        }
        return remaining;
    }

    /** 추첨권 수에 비례한 가중치 추출. r 은 [0, 총 추첨권) 범위의 난수 */
    public static String pickWeighted(Map<String, Integer> remaining, int r) {
        String last = null;
        for (Map.Entry<String, Integer> e : remaining.entrySet()) {
            if (e.getValue() <= 0) continue;
            last = e.getKey();
            if (r < e.getValue()) return e.getKey();
            r -= e.getValue();
        }
        return last;
    }
}
