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
    private static final Map<String, List<String>> TOPIC_BANK = new HashMap<>();
    private static final List<String> ALL_DIALOGUES = new ArrayList<>();
    private static final Set<String> STOP_WORDS = Set.of(
            "di", "khong", "ko", "ban", "toi", "minh", "cau", "oi", "nay", "nha", "nhe", "ve", "cho", "la", "co", "gi", "sao", "the", "vay", "duoc", "roi", "qua", "lam"
    );

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> loadFromResourcePack(client));
        ClientSendMessageEvents.ALLOW_CHAT.register(MimiChatClient::onChat);
    }

    private static void loadFromResourcePack(MinecraftClient client) {
        TOPIC_BANK.clear();
        ALL_DIALOGUES.clear();
        Set<String> uniqueAll = new LinkedHashSet<>();
        ResourceManager manager = client.getResourceManager();

        Map<Identifier, Resource> mdFiles = manager.findResources("lines", id -> id.getNamespace().equals("mcfriend") && id.getPath().endsWith(".md"));
        for (Map.Entry<Identifier, Resource> entry : mdFiles.entrySet()) {
            String path = entry.getKey().getPath();
            String fileName = path.substring(path.lastIndexOf('/') + 1, path.length() - 3);
            List<String> fileLines = TOPIC_BANK.computeIfAbsent(fileName, k -> new ArrayList<>());

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(entry.getValue().getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String clean = cleanDialogueLine(line);
                    if (clean.length() >= 4) {
                        fileLines.add(clean);
                        uniqueAll.add(clean);
                    }
                }
            } catch (Exception ignored) {}
        }

        Optional<Resource> jsonRes = manager.getResource(Identifier.of("borya_colors", "dialogue/vi_vn.json"));
        jsonRes.ifPresent(res -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                JsonElement root = JsonParser.parseReader(reader);
                List<String> jsonLines = TOPIC_BANK.computeIfAbsent("borya_general", k -> new ArrayList<>());
                extractJsonStrings(root, jsonLines, uniqueAll);
            } catch (Exception ignored) {}
        });

        ALL_DIALOGUES.addAll(uniqueAll);
    }

    private static String cleanDialogueLine(String raw) {
        String s = raw.replaceAll("^[-*>#\\d.]+\\s*", "")
                      .replaceAll("\\[[^\\]]*\\]", "")
                      .replaceAll("<[^>]*>", "")
                      .replaceAll("\\s+", " ")
                      .trim();
        if (s.startsWith("```") || s.startsWith("---") || s.matches(".*[а-яА-ЯёЁ]+.*")) {
            return "";
        }
        return s;
    }

    private static void extractJsonStrings(JsonElement el, List<String> topicList, Set<String> uniqueAll) {
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String clean = cleanDialogueLine(el.getAsString());
            if (clean.length() >= 4) {
                topicList.add(clean);
                uniqueAll.add(clean);
            }
        } else if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) extractJsonStrings(item, topicList, uniqueAll);
        } else if (el.isJsonObject()) {
            for (var entry : el.getAsJsonObject().entrySet()) extractJsonStrings(entry.getValue(), topicList, uniqueAll);
        }
    }

    private static boolean onChat(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || message == null) return true;

        String trimmed = message.trim();
        if (trimmed.isEmpty()) return true;

        Optional<Entity> target = findAddressedCompanion(client, trimmed);
        if (target.isEmpty()) return true;

        if (ALL_DIALOGUES.isEmpty()) {
            loadFromResourcePack(client);
        }

        Entity buddy = target.get();
        String name = buddy.getCustomName() == null ? buddy.getName().getString() : buddy.getCustomName().getString();

        String answer = replySmart(trimmed, name);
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

    private static String replySmart(String message, String name) {
        if (ALL_DIALOGUES.isEmpty()) {
            return "Bạn nhớ bật gói Việt hóa trong Resource Packs nhé!";
        }

        String text = normalize(message);
        String n = normalize(name);
        String rest = text.startsWith(n) ? text.substring(n.length()).replaceFirst("^[,!\\s]+", "").trim() : text;

        if (rest.isEmpty()) {
            return pickRandom(getByPrefix("first_meet", "morning", "stare", "thought"));
        }

        if (hasAny(rest, "cau ca", "can cau", "bat ca", "con ca", "ca")) return pickRandom(getByPrefix("fish", "gift_rod", "cod", "salmon"));
        if (hasAny(rest, "dao go", "chat cay", "lay go", "rung", "cay")) return pickRandom(getByPrefix("wood_", "tools_axe", "sapling"));
        if (hasAny(rest, "dao mo", "hang dong", "kim cuong", "sat", "vang", "than", "cuoc", "quang")) return pickRandom(getByPrefix("mine_", "iron_", "stone_", "gift_pickaxe"));
        if (hasAny(rest, "danh quai", "chien dau", "quai vat", "creeper", "kiem", "giap", "zombie", "xuong")) return pickRandom(getByPrefix("fight_", "foe_"));
        if (hasAny(rest, "doi", "an", "thit", "banh", "thuc an", "bung")) return pickRandom(getByPrefix("hunger_"));
        if (hasAny(rest, "ngu", "giuong", "toi", "dem", "met", "buon ngu")) return pickRandom(getByPrefix("sleep_", "bed_", "goodnight", "tired"));
        if (hasAny(rest, "mua", "sam", "set", "tuyet", "thoi tiet", "lanh")) return pickRandom(getByPrefix("rain_", "lightning", "snow"));
        if (hasAny(rest, "nha", "ve nha", "xay nha", "cua")) return pickRandom(getByPrefix("home_", "go_home"));
        if (hasAny(rest, "di theo", "theo minh", "di cung", "di choi", "kham pha")) return pickRandom(getByPrefix("follow_", "grove_go", "mine_ask_yes"));
        if (hasAny(rest, "chao", "hello", "hi", "khoe")) return pickRandom(getByPrefix("first_meet", "morning", "borya_general"));
        if (hasAny(rest, "hoa", "tang hoa", "dep")) return pickRandom(getByPrefix("flower_"));
        if (hasAny(rest, "meo", "cho", "soi", "ngua", "cuu", "bo", "ga", "lon", "cao", "ong")) return pickRandom(getByPrefix("cat", "wolf", "horse", "sheep", "cow", "chicken", "pig", "fox", "bee"));

        String[] words = rest.split("\\s+");
        List<String> matches = new ArrayList<>();
        int maxScore = 0;

        for (String line : ALL_DIALOGUES) {
            String normLine = normalize(line);
            int score = 0;
            for (String w : words) {
                if (w.length() >= 2 && !STOP_WORDS.contains(w) && normLine.contains(w)) {
                    score++;
                }
            }
            if (score > maxScore) {
                maxScore = score;
                matches.clear();
                matches.add(line);
            } else if (score == maxScore && score > 0) {
                matches.add(line);
            }
        }

        if (!matches.isEmpty()) {
            return pickRandom(matches);
        }

        return pickRandom(getByPrefix("borya_general", "thought", "stare"));
    }

    private static List<String> getByPrefix(String... prefixes) {
        List<String> pool = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : TOPIC_BANK.entrySet()) {
            for (String p : prefixes) {
                if (entry.getKey().startsWith(p)) {
                    pool.addAll(entry.getValue());
                    break;
                }
            }
        }
        return pool.isEmpty() ? ALL_DIALOGUES : pool;
    }

    
    }

    private static String pickRandom(List<String> list) {
        if (list.isEmpty()) return "Ừm, mình nghe đây!";
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    private static boolean hasAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private static String normalize(String input) {
        String decomposed = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd').trim().replaceAll("\\s+", " ");
    }
}
