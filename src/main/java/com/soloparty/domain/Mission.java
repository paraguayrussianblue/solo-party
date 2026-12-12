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

    protected Mission() {
    }

    public Mission(String id, int position, String level, String text) {
        this.id = id;
        update(position, level, text);
    }

    public void update(int position, String level, String text) {
        this.position = position;
        this.level = level;
        this.text = text;
    }

    public String getId() { return id; }
    public int getPosition() { return position; }
    public String getLevel() { return level; }
    public String getText() { return text; }
}
