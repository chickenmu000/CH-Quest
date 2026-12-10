package com.ch.quest;

import com.ch.quest.gui.AdminGui;
import com.ch.quest.model.Quest;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * /퀘스트                       진행 중인 퀘스트 보기
 * /퀘스트 포기 <퀘스트ID>
 * /퀘스트관리                   관리 GUI
 * /퀘스트관리 리로드
 * /퀘스트관리 초기화 <닉네임> [퀘스트ID]
 * /퀘스트관리 완료 <닉네임> <퀘스트ID>     (테스트용: 목표 무시하고 완료 처리)
 * /퀘스트대화 <0~4>             (채팅 대화 선택지용, 직접 쓸 일 없어요)
 */
public final class Commands implements TabExecutor {

    private final CHQuest plugin;

    public Commands(CHQuest plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName()) {
            case "퀘스트대화" -> {
                if (sender instanceof Player p && args.length == 1) {
                    try {
                        plugin.dialogue().input(p, Integer.parseInt(args[0]));
                    } catch (NumberFormatException ignored) {
                    }
                }
                return true;
            }
            case "퀘스트관리" -> {
                return admin(sender, args);
            }
            default -> {
                return player(sender, args);
            }
        }
    }

    private boolean player(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) return true;
        PlayerData d = plugin.quests().data(p);
        if (args.length >= 2 && args[0].equals("포기")) {
            Quest q = plugin.store().quest(args[1]);
            if (q == null || !d.active.containsKey(q.id)) {
                plugin.msg(p, "&c진행 중인 퀘스트가 아니에요.");
                return true;
            }
            plugin.quests().abandon(p, q);
            return true;
        }
        if (d.active.isEmpty()) {
            plugin.msg(p, "&7진행 중인 퀘스트가 없어요.");
            return true;
        }
        p.sendMessage(T.c("&6━━━ 진행 중인 퀘스트 ━━━"));
        for (String id : d.active.keySet()) {
            Quest q = plugin.store().quest(id);
            if (q == null) continue;
            int[] pr = d.progress(id, q.objectives.size());
            boolean ready = plugin.quests().isComplete(p, q);
            p.sendMessage(T.c((ready ? "&a✔ " : "&e▶ ") + "&f" + q.name + " ")
                    .append(T.c("&8[포기]").clickEvent(ClickEvent.suggestCommand("/퀘스트 포기 " + q.id))
                            .hoverEvent(HoverEvent.showText(T.c("&c클릭하면 포기 명령어가 입력돼요")))));
            for (int i = 0; i < q.objectives.size(); i++) {
                Quest.Objective o = q.objectives.get(i);
                int cur = Math.min(plugin.quests().current(p, o, pr[i]), plugin.quests().need(o));
                int need = plugin.quests().need(o);
                p.sendMessage(T.c("   " + (cur >= need ? "&a" : "&7") + "- " + plugin.quests().label(o)
                        + " &f" + cur + "&7/&f" + need));
            }
        }
        return true;
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("chquest.admin")) {
            plugin.msg(sender, "&c권한이 없어요.");
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player p) new AdminGui(plugin, AdminGui.Page.MAIN, null, null).open(p);
            return true;
        }
        switch (args[0]) {
            case "리로드" -> {
                plugin.reloadConfig();
                plugin.store().load();
                plugin.msg(sender, "다시 불러왔어요.");
            }
            case "초기화" -> {
                if (args.length < 2) {
                    plugin.msg(sender, "/퀘스트관리 초기화 <닉네임> [퀘스트ID]");
                    return true;
                }
                OfflinePlayer op = Bukkit.getOfflinePlayer(args[1]);
                PlayerData d = plugin.quests().data(op.getUniqueId());
                if (args.length >= 3) {
                    d.active.remove(args[2]);
                    d.done.remove(args[2]);
                } else {
                    d.active.clear();
                    d.done.clear();
                }
                d.readyNotified.clear();
                plugin.quests().save(op.getUniqueId(), d);
                if (op.getPlayer() != null) plugin.quests().resendTracker(op.getPlayer());
                plugin.msg(sender, args[1] + " 의 퀘스트 기록을 지웠어요.");
            }
            case "완료" -> {
                if (args.length < 3) {
                    plugin.msg(sender, "/퀘스트관리 완료 <닉네임> <퀘스트ID>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                Quest q = plugin.store().quest(args[2]);
                if (t == null || q == null) {
                    plugin.msg(sender, "&c접속 중인 플레이어와 퀘스트 ID 를 확인해 주세요.");
                    return true;
                }
                PlayerData d = plugin.quests().data(t);
                d.active.remove(q.id);
                d.done.merge(q.id, 1, Integer::sum);
                d.dirty = true;
                plugin.quests().resendTracker(t);
                plugin.msg(sender, t.getName() + " 의 '" + T.plain(q.name) + "' 를 완료 처리했어요. (보상 없음)");
            }
            default -> plugin.msg(sender, "/퀘스트관리 [리로드|초기화|완료]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equals("퀘스트")) {
            if (args.length == 1) out.add("포기");
            else if (args.length == 2 && sender instanceof Player p) out.addAll(plugin.quests().data(p).active.keySet());
        } else if (command.getName().equals("퀘스트관리") && sender.hasPermission("chquest.admin")) {
            if (args.length == 1) out.addAll(List.of("리로드", "초기화", "완료"));
            else if (args.length == 2) Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
            else if (args.length == 3) out.addAll(plugin.store().quests().keySet());
        }
        String last = args.length == 0 ? "" : args[args.length - 1];
        out.removeIf(s -> !s.startsWith(last));
        return out;
    }
}
