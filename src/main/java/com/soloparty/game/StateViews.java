package com.soloparty.game;

import com.soloparty.domain.LotteryDraw;
import com.soloparty.domain.Mission;
import com.soloparty.domain.PartyRound;
import com.soloparty.domain.Participant;
import com.soloparty.domain.Settings;
import com.soloparty.domain.Verification;
import com.soloparty.game.GameRules.Board;
import com.soloparty.game.GameRules.PoolEntry;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Snapshot → 화면용 JSON 변환 */
public final class StateViews {

    private StateViews() {
    }

    /* ───────────── 추첨 상태 ───────────── */

    public record LotteryStatus(boolean started, String mode, List<PoolEntry> pool,
                                LinkedHashMap<String, Integer> remaining, List<LotteryDraw> draws,
                                boolean done, Integer nextRank) {

        public int totalTickets() {
            return pool.stream().mapToInt(PoolEntry::tickets).sum();
        }

        public int remainingTotal() {
            return remaining.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    /**
     * 첫 추첨 전에는 현재 빙고 개수로 추첨권을 계산하고,
     * 첫 추첨 이후에는 그 시점에 확정(저장)된 추첨권을 쓴다.
     */
    public static LotteryStatus lottery(Snapshot s) {
        Settings st = s.settings();
        boolean started = st.isLotteryStarted();
        String mode = started ? st.getLotteryRunMode() : st.getLotteryMode();
        List<PoolEntry> pool = started
                ? s.lotteryEntries().stream().map(e -> new PoolEntry(e.getParticipantId(), e.getTickets())).toList()
                : s.participants().stream().map(p -> new PoolEntry(p.getId(), GameRules.ticketsFor(s.boardOf(p.getId()).count()))).toList();
        List<String> winners = s.draws().stream().map(LotteryDraw::getParticipantId).toList();
        int drawn = s.draws().size();
        return new LotteryStatus(started, mode, pool, GameRules.remainingTickets(pool, winners, mode), s.draws(),
                drawn >= GameRules.PRIZES.size(),
                drawn < GameRules.PRIZES.size() ? GameRules.PRIZES.get(drawn) : null);
    }

    /* ───────────── 참가자 화면 ───────────── */

    public static Views.ParticipantState participantState(Snapshot s, Participant me, long now) {
        Settings st = s.settings();
        Function<Participant, Views.PersonView> person =
                p -> new Views.PersonView(p.getName(), p.getGender(), p.getId().equals(me.getId()));

        int cur = Math.min(st.getCurrentRound(), s.rounds().size());
        PartyRound round = cur > 0 ? s.rounds().get(cur - 1) : null;
        Views.RoundView roundView = null;
        if (round != null) {
            List<Views.TableView> tables = IntStream.range(0, round.getTables().size()).mapToObj(i -> {
                var t = round.getTables().get(i);
                return new Views.TableView(i + 1,
                        s.membersOf(true, t.getMen()).stream().map(person).toList(),
                        s.membersOf(false, t.getWomen()).stream().map(person).toList());
            }).toList();
            roundView = new Views.RoundView(cur, round.getLabel(), round.getTime(), tables);
        }
        List<Views.HistoryItem> history = IntStream.range(0, Math.max(0, cur - 1)).mapToObj(i -> {
            PartyRound r = s.rounds().get(i);
            return new Views.HistoryItem(i + 1, r.getLabel(), r.getTime(),
                    GameRules.tableNoFor(r.getTables(), me.isMale(), me.getTeam()));
        }).toList();
        List<String> teammates = me.getTeam() == null ? List.of()
                : s.membersOf(me.isMale(), me.getTeam()).stream()
                .filter(p -> !p.getId().equals(me.getId())).map(Participant::getName).toList();
        Views.Seating seating = new Views.Seating(cur, s.rounds().size(), roundView,
                round == null ? null : GameRules.tableNoFor(round.getTables(), me.isMale(), me.getTeam()),
                history, GameRules.teamLabel(me.getGender(), me.getTeam()), teammates);

        Board b = s.boardOf(me.getId());
        Map<String, Verification> mine = b.verifications().stream()
                .collect(Collectors.toMap(Verification::getMissionId, Function.identity(), (a, c) -> a));
        List<Views.MissionView> missions = s.missions().stream().map(m -> {
            Verification v = mine.get(m.getId());
            return new Views.MissionView(m.getId(), m.getLevel(), m.getText(), v != null,
                    v == null ? null : s.nameOf(v.getVerifierId(), "(알 수 없음)"));
        }).toList();

        LotteryStatus ls = lottery(s);
        int myTickets = ls.pool().stream().filter(e -> e.participantId().equals(me.getId()))
                .mapToInt(PoolEntry::tickets).findFirst().orElse(0);
        List<Views.ResultView> results = ls.draws().stream()
                .filter(d -> d.getRevealAt() <= now)
                .map(d -> new Views.ResultView(d.getRank(), s.nameOf(d.getParticipantId(), "(알 수 없음)"),
                        d.getParticipantId().equals(me.getId())))
                .toList();

        return new Views.ParticipantState(
                st.isPartyOpen(),
                new Views.Me(me.getId(), me.getName(), me.getGender()),
                new Views.Party(st.getTitle(), st.getDate()),
                seating,
                new Views.BingoView(GameRules.BOARD, b.marked(), b.lines(), b.count(), b.pending(), b.available(),
                        st.isBingoLocked()),
                missions,
                new Views.LotteryView(ls.started(), ls.done(), ls.mode(), GameRules.PRIZES, myTickets,
                        ls.totalTickets(), results));
    }

    /* ───────────── 관리자 화면 ───────────── */

    public static Views.AdminState adminState(Snapshot s, Set<String> loggedInIds, String publicUrl) {
        Settings st = s.settings();

        List<Views.BingoRow> bingo = s.participants().stream().map(p -> {
            Board b = s.boardOf(p.getId());
            List<Views.VerificationRow> rows = b.verifications().stream()
                    .sorted(Comparator.comparingLong(Verification::getAt))
                    .map(v -> new Views.VerificationRow(v.getId(), v.getLevel(),
                            s.mission(v.getMissionId()).map(Mission::getText).orElse("(삭제된 미션)"),
                            s.nameOf(v.getVerifierId(), "(알 수 없음)"), v.getAt(),
                            GameRules.isCell(v.getCell()) ? v.getCell() : null))
                    .toList();
            return new Views.BingoRow(p.getId(), p.getName(), p.getGender(), b.count(), b.marked(), b.pending(), rows);
        }).sorted(Comparator.comparingInt(Views.BingoRow::count).reversed()
                .thenComparing(Comparator.comparingInt((Views.BingoRow r) -> r.marked().size()).reversed())).toList();

        LotteryStatus ls = lottery(s);
        List<Views.PoolRow> pool = ls.pool().stream()
                .map(e -> new Views.PoolRow(e.participantId(), s.nameOf(e.participantId(), "(삭제됨)"),
                        s.participant(e.participantId()).map(Participant::getGender).orElse(null),
                        e.tickets(), ls.remaining().getOrDefault(e.participantId(), 0)))
                .sorted(Comparator.comparingInt(Views.PoolRow::tickets).reversed())
                .toList();
        List<Views.DrawRow> draws = ls.draws().stream()
                .map(d -> new Views.DrawRow(d.getRank(), s.nameOf(d.getParticipantId(), "(삭제됨)"), d.getDrawnAt()))
                .toList();

        Set<String> ids = new HashSet<>(s.participantById().keySet());
        ids.retainAll(loggedInIds);

        return new Views.AdminState(
                new Views.SettingsView(st.getTitle(), st.getDate(), st.getTeamCount(), st.getCurrentRound(),
                        st.isBingoLocked(), st.getLotteryMode(), st.isPartyOpen()),
                GameRules.BOARD, GameRules.LEVELS, GameRules.PRIZES,
                s.participants().stream()
                        .map(p -> new Views.ParticipantRow(p.getId(), p.getName(), p.getGender(), p.getPhone4(), p.getTeam()))
                        .toList(),
                s.missions().stream().map(m -> new Views.MissionRow(m.getId(), m.getLevel(), m.getText())).toList(),
                s.rounds().stream().map(r -> new Views.RoundRow(r.getLabel(), r.getTime(),
                        r.getTables().stream().map(t -> new Views.TableRow(t.getMen(), t.getWomen())).toList())).toList(),
                bingo,
                new Views.AdminLottery(ls.started(), ls.done(), ls.mode(), ls.nextRank(), pool, draws),
                new Views.Stats(s.participants().size(),
                        (int) s.participants().stream().filter(Participant::isMale).count(),
                        (int) s.participants().stream().filter(p -> !p.isMale()).count(),
                        ids.size(), s.verifications().size(), bingo.stream().mapToInt(Views.BingoRow::count).sum()),
                publicUrl.isEmpty() ? null : publicUrl);
    }
}
