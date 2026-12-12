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
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.List;

/** 라운드 하나의 자리 배치. tables[i] = (i+1)조 */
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

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "round_table", joinColumns = @JoinColumn(name = "round_id"))
    @OrderColumn(name = "table_index")
    private List<SeatTable> tables = new ArrayList<>();

    protected PartyRound() {
    }

    public PartyRound(int position, String label, String time, List<SeatTable> tables) {
        this.position = position;
        this.label = label;
        this.time = time;
        this.tables = new ArrayList<>(tables);
    }

    public Long getId() { return id; }
    public int getPosition() { return position; }
    public String getLabel() { return label; }
    public String getTime() { return time; }
    public List<SeatTable> getTables() { return tables; }
}
