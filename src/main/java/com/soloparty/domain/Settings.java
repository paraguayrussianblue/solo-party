package com.soloparty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 파티 전체 설정 (항상 id=1 한 줄) */
@Entity
@Table(name = "settings")
public class Settings {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id = SINGLETON_ID;

    private String title;

    @Column(name = "party_date")
    private String date;

    private int teamCount;

    /** 0 = 자리 공개 전, 1.. = 진행 중인 라운드 */
    private int currentRound;

    private boolean bingoLocked;

    /** 다음 추첨에 쓸 방식: person(1인 1회 당첨) | ticket(추첨권 단위) */
    private String lotteryMode;

    private boolean lotteryStarted;

    /** 첫 추첨 때 확정된 방식 */
    private String lotteryRunMode;

    private Long lotteryStartedAt;

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }
    public int getTeamCount() { return teamCount; }
    public void setTeamCount(int teamCount) { this.teamCount = teamCount; }
    public int getCurrentRound() { return currentRound; }
    public void setCurrentRound(int currentRound) { this.currentRound = currentRound; }
    public boolean isBingoLocked() { return bingoLocked; }
    public void setBingoLocked(boolean bingoLocked) { this.bingoLocked = bingoLocked; }
    public String getLotteryMode() { return lotteryMode; }
    public void setLotteryMode(String lotteryMode) { this.lotteryMode = lotteryMode; }
    public boolean isLotteryStarted() { return lotteryStarted; }
    public void setLotteryStarted(boolean lotteryStarted) { this.lotteryStarted = lotteryStarted; }
    public String getLotteryRunMode() { return lotteryRunMode; }
    public void setLotteryRunMode(String lotteryRunMode) { this.lotteryRunMode = lotteryRunMode; }
    public Long getLotteryStartedAt() { return lotteryStartedAt; }
    public void setLotteryStartedAt(Long lotteryStartedAt) { this.lotteryStartedAt = lotteryStartedAt; }
}
