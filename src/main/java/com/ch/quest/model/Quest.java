package com.ch.quest.model;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** 퀘스트 정의 (quests.yml) */
public final class Quest {

    public final String id;
    public String name;
    public List<String> description = new ArrayList<>();
    /** 퀘스트를 주는 NPC */
    public String npc = "";
    /** 완료 보고하는 NPC (비어 있으면 주는 NPC) */
    public String endNpc = "";
    public int level = 0;
    public String requires = "";
    public boolean repeatable = false;

    /** 수락 전 대사 (마지막 장에 수락/거절 선택지) */
    public List<String> startTalk = new ArrayList<>();
    /** 진행 중에 말을 걸면 */
    public List<String> progressTalk = new ArrayList<>();
    /** 완료 보고할 때 */
    public List<String> completeTalk = new ArrayList<>();

    public List<Objective> objectives = new ArrayList<>();

    public double gold = 0;
    public int exp = 0;
    public List<ItemStack> items = new ArrayList<>();
    public List<String> commands = new ArrayList<>();

    public Quest(String id) {
        this.id = id;
        this.name = id;
    }

    public String endNpc() {
        return endNpc == null || endNpc.isEmpty() ? npc : endNpc;
    }

    public enum Type { KILL, ITEM, TALK }

    public static final class Objective {
        public Type type;
        /** KILL: 몹 (MythicMobs 내부 이름 / 몹 이름 / 바닐라 종류, * = 아무 몹), TALK: NPC id */
        public String target = "";
        /** 목표 표시 이름 (비어 있으면 자동) */
        public String label = "";
        public int amount = 1;
        /** ITEM: 가져올 아이템 */
        public ItemStack item;
        /** ITEM: 완료할 때 가져가기 */
        public boolean take = true;
        /** TALK: 그 NPC 가 하는 말 */
        public List<String> talk = new ArrayList<>();

        public Objective(Type type) {
            this.type = type;
        }
    }
}
