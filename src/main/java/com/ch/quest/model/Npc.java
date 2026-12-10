package com.ch.quest.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 대화 NPC. MythicMobs 몹(내부 이름)과 연결해요.
 *
 *   name      대화창에 나오는 이름 (색코드 가능)
 *   mob       MythicMobs 몹 내부 이름 (MythicMobs 몹이 아니면 몹 이름 그대로)
 *   greeting  말을 걸면 처음 나오는 대사 (한 줄 = 한 장)
 *   topics    선택지로 고르는 이야기 (대화만 하는 NPC 용)
 */
public final class Npc {

    public final String id;
    public String name;
    public String mob = "";
    public List<String> greeting = new ArrayList<>();
    public List<Topic> topics = new ArrayList<>();

    public Npc(String id) {
        this.id = id;
        this.name = "&f" + id;
    }

    public static final class Topic {
        public String label;
        public List<String> pages = new ArrayList<>();

        public Topic(String label) {
            this.label = label;
        }
    }
}
