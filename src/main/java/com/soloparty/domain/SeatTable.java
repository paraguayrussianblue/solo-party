package com.soloparty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** 한 라운드에서 한 조(테이블)에 앉는 남자팀과 여자팀 */
@Embeddable
public class SeatTable {

    @Column(name = "men_team")
    private int men;

    @Column(name = "women_team")
    private int women;

    protected SeatTable() {
    }

    public SeatTable(int men, int women) {
        this.men = men;
        this.women = women;
    }

    public int getMen() { return men; }
    public int getWomen() { return women; }

    public int teamOf(boolean male) {
        return male ? men : women;
    }
}
