package com.ch.quest.model;

import java.util.ArrayList;
import java.util.List;

/**
 * NPC. MythicMobs 몹(내부 이름)과 연결해요.
 *
 *   name      대화창에 나오는 이름 (색코드 가능)
 *   mob       MythicMobs 몹 내부 이름 (MythicMobs 몹이 아니면 몹 이름 그대로)
 *   greeting  줄 퀘스트가 없을 때 하는 말 (한 줄 = 한 장)
 */
public final class Npc {

    public final String id;
    public String name;
    public String mob = "";
    public List<String> greeting = new ArrayList<>();

    public Npc(String id) {
        this.id = id;
        this.name = "&f" + id;
    }
}
