package com.soloparty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 추첨 결과 1건 */
@Entity
@Table(name = "lottery_draw")
public class LotteryDraw {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 0부터 시작하는 추첨 순서 */
    private int seq;

    @Column(name = "prize_rank")
    private int rank;

    @Column(nullable = false)
    private String participantId;

    private long drawnAt;

    /** 참가자 화면에 공개되는 시각 (관리자 화면의 추첨 연출이 끝난 뒤) */
    private long revealAt;

    protected LotteryDraw() {
    }

    public LotteryDraw(int seq, int rank, String participantId, long drawnAt, long revealAt) {
        this.seq = seq;
        this.rank = rank;
        this.participantId = participantId;
        this.drawnAt = drawnAt;
        this.revealAt = revealAt;
    }

    public Long getId() { return id; }
    public int getSeq() { return seq; }
    public int getRank() { return rank; }
    public String getParticipantId() { return participantId; }
    public long getDrawnAt() { return drawnAt; }
    public long getRevealAt() { return revealAt; }
}
