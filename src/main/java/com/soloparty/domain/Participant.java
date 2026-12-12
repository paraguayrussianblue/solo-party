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

    /** 함께 움직이는 동성 3인 팀 번호 (1 = A팀). null 이면 미배정 */
    private Integer team;

    protected Participant() {
    }

    public Participant(String id, int position, String name, String gender, String phone4, Integer team) {
        this.id = id;
        update(position, name, gender, phone4, team);
    }

    public void update(int position, String name, String gender, String phone4, Integer team) {
        this.position = position;
        this.name = name;
        this.gender = gender;
        this.phone4 = phone4;
        this.team = team;
    }

    public boolean isMale() { return "M".equals(gender); }
    public String getId() { return id; }
    public int getPosition() { return position; }
    public String getName() { return name; }
    public String getGender() { return gender; }
    public String getPhone4() { return phone4; }
    public Integer getTeam() { return team; }
}
