package com.ch.quest.gui;

import com.ch.quest.CHQuest;
import com.ch.quest.Store;
import com.ch.quest.T;
import com.ch.quest.model.Npc;
import com.ch.quest.model.Quest;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.function.Consumer;

/**
 * 퀘스트 관리 GUI. 화면마다 칸 -> 동작(Action) 을 그때그때 만들어요.
 *
 * MAIN       퀘스트 목록 / 새 퀘스트 / NPC 관리
 * NPCS       NPC 목록 / 새 NPC
 * NPC        NPC 편집: 이름 · 몹 연결 · 첫 대사 · 이야기(선택지)
 * TOPICS     NPC 이야기 목록
 * QUEST      퀘스트 편집: 이름 · 설명 · NPC · 레벨 · 선행 · 반복 · 대사 · 목표 · 보상
 * OBJECTIVES 목표: 몬스터 처치 / 아이템 가져오기 / NPC 와 대화
 * REWARDS    보상: 아이템(위 두 줄에 직접 넣기) · 골드 · 경험치 · 명령어
 * COMMANDS   보상 명령어
 * TEXT       대사 편집 (한 칸 = 한 장)
 * PICK_NPC / PICK_QUEST  고르기
 */
public final class AdminGui implements InventoryHolder {

    public enum Page { MAIN, NPCS, NPC, TOPICS, QUEST, OBJECTIVES, REWARDS, COMMANDS, TEXT, PICK_NPC, PICK_QUEST }

    public interface Action {
        void run(Player p, ClickType click);
    }

    public static final int REWARD_SLOTS = 18;

    private final CHQuest plugin;
    private final Page page;
    final Quest quest;
    final Npc npc;
    private final Inventory inventory;
    private final Map<Integer, Action> actions = new HashMap<>();
    private int pageNo = 0;

    // TEXT / PICK 용
    private List<String> text;
    private String textTitle;
    private Runnable back;
    private Consumer<String> pick;

    public AdminGui(CHQuest plugin, Page page, Quest quest, Npc npc) {
        this(plugin, page, quest, npc, title(page, quest, npc, null));
    }

    private AdminGui(CHQuest plugin, Page page, Quest quest, Npc npc, String title) {
        this.plugin = plugin;
        this.page = page;
        this.quest = quest;
        this.npc = npc;
        this.inventory = Bukkit.createInventory(this, 54, T.c(title));
    }

    private static String title(Page page, Quest q, Npc n, String extra) {
        return switch (page) {
            case MAIN -> "&8퀘스트 관리";
            case NPCS -> "&8퀘스트 관리 - NPC";
            case NPC -> "&8NPC - " + T.plain(n.name);
            case TOPICS -> "&8" + T.plain(n.name) + " - 이야기";
            case QUEST -> "&8퀘스트 - " + T.plain(q.name);
            case OBJECTIVES -> "&8" + T.plain(q.name) + " - 목표";
            case REWARDS -> "&8" + T.plain(q.name) + " - 보상";
            case COMMANDS -> "&8" + T.plain(q.name) + " - 보상 명령어";
            case TEXT -> "&8대사 - " + (extra == null ? "" : extra);
            case PICK_NPC -> "&8NPC 고르기";
            case PICK_QUEST -> "&8퀘스트 고르기";
        };
    }

    /** 대사 편집 화면 */
    public static AdminGui text(CHQuest plugin, String title, List<String> list, Quest q, Npc n, Runnable back) {
        AdminGui g = new AdminGui(plugin, Page.TEXT, q, n, title(Page.TEXT, q, n, title));
        g.text = list;
        g.textTitle = title;
        g.back = back;
        return g;
    }

    /** NPC / 퀘스트 고르기 */
    public static AdminGui pick(CHQuest plugin, Page page, Quest q, Npc n, Consumer<String> onPick, Runnable back) {
        AdminGui g = new AdminGui(plugin, page, q, n);
        g.pick = onPick;
        g.back = back;
        return g;
    }

    @Override
    public Inventory getInventory() { return inventory; }
    public Page page() { return page; }

    public Action action(int slot) { return actions.get(slot); }

    public void open(Player p) {
        render();
        p.openInventory(inventory);
    }

    /** 다른 화면으로 (클릭 이벤트 안에서 바로 열면 안 돼서 한 틱 뒤에) */
    private void go(Player p, AdminGui next) {
        Bukkit.getScheduler().runTask(plugin, () -> next.open(p));
    }

    private void refresh() {
        render();
    }

    private void ask(Player p, String prompt, Consumer<String> onInput) {
        plugin.chat().ask(p, prompt, onInput, () -> open(p));
    }

    private void set(int slot, ItemStack item, Action action) {
        inventory.setItem(slot, item);
        if (action != null) actions.put(slot, action);
    }

