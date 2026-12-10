package com.ch.quest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 글자 도구 */
public final class T {

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.builder()
            .character('&').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.builder()
            .character('§').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private static final Pattern LV = Pattern.compile("^\\s*\\[\\s*lv\\.?\\s*\\d+\\s*\\]\\s*", Pattern.CASE_INSENSITIVE);

    private T() {}

    /** &색코드 -> Component (기울임 없음) */
    public static Component c(String text) {
        return AMP.deserialize(text == null ? "" : text).decoration(TextDecoration.ITALIC, false);
    }

    /** &색코드 -> §색코드 문자열 (클라 모드로 보낼 때) */
    public static String legacy(String text) {
        return SECTION.serialize(AMP.deserialize(text == null ? "" : text));
    }

    /** 색코드 뺀 글자 */
    public static String plain(String text) {
        return PlainTextComponentSerializer.plainText().serialize(AMP.deserialize(text == null ? "" : text.replace('§', '&')));
    }

    public static String plain(Component c) {
        return c == null ? "" : PlainTextComponentSerializer.plainText().serialize(c);
    }

    /** 몹 이름 앞의 [Lv.10] 떼기 */
    public static String stripLevel(String plainName) {
        return plainName == null ? "" : LV.matcher(plainName).replaceFirst("");
    }

    public static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(c(s));
        meta.lore(l);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    public static String itemName(ItemStack it) {
        if (it == null) return "?";
        ItemMeta meta = it.getItemMeta();
        if (meta != null && meta.hasDisplayName()) return plain(meta.displayName());
        return it.getType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    public static String money(double v) {
        if (v == Math.rint(v)) return String.format("%,d", (long) v);
        return String.format("%,.2f", v);
    }

    /** 긴 글을 lore 용으로 자르기 */
    public static List<String> wrap(String text, int width, String color) {
        List<String> out = new ArrayList<>();
        String s = plain(text);
        while (s.length() > width) {
            out.add(color + s.substring(0, width));
            s = s.substring(width);
        }
        out.add(color + s);
        return out;
    }
}
