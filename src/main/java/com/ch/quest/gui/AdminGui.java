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
 * NPC        NPC 편집: 이름 · 몹 연결 · 기본 대사
 * QUEST      퀘스트 편집: 이름 · NPC · 시작 대사 · 완료 대사 · 목표 · 보상 · 조건
 * OBJECTIVES 목표: 몬스터 처치 / 아이템 가져오기
 * REWARDS    보상: 아이템(위 두 줄에 직접 넣기) · 골드 · 경험치 · 명령어
 * COMMANDS   보상 명령어
 * TEXT       대사 편집 (한 칸 = 한 장)
 * PICK_NPC / PICK_QUEST  고르기
 */
public final class AdminGui implements InventoryHolder {

    public enum Page { MAIN, NPCS, NPC, QUEST, OBJECTIVES, REWARDS, COMMANDS, TEXT, PICK_NPC, PICK_QUEST }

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
                "&f1. &7새 퀘스트 → 이름 입력",
                "&f2. &7NPC 칸 우클릭 → MythicMobs 몹 우클릭 (NPC 자동 등록)",
                "&f3. &7시작 대사 · 목표 · 보상 · 완료 대사",
                "&f4. &7플레이어가 NPC 우클릭 → 대사 → [수락] [거절]",
                "",
                "&7대사는 &f|&7 로 장을 나눠 한 번에 입력해요.",
                "&7줄바꿈: &f\\n  &7플레이어 이름: &f{player}",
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
                "&7기본 대사: &f" + n.greeting.size() + "장",
                "", "&e클릭: 편집")), n -> (p, c) -> go(p, new AdminGui(plugin, Page.NPC, null, n)));
        set(46, T.item(Material.VILLAGER_SPAWN_EGG, "&a새 NPC", List.of("&7클릭 후 채팅에 NPC 이름 입력", "&8(대화창에 나오는 이름, & 색코드 가능)")),
                (p, c) -> ask(p, "&f새 NPC 이름을 입력하세요. &7(예: &6리나&7)", text -> {
                    String id = uniqueId(Store.safeId(T.plain(text)), plugin.store().npcs().keySet());
                    if (id == null) return;
                    Npc n = new Npc(id);
                    n.name = text;
                    plugin.store().npcs().put(id, n);
                    plugin.store().saveNpcs();
                    plugin.msg(p, "NPC 를 만들었어요. &eNPC 로 쓸 몹을 우클릭하세요. &7(30초)");
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        p.closeInventory();
                        plugin.listener().startLink(p, ent -> linkMob(p, n, ent));
                    });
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
        textButton(14, "&e기본 대사", "&8줄 퀘스트가 없을 때 하는 말", n.greeting, T.plain(n.name) + " 기본 대사",
                null, n, p -> new AdminGui(plugin, Page.NPC, null, n).open(p));
        List<String> qlore = new ArrayList<>();
        for (Quest q : plugin.store().quests().values()) {
            if (q.npc.equals(n.id)) qlore.add("&6퀘스트 &f" + T.plain(q.name));
        }
        if (qlore.isEmpty()) qlore.add("&7없음");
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

    // ------------------------------------------------------------------ 퀘스트

    private void renderQuest() {
        Quest q = quest;
        set(10, T.item(Material.NAME_TAG, "&e이름 &f" + q.name, List.of("&8ID: " + q.id, "", "&e클릭: 바꾸기")),
                (p, c) -> ask(p, "&f새 퀘스트 이름을 입력하세요.", text -> {
                    q.name = text;
                    saveQ();
                }));
        Npc giver = plugin.store().npc(q.npc);
        set(12, T.item(Material.VILLAGER_SPAWN_EGG, "&eNPC &f" + (giver == null ? "&c없음" : T.plain(giver.name)), List.of(
                        "&7퀘스트를 주고, 완료도 이 NPC 에게 해요.",
                        "",
                        "&e좌클릭: 등록된 NPC 에서 고르기",
                        "&e우클릭: 몹을 직접 우클릭해서 연결 &8(NPC 자동 등록)")),
                (p, c) -> {
                    if (c.isRightClick()) {
                        p.closeInventory();
                        plugin.msg(p, "&e퀘스트를 줄 몹을 우클릭하세요. &7(30초)");
                        plugin.listener().startLink(p, ent -> {
                            Npc n = npcFromMob(p, ent);
                            if (n == null) return;
                            q.npc = n.id;
                            saveQ();
                            plugin.msg(p, "&aNPC 연결: &f" + T.plain(n.name));
                            back(p);
                        });
                        return;
                    }
                    go(p, pick(plugin, Page.PICK_NPC, q, null, id -> {
                        q.npc = id;
                        saveQ();
                    }, () -> back(p)));
                });
        textButton(14, "&6시작 대사", "&8마지막 장에 [수락한다] [거절한다]", q.startTalk, "시작 대사", q, null, this::back);
        textButton(16, "&a완료 대사", "&8마지막 장에 [보상 받기]", q.completeTalk, "완료 대사", q, null, this::back);

        List<String> olore = new ArrayList<>();
        for (Quest.Objective o : q.objectives) olore.add("&7- &f" + plugin.quests().label(o) + " &7x" + plugin.quests().need(o));
        if (olore.isEmpty()) olore.add("&c목표가 없어요");
        olore.add("");
        olore.add("&e클릭: 편집");
        set(29, T.item(Material.TARGET, "&b목표 &f" + q.objectives.size() + "개", olore),
                (p, c) -> go(p, new AdminGui(plugin, Page.OBJECTIVES, q, null)));
        set(31, T.item(Material.CHEST, "&6보상", rewardLore(q)),
                (p, c) -> go(p, new AdminGui(plugin, Page.REWARDS, q, null)));

        Quest req = plugin.store().quest(q.requires);
        List<String> cond = new ArrayList<>();
        cond.add("&7레벨: &f" + (q.level <= 0 ? "제한 없음" : q.level + " 이상"));
        cond.add("&7선행 퀘스트: &f" + (req == null ? "없음" : T.plain(req.name)));
        cond.add("&7반복: " + (q.repeatable ? "&a가능" : "&7한 번만"));
        cond.add("");
        cond.add("&e좌클릭: 레벨 입력 (0 = 없음)");
        cond.add("&e우클릭: 선행 퀘스트 고르기");
        cond.add("&e쉬프트+좌클릭: 반복 켜기/끄기");
        cond.add("&e쉬프트+우클릭: 선행 퀘스트 없애기");
        set(33, T.item(Material.COMPARATOR, "&d조건", cond), (p, c) -> {
            if (c == ClickType.SHIFT_LEFT) {
                q.repeatable = !q.repeatable;
                saveQ();
                refresh();
            } else if (c == ClickType.SHIFT_RIGHT) {
                q.requires = "";
                saveQ();
                refresh();
            } else if (c.isRightClick()) {
                go(p, pick(plugin, Page.PICK_QUEST, q, null, id -> {
                    q.requires = id.equals(q.id) ? "" : id;
                    saveQ();
                }, () -> back(p)));
            } else {
                ask(p, "&f레벨을 입력하세요. &7(0 = 없음)", text -> {
                    q.level = Math.max(0, Integer.parseInt(text.trim()));
                    saveQ();
                });
            }
        });

        set(53, T.item(Material.BARRIER, "&c퀘스트 삭제", List.of("&7쉬프트+우클릭으로 삭제", "&8진행 중인 플레이어는 목록에서 사라져요")), (p, c) -> {
            if (c != ClickType.SHIFT_RIGHT) return;
            plugin.store().quests().remove(q.id);
            plugin.store().saveQuests();
            plugin.msg(p, "퀘스트를 지웠어요.");
            toMain(p).run();
        });
        backButton(() -> {});
        actions.put(45, (p, c) -> toMain(p).run());
    }

    /**
     * 대사 버튼: 좌클릭 = 채팅으로 한 번에 (| 로 장 나누기), 우클릭 = 한 장씩 편집
     */
    private void textButton(int slot, String title, String hint, List<String> pages, String editorTitle,
                            Quest q, Npc n, java.util.function.Consumer<Player> back) {
        List<String> lore = new ArrayList<>();
        if (pages.isEmpty()) lore.add("&7(비어 있음)");
        for (int i = 0; i < Math.min(5, pages.size()); i++) {
            String t = T.plain(pages.get(i));
            lore.add("&7" + (i + 1) + ". &f" + (t.length() > 24 ? t.substring(0, 24) + "…" : t));
        }
        if (pages.size() > 5) lore.add("&7…");
        lore.add(hint);
        lore.add("");
        lore.add("&e좌클릭: 채팅으로 한 번에 쓰기 &8(| 로 장 나누기)");
        lore.add("&e우클릭: 한 장씩 고치기");
        set(slot, T.item(Material.WRITABLE_BOOK, title + " &f" + pages.size() + "장", lore), (p, c) -> {
            if (c.isRightClick()) {
                go(p, text(plugin, editorTitle, pages, q, n, () -> back.accept(p)));
                return;
            }
            ask(p, "&f대사를 입력하세요. &7장 나누기: &f| &7(예: 안녕하세요 | 부탁이 있어요)", t -> {
                pages.clear();
                for (String part : t.split("\\|")) if (!part.isBlank()) pages.add(part.trim());
                if (n != null) plugin.store().saveNpcs();
                else plugin.store().saveQuests();
            });
        });
    }

    /** 우클릭한 몹 -> 이미 있는 NPC, 없으면 새로 등록 */
    private Npc npcFromMob(Player p, Entity ent) {
        if (ent == null) return null;
        String mythic = plugin.hooks().mobType(ent);
        String plainName = ent.customName() == null ? "" : T.stripLevel(T.plain(ent.customName()));
        Npc found = plugin.store().npcByMob(mythic, plainName);
        if (found != null) return found;
        String mob = mythic != null ? mythic : plainName;
        if (mob == null || mob.isEmpty()) {
            plugin.msg(p, "&cMythicMobs 몹이나 이름 있는 몹이 아니에요.");
            return null;
        }
        String display = !plainName.isEmpty() ? plainName : mob;
        String id = uniqueId(Store.safeId(display), plugin.store().npcs().keySet());
        Npc n = new Npc(id);
        n.name = "&f" + display;
        n.mob = mob;
        plugin.store().npcs().put(id, n);
        plugin.store().saveNpcs();
        plugin.msg(p, "&7새 NPC 로 등록했어요: &f" + display + " &8(이름은 NPC 관리에서 바꿀 수 있어요)");
        return n;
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



    // ------------------------------------------------------------------ 목표

    private void renderObjectives() {
        Quest q = quest;
        for (int i = 0; i < Math.min(36, q.objectives.size()); i++) {
            Quest.Objective o = q.objectives.get(i);
            int idx = i;
            List<String> lore = new ArrayList<>();
            ItemStack icon = new ItemStack(Material.IRON_SWORD);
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
        set(40, T.item(Material.EXPERIENCE_BOTTLE, "&a경험치 &f" + q.exp, List.of("&7CH-Play 있으면 개척 경험치, 없으면 바닐라 경험치", "", "&e클릭: 입력")),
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
