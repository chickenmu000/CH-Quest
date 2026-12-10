package com.ch.quest;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** 플레이어별 진행 (playerdata/<uuid>.yml) */
public final class PlayerData {

    /** 진행 중: 퀘스트 id -> 목표별 진행 수 */
    public final Map<String, int[]> active = new LinkedHashMap<>();
    /** 완료: 퀘스트 id -> 완료 횟수 */
    public final Map<String, Integer> done = new HashMap<>();
    /** "다 모았어요" 알림을 이미 보낸 퀘스트 (저장 안 함) */
    public final Set<String> readyNotified = new HashSet<>();
    public boolean dirty;

    public static PlayerData load(File file) {
        PlayerData d = new PlayerData();
        if (!file.exists()) return d;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection a = y.getConfigurationSection("active");
        if (a != null) {
            for (String k : a.getKeys(false)) {
                List<Integer> list = a.getIntegerList(k);
                int[] arr = new int[list.size()];
                for (int i = 0; i < arr.length; i++) arr[i] = list.get(i);
                d.active.put(k, arr);
            }
        }
        ConfigurationSection dn = y.getConfigurationSection("done");
        if (dn != null) for (String k : dn.getKeys(false)) d.done.put(k, dn.getInt(k));
        return d;
    }

    public void save(File file) {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<String, int[]> e : active.entrySet()) {
            List<Integer> list = new ArrayList<>();
            for (int v : e.getValue()) list.add(v);
            y.set("active." + e.getKey(), list);
        }
        for (Map.Entry<String, Integer> e : done.entrySet()) y.set("done." + e.getKey(), e.getValue());
        try {
            file.getParentFile().mkdirs();
            y.save(file);
            dirty = false;
        } catch (IOException ignored) {
        }
    }

    /** 목표 수가 바뀐 퀘스트도 안전하게 */
    public int[] progress(String questId, int size) {
        int[] arr = active.get(questId);
        if (arr == null) return null;
        if (arr.length != size) {
            arr = Arrays.copyOf(arr, size);
            active.put(questId, arr);
        }
        return arr;
    }
}
