package com.soloparty.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** 첫 추첨 시점에 확정된 참가자별 추첨권 수 */
@Entity
@Table(name = "lottery_entry")
public class LotteryEntry {

    @Id
    private String participantId;

    private int position;

    private int tickets;

    protected LotteryEntry() {
    }

    public LotteryEntry(String participantId, int position, int tickets) {
        this.participantId = participantId;
        this.position = position;
        this.tickets = tickets;
    }

    public String getParticipantId() { return participantId; }
    public int getPosition() { return position; }
    public int getTickets() { return tickets; }
}
