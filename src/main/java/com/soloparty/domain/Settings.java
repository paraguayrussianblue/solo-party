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

    /** 조(테이블) 개수. 예전 이름의 컬럼을 그대로 쓴다 */
    @Column(name = "team_count")
    private int tableCount;

    /** 1.. = 진행 중인 라운드 (라운드가 하나도 없을 때만 0) */
    private int currentRound;

    private boolean bingoLocked;

    /** 관리자가 입장을 허용(파티 시작)하기 전까지 참가자는 대기 화면에 머문다. null 은 false 로 본다 (기존 DB 호환) */
    private Boolean partyOpen;

    /** 3라운드 이후 참여 조사를 받는 중인지. null 은 false 로 본다 (기존 DB 호환) */
    private Boolean surveyOpen;

    private boolean lotteryStarted;

    private Long lotteryStartedAt;

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }
    public int getTableCount() { return tableCount; }
    public void setTableCount(int tableCount) { this.tableCount = tableCount; }
    public int getCurrentRound() { return currentRound; }
    public void setCurrentRound(int currentRound) { this.currentRound = currentRound; }
    public boolean isBingoLocked() { return bingoLocked; }
    public void setBingoLocked(boolean bingoLocked) { this.bingoLocked = bingoLocked; }
    public boolean isPartyOpen() { return Boolean.TRUE.equals(partyOpen); }
    public void setPartyOpen(boolean partyOpen) { this.partyOpen = partyOpen; }
    public boolean isSurveyOpen() { return Boolean.TRUE.equals(surveyOpen); }
    public void setSurveyOpen(boolean surveyOpen) { this.surveyOpen = surveyOpen; }
    public boolean isLotteryStarted() { return lotteryStarted; }
    public void setLotteryStarted(boolean lotteryStarted) { this.lotteryStarted = lotteryStarted; }
    public Long getLotteryStartedAt() { return lotteryStartedAt; }
    public void setLotteryStartedAt(Long lotteryStartedAt) { this.lotteryStartedAt = lotteryStartedAt; }
}
