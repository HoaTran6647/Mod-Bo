package com.example.mimichat;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class MimiChatClient implements ClientModInitializer {
    private static final double RANGE = 24.0;
    private static final List<String> DIALOGUE_BANK = new ArrayList<>();

    @Override
    public void onInitializeClient() {
        // Tự động nạp toàn bộ 8000+ câu thoại từ gói Việt hóa khi vào thế giới
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> loadFromResourcePack(client));
        ClientSendMessageEvents.ALLOW_CHAT.register(MimiChatClient::onChat);
    }

    private static void loadFromResourcePack(MinecraftClient client) {
        DIALOGUE_BANK.clear();
        Set<String> uniqueLines = new LinkedHashSet<>();
        ResourceManager manager = client.getResourceManager();

        // 1. Quét toàn bộ 465 file .md trong assets/mcfriend/lines/
        Map<Identifier, Resource> mdFiles = manager.findResources("lines", id -> id.getNamespace().equals("mcfriend") && id.getPath().endsWith(".md"));
        for (Resource res : mdFiles.values()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String clean = line.replaceAll("^[-*>#\\d.]+\\s*", "").trim();
                    if (clean.length() >= 4 && !clean.startsWith("```") && !clean.startsWith("---")) {
                        uniqueLines.add(clean);
                    }
                }
            } catch (Exception ignored) {}
        }

        // 2. Quét thêm file assets/borya_colors/dialogue/vi_vn.json
        Optional<Resource> jsonRes = manager.getResource(Identifier.of("borya_colors", "dialogue/vi_vn.json"));
        jsonRes.ifPresent(res -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                JsonElement root = JsonParser.parseReader(reader);
                extractJsonStrings(root, uniqueLines);
            } catch (Exception ignored) {}
        });

        DIALOGUE_BANK.addAll(uniqueLines);
    }

    private static void extractJsonStrings(JsonElement el, Set<String> out) {
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String s = el.getAsString().trim();
            if (s.length() >= 4) out.add(s);
        } else if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) extractJsonStrings(item, out);
        } else if (el.isJsonObject()) {
            for (var entry : el.getAsJsonObject().entrySet()) extractJsonStrings(entry.getValue(), out);
        }
    }

    private static boolean onChat(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || message == null) return true;

        String trimmed = message.trim();
        if (trimmed.isEmpty()) return true;

        Optional<Entity> target = findAddressedCompanion(client, trimmed);
        if (target.isEmpty()) return true;

        if (DIALOGUE_BANK.isEmpty()) {
            loadFromResourcePack(client);
        }

        Entity buddy = target.get();
        String name = buddy.getCustomName() == null ? buddy.getName().getString() : buddy.getCustomName().getString();

        String answer = replyFromBank(trimmed, name);
        client.player.sendMessage(Text.literal("§d" + name + "§f: " + answer), false);
        return false;
    }

    private static Optional<Entity> findAddressedCompanion(MinecraftClient client, String message) {
        String normalized = normalize(message);
        Box area = client.player.getBoundingBox().expand(RANGE);
        return client.world.getOtherEntities(client.player, area, e -> e.isAlive() && e.getClass().getSimpleName().equals("BoryaEntity")).stream()
                .filter(Entity::hasCustomName)
                .filter(e -> {
                    String name = normalize(e.getCustomName().getString());
                    return !name.isBlank() && (normalized.equals(name)
                            || normalized.startsWith(name + " ")
                            || normalized.startsWith(name + ",")
                            || normalized.startsWith(name + "!"));
                })
                .min((a, b) -> Double.compare(a.squaredDistanceTo(client.player), b.squaredDistanceTo(client.player)));
    }

    private static String replyFromBank(String message, String name) {
        if (DIALOGUE_BANK.isEmpty()) {
            return "Bạn nhớ bật gói tài nguyên Việt hóa trong mục Resource Packs để mình đọc 8.120 câu thoại nhé!";
        }

        String text = normalize(message);
        String n = normalize(name);
        String rest = text.startsWith(n) ? text.substring(n.length()).replaceFirst("^[,!\\s]+", "").trim() : text;

        if (rest.isEmpty()) {
            return DIALOGUE_BANK.get(ThreadLocalRandom.current().nextInt(DIALOGUE_BANK.size()));
        }

        String[] keywords = rest.split("\\s+");
        List<String> bestMatches = new ArrayList<>();
        int maxScore = 0;

        for (String line : DIALOGUE_BANK) {
            String normLine = normalize(line);
            int score = 0;
            for (String kw : keywords) {
                if (kw.length() >= 2 && normLine.contains(kw)) {
                    score++;
                }
            }
            if (score > maxScore) {
                maxScore = score;
                bestMatches.clear();
                bestMatches.add(line);
            } else if (score == maxScore && score > 0) {
                bestMatches.add(line);
            }
        }

        if (!bestMatches.isEmpty()) {
            return bestMatches.get(ThreadLocalRandom.current().nextInt(bestMatches.size()));
        }
        return DIALOGUE_BANK.get(ThreadLocalRandom.current().nextInt(DIALOGUE_BANK.size()));
    }

    private static String normalize(String input) {
        String decomposed = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd').trim().replaceAll("\\s+", " ");
    }
}
