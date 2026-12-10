package com.ch.quest;

import com.ch.quest.model.Npc;
import com.ch.quest.model.Quest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** npcs.yml / quests.yml 읽기·쓰기. 관리 GUI 에서 바꾸면 바로 저장해요. */
public final class Store {

    private final CHQuest plugin;
    private final Map<String, Npc> npcs = new LinkedHashMap<>();
    private final Map<String, Quest> quests = new LinkedHashMap<>();

    public Store(CHQuest plugin) {
        this.plugin = plugin;
    }

    public Map<String, Npc> npcs() { return npcs; }
    public Map<String, Quest> quests() { return quests; }
    public Npc npc(String id) { return id == null ? null : npcs.get(id); }
    public Quest quest(String id) { return id == null ? null : quests.get(id); }

    /** 몹 내부 이름(또는 몹 이름)으로 NPC 찾기 */
    public Npc npcByMob(String mythicType, String plainName) {
        for (Npc n : npcs.values()) {
            if (n.mob == null || n.mob.isEmpty()) continue;
            if (mythicType != null && n.mob.equalsIgnoreCase(mythicType)) return n;
            if (plainName != null && !plainName.isEmpty() && n.mob.equals(plainName)) return n;
        }
        return null;
    }

    public void load() {
        npcs.clear();
        quests.clear();
        YamlConfiguration ny = YamlConfiguration.loadConfiguration(file("npcs.yml"));
        for (String id : ny.getKeys(false)) {
            ConfigurationSection s = ny.getConfigurationSection(id);
            if (s == null) continue;
            Npc n = new Npc(id);
            n.name = s.getString("name", n.name);
            n.mob = s.getString("mob", "");
            n.greeting = new ArrayList<>(s.getStringList("greeting"));
            ConfigurationSection ts = s.getConfigurationSection("topics");
            if (ts != null) {
                for (String k : ts.getKeys(false)) {
                    ConfigurationSection t = ts.getConfigurationSection(k);
                    if (t == null) continue;
                    Npc.Topic topic = new Npc.Topic(t.getString("label", k));
                    topic.pages = new ArrayList<>(t.getStringList("pages"));
                    n.topics.add(topic);
                }
            }
            npcs.put(id, n);
        }

        YamlConfiguration qy = YamlConfiguration.loadConfiguration(file("quests.yml"));
        for (String id : qy.getKeys(false)) {
            ConfigurationSection s = qy.getConfigurationSection(id);
            if (s == null) continue;
            Quest q = new Quest(id);
            q.name = s.getString("name", id);
            q.description = new ArrayList<>(s.getStringList("description"));
            q.npc = s.getString("npc", "");
            q.endNpc = s.getString("end-npc", "");
            q.level = s.getInt("level", 0);
            q.requires = s.getString("requires", "");
            q.repeatable = s.getBoolean("repeatable", false);
            q.startTalk = new ArrayList<>(s.getStringList("talk.start"));
            q.progressTalk = new ArrayList<>(s.getStringList("talk.progress"));
            q.completeTalk = new ArrayList<>(s.getStringList("talk.complete"));
            ConfigurationSection os = s.getConfigurationSection("objectives");
            if (os != null) {
                for (String k : os.getKeys(false)) {
                    ConfigurationSection o = os.getConfigurationSection(k);
                    if (o == null) continue;
                    Quest.Type type;
                    try {
                        type = Quest.Type.valueOf(o.getString("type", "KILL").toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ex) {
                        continue;
                    }
                    Quest.Objective ob = new Quest.Objective(type);
                    ob.target = o.getString("target", "");
                    ob.label = o.getString("label", "");
                    ob.amount = Math.max(1, o.getInt("amount", 1));
                    ob.item = o.getItemStack("item");
                    ob.take = o.getBoolean("take", true);
                    ob.talk = new ArrayList<>(o.getStringList("talk"));
                    if (type == Quest.Type.ITEM && ob.item == null) continue;
                    q.objectives.add(ob);
                }
            }
            q.gold = s.getDouble("reward.gold", 0);
            q.exp = s.getInt("reward.exp", 0);
            List<?> items = s.getList("reward.items");
            if (items != null) {
                for (Object o : items) if (o instanceof ItemStack it) q.items.add(it);
            }
            q.commands = new ArrayList<>(s.getStringList("reward.commands"));
            quests.put(id, q);
        }
        plugin.getLogger().info("NPC " + npcs.size() + "개, 퀘스트 " + quests.size() + "개 불러옴");
    }

    public void saveNpcs() {
        YamlConfiguration y = new YamlConfiguration();
        for (Npc n : npcs.values()) {
            ConfigurationSection s = y.createSection(n.id);
            s.set("name", n.name);
            s.set("mob", n.mob);
            s.set("greeting", n.greeting);
            for (int i = 0; i < n.topics.size(); i++) {
                Npc.Topic t = n.topics.get(i);
                s.set("topics." + i + ".label", t.label);
                s.set("topics." + i + ".pages", t.pages);
            }
        }
        save(y, "npcs.yml");
    }

    public void saveQuests() {
        YamlConfiguration y = new YamlConfiguration();
        for (Quest q : quests.values()) {
            ConfigurationSection s = y.createSection(q.id);
            s.set("name", q.name);
            s.set("description", q.description);
            s.set("npc", q.npc);
            s.set("end-npc", q.endNpc);
            s.set("level", q.level);
            s.set("requires", q.requires);
            s.set("repeatable", q.repeatable);
            s.set("talk.start", q.startTalk);
            s.set("talk.progress", q.progressTalk);
            s.set("talk.complete", q.completeTalk);
            for (int i = 0; i < q.objectives.size(); i++) {
                Quest.Objective o = q.objectives.get(i);
                String p = "objectives." + i + ".";
                s.set(p + "type", o.type.name());
                s.set(p + "target", o.target);
                s.set(p + "label", o.label);
                s.set(p + "amount", o.amount);
                if (o.item != null) s.set(p + "item", o.item);
                s.set(p + "take", o.take);
                s.set(p + "talk", o.talk);
            }
            s.set("reward.gold", q.gold);
            s.set("reward.exp", q.exp);
            s.set("reward.items", q.items);
            s.set("reward.commands", q.commands);
        }
        save(y, "quests.yml");
    }

    private File file(String name) {
        return new File(plugin.getDataFolder(), name);
    }

    private void save(YamlConfiguration y, String name) {
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file(name));
        } catch (IOException ex) {
            plugin.getLogger().warning(name + " 저장 실패: " + ex.getMessage());
        }
    }

    /** 영문·숫자·한글 id 로 바꾸기 ('.' 같은 yml 문제 글자 제거) */
    public static String safeId(String text) {
        String s = text.trim().replaceAll("[.\\s:'\"]+", "_");
        return s.isEmpty() ? null : s;
    }
}
