package com.soloparty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "mission")
public class Mission {

    @Id
    private String id;

    private int position;

    /** 상 | 중 | 하 */
    @Column(name = "difficulty", nullable = false, length = 1)
    private String level;

    @Column(name = "content", nullable = false, length = 300)
    private String text;

    /**
     * 함께 인증: 둘이 같이 하는 미션이라 인증해 준 사람도 같은 미션으로 칸을 하나 받는다.
     * null 은 true 로 본다 (이 칸이 생기기 전 DB 호환, 대부분의 미션이 함께 인증)
     */
    private Boolean together;

    protected Mission() {
    }

    public Mission(String id, int position, String level, String text, boolean together) {
        this.id = id;
        update(position, level, text, together);
    }

    public void update(int position, String level, String text, boolean together) {
        this.position = position;
        this.level = level;
        this.text = text;
        this.together = together;
    }

    public String getId() { return id; }
    public int getPosition() { return position; }
    public String getLevel() { return level; }
    public String getText() { return text; }
    public boolean isTogether() { return !Boolean.FALSE.equals(together); }
}
