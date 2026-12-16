package com.soloparty.game;

import com.soloparty.domain.Participant;
import com.soloparty.domain.Verification;

import java.text.Normalizer;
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

    /** 조(테이블) 개수 상한 */
    public static final int MAX_TABLES = 10;


    public static boolean isCell(Integer cell) {
        return cell != null && cell >= 0 && cell < BOARD.size();
    }

    /** 로그인 비교용 이름: 유니코드 정규화 + 공백 제거 */
    public static String normName(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFC).replaceAll("\\s+", "");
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
     * 더미 데이터용 기본 배치. 성별마다 i번째 사람이 1라운드에 (i % 조 개수 + 1)조에 앉고,
     * 라운드마다 무리(i / 조 개수)별로 다른 칸 수만큼 이동해 같은 조였던 사람들이 흩어진다.
     * 실제 배치는 관리자 화면 '자리 배치' 탭에서 사람마다 직접 정한다.
     */
    public static Map<String, Integer> defaultSeats(List<Participant> people, int tableCount, int roundIndex) {
        Map<String, Integer> seats = new LinkedHashMap<>();
        for (boolean male : new boolean[]{true, false}) {
            List<Participant> group = people.stream().filter(p -> p.isMale() == male).toList();
            for (int i = 0; i < group.size(); i++) {
                int shift = roundIndex * (i / tableCount + 1) * (male ? 1 : -1);
                seats.put(group.get(i).getId(), Math.floorMod(i + shift, tableCount) + 1);
            }
        }
        return seats;
    }

    /** 이번 라운드 불참 (조 번호 대신 쓰는 값) */
    public static final int ABSENT = 0;

    /** 조 번호가 1~조 개수 안에 있는지 검사. 문제가 있으면 메시지, 없으면 null (미배정 · 불참은 허용) */
    public static String validateSeats(String roundName, Map<String, Integer> seats, int tableCount) {
        for (Integer t : seats.values()) {
            if (t == null || (t != ABSENT && (t < 1 || t > tableCount))) return roundName + ": 조 번호는 1~" + tableCount + " 사이여야 해요.";
        }
        return null;
    }

    /* ───────────── 추첨 ───────────── */

    public record PoolEntry(String participantId, int tickets) {
    }

    /**
     * 지금까지의 당첨 결과를 반영한 참가자별 남은 추첨권.
     * 뽑힌 추첨권 1장만 빠지므로, 남은 추첨권으로 또 당첨될 수 있다.
     */
    public static LinkedHashMap<String, Integer> remainingTickets(List<PoolEntry> pool, List<String> winners) {
        LinkedHashMap<String, Integer> remaining = new LinkedHashMap<>();
        pool.forEach(e -> remaining.put(e.participantId(), e.tickets()));
        for (String w : winners) {
            remaining.computeIfPresent(w, (id, t) -> Math.max(0, t - 1));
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
