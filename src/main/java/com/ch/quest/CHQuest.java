package com.ch.quest;

import com.ch.quest.gui.AdminGui;
import com.ch.quest.gui.AdminListener;
import com.ch.quest.gui.ChatInput;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class CHQuest extends JavaPlugin {

    private static CHQuest instance;

    private Hooks hooks;
    private Store store;
    private Dialogue dialogue;
    private QuestService quests;
    private QuestListener listener;
    private ChatInput chatInput;
    private String channel;

    public static CHQuest get() { return instance; }

    /** 다른 플러그인(CH-MOB 등)용: 이 몹이 퀘스트 NPC 인지 */
    public static boolean isNpc(Entity e) {
        CHQuest q = instance;
        return q != null && q.listener != null && q.listener.npcOf(e) != null;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        hooks = new Hooks();
        hooks.init();
        store = new Store(this);
        store.load();
        dialogue = new Dialogue(this);
        quests = new QuestService(this);
        listener = new QuestListener(this);
        chatInput = new ChatInput(this);

        getServer().getPluginManager().registerEvents(listener, this);
        getServer().getPluginManager().registerEvents(dialogue, this);
        getServer().getPluginManager().registerEvents(chatInput, this);
        getServer().getPluginManager().registerEvents(new AdminListener(this), this);

        channel = hooks.channel();
        if (channel != null) {
            getServer().getMessenger().registerIncomingPluginChannel(this, channel, dialogue);
            getServer().getMessenger().registerOutgoingPluginChannel(this, channel);
        }

        Commands cmd = new Commands(this);
        for (String c : new String[]{"퀘스트", "퀘스트관리", "퀘스트대화"}) {
            var pc = getCommand(c);
            if (pc != null) {
                pc.setExecutor(cmd);
                pc.setTabCompleter(cmd);
            }
        }
        for (Player p : getServer().getOnlinePlayers()) quests.data(p);
        getLogger().info("MythicMobs " + (hooks.hasMythic() ? "연결" : "없음")
                + ", Vault 경제 " + (hooks.hasEconomy() ? "연결" : "없음")
                + ", 클라 모드 채널 " + (channel == null ? "없음 (CH-RPGcore 필요)" : channel));
    }

    @Override
    public void onDisable() {
        if (quests != null) {
            for (Player p : getServer().getOnlinePlayers()) {
                dialogue.close(p);
                if (p.getOpenInventory().getTopInventory().getHolder() instanceof AdminGui) p.closeInventory();
            }
            quests.saveAll();
        }
        if (channel != null) {
            getServer().getMessenger().unregisterIncomingPluginChannel(this, channel);
            getServer().getMessenger().unregisterOutgoingPluginChannel(this, channel);
        }
        instance = null;
    }

    public Hooks hooks() { return hooks; }
    public Store store() { return store; }
    public Dialogue dialogue() { return dialogue; }
    public QuestService quests() { return quests; }
    public QuestListener listener() { return listener; }
    public ChatInput chat() { return chatInput; }

    public void msg(org.bukkit.command.CommandSender s, String text) {
        s.sendMessage(T.c("&6[퀘스트] &f" + text));
    }
}
