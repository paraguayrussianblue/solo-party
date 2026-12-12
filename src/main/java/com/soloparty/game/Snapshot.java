package com.soloparty.game;

import com.soloparty.domain.LotteryDraw;
import com.soloparty.domain.LotteryEntry;
import com.soloparty.domain.Mission;
import com.soloparty.domain.PartyRound;
import com.soloparty.domain.Participant;
import com.soloparty.domain.Settings;
import com.soloparty.domain.Verification;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 한 요청에서 쓰는 전체 데이터. 참가자 30명 규모라 매번 통째로 읽어 메모리에서 계산하는 편이
 * 쿼리를 잘게 나누는 것보다 단순하고 충분히 빠르다.
 */
public record Snapshot(Settings settings,
                       List<Participant> participants,
                       List<Mission> missions,
                       List<PartyRound> rounds,
                       List<Verification> verifications,
                       List<LotteryEntry> lotteryEntries,
                       List<LotteryDraw> draws,
                       Map<String, Participant> participantById,
                       Map<String, Mission> missionById) {

    public static Snapshot of(Settings settings, List<Participant> participants, List<Mission> missions,
                              List<PartyRound> rounds, List<Verification> verifications,
                              List<LotteryEntry> lotteryEntries, List<LotteryDraw> draws) {
        return new Snapshot(settings, participants, missions, rounds, verifications, lotteryEntries, draws,
                index(participants, Participant::getId), index(missions, Mission::getId));
    }

    private static <T> Map<String, T> index(List<T> list, Function<T, String> key) {
        return list.stream().collect(Collectors.toMap(key, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    public Optional<Participant> participant(String id) {
        return Optional.ofNullable(id == null ? null : participantById.get(id));
    }

    public Optional<Mission> mission(String id) {
        return Optional.ofNullable(id == null ? null : missionById.get(id));
    }

    public String nameOf(String participantId, String fallback) {
        return participant(participantId).map(Participant::getName).orElse(fallback);
    }

    public GameRules.Board boardOf(String participantId) {
        return GameRules.boardOf(verifications, participantId);
    }

    public List<Participant> membersOf(boolean male, int team) {
        return participants.stream()
                .filter(p -> p.isMale() == male && p.getTeam() != null && p.getTeam() == team)
                .toList();
    }
}
