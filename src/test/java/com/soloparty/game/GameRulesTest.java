package com.soloparty.game;

import com.soloparty.domain.SeatTable;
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

    @Test
    void 자동_순환은_여자팀_고정_남자팀_한칸씩_이동하고_다시_만나지_않는다() {
        List<List<SeatTable>> rounds = List.of(
                GameRules.rotationTables(5, 0), GameRules.rotationTables(5, 1), GameRules.rotationTables(5, 2));
        assertThat(GameRules.validateRounds(rounds.stream().map(t -> new GameRules.RoundPlan("r", t)).toList(), 5)).isNull();
        for (int men = 1; men <= 5; men++) {
            Set<Integer> met = new HashSet<>();
            for (List<SeatTable> r : rounds) met.add(GameRules.tableNoFor(r, true, men) == null ? -1 : r.get(GameRules.tableNoFor(r, true, men) - 1).getWomen());
            assertThat(met).hasSize(3);
        }
        // 남자 A팀: 1조 → 2조 → 3조
        assertThat(rounds.stream().map(r -> GameRules.tableNoFor(r, true, 1)).toList()).containsExactly(1, 2, 3);
        // 여자 A팀은 계속 1조
        assertThat(rounds.stream().map(r -> GameRules.tableNoFor(r, false, 1)).toList()).containsExactly(1, 1, 1);
    }

    @Test
    void 같은_팀_중복_배치를_잡아낸다() {
        List<SeatTable> tables = new ArrayList<>(GameRules.rotationTables(5, 1));
        tables.set(0, new SeatTable(tables.get(1).getMen(), tables.get(0).getWomen()));
        assertThat(GameRules.validateRounds(List.of(new GameRules.RoundPlan("1라운드", tables)), 5)).contains("두 번");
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
    void 일인일회_방식은_당첨자의_추첨권을_모두_뺀다() {
        List<PoolEntry> pool = List.of(new PoolEntry("a", 8), new PoolEntry("b", 1));
        Map<String, Integer> remaining = GameRules.remainingTickets(pool, List.of("a"), GameRules.MODE_PERSON);
        assertThat(remaining).containsEntry("a", 0).containsEntry("b", 1);
    }

    @Test
    void 추첨권_단위_방식은_뽑힌_1장만_뺀다() {
        List<PoolEntry> pool = List.of(new PoolEntry("a", 8), new PoolEntry("b", 1));
        Map<String, Integer> remaining = GameRules.remainingTickets(pool, List.of("a", "a"), GameRules.MODE_TICKET);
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
