package com.soloparty.game;

import com.soloparty.domain.Participant;
import com.soloparty.domain.Verification;
import com.soloparty.game.GameRules.PoolEntry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GameRulesTest {

    private final List<Verification> verifications = new ArrayList<>();

    private void mark(String pid, int... cells) {
        for (int cell : cells) {
            Verification v = new Verification("v" + pid + cell + verifications.size(), pid, "m" + cell,
                    GameRules.BOARD.get(cell), "verifier", 0);
            v.setCell(cell);
            verifications.add(v);
        }
    }

    @Test
    void 빙고판_배치는_중하중_하상하_중하중() {
        assertThat(GameRules.BOARD).containsExactly("중", "하", "중", "하", "상", "하", "중", "하", "중");
    }

    @Test
    void 빙고_줄_계산_가로_세로_대각선_최대_8개() {
        mark("p1", 0, 1, 2);
        assertThat(GameRules.boardOf(verifications, "p1").count()).isEqualTo(1);
        mark("p1", 4, 8);
        assertThat(GameRules.boardOf(verifications, "p1").count()).isEqualTo(2);
        mark("p1", 3, 5, 6, 7);
        assertThat(GameRules.boardOf(verifications, "p1").count()).isEqualTo(8);
        assertThat(GameRules.boardOf(verifications, "p2").count()).isZero();
    }

    @Test
    void 칸을_고르지_않은_인증은_pending_이고_남은_칸에서_빠진다() {
        verifications.add(new Verification("a", "p1", "m7", "중", "p16", 0));
        mark("p1", 0);
        var b = GameRules.boardOf(verifications, "p1");
        assertThat(b.pending()).containsEntry("중", 1);
        assertThat(b.available()).containsEntry("중", 2).containsEntry("상", 1).containsEntry("하", 4);
    }

    private static List<Participant> people(int men, int women) {
        List<Participant> list = new ArrayList<>();
        for (int i = 0; i < men; i++) list.add(new Participant("m" + i, list.size(), "남" + i, "M", "1" + (100 + i)));
        for (int i = 0; i < women; i++) list.add(new Participant("w" + i, list.size(), "여" + i, "F", "2" + (100 + i)));
        return list;
    }

    @Test
    void 기본_배치는_조마다_남녀가_고르고_같은_조였던_동성은_다음_라운드에_흩어진다() {
        List<Participant> people = people(15, 15);
        List<Map<String, Integer>> rounds = List.of(
                GameRules.defaultSeats(people, 5, 0), GameRules.defaultSeats(people, 5, 1), GameRules.defaultSeats(people, 5, 2));
        for (Map<String, Integer> seats : rounds) {
            assertThat(seats).hasSize(30);
            assertThat(GameRules.validateSeats("r", seats, 5)).isNull();
            for (int t = 1; t <= 5; t++) {
                int table = t;
                assertThat(people.stream().filter(p -> p.isMale() && seats.get(p.getId()) == table).count()).isEqualTo(3);
                assertThat(people.stream().filter(p -> !p.isMale() && seats.get(p.getId()) == table).count()).isEqualTo(3);
            }
        }
        // 1라운드에 같은 조였던 남자 3명(m0, m5, m10)은 2·3라운드에 모두 다른 조
        for (int r = 1; r < 3; r++) {
            Map<String, Integer> seats = rounds.get(r);
            Set<Integer> tables = new HashSet<>(List.of(seats.get("m0"), seats.get("m5"), seats.get("m10")));
            assertThat(tables).hasSize(3);
        }
    }

    @Test
    void 범위를_벗어난_조_번호를_잡아낸다() {
        assertThat(GameRules.validateSeats("1라운드", Map.of("a", 1, "b", 5), 5)).isNull();
        assertThat(GameRules.validateSeats("1라운드", Map.of("a", 6), 5)).contains("1~5");
        assertThat(GameRules.validateSeats("1라운드", Map.of("a", 0), 5)).isNull(); // 0 = 불참
        assertThat(GameRules.validateSeats("1라운드", Map.of("a", -1), 5)).contains("1~5");
    }

    @Test
    void 빙고_개수에_따라_추첨권_수가_정해진다() {
        assertThat(GameRules.ticketsFor(0)).isEqualTo(1);
        assertThat(GameRules.ticketsFor(1)).isEqualTo(2);
        assertThat(GameRules.ticketsFor(2)).isEqualTo(2);
        assertThat(GameRules.ticketsFor(3)).isEqualTo(3);
        assertThat(GameRules.ticketsFor(7)).isEqualTo(3);
        assertThat(GameRules.ticketsFor(8)).isEqualTo(5);
    }

    @Test
    void 당첨되면_뽑힌_추첨권_1장만_뺀다() {
        List<PoolEntry> pool = List.of(new PoolEntry("a", 8), new PoolEntry("b", 1));
        Map<String, Integer> remaining = GameRules.remainingTickets(pool, List.of("a", "a"));
        assertThat(remaining).containsEntry("a", 6).containsEntry("b", 1);
    }

    @Test
    void 추첨권_수에_비례한_가중치로_뽑는다() {
        LinkedHashMap<String, Integer> remaining = new LinkedHashMap<>();
        remaining.put("a", 8);
        remaining.put("zero", 0);
        remaining.put("b", 1);
        // a 가 [0,8), b 가 [8,9) 구간
        assertThat(GameRules.pickWeighted(remaining, 0)).isEqualTo("a");
        assertThat(GameRules.pickWeighted(remaining, 7)).isEqualTo("a");
        assertThat(GameRules.pickWeighted(remaining, 8)).isEqualTo("b");
    }
}
