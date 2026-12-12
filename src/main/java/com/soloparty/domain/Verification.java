package com.soloparty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 미션 인증 1건 = 해당 난이도 칸 1개를 지울 수 있는 권리.
 * cell 이 null 이면 아직 칸을 고르지 않은 상태.
 */
@Entity
@Table(name = "verification")
public class Verification {

    @Id
    private String id;

    @Column(nullable = false)
    private String participantId;

    @Column(nullable = false)
    private String missionId;

    /** 인증 시점의 미션 난이도 (미션이 나중에 수정돼도 유지) */
    @Column(name = "difficulty", nullable = false, length = 1)
    private String level;

    @Column(nullable = false)
    private String verifierId;

    @Column(name = "verified_at")
    private long at;

    @Column(name = "cell_index")
    private Integer cell;

    protected Verification() {
    }

    public Verification(String id, String participantId, String missionId, String level, String verifierId, long at) {
        this.id = id;
        this.participantId = participantId;
        this.missionId = missionId;
        this.level = level;
        this.verifierId = verifierId;
        this.at = at;
    }

    public String getId() { return id; }
    public String getParticipantId() { return participantId; }
    public String getMissionId() { return missionId; }
    public String getLevel() { return level; }
    public String getVerifierId() { return verifierId; }
    public long getAt() { return at; }
    public Integer getCell() { return cell; }
    public void setCell(Integer cell) { this.cell = cell; }
}
