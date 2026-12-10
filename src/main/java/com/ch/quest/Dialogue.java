package com.ch.quest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * NPC 대화창.
 *
 * 모드 사용자: 화면 아래 대화창 (CH-RPGcore 클라 모드 1.12.0 이상)
 *   서버 -> 클라  dlg|<이름>|<대사>|<선택지1>|<선택지2>|...     (선택지 없으면 클릭/스페이스로 다음)
 *                 dlg_close
 *   클라 -> 서버  dlg_next / dlg_choice|<1~4> / dlg_close
 *
 * 모드 없는 사람: 채팅에 대사 + 누를 수 있는 [1] [2] 선택지 (/퀘스트대화 번호)
 */
public final class Dialogue implements Listener, PluginMessageListener {

    public record Choice(String label, Runnable action) {}

    public static final class Step {
        final String text;
        List<Choice> choices;
        int offset; // 선택지가 4개 넘을 때 보이는 시작 위치

        public Step(String text, List<Choice> choices) {
            this.text = text;
            this.choices = choices == null ? List.of() : choices;
        }
    }

    private static final class Session {
        String speaker;
        Entity npc;
        final Deque<Step> steps = new ArrayDeque<>();
        Step current;
        long lastInput;
    }

    private final CHQuest plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    public Dialogue(CHQuest plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::checkDistance, 10L, 10L);
    }

    public boolean inDialogue(Player p) {
        return sessions.containsKey(p.getUniqueId());
    }

    /** 대사 여러 장 -> Step 목록. 마지막 장에 choices. */
    public static List<Step> pages(List<String> pages, String fallback, List<Choice> lastChoices) {
        List<String> list = new ArrayList<>();
        for (String s : pages) if (s != null && !s.isBlank()) list.add(s);
        if (list.isEmpty()) list.add(fallback);
        List<Step> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            out.add(new Step(list.get(i), i == list.size() - 1 ? lastChoices : null));
        }
        return out;
    }

    /** 새 대화 시작 */
    public void open(Player p, String speaker, Entity npc, List<Step> steps) {
        Session s = new Session();
        s.speaker = speaker;
        s.npc = npc;
        s.steps.addAll(steps);
        sessions.put(p.getUniqueId(), s);
        advance(p, s);
    }

    /** 지금 대화의 남은 내용을 바꾸기 (선택지 고른 뒤 이어서) */
    public void continueWith(Player p, List<Step> steps) {
        Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        s.steps.clear();
        s.steps.addAll(steps);
        advance(p, s);
    }

    public void close(Player p) {
        if (sessions.remove(p.getUniqueId()) != null) plugin.hooks().send(p, "dlg_close");
    }

    private void advance(Player p, Session s) {
        s.current = s.steps.poll();
        if (s.current == null) {
            close(p);
            return;
        }
        show(p, s);
    }

    private List<Choice> visible(Player p, Session s) {
        Step st = s.current;
        List<Choice> all = st.choices;
        if (all.size() <= 4) return all;
        List<Choice> out = new ArrayList<>();
        int end = Math.min(all.size(), st.offset + 3);
        for (int i = st.offset; i < end; i++) out.add(all.get(i));
        out.add(new Choice("&7다른 선택지 ▶", () -> {
            st.offset = end >= all.size() ? 0 : end;
            keep();
            show(p, s);
        }));
        return out;
    }

    private boolean keep;

    /** 선택지 행동 안에서 부르면 "다음 장으로 넘기지 않기" */
    public void keep() {
        keep = true;
    }

    private void show(Player p, Session s) {
        if (p == null) return;
        Step st = s.current;
        String text = st.text.replace("{player}", p.getName());
        List<Choice> ch = visible(p, s);
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.25f, 1.6f);
        if (plugin.hooks().modded(p)) {
            StringBuilder sb = new StringBuilder("dlg|").append(clean(T.legacy(s.speaker))).append('|')
                    .append(clean(T.legacy(text).replace("\\n", "\n")));
            for (Choice c : ch) sb.append('|').append(clean(T.legacy(c.label())));
            plugin.hooks().send(p, sb.toString());
            return;
        }
        // 채팅 대화
        p.sendMessage(Component.empty());
        p.sendMessage(T.c("&6" + T.plain(s.speaker)));
        for (String line : text.split("\\\\n")) p.sendMessage(T.c("&f" + line));
        if (ch.isEmpty()) {
            p.sendMessage(T.c("&7[▶ 다음]").clickEvent(ClickEvent.runCommand("/퀘스트대화 0"))
                    .hoverEvent(HoverEvent.showText(T.c("&7클릭해서 다음 대사"))));
        } else {
            Component line = Component.empty();
            for (int i = 0; i < ch.size(); i++) {
                line = line.append(T.c("&e[" + (i + 1) + "] &f").append(T.c(ch.get(i).label())).append(T.c("   "))
                        .clickEvent(ClickEvent.runCommand("/퀘스트대화 " + (i + 1))));
            }
            p.sendMessage(line);
        }
    }

    private static String clean(String s) {
        return s.replace('|', '¦');
    }

    /** 0 = 다음, 1~4 = 선택지 */
    public void input(Player p, int choice) {
        Session s = sessions.get(p.getUniqueId());
        if (s == null || s.current == null) return;
        long now = System.currentTimeMillis();
        if (now - s.lastInput < 120) return;
        s.lastInput = now;
        List<Choice> ch = visible(p, s);
        if (choice <= 0) {
            if (!ch.isEmpty()) return; // 선택지가 있으면 골라야 넘어가요
            advance(p, s);
            return;
        }
        if (choice > ch.size()) return;
        Choice c = ch.get(choice - 1);
        Step before = s.current;
        keep = false;
        c.action().run();
        boolean stay = keep;
        keep = false;
        // 행동이 대화를 이어가지도, 닫지도 않았으면 다음 장으로
        if (!stay && sessions.get(p.getUniqueId()) == s && s.current == before) advance(p, s);
    }

    private void checkDistance() {
        if (sessions.isEmpty()) return;
        for (UUID id : new ArrayList<>(sessions.keySet())) {
            Player p = Bukkit.getPlayer(id);
            Session s = sessions.get(id);
            if (p == null) {
                sessions.remove(id);
                continue;
            }
            if (s.npc == null) continue;
            if (!s.npc.isValid() || s.npc.getWorld() != p.getWorld()
                    || s.npc.getLocation().distanceSquared(p.getLocation()) > 64) close(p);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        sessions.remove(e.getPlayer().getUniqueId());
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        String text = decode(message);
        if (text == null || !text.startsWith("dlg")) return;
        Runnable r = () -> {
            if (!player.isOnline()) return;
            if (text.equals("dlg_next")) input(player, 0);
            else if (text.equals("dlg_close")) sessions.remove(player.getUniqueId());
            else if (text.startsWith("dlg_choice|")) {
                try {
                    input(player, Integer.parseInt(text.substring(11)));
                } catch (NumberFormatException ignored) {
                }
            }
        };
        if (Bukkit.isPrimaryThread()) r.run();
        else Bukkit.getScheduler().runTask(plugin, r);
    }

    static String decode(byte[] bytes) {
        int pos = 0, len = 0, shift = 0;
        while (true) {
            if (pos >= bytes.length || shift > 28) return null;
            int b = bytes[pos++] & 0xFF;
            len |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        if (len < 0 || len > 256 || pos + len > bytes.length) return null;
        return new String(bytes, pos, len, StandardCharsets.UTF_8);
    }
}
