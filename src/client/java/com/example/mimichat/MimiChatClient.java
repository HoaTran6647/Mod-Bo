package com.example.mimichat;

import net.donila.friend.entity.BoryaEntity;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.entity.Entity;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.client.MinecraftClient;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;

public final class MimiChatClient implements ClientModInitializer {
    private static final double RANGE = 24.0;

    @Override
    public void onInitializeClient() {
        ClientSendMessageEvents.ALLOW_CHAT.register(MimiChatClient::onChat);
    }

    // Return false to prevent the addressed message from being sent to the server.
    private static boolean onChat(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || message == null) return true;

        String trimmed = message.trim();
        if (trimmed.isEmpty()) return true;

        Optional<BoryaEntity> target = findAddressedCompanion(client, trimmed);
        if (target.isEmpty()) return true;

        BoryaEntity buddy = target.get();
        String name = buddy.getCustomName() == null ? buddy.getName().getString() : buddy.getCustomName().getString();
        String answer = replyFor(trimmed, name);
        client.player.sendMessage(Text.literal("§d" + name + "§f: " + answer), false);
        return false;
    }

    private static Optional<BoryaEntity> findAddressedCompanion(MinecraftClient client, String message) {
        String normalized = normalize(message);
        Box area = client.player.getBoundingBox().expand(RANGE);
        return client.world.getEntitiesByClass(BoryaEntity.class, area, Entity::isAlive).stream()
                .filter(e -> e.hasCustomName())
                .filter(e -> {
                    String name = normalize(e.getCustomName().getString());
                    return !name.isBlank() && (normalized.equals(name)
                            || normalized.startsWith(name + " ")
                            || normalized.startsWith(name + ",")
                            || normalized.startsWith(name + "!"));
                })
                .min((a, b) -> Double.compare(a.squaredDistanceTo(client.player), b.squaredDistanceTo(client.player)));
    }

    private static String replyFor(String message, String name) {
        String text = normalize(message);
        String n = normalize(name);
        String rest = text.startsWith(n) ? text.substring(n.length()).trim() : text;

        if (containsAny(rest, "oi", "alo", "hey", "chao", "xin chao")) return "Có gì không bạn?";
        if (containsAny(rest, "khoe khong", "khoe ko", "the nao", "on khong")) return "Mình khỏe lắm! Cảm ơn bạn đã hỏi nha.";
        if (containsAny(rest, "dang lam gi", "lam gi do", "dang lam gi vay")) return "Mình đang ở đây chơi với bạn nè!";
        if (containsAny(rest, "di theo", "theo minh", "di cung")) return "Được thôi! Mình đi cùng bạn đây.";
        if (containsAny(rest, "cam on", "thanks")) return "Không có gì đâu!";
        if (containsAny(rest, "tam biet", "bye", "hen gap lai")) return "Tạm biệt nhé, hẹn gặp lại!";
        if (containsAny(rest, "yeu", "quy ban", "thich ban")) return "Mình cũng quý bạn!";
        if (rest.endsWith("?") || containsAny(rest, "khong", "sao", "gi vay")) return "Ừm... bạn kể thêm cho mình nghe đi!";
        return "Mình nghe đây! Bạn muốn nói gì với mình nè?";
    }

    private static boolean containsAny(String text, String... words) {
        for (String word : words) if (text.contains(word)) return true;
        return false;
    }

    private static String normalize(String input) {
        String decomposed = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd').trim().replaceAll("\\s+", " ");
    }
}
