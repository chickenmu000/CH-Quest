package com.ch.quest.gui;

import com.ch.quest.CHQuest;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** 관리 GUI 클릭 처리 */
public final class AdminListener implements Listener {

    private final CHQuest plugin;

    public AdminListener(CHQuest plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof AdminGui gui)) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        boolean rewards = gui.page() == AdminGui.Page.REWARDS;
        int raw = e.getRawSlot();
        int topSize = e.getView().getTopInventory().getSize();

        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        if (raw >= topSize) {
            // 내 인벤토리: 집기·놓기는 되고, 쉬프트로 GUI 에 넣는 건 보상 화면만
            if (e.isShiftClick() && !rewards) e.setCancelled(true);
            return;
        }
        if (rewards && raw < AdminGui.REWARD_SLOTS) return; // 보상 아이템 칸은 자유롭게

        e.setCancelled(true);
        if (raw < 0) return;
        AdminGui.Action a = gui.action(raw);
        if (a == null) return;
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.35f, 1.2f);
        try {
            a.run(p, e.getClick());
        } catch (RuntimeException ex) {
            plugin.msg(p, "&c처리 중 오류: " + ex.getMessage());
            plugin.getLogger().warning("관리 GUI 오류: " + ex);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof AdminGui gui)) return;
        int topSize = e.getView().getTopInventory().getSize();
        boolean rewards = gui.page() == AdminGui.Page.REWARDS;
        for (int raw : e.getRawSlots()) {
            if (raw >= topSize) continue;
            if (rewards && raw < AdminGui.REWARD_SLOTS) continue;
            e.setCancelled(true);
            return;
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof AdminGui gui) gui.saveRewards();
    }
}
