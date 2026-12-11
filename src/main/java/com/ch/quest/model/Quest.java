package com.ch.quest.model;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 퀘스트 (quests.yml)
 *
 *   NPC 에게 말 걸기 -> 시작 대사 -> [수락] [거절]
 *   목표(몬스터 처치 / 아이템 가져오기) 다 채우고 같은 NPC 에게 -> 완료 대사 -> [보상 받기]
 */
public final class Quest {

    public final String id;
    public String name;
    /** 주고 받는 NPC */
    public String npc = "";
    public int level = 0;
    public String requires = "";
    public boolean repeatable = false;

    /** 시작 대사 (마지막 장에 수락/거절) */
    public List<String> startTalk = new ArrayList<>();
    /** 완료 대사 (마지막 장에 보상 받기) */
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

    public enum Type { KILL, ITEM }

    public static final class Objective {
        public Type type;
        /** KILL: 몹 (MythicMobs 내부 이름 / 몹 이름 / 바닐라 종류, * = 아무 몹) */
        public String target = "";
        /** 목표 표시 이름 (비어 있으면 자동) */
        public String label = "";
        public int amount = 1;
        /** ITEM: 가져올 아이템 */
        public ItemStack item;
        /** ITEM: 완료할 때 가져가기 */
        public boolean take = true;

        public Objective(Type type) {
            this.type = type;
        }
    }
}
