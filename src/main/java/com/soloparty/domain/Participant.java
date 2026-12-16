package com.soloparty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "participant")
public class Participant {

    @Id
    private String id;

    /** 관리자 화면에서의 순서 */
    private int position;

    @Column(nullable = false, length = 20)
    private String name;

    /** M | F */
    @Column(nullable = false, length = 1)
    private String gender;

    @Column(nullable = false, length = 4)
    private String phone4;

    /** 3라운드 이후(자율 참여) 참여 조사 응답. null = 아직 응답 안 함 */
    @Column(name = "after_join")
    private Boolean afterJoin;

    protected Participant() {
    }

    public Participant(String id, int position, String name, String gender, String phone4) {
        this.id = id;
        update(position, name, gender, phone4);
    }

    public void update(int position, String name, String gender, String phone4) {
        this.position = position;
        this.name = name;
        this.gender = gender;
        this.phone4 = phone4;
    }

    public boolean isMale() { return "M".equals(gender); }
    public String getId() { return id; }
    public int getPosition() { return position; }
    public String getName() { return name; }
    public String getGender() { return gender; }
    public String getPhone4() { return phone4; }
    public Boolean getAfterJoin() { return afterJoin; }
    public void setAfterJoin(Boolean afterJoin) { this.afterJoin = afterJoin; }
}
