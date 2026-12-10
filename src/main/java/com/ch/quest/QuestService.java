package com.ch.quest;

import com.ch.quest.model.Npc;
import com.ch.quest.model.Quest;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.time.Duration;
import java.util.*;

/** 퀘스트 진행: 수락 · 목표 · 완료 · 보상 · 오른쪽 목표 표시 */
public final class QuestService {

    private final CHQuest plugin;
    private final Map<UUID, PlayerData> data = new HashMap<>();
    private final Map<UUID, String> lastTracker = new HashMap<>();

    public QuestService(CHQuest plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::saveAll, 20L * 60, 20L * 60);
    }

    // ---------------------------------------------------------------- 데이터

    private File file(UUID id) {
        return new File(plugin.getDataFolder(), "playerdata/" + id + ".yml");
    }

    public PlayerData data(Player p) {
        return data.computeIfAbsent(p.getUniqueId(), id -> PlayerData.load(file(id)));
    }

    /** 오프라인 포함 (관리 명령어용) */
    public PlayerData data(UUID id) {
        PlayerData d = data.get(id);
        return d != null ? d : PlayerData.load(file(id));
    }

    public void save(UUID id, PlayerData d) {
        d.save(file(id));
    }

    public void unload(Player p) {
        PlayerData d = data.remove(p.getUniqueId());
        if (d != null) d.save(file(p.getUniqueId()));
        lastTracker.remove(p.getUniqueId());
    }

    public void saveAll() {
        for (Map.Entry<UUID, PlayerData> e : data.entrySet()) {
            if (e.getValue().dirty) e.getValue().save(file(e.getKey()));
        }
    }

    // ---------------------------------------------------------------- NPC 대화

    /** NPC 에게 말 걸기 */
    public void talk(Player p, Npc npc, Entity entity) {
        PlayerData d = data(p);
        Dialogue dlg = plugin.dialogue();
        String speaker = npc.name;

        // 1) 이 NPC 와 대화하기 목표
        List<Dialogue.Step> talkSteps = new ArrayList<>();
        for (Map.Entry<String, int[]> e : new ArrayList<>(d.active.entrySet())) {
            Quest q = plugin.store().quest(e.getKey());
            if (q == null) continue;
            int[] pr = d.progress(q.id, q.objectives.size());
            for (int i = 0; i < q.objectives.size(); i++) {
                Quest.Objective o = q.objectives.get(i);
                if (o.type != Quest.Type.TALK || !o.target.equals(npc.id) || pr[i] >= 1) continue;
                pr[i] = 1;
                d.dirty = true;
                talkSteps.addAll(Dialogue.pages(o.talk, "&7(이야기를 나눴다)", null));
                p.sendActionBar(T.c("&e" + T.plain(q.name) + " &7- &f" + label(o) + " &a완료"));
            }
        }
        if (!talkSteps.isEmpty()) {
            dlg.open(p, speaker, entity, talkSteps);
            updateTracker(p);
            return;
        }

        // 2) 완료 보고
        for (String id : new ArrayList<>(d.active.keySet())) {
            Quest q = plugin.store().quest(id);
            if (q == null || !q.endNpc().equals(npc.id) || !isComplete(p, q)) continue;
            List<Dialogue.Choice> ch = List.of(new Dialogue.Choice("&a보상 받기", () -> {
                turnIn(p, q);
                dlg.close(p);
            }));
            dlg.open(p, speaker, entity, Dialogue.pages(q.completeTalk, "고마워요. 덕분에 살았어요.", ch));
            return;
        }

        // 3) 기본 대화 + 선택지
        dlg.open(p, speaker, entity, Dialogue.pages(npc.greeting, "...", menu(p, npc, entity)));
    }

    /** NPC 선택지: 받을 수 있는 퀘스트 / 진행 중 / 이야기 / 대화 종료 */
    private List<Dialogue.Choice> menu(Player p, Npc npc, Entity entity) {
        PlayerData d = data(p);
        Dialogue dlg = plugin.dialogue();
        List<Dialogue.Choice> ch = new ArrayList<>();
        for (Quest q : plugin.store().quests().values()) {
            if (!q.npc.equals(npc.id) || d.active.containsKey(q.id)) continue;
            if (deny(p, q) != null) continue;
            ch.add(new Dialogue.Choice("&6[!] &f" + q.name, () -> dlg.continueWith(p, offer(p, q))));
        }
        for (String id : d.active.keySet()) {
            Quest q = plugin.store().quest(id);
            if (q == null || !q.endNpc().equals(npc.id)) continue;
            ch.add(new Dialogue.Choice("&7[진행 중] &f" + q.name, () -> dlg.continueWith(p,
                    Dialogue.pages(q.progressTalk, "아직 끝나지 않았나요? 기다리고 있을게요.", null))));
        }
        for (Npc.Topic t : npc.topics) {
            ch.add(new Dialogue.Choice("&f" + t.label, () -> dlg.continueWith(p,
                    Dialogue.pages(t.pages, "...", menu(p, npc, entity)))));
        }
        if (ch.isEmpty()) return null; // 선택지 없음 -> 대사만 넘기고 끝
        ch.add(new Dialogue.Choice("&7대화 종료", () -> dlg.close(p)));
        return ch;
    }

    private List<Dialogue.Step> offer(Player p, Quest q) {
        Dialogue dlg = plugin.dialogue();
        List<Dialogue.Choice> ch = List.of(
                new Dialogue.Choice("&a수락한다", () -> {
                    String why = deny(p, q);
                    if (why != null) {
                        p.sendMessage(T.c("&c" + why));
                        dlg.close(p);
                        return;
                    }
                    accept(p, q);
                    dlg.close(p);
                }),
                new Dialogue.Choice("&7거절한다", () -> dlg.close(p)));
        List<String> talk = q.startTalk.isEmpty() ? q.description : q.startTalk;
        return Dialogue.pages(talk, "부탁할 일이 있어요.", ch);
    }

    // ---------------------------------------------------------------- 수락 · 포기

    /** 받을 수 없는 이유 (받을 수 있으면 null) */
    public String deny(Player p, Quest q) {
        PlayerData d = data(p);
        if (d.active.containsKey(q.id)) return "이미 진행 중인 퀘스트예요.";
        if (!q.repeatable && d.done.containsKey(q.id)) return "이미 완료한 퀘스트예요.";
        if (p.getLevel() < q.level) return "레벨 " + q.level + " 이상부터 받을 수 있어요.";
        if (q.requires != null && !q.requires.isEmpty() && !d.done.containsKey(q.requires)) {
            Quest r = plugin.store().quest(q.requires);
            return "먼저 '" + (r == null ? q.requires : T.plain(r.name)) + "' 퀘스트를 완료해야 해요.";
        }
        int max = plugin.getConfig().getInt("max-active", 5);
        if (d.active.size() >= max) return "퀘스트는 동시에 " + max + "개까지 진행할 수 있어요.";
        if (q.objectives.isEmpty()) return "아직 준비 중인 퀘스트예요.";
        return null;
    }

    public void accept(Player p, Quest q) {
        PlayerData d = data(p);
        d.active.put(q.id, new int[q.objectives.size()]);
        d.readyNotified.remove(q.id);
        d.dirty = true;
        p.showTitle(Title.title(T.c("&6퀘스트 수락"), T.c("&f" + q.name),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1500), Duration.ofMillis(400))));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        p.sendMessage(T.c("&6[퀘스트] &f" + q.name + " &7수락"));
        for (Quest.Objective o : q.objectives) p.sendMessage(T.c("&7 - &f" + label(o) + " &7(" + o.amount + ")"));
        updateTracker(p);
    }

    public void abandon(Player p, Quest q) {
        PlayerData d = data(p);
        if (d.active.remove(q.id) != null) {
            d.dirty = true;
            p.sendMessage(T.c("&6[퀘스트] &f" + q.name + " &7포기했어요."));
            updateTracker(p);
        }
    }

    // ---------------------------------------------------------------- 목표

    public String label(Quest.Objective o) {
        if (o.label != null && !o.label.isEmpty()) return T.plain(o.label);
        return switch (o.type) {
            case KILL -> (o.target.equals("*") ? "아무 몬스터" : o.target) + " 처치";
            case ITEM -> T.itemName(o.item) + " 가져오기";
            case TALK -> {
                Npc n = plugin.store().npc(o.target);
                yield (n == null ? o.target : T.plain(n.name)) + "에게 말 걸기";
            }
        };
    }

    /** 목표 진행 수 (아이템은 인벤토리에서 세요) */
    public int current(Player p, Quest.Objective o, int stored) {
        return switch (o.type) {
            case KILL -> stored;
            case TALK -> Math.min(1, stored);
            case ITEM -> count(p, o.item);
        };
    }

    public int need(Quest.Objective o) {
        return o.type == Quest.Type.TALK ? 1 : o.amount;
    }

    public boolean isComplete(Player p, Quest q) {
        int[] pr = data(p).progress(q.id, q.objectives.size());
        if (pr == null) return false;
        for (int i = 0; i < q.objectives.size(); i++) {
            Quest.Objective o = q.objectives.get(i);
            if (current(p, o, pr[i]) < need(o)) return false;
        }
        return true;
    }

    public static int count(Player p, ItemStack item) {
        if (item == null) return 0;
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && it.isSimilar(item)) n += it.getAmount();
        }
        return n;
    }

    private static void take(Player p, ItemStack item, int amount) {
        ItemStack[] inv = p.getInventory().getStorageContents();
        for (int i = 0; i < inv.length && amount > 0; i++) {
            ItemStack it = inv[i];
            if (it == null || !it.isSimilar(item)) continue;
            int t = Math.min(amount, it.getAmount());
            it.setAmount(it.getAmount() - t);
            amount -= t;
            inv[i] = it.getAmount() <= 0 ? null : it;
        }
        p.getInventory().setStorageContents(inv);
    }

    /** 몹 처치 */
    public void onKill(Player p, LivingEntity dead) {
        PlayerData d = data(p);
        if (d.active.isEmpty()) return;
        String mythic = plugin.hooks().mobType(dead);
        String name = dead.customName() == null ? "" : T.stripLevel(T.plain(dead.customName()));
        boolean changed = false;
        for (String id : d.active.keySet()) {
            Quest q = plugin.store().quest(id);
            if (q == null) continue;
            int[] pr = d.progress(id, q.objectives.size());
            for (int i = 0; i < q.objectives.size(); i++) {
                Quest.Objective o = q.objectives.get(i);
                if (o.type != Quest.Type.KILL || pr[i] >= o.amount) continue;
                if (!matches(o.target, dead, mythic, name)) continue;
                pr[i]++;
                changed = true;
                p.sendActionBar(T.c("&e" + T.plain(q.name) + " &7- &f" + label(o) + " &e" + pr[i] + "&7/&f" + o.amount));
            }
        }
        if (changed) {
            d.dirty = true;
            updateTracker(p);
        }
    }

    private static boolean matches(String target, LivingEntity e, String mythic, String plainName) {
        if (target.equals("*")) return true;
        if (mythic != null && target.equalsIgnoreCase(mythic)) return true;
        if (!plainName.isEmpty() && target.equals(plainName)) return true;
        return mythic == null && target.equalsIgnoreCase(e.getType().name());
    }

    // ---------------------------------------------------------------- 완료

    public void turnIn(Player p, Quest q) {
        PlayerData d = data(p);
        if (!d.active.containsKey(q.id) || !isComplete(p, q)) {
            p.sendMessage(T.c("&c아직 목표를 다 채우지 못했어요."));
            return;
        }
        for (Quest.Objective o : q.objectives) {
            if (o.type == Quest.Type.ITEM && o.take) take(p, o.item, o.amount);
        }
        d.active.remove(q.id);
        d.readyNotified.remove(q.id);
        d.done.merge(q.id, 1, Integer::sum);
        d.dirty = true;
        save(p.getUniqueId(), d);

        // 보상
        List<String> lines = new ArrayList<>();
        if (q.gold > 0 && plugin.hooks().hasEconomy()) {
            plugin.hooks().deposit(p, q.gold);
            lines.add("&6골드 &f" + T.money(q.gold));
        }
        if (q.exp > 0) {
            p.giveExp(q.exp);
            lines.add("&a경험치 &f" + q.exp);
        }
        for (ItemStack it : q.items) {
            if (it == null) continue;
            Map<Integer, ItemStack> left = p.getInventory().addItem(it.clone());
            for (ItemStack l : left.values()) p.getWorld().dropItem(p.getLocation(), l);
            lines.add("&f" + T.itemName(it) + " &7x" + it.getAmount());
        }
        for (String cmd : q.commands) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", p.getName()).replaceFirst("^/", ""));
        }

        p.showTitle(Title.title(T.c("&6퀘스트 완료"), T.c("&f" + q.name),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2000), Duration.ofMillis(500))));
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.2f);
        p.sendMessage(T.c("&6[퀘스트] &f" + q.name + " &a완료!"));
        for (String l : lines) p.sendMessage(T.c("&7 + " + l));
        updateTracker(p);
    }

    // ---------------------------------------------------------------- 1초마다

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerData d = data.get(p.getUniqueId());
            if (d == null) continue;
            for (String id : d.active.keySet()) {
                Quest q = plugin.store().quest(id);
                if (q == null) continue;
                boolean ready = isComplete(p, q);
                if (ready && d.readyNotified.add(id)) {
                    Npc n = plugin.store().npc(q.endNpc());
                    p.sendMessage(T.c("&6[퀘스트] &f" + q.name + " &a목표 완료! &7"
                            + (n == null ? "" : T.plain(n.name) + "에게 돌아가세요.")));
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.6f, 1.6f);
                } else if (!ready) {
                    d.readyNotified.remove(id);
                }
            }
            updateTracker(p);
        }
    }

    /**
     * 오른쪽 목표 표시 (모드 사용자)
     *   qt|<퀘스트>|<퀘스트>...   퀘스트 = 이름 \u001E 완료(0/1) \u001E 목표 \u001E 목표...
     *                              목표 = 글 \u001F 현재 \u001F 필요
     */
    public void updateTracker(Player p) {
        if (!plugin.hooks().modded(p)) return;
        PlayerData d = data(p);
        StringBuilder sb = new StringBuilder("qt");
        for (String id : d.active.keySet()) {
            Quest q = plugin.store().quest(id);
            if (q == null) continue;
            int[] pr = d.progress(id, q.objectives.size());
            boolean ready = isComplete(p, q);
            sb.append('|').append(clean(T.legacy(q.name))).append('\u001E').append(ready ? '1' : '0');
            if (ready) {
                Npc n = plugin.store().npc(q.endNpc());
                sb.append('\u001E').append(clean((n == null ? "NPC" : T.plain(n.name)) + "에게 돌아가기"))
                        .append('\u001F').append(1).append('\u001F').append(1);
                continue;
            }
            for (int i = 0; i < q.objectives.size(); i++) {
                Quest.Objective o = q.objectives.get(i);
                sb.append('\u001E').append(clean(label(o))).append('\u001F')
                        .append(Math.min(current(p, o, pr[i]), need(o))).append('\u001F').append(need(o));
            }
        }
        String msg = sb.toString();
        if (msg.equals(lastTracker.get(p.getUniqueId()))) return;
        lastTracker.put(p.getUniqueId(), msg);
        plugin.hooks().send(p, msg);
    }

    public void resendTracker(Player p) {
        lastTracker.remove(p.getUniqueId());
        updateTracker(p);
    }

    private static String clean(String s) {
        return s.replace('|', '¦').replace('\u001E', ' ').replace('\u001F', ' ');
    }
}
