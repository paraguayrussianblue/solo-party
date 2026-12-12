package com.soloparty.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Spring Data 리포지토리 모음 */
public final class Repositories {

    private Repositories() {
    }

    public interface SettingsRepository extends JpaRepository<Settings, Long> {
    }

    public interface ParticipantRepository extends JpaRepository<Participant, String> {
        List<Participant> findAllByOrderByPositionAsc();
    }

    public interface MissionRepository extends JpaRepository<Mission, String> {
        List<Mission> findAllByOrderByPositionAsc();
    }

    public interface PartyRoundRepository extends JpaRepository<PartyRound, Long> {
        List<PartyRound> findAllByOrderByPositionAsc();
    }

    public interface VerificationRepository extends JpaRepository<Verification, String> {
        List<Verification> findAllByOrderByAtAsc();
    }

    public interface UserSessionRepository extends JpaRepository<UserSession, String> {
    }

    public interface AdminSessionRepository extends JpaRepository<AdminSession, String> {
        List<AdminSession> findAllByOrderByCreatedAtAsc();
    }

    public interface LotteryEntryRepository extends JpaRepository<LotteryEntry, String> {
        List<LotteryEntry> findAllByOrderByPositionAsc();
    }

    public interface LotteryDrawRepository extends JpaRepository<LotteryDraw, Long> {
        List<LotteryDraw> findAllByOrderBySeqAsc();
    }
}