    private void backButton(Runnable r) {
        set(45, T.item(Material.OAK_DOOR, "&7◀ 뒤로", List.of()), (p, c) -> {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1f);
            r.run();
        });
    }

    private Runnable toMain(Player p) {
        return () -> go(p, new AdminGui(plugin, Page.MAIN, null, null));
    }

    public void render() {
        inventory.clear();
        actions.clear();
        switch (page) {
            case MAIN -> renderMain();
            case NPCS -> renderNpcs();
            case NPC -> renderNpc();
            case TOPICS -> renderTopics();
            case QUEST -> renderQuest();
            case OBJECTIVES -> renderObjectives();
            case REWARDS -> renderRewards();
            case COMMANDS -> renderCommands();
            case TEXT -> renderText();
            case PICK_NPC -> renderPickNpc();
            case PICK_QUEST -> renderPickQuest();
        }
    }

    // ------------------------------------------------------------------ 목록 공통

    private <V> void list(List<V> values, java.util.function.Function<V, ItemStack> icon,
                          java.util.function.Function<V, Action> action) {
        int per = 45;
        int pages = Math.max(1, (values.size() + per - 1) / per);
        if (pageNo >= pages) pageNo = pages - 1;
        for (int i = 0; i < per; i++) {
            int idx = pageNo * per + i;
            if (idx >= values.size()) break;
            V v = values.get(idx);
            set(i, icon.apply(v), action.apply(v));
        }
        if (pageNo > 0) set(48, T.item(Material.ARROW, "&7◀ 이전 쪽", List.of()), (p, c) -> { pageNo--; refresh(); });
        if (pageNo < pages - 1) set(50, T.item(Material.ARROW, "&7다음 쪽 ▶", List.of()), (p, c) -> { pageNo++; refresh(); });
    }

    // ------------------------------------------------------------------ MAIN

    private void renderMain() {
        List<Quest> qs = new ArrayList<>(plugin.store().quests().values());
        list(qs, q -> {
            List<String> lore = new ArrayList<>();
            lore.add("&8ID: " + q.id);
            Npc n = plugin.store().npc(q.npc);
            lore.add("&7주는 NPC: &f" + (n == null ? "&c없음" : T.plain(n.name)));
            lore.add("&7목표: &f" + q.objectives.size() + "개" + (q.repeatable ? "  &b반복" : ""));
            if (q.level > 0) lore.add("&7레벨: &f" + q.level);
            lore.add("");
            lore.add("&e클릭: 편집");
            return T.item(q.repeatable ? Material.ENCHANTED_BOOK : Material.BOOK, "&f" + q.name, lore);
        }, q -> (p, c) -> go(p, new AdminGui(plugin, Page.QUEST, q, null)));

        set(46, T.item(Material.WRITABLE_BOOK, "&a새 퀘스트", List.of("&7클릭 후 채팅에 퀘스트 이름 입력", "&8(색코드 & 가능)")),
                (p, c) -> ask(p, "&f새 퀘스트 이름을 입력하세요.", text -> {
                    String id = uniqueId(Store.safeId(T.plain(text)), plugin.store().quests().keySet());
                    if (id == null) return;
                    Quest q = new Quest(id);
                    q.name = text;
                    plugin.store().quests().put(id, q);
                    plugin.store().saveQuests();
                    plugin.msg(p, "퀘스트를 만들었어요. &8(ID: " + id + ")");
                    Bukkit.getScheduler().runTask(plugin, () -> new AdminGui(plugin, Page.QUEST, q, null).open(p));
                }));
        set(52, T.item(Material.VILLAGER_SPAWN_EGG, "&bNPC 관리", List.of("&7NPC: &f" + plugin.store().npcs().size() + "명", "", "&e클릭: 열기")),
                (p, c) -> go(p, new AdminGui(plugin, Page.NPCS, null, null)));
        set(49, T.item(Material.KNOWLEDGE_BOOK, "&7사용법", List.of(
                "&f1. &7NPC 관리 → 새 NPC → MythicMobs 몹 우클릭으로 연결",
                "&f2. &7새 퀘스트 → 주는 NPC · 목표 · 보상 · 대사 설정",
                "&f3. &7플레이어가 NPC 를 우클릭하면 대화창이 열려요",
                "",
                "&7대사 줄바꿈: &f\\n  &7플레이어 이름: &f{player}",
                "&7모든 변경은 바로 저장돼요.")), null);
    }

    private static String uniqueId(String base, Set<String> used) {
        if (base == null) return null;
        String id = base;
        int n = 2;
        while (used.contains(id)) id = base + "_" + n++;
        return id;
    }

    // ------------------------------------------------------------------ NPC

    private void renderNpcs() {
        List<Npc> ns = new ArrayList<>(plugin.store().npcs().values());
        list(ns, n -> T.item(n.mob.isEmpty() ? Material.ARMOR_STAND : Material.PLAYER_HEAD, "&f" + n.name, List.of(
                "&8ID: " + n.id,
                "&7연결된 몹: &f" + (n.mob.isEmpty() ? "&c없음" : n.mob),
                "&7대사: &f" + n.greeting.size() + "장  &7이야기: &f" + n.topics.size() + "개",
                "", "&e클릭: 편집")), n -> (p, c) -> go(p, new AdminGui(plugin, Page.NPC, null, n)));
        set(46, T.item(Material.VILLAGER_SPAWN_EGG, "&a새 NPC", List.of("&7클릭 후 채팅에 NPC 이름 입력", "&8(대화창에 나오는 이름, & 색코드 가능)")),
                (p, c) -> ask(p, "&f새 NPC 이름을 입력하세요. &7(예: &6리나&7)", text -> {
                    String id = uniqueId(Store.safeId(T.plain(text)), plugin.store().npcs().keySet());
                    if (id == null) return;
                    Npc n = new Npc(id);
                    n.name = text;
                    plugin.store().npcs().put(id, n);
                    plugin.store().saveNpcs();
                    plugin.msg(p, "NPC 를 만들었어요. 이제 &e몹 연결&f 을 눌러 MythicMobs 몹과 연결하세요.");
                    Bukkit.getScheduler().runTask(plugin, () -> new AdminGui(plugin, Page.NPC, null, n).open(p));
                }));
        backButton(() -> {});
        actions.put(45, (p, c) -> toMain(p).run());
    }

    private void renderNpc() {
        Npc n = npc;
        set(10, T.item(Material.NAME_TAG, "&e이름 &f" + n.name, List.of("&7대화창 위에 나오는 이름", "", "&e클릭: 바꾸기")),
                (p, c) -> ask(p, "&f새 이름을 입력하세요.", text -> {
                    n.name = text;
                    plugin.store().saveNpcs();
                }));
        set(12, T.item(Material.LEAD, "&e몹 연결 &f" + (n.mob.isEmpty() ? "&c없음" : n.mob), List.of(
                        "&7이 몹을 우클릭하면 대화가 시작돼요.",
                        "&7같은 MythicMobs 몹은 전부 이 NPC 예요.",
                        "",
                        "&e좌클릭: 몹을 직접 우클릭해서 연결",
                        "&e우클릭: 채팅으로 몹 내부 이름 입력")),
                (p, c) -> {
                    if (c.isRightClick()) {
                        ask(p, "&fMythicMobs 몹 내부 이름을 입력하세요. &7(MythicMobs 가 아니면 몹 이름)", text -> {
                            n.mob = text.trim();
                            plugin.store().saveNpcs();
                        });
                        return;
                    }
                    p.closeInventory();
                    plugin.msg(p, "&eNPC 로 쓸 몹을 우클릭하세요. &7(30초)");
                    plugin.listener().startLink(p, ent -> linkMob(p, n, ent));
                });
        set(14, T.item(Material.WRITABLE_BOOK, "&e첫 대사 &f" + n.greeting.size() + "장", preview(n.greeting)),
                (p, c) -> go(p, text(plugin, T.plain(n.name) + " 첫 대사", n.greeting, null, n,
                        () -> new AdminGui(plugin, Page.NPC, null, n).open(p))));
        set(16, T.item(Material.BOOKSHELF, "&e이야기 (선택지) &f" + n.topics.size() + "개", List.of(
                        "&7대화 중에 고를 수 있는 이야기", "&7(대화만 하는 NPC 용)", "", "&e클릭: 편집")),
                (p, c) -> go(p, new AdminGui(plugin, Page.TOPICS, null, n)));

        List<String> qlore = new ArrayList<>();
        for (Quest q : plugin.store().quests().values()) {
            if (q.npc.equals(n.id)) qlore.add("&6주는 퀘스트 &f" + T.plain(q.name));
            else if (q.endNpc().equals(n.id)) qlore.add("&a보고받는 퀘스트 &f" + T.plain(q.name));
        }
        if (qlore.isEmpty()) qlore.add("&7없음 (퀘스트 편집에서 이 NPC 를 고르세요)");
        set(31, T.item(Material.MAP, "&7이 NPC 의 퀘스트", qlore), null);

        set(53, T.item(Material.BARRIER, "&cNPC 삭제", List.of("&7쉬프트+우클릭으로 삭제")), (p, c) -> {
            if (c != ClickType.SHIFT_RIGHT) return;
            plugin.store().npcs().remove(n.id);
            plugin.store().saveNpcs();
            plugin.msg(p, "NPC 를 지웠어요.");
            go(p, new AdminGui(plugin, Page.NPCS, null, null));
        });
        backButton(() -> {});
        actions.put(45, (p, c) -> go(p, new AdminGui(plugin, Page.NPCS, null, null)));
    }

    private void linkMob(Player p, Npc n, Entity ent) {
        if (ent == null) return;
        String mythic = plugin.hooks().mobType(ent);
        if (mythic != null) {
            n.mob = mythic;
        } else if (ent.customName() != null) {
            n.mob = T.stripLevel(T.plain(ent.customName()));
        } else {
            plugin.msg(p, "&cMythicMobs 몹이나 이름 있는 몹이 아니에요.");
            return;
        }
        plugin.store().saveNpcs();
        plugin.msg(p, "&a연결했어요: &f" + n.mob);
        new AdminGui(plugin, Page.NPC, null, n).open(p);
    }

    private void renderTopics() {
        Npc n = npc;
        for (int i = 0; i < Math.min(45, n.topics.size()); i++) {
            Npc.Topic t = n.topics.get(i);
            List<String> lore = new ArrayList<>(preview(t.pages));
            lore.add("&e좌클릭: 대사 편집");
            lore.add("&e우클릭: 선택지 글 바꾸기");
            lore.add("&c쉬프트+우클릭: 삭제");
            int idx = i;
            set(i, T.item(Material.PAPER, "&f" + t.label, lore), (p, c) -> {
                if (c == ClickType.SHIFT_RIGHT) {
                    n.topics.remove(idx);
                    plugin.store().saveNpcs();
                    refresh();
                } else if (c.isRightClick()) {
                    ask(p, "&f선택지 글을 입력하세요.", text -> {
                        t.label = text;
                        plugin.store().saveNpcs();
                    });
                } else {
                    go(p, text(plugin, T.plain(t.label), t.pages, null, n,
                            () -> new AdminGui(plugin, Page.TOPICS, null, n).open(p)));
                }
            });
        }
        set(49, T.item(Material.LIME_DYE, "&a이야기 추가", List.of("&7클릭 후 선택지 글 입력", "&8예: 이 마을은 어떤 곳이야?")),
                (p, c) -> ask(p, "&f선택지 글을 입력하세요.", text -> {
                    n.topics.add(new Npc.Topic(text));
                    plugin.store().saveNpcs();
                }));
        backButton(() -> {});
        actions.put(45, (p, c) -> go(p, new AdminGui(plugin, Page.NPC, null, n)));
    }

    // ------------------------------------------------------------------ 퀘스트

    private void renderQuest() {
        Quest q = quest;
        Runnable reopen = () -> {};
        set(10, T.item(Material.NAME_TAG, "&e이름 &f" + q.name, List.of("&8ID: " + q.id, "", "&e클릭: 바꾸기")),
                (p, c) -> ask(p, "&f새 퀘스트 이름을 입력하세요.", text -> {
                    q.name = text;
                    saveQ();
                }));
        set(11, T.item(Material.PAPER, "&e설명 &f" + q.description.size() + "줄", withHint(preview(q.description),
                        "&8수락 전 대사가 비어 있으면 설명을 대신 보여줘요")),
                (p, c) -> go(p, text(plugin, "설명", q.description, q, null, () -> back(p))));
        Npc giver = plugin.store().npc(q.npc);
        set(12, T.item(Material.VILLAGER_SPAWN_EGG, "&e주는 NPC &f" + (giver == null ? "&c없음" : T.plain(giver.name)),
                        List.of("", "&e클릭: 고르기")),
                (p, c) -> go(p, pick(plugin, Page.PICK_NPC, q, null, id -> {
                    q.npc = id;
                    saveQ();
                }, () -> back(p))));
        Npc ender = plugin.store().npc(q.endNpc);
        set(13, T.item(Material.EMERALD, "&e보고할 NPC &f" + (ender == null ? "&7주는 NPC 와 같음" : T.plain(ender.name)),
                        List.of("&7목표를 다 채우고 돌아갈 NPC", "", "&e좌클릭: 고르기", "&e우클릭: 주는 NPC 와 같게")),
                (p, c) -> {
                    if (c.isRightClick()) {
                        q.endNpc = "";
                        saveQ();
                        refresh();
                        return;
                    }
                    go(p, pick(plugin, Page.PICK_NPC, q, null, id -> {
                        q.endNpc = id;
                        saveQ();
                    }, () -> back(p)));
                });
        set(14, T.item(Material.EXPERIENCE_BOTTLE, "&e레벨 제한 &f" + (q.level <= 0 ? "없음" : q.level),
                        List.of("&7이 레벨 이상만 받을 수 있어요", "", "&e클릭: 숫자 입력 (0 = 없음)")),
                (p, c) -> ask(p, "&f레벨을 입력하세요. &7(0 = 없음)", text -> {
                    q.level = Math.max(0, Integer.parseInt(text.trim()));
                    saveQ();
                }));
        Quest req = plugin.store().quest(q.requires);
        set(15, T.item(Material.TRIPWIRE_HOOK, "&e선행 퀘스트 &f" + (req == null ? "없음" : T.plain(req.name)),
                        List.of("&7이 퀘스트를 먼저 완료해야 받을 수 있어요", "", "&e좌클릭: 고르기", "&e우클릭: 없애기")),
                (p, c) -> {
                    if (c.isRightClick()) {
                        q.requires = "";
                        saveQ();
                        refresh();
                        return;
                    }
                    go(p, pick(plugin, Page.PICK_QUEST, q, null, id -> {
                        q.requires = id.equals(q.id) ? "" : id;
                        saveQ();
                    }, () -> back(p)));
                });
        set(16, T.item(q.repeatable ? Material.CLOCK : Material.GRAY_DYE, "&e반복 퀘스트 " + (q.repeatable ? "&a켜짐" : "&7꺼짐"),
                        List.of("&7켜면 완료한 뒤에도 다시 받을 수 있어요", "", "&e클릭: 바꾸기")),
                (p, c) -> {
                    q.repeatable = !q.repeatable;
                    saveQ();
                    refresh();
                });

        set(28, T.item(Material.WRITABLE_BOOK, "&6수락 전 대사 &f" + q.startTalk.size() + "장",
                        withHint(preview(q.startTalk), "&8마지막 장에 [수락한다] [거절한다] 선택지")),
                (p, c) -> go(p, text(plugin, "수락 전", q.startTalk, q, null, () -> back(p))));
        set(29, T.item(Material.WRITABLE_BOOK, "&e진행 중 대사 &f" + q.progressTalk.size() + "장",
                        withHint(preview(q.progressTalk), "&8목표를 다 못 채우고 말을 걸면")),
                (p, c) -> go(p, text(plugin, "진행 중", q.progressTalk, q, null, () -> back(p))));
        set(30, T.item(Material.WRITABLE_BOOK, "&a완료 대사 &f" + q.completeTalk.size() + "장",
                        withHint(preview(q.completeTalk), "&8마지막 장에 [보상 받기] 선택지")),
                (p, c) -> go(p, text(plugin, "완료", q.completeTalk, q, null, () -> back(p))));

        List<String> olore = new ArrayList<>();
        for (Quest.Objective o : q.objectives) olore.add("&7- &f" + plugin.quests().label(o) + " &7x" + plugin.quests().need(o));
        if (olore.isEmpty()) olore.add("&c목표가 없어요");
        olore.add("");
        olore.add("&e클릭: 편집");
        set(32, T.item(Material.TARGET, "&b목표 &f" + q.objectives.size() + "개", olore),
                (p, c) -> go(p, new AdminGui(plugin, Page.OBJECTIVES, q, null)));
        set(33, T.item(Material.CHEST, "&6보상", rewardLore(q)),
                (p, c) -> go(p, new AdminGui(plugin, Page.REWARDS, q, null)));

        set(53, T.item(Material.BARRIER, "&c퀘스트 삭제", List.of("&7쉬프트+우클릭으로 삭제", "&8진행 중인 플레이어는 목록에서 사라져요")), (p, c) -> {
            if (c != ClickType.SHIFT_RIGHT) return;
            plugin.store().quests().remove(q.id);
            plugin.store().saveQuests();
            plugin.msg(p, "퀘스트를 지웠어요.");
            toMain(p).run();
        });
        backButton(reopen);
        actions.put(45, (p, c) -> toMain(p).run());
    }

    private void back(Player p) {
        new AdminGui(plugin, Page.QUEST, quest, null).open(p);
    }

    private void saveQ() {
        plugin.store().saveQuests();
    }

    private List<String> rewardLore(Quest q) {
        List<String> l = new ArrayList<>();
        if (q.gold > 0) l.add("&6골드 &f" + T.money(q.gold) + (plugin.hooks().hasEconomy() ? "" : " &c(Vault 없음)"));
        if (q.exp > 0) l.add("&a경험치 &f" + q.exp);
        for (ItemStack it : q.items) l.add("&f" + T.itemName(it) + " &7x" + it.getAmount());
        if (!q.commands.isEmpty()) l.add("&d명령어 &f" + q.commands.size() + "개");
        if (l.isEmpty()) l.add("&7없음");
        l.add("");
        l.add("&e클릭: 편집");
        return l;
    }

    private static List<String> preview(List<String> pages) {
        List<String> l = new ArrayList<>();
        if (pages.isEmpty()) l.add("&7(비어 있음)");
        for (int i = 0; i < Math.min(4, pages.size()); i++) {
            String s = T.plain(pages.get(i));
            l.add("&7" + (i + 1) + ". &f" + (s.length() > 24 ? s.substring(0, 24) + "…" : s));
        }
        if (pages.size() > 4) l.add("&7…");
        l.add("");
        l.add("&e클릭: 편집");
        return l;
    }

    private static List<String> withHint(List<String> lore, String hint) {
        List<String> l = new ArrayList<>(lore);
        l.add(l.size() - 2, hint);
        return l;
    }

    // ------------------------------------------------------------------ 목표

    private void renderObjectives() {
        Quest q = quest;
        for (int i = 0; i < Math.min(36, q.objectives.size()); i++) {
            Quest.Objective o = q.objectives.get(i);
            int idx = i;
            List<String> lore = new ArrayList<>();
            ItemStack icon;
            switch (o.type) {
                case KILL -> {
                    lore.add("&7몬스터 처치  &8대상: &f" + o.target);
                    lore.add("&7마리: &f" + o.amount);
                    lore.add("");
                    lore.add("&e좌클릭: 마리 수");
                    icon = new ItemStack(Material.IRON_SWORD);
                }
                case ITEM -> {
                    lore.add("&7아이템 가져오기  &8개수: &f" + o.amount);
                    lore.add("&7완료할 때 가져가기: " + (o.take ? "&a예" : "&7아니오"));
                    lore.add("");
                    lore.add("&e좌클릭: 개수");
                    lore.add("&e쉬프트+좌클릭: 가져가기 켜기/끄기");
                    icon = o.item.clone();
                    icon.setAmount(1);
                }
                default -> {
                    Npc n = plugin.store().npc(o.target);
                    lore.add("&7NPC 와 대화  &8NPC: &f" + (n == null ? "&c없음 (" + o.target + ")" : T.plain(n.name)));
                    lore.add("&7그 NPC 대사: &f" + o.talk.size() + "장");
                    lore.add("");
                    lore.add("&e좌클릭: 그 NPC 대사 편집");
                    icon = new ItemStack(Material.WRITABLE_BOOK);
                }
            }
            lore.add("&e우클릭: 표시 이름 바꾸기 &8(- 입력 = 자동)");
            lore.add("&c쉬프트+우클릭: 삭제");
            ItemMeta meta = icon.getItemMeta();
            meta.displayName(T.c("&f" + (idx + 1) + ". " + plugin.quests().label(o)));
            List<Component> cl = new ArrayList<>();
            for (String s : lore) cl.add(T.c(s));
            meta.lore(cl);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
            icon.setItemMeta(meta);
            set(i, icon, (p, c) -> {
                if (c == ClickType.SHIFT_RIGHT) {
                    q.objectives.remove(idx);
                    saveQ();
                    refresh();
                } else if (c.isRightClick()) {
                    ask(p, "&f목표 표시 이름을 입력하세요. &7(- = 자동)", text -> {
                        o.label = text.trim().equals("-") ? "" : text;
                        saveQ();
                    });
                } else if (c == ClickType.SHIFT_LEFT && o.type == Quest.Type.ITEM) {
                    o.take = !o.take;
                    saveQ();
                    refresh();
                } else if (o.type == Quest.Type.TALK) {
                    go(p, text(plugin, "대화 목표", o.talk, q, null,
                            () -> new AdminGui(plugin, Page.OBJECTIVES, q, null).open(p)));
                } else {
                    ask(p, "&f" + (o.type == Quest.Type.KILL ? "마리 수" : "개수") + "를 입력하세요.", text -> {
                        o.amount = Math.max(1, Integer.parseInt(text.trim()));
                        saveQ();
                    });
                }
            });
        }

        set(47, T.item(Material.IRON_SWORD, "&a몬스터 처치 추가", List.of(
                        "&7채팅에 &f<몹> <마리>&7 입력",
                        "&8예: &fwolf_lv10 10  &8(MythicMobs 내부 이름)",
                        "&8예: &f늪자라 5  &8(몹 이름, [Lv] 빼고)",
                        "&8예: &fZOMBIE 20  &8(바닐라 몹)",
                        "&8예: &f* 30  &8(아무 몬스터)")),
                (p, c) -> ask(p, "&f<몹> <마리> 를 입력하세요. &7(예: wolf_lv10 10)", text -> {
                    String t = text.trim();
                    int sp = t.lastIndexOf(' ');
                    if (sp <= 0) {
                        plugin.msg(p, "&c<몹> <마리> 형식으로 입력해 주세요.");
                        return;
                    }
                    Quest.Objective o = new Quest.Objective(Quest.Type.KILL);
                    o.target = t.substring(0, sp).trim();
                    o.amount = Math.max(1, Integer.parseInt(t.substring(sp + 1).trim()));
                    q.objectives.add(o);
                    saveQ();
                }));
        set(49, T.item(Material.HOPPER, "&a아이템 가져오기 추가", List.of(
                        "&7가져올 아이템을 &f커서에 든 채&7 클릭",
                        "&7(인벤토리에서 집어 와서 이 칸에 클릭)",
                        "&7그다음 채팅에 개수 입력")),
                (p, c) -> {
                    ItemStack cursor = p.getItemOnCursor();
                    if (cursor == null || cursor.getType().isAir()) {
                        plugin.msg(p, "&c아이템을 커서에 들고 클릭하세요.");
                        return;
                    }
                    ItemStack proto = cursor.clone();
                    proto.setAmount(1);
                    ask(p, "&f개수를 입력하세요. &7(" + T.itemName(proto) + ")", text -> {
                        Quest.Objective o = new Quest.Objective(Quest.Type.ITEM);
                        o.item = proto;
                        o.amount = Math.max(1, Integer.parseInt(text.trim()));
                        q.objectives.add(o);
                        saveQ();
                    });
                });
        set(51, T.item(Material.WRITABLE_BOOK, "&aNPC 와 대화 추가", List.of("&7말을 걸어야 하는 NPC 를 골라요")),
                (p, c) -> go(p, pick(plugin, Page.PICK_NPC, q, null, id -> {
                    Quest.Objective o = new Quest.Objective(Quest.Type.TALK);
                    o.target = id;
                    q.objectives.add(o);
                    saveQ();
                }, () -> new AdminGui(plugin, Page.OBJECTIVES, q, null).open(p))));
        backButton(() -> {});
        actions.put(45, (p, c) -> go(p, new AdminGui(plugin, Page.QUEST, q, null)));
    }

    // ------------------------------------------------------------------ 보상

    private void renderRewards() {
        Quest q = quest;
        for (int i = 0; i < Math.min(REWARD_SLOTS, q.items.size()); i++) inventory.setItem(i, q.items.get(i).clone());
        ItemStack pane = T.item(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = REWARD_SLOTS; i < 45; i++) inventory.setItem(i, pane);
        inventory.setItem(22, T.item(Material.PAPER, "&7↑ 보상 아이템", List.of(
                "&7위 두 줄에 아이템을 직접 넣고 빼세요.", "&7창을 닫거나 넘어가면 저장돼요.")));
        set(38, T.item(Material.GOLD_INGOT, "&6골드 &f" + T.money(q.gold),
                        List.of(plugin.hooks().hasEconomy() ? "&7Vault 경제로 지급" : "&cVault 경제 없음 (지급 안 돼요)", "", "&e클릭: 입력")),
                (p, c) -> ask(p, "&f골드를 입력하세요.", text -> {
                    q.gold = Math.max(0, Double.parseDouble(text.trim().replace(",", "")));
                    saveQ();
                }));
        set(40, T.item(Material.EXPERIENCE_BOTTLE, "&a경험치 &f" + q.exp, List.of("&7바닐라 경험치 (포인트)", "", "&e클릭: 입력")),
                (p, c) -> ask(p, "&f경험치를 입력하세요.", text -> {
                    q.exp = Math.max(0, Integer.parseInt(text.trim().replace(",", "")));
                    saveQ();
                }));
        List<String> cl = new ArrayList<>();
        for (String s : q.commands) cl.add("&7/" + s);
        if (cl.isEmpty()) cl.add("&7없음");
        cl.add("");
        cl.add("&e클릭: 편집");
        set(42, T.item(Material.COMMAND_BLOCK, "&d명령어 &f" + q.commands.size() + "개", cl),
                (p, c) -> go(p, new AdminGui(plugin, Page.COMMANDS, q, null)));
        backButton(() -> {});
        actions.put(45, (p, c) -> go(p, new AdminGui(plugin, Page.QUEST, q, null)));
    }

    /** 보상 칸의 아이템 저장 (창을 닫을 때) */
    public void saveRewards() {
        if (page != Page.REWARDS) return;
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < REWARD_SLOTS; i++) {
            ItemStack it = inventory.getItem(i);
            if (it != null && !it.getType().isAir()) items.add(it.clone());
        }
        quest.items = items;
        saveQ();
    }

    private void renderCommands() {
        Quest q = quest;
        for (int i = 0; i < Math.min(45, q.commands.size()); i++) {
            int idx = i;
            set(i, T.item(Material.COMMAND_BLOCK, "&f/" + q.commands.get(i), List.of(
                    "&e좌클릭: 수정", "&c쉬프트+우클릭: 삭제")), (p, c) -> {
                if (c == ClickType.SHIFT_RIGHT) {
                    q.commands.remove(idx);
                    saveQ();
                    refresh();
                } else {
                    ask(p, "&f명령어를 입력하세요. &7({player} = 플레이어 이름, / 없이)", text -> {
                        q.commands.set(idx, text.replaceFirst("^/", ""));
                        saveQ();
                    });
                }
            });
        }
        set(49, T.item(Material.LIME_DYE, "&a명령어 추가", List.of("&7콘솔에서 실행돼요", "&8예: give {player} diamond 3")),
                (p, c) -> ask(p, "&f명령어를 입력하세요. &7({player} = 플레이어 이름, / 없이)", text -> {
                    q.commands.add(text.replaceFirst("^/", ""));
                    saveQ();
                }));
        backButton(() -> {});
        actions.put(45, (p, c) -> go(p, new AdminGui(plugin, Page.REWARDS, q, null)));
    }

    // ------------------------------------------------------------------ 대사

    private void renderText() {
        for (int i = 0; i < Math.min(45, text.size()); i++) {
            int idx = i;
            List<String> lore = new ArrayList<>(T.wrap(text.get(i), 22, "&f"));
            lore.add("");
            lore.add("&e좌클릭: 수정");
            lore.add("&e쉬프트+좌클릭: 이 앞에 한 장 끼워 넣기");
            lore.add("&c쉬프트+우클릭: 삭제");
            ItemStack it = T.item(Material.PAPER, "&7" + (i + 1) + "장", lore);
            it.setAmount(Math.min(64, i + 1));
            set(i, it, (p, c) -> {
                if (c == ClickType.SHIFT_RIGHT) {
                    text.remove(idx);
                    saveText();
                    refresh();
                } else if (c == ClickType.SHIFT_LEFT) {
                    ask(p, "&f끼워 넣을 대사를 입력하세요.", t -> {
                        text.add(idx, t);
                        saveText();
                    });
                } else {
                    ask(p, "&f대사를 입력하세요. &7(지금: " + T.plain(text.get(idx)) + ")", t -> {
                        text.set(idx, t);
                        saveText();
                    });
                }
            });
        }
        set(49, T.item(Material.LIME_DYE, "&a한 장 추가", List.of("&7클릭 후 채팅에 대사 입력", "&8줄바꿈: \\n  플레이어 이름: {player}")),
                (p, c) -> ask(p, "&f대사를 입력하세요.", t -> {
                    text.add(t);
                    saveText();
                }));
        set(53, T.item(Material.BOOK, "&7" + textTitle, List.of("&7한 칸 = 대화창 한 장", "&7클릭/스페이스로 다음 장")), null);
        Runnable b = back;
        set(45, T.item(Material.OAK_DOOR, "&7◀ 뒤로", List.of()), (p, c) -> Bukkit.getScheduler().runTask(plugin, b));
    }

    private void saveText() {
        if (npc != null) plugin.store().saveNpcs();
        else plugin.store().saveQuests();
    }

    // ------------------------------------------------------------------ 고르기

    private void renderPickNpc() {
        List<Npc> ns = new ArrayList<>(plugin.store().npcs().values());
        list(ns, n -> T.item(Material.PLAYER_HEAD, "&f" + n.name, List.of("&8ID: " + n.id, "&7몹: &f" + n.mob, "", "&e클릭: 고르기")),
                n -> (p, c) -> {
                    pick.accept(n.id);
                    Bukkit.getScheduler().runTask(plugin, back);
                });
        if (ns.isEmpty()) inventory.setItem(22, T.item(Material.BARRIER, "&cNPC 가 없어요", List.of("&7퀘스트 관리 → NPC 관리에서 먼저 만드세요")));
        Runnable b = back;
        set(45, T.item(Material.OAK_DOOR, "&7◀ 뒤로", List.of()), (p, c) -> Bukkit.getScheduler().runTask(plugin, b));
    }

    private void renderPickQuest() {
        List<Quest> qs = new ArrayList<>(plugin.store().quests().values());
        qs.removeIf(x -> quest != null && x.id.equals(quest.id));
        list(qs, x -> T.item(Material.BOOK, "&f" + x.name, List.of("&8ID: " + x.id, "", "&e클릭: 고르기")),
                x -> (p, c) -> {
                    pick.accept(x.id);
                    Bukkit.getScheduler().runTask(plugin, back);
                });
        Runnable b = back;
        set(45, T.item(Material.OAK_DOOR, "&7◀ 뒤로", List.of()), (p, c) -> Bukkit.getScheduler().runTask(plugin, b));
    }
}
