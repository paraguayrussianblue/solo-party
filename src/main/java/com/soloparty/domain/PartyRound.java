package com.soloparty.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

import java.util.HashMap;
import java.util.Map;

/**
 * 라운드 하나의 자리 배치. seats[참가자 id] = 조 번호 (1부터), 0 = 이번 라운드 불참 (늦게 오는 사람 등).
 * 없으면 미배정
 */
@Entity
@Table(name = "party_round")
public class PartyRound {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private int position;

    @Column(length = 20)
    private String label;

    @Column(name = "time_text", length = 30)
    private String time;

    /** 이 라운드의 조 개수. null 이면 Settings 의 조 개수를 쓴다 (기존 DB 호환) */
    @Column(name = "table_count")
    private Integer tableCount;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "round_seat", joinColumns = @JoinColumn(name = "round_id"))
    @MapKeyColumn(name = "participant_id", length = 40)
    @Column(name = "table_no")
    private Map<String, Integer> seats = new HashMap<>();

    protected PartyRound() {
    }

    public PartyRound(int position, String label, String time, int tableCount, Map<String, Integer> seats) {
        this.position = position;
        this.label = label;
        this.time = time;
        this.tableCount = tableCount;
        this.seats = new HashMap<>(seats);
    }

    public Long getId() { return id; }
    public int getPosition() { return position; }
    public String getLabel() { return label; }
    public String getTime() { return time; }
    public Map<String, Integer> getSeats() { return seats; }

    /** 이 라운드의 조 개수. 따로 정해지지 않았으면 fallback (파티 기본값) */
    public int tableCount(int fallback) {
        return tableCount == null || tableCount < 1 ? fallback : tableCount;
    }

    /** 이 라운드에서 참가자가 앉는 조 번호. 미배정이면 null, 불참이면 0 */
    public Integer tableOf(String participantId) {
        return seats.get(participantId);
    }
}
