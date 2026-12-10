package com.ch.quest;

import com.ch.rpgcore.CHRPGCore;
import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.Optional;

/** MythicMobs · Vault · CH-RPGcore(클라 모드 통신) 연결. 없으면 조용히 빠져요. */
public final class Hooks {

    private boolean mythic;
    private boolean rpg;
    private Object economy;

    public void init() {
        mythic = Bukkit.getPluginManager().isPluginEnabled("MythicMobs");
        rpg = Bukkit.getPluginManager().isPluginEnabled("CH-RPGcore");
        if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            try {
                economy = Vault.get();
            } catch (Throwable t) {
                economy = null;
            }
        }
    }

    public boolean hasMythic() { return mythic; }
    public boolean hasEconomy() { return economy != null; }

    /** MythicMobs 몹 내부 이름 (아니면 null) */
    public String mobType(Entity e) {
        if (!mythic) return null;
        try {
            return Mythic.type(e);
        } catch (Throwable t) {
            return null;
        }
    }

    public void deposit(Player p, double amount) {
        if (economy == null || amount <= 0) return;
        try {
            Vault.deposit(economy, p, amount);
        } catch (Throwable ignored) {
        }
    }

    public boolean modded(Player p) {
        if (!rpg) return false;
        try {
            return Rpg.modded(p);
        } catch (Throwable t) {
            return false;
        }
    }

    public void send(Player p, String msg) {
        if (!rpg) return;
        try {
            Rpg.send(p, msg);
        } catch (Throwable ignored) {
        }
    }

    public String channel() {
        if (!rpg) return null;
        try {
            return Rpg.channel();
        } catch (Throwable t) {
            return null;
        }
    }

    private static final class Mythic {
        static String type(Entity e) {
            Optional<ActiveMob> am = MythicBukkit.inst().getMobManager().getActiveMob(e.getUniqueId());
            return am.map(ActiveMob::getMobType).orElse(null);
        }
    }

    private static final class Vault {
        static Object get() {
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            return rsp == null ? null : rsp.getProvider();
        }

        static void deposit(Object eco, Player p, double amount) {
            ((Economy) eco).depositPlayer(p, amount);
        }
    }

    private static final class Rpg {
        static boolean modded(Player p) {
            CHRPGCore c = CHRPGCore.get();
            return c != null && c.clientChannel().isModded(p);
        }

        static void send(Player p, String msg) {
            CHRPGCore c = CHRPGCore.get();
            if (c != null) c.clientChannel().send(p, msg);
        }

        static String channel() {
            CHRPGCore c = CHRPGCore.get();
            return c == null ? null : c.channelName();
        }
    }
}
