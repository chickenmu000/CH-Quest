package com.ch.quest;

import com.ch.quest.model.Npc;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** NPC 우클릭 · 몹 처치 · 접속/퇴장 */
public final class QuestListener implements Listener {

    private final CHQuest plugin;
    private final Map<UUID, Long> lastClick = new HashMap<>();
    /** 관리자: 다음에 우클릭하는 몹을 NPC 로 연결 */
    private record Link(Consumer<Entity> onPick, long until) {}
    private final Map<UUID, Link> linking = new HashMap<>();

    public QuestListener(CHQuest plugin) {
        this.plugin = plugin;
    }

    /** 30초 안에 우클릭한 몹을 onPick 으로 */
    public void startLink(Player p, Consumer<Entity> onPick) {
        linking.put(p.getUniqueId(), new Link(onPick, System.currentTimeMillis() + 30_000));
    }

    /** 이 몹이 NPC 면 그 NPC */
    public Npc npcOf(Entity e) {
        if (!(e instanceof LivingEntity) || e instanceof Player) return null;
        String mythic = plugin.hooks().mobType(e);
        String name = e.customName() == null ? "" : T.stripLevel(T.plain(e.customName()));
        return plugin.store().npcByMob(mythic, name);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Link link = linking.remove(p.getUniqueId());
        if (link != null && System.currentTimeMillis() < link.until()) {
            e.setCancelled(true);
            link.onPick().accept(e.getRightClicked());
            return;
        }
        Npc npc = npcOf(e.getRightClicked());
        if (npc == null) return;
        e.setCancelled(true);
        open(p, npc, e.getRightClicked());
    }

    private void open(Player p, Npc npc, Entity entity) {
        long now = System.currentTimeMillis();
        Long prev = lastClick.get(p.getUniqueId());
        if (prev != null && now - prev < 400) return;
        lastClick.put(p.getUniqueId(), now);
        if (plugin.dialogue().inDialogue(p)) return;
        plugin.quests().talk(p, npc, entity);
    }

    /** NPC 는 맞지 않아요. 맨손·무기로 때리면 말 걸기 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!plugin.getConfig().getBoolean("protect-npcs", true)) return;
        Npc npc = npcOf(e.getEntity());
        if (npc == null) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            open(p, npc, e.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null) return;
        plugin.quests().onKill(killer, e.getEntity());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.quests().data(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.quests().unload(e.getPlayer());
        lastClick.remove(e.getPlayer().getUniqueId());
        linking.remove(e.getPlayer().getUniqueId());
    }
}
