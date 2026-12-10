package com.example.mimichat;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class MimiChatClient implements ClientModInitializer {
    private static final double RANGE = 32.0;
    private static final List<String> LORE_DIALOGUES = new ArrayList<>();
    private static final Set<String> STOP_WORDS = Set.of(
            "di", "khong", "ko", "ban", "toi", "minh", "cau", "oi", "nay", "nha", "nhe", "ve", "cho", "la", "co", "gi", "sao", "the", "vay", "duoc", "roi", "qua", "lam", "vo", "vao"
    );

    private static Entity pendingBuddy = null;
    private static String pendingSubAction = null;
    private static int actionStage = 0;

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> loadFromModAssets(client));
        ClientSendMessageEvents.ALLOW_CHAT.register(MimiChatClient::onChat);
        ClientTickEvents.END_CLIENT_TICK.register(MimiChatClient::onClientTick);
    }

    private static void onClientTick(MinecraftClient client) {
        if (actionStage == 0 || pendingBuddy == null || client.player == null) return;

        try {
            if (actionStage == 1) {
                openWheelFor(client, pendingBuddy);
                actionStage = 2;
            } else if (actionStage == 2) {
                Screen screen = client.currentScreen;
                if (screen != null && screen.getClass().getSimpleName().contains("Wheel")) {
                    if ("toggle_follow".equals(pendingSubAction)) {
                        clickButtonMatching(screen, "Follow", "Go home", "Đi theo", "Theo", "Về nhà", "Следовать", "Домой");
                        actionStage = 4;
                    } else {
                        if (clickButtonMatching(screen, "Ask for", "Nhờ", "Yêu cầu", "Hỏi", "Попросить")) {
                            actionStage = 3;
                        } else {
                            actionStage = 4;
                        }
                    }
                } else {
                    actionStage = 0;
                }
            } else if (actionStage == 3) {
                Screen screen = client.currentScreen;
                if (screen != null && screen.getClass().getSimpleName().contains("Wheel")) {
                    if ("wood".equals(pendingSubAction)) {
                        clickButtonMatching(screen, "Gather wood", "Đào gỗ", "Chặt gỗ", "Lấy gỗ", "Kiếm gỗ", "gỗ", "wood", "дерев", "дров");
                    } else if ("food".equals(pendingSubAction)) {
                        clickButtonMatching(screen, "Find some food", "Tìm đồ ăn", "Kiếm đồ ăn", "Thức ăn", "đồ ăn", "food", "ед");
                    }
                }
                actionStage = 4;
            } else if (actionStage == 4) {
                if (client.currentScreen != null && client.currentScreen.getClass().getSimpleName().contains("Wheel")) {
                    client.setScreen(null);
                }
                pendingBuddy = null;
                pendingSubAction = null;
                actionStage = 0;
            }
        } catch (Exception e) {
            actionStage = 0;
            pendingBuddy = null;
        }
    }

    private static void openWheelFor(MinecraftClient client, Entity buddy) throws Exception {
        Class<?> wheelClass = Class.forName("net.donila.friend.client.wheel.WheelScreen");
        for (Constructor<?> ctor : wheelClass.getDeclaredConstructors()) {
            ctor.setAccessible(true);
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length == 1) {
                if (params[0].isInstance(buddy)) {
                    client.setScreen((Screen) ctor.newInstance(buddy));
                    return;
                } else if (params[0] == int.class) {
                    client.setScreen((Screen) ctor.newInstance(buddy.getId()));
                    return;
                }
            }
        }
    }

    private static boolean clickButtonMatching(Screen screen, String... keywords) {
        for (Element child : screen.children()) {
            if (child instanceof ClickableWidget widget) {
                String label = widget.getMessage().getString().toLowerCase(Locale.ROOT);
                for (String kw : keywords) {
                    if (label.contains(kw.toLowerCase(Locale.ROOT))) {
                        widget.onClick(widget.getX() + 2, widget.getY() + 2);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void loadFromModAssets(MinecraftClient client) {
        LORE_DIALOGUES.clear();
        Set<String> uniqueAll = new LinkedHashSet<>();
        ResourceManager manager = client.getResourceManager();

        Map<Identifier, Resource> mdFiles = manager.findResources("lines", id -> id.getNamespace().equals("mcfriend") && id.getPath().endsWith(".md"));
        for (Resource res : mdFiles.values()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String clean = cleanDialogueLine(line);
                    if (clean.length() >= 6) uniqueAll.add(clean);
                }
            } catch (Exception ignored) {}
        }

        Optional<Resource> jsonRes = manager.getResource(Identifier.of("mcfriend", "lang/vi_vn.json"));
        jsonRes.ifPresent(res -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                extractJsonStrings(JsonParser.parseReader(reader), uniqueAll);
            } catch (Exception ignored) {}
        });

        LORE_DIALOGUES.addAll(uniqueAll);
    }

    private static String cleanDialogueLine(String raw) {
        String s = raw.replaceAll("^[-*>#\\d.]+\\s*", "")
                      .replaceAll("\\[[^\\]]*\\]", "")
                      .replaceAll("<[^>]*>", "")
                      .replaceAll("\\s+", " ")
                      .trim();
        if (s.startsWith("```") || s.startsWith("---") || s.matches(".*[а-яА-ЯёЁ]+.*")) return "";
        return s;
    }

    private static void extractJsonStrings(JsonElement el, Set<String> uniqueAll) {
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String clean = cleanDialogueLine(el.getAsString());
            if (clean.length() >= 6) uniqueAll.add(clean);
        } else if (el.isJsonArray()) {
            for (JsonElement item : el.getAsJsonArray()) extractJsonStrings(item, uniqueAll);
        } else if (el.isJsonObject()) {
            for (var entry : el.getAsJsonObject().entrySet()) extractJsonStrings(entry.getValue(), uniqueAll);
        }
    }

    private static boolean onChat(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || message == null) return true;

        String trimmed = message.trim();
        if (trimmed.isEmpty()) return true;

        Optional<Entity> target = findAddressedCompanion(client, trimmed);
        if (target.isEmpty()) return true;

        if (LORE_DIALOGUES.isEmpty()) loadFromModAssets(client);

        Entity buddy = target.get();
        String name = buddy.getCustomName() == null ? buddy.getName().getString() : buddy.getCustomName().getString();

        String answer = handleCommandAndReply(buddy, trimmed, name);
        client.player.sendMessage(Text.literal("§d" + name + "§f: " + answer), false);
        return false;
    }

    
                .    private static Optional<Entity> findAddressedCompanion(MinecraftClient client, String message) {
        String normalized = normalize(message);
        Box area = client.player.getBoundingBox().expand(RANGE);
        return client.world.getOtherEntities(client.player, area, e -> e.isAlive() && e.getClass().getSimpleName().equals("BoryaEntity")).stream()
                .filter(e -> {
                    String rawName = e.hasCustomName() ? e.getCustomName().getString() : e.getName().getString();
                    String name = normalize(rawName);
                    return !name.isBlank() && (normalized.equals(name)
                            || normalized.startsWith(name + " ")
                            || normalized.startsWith(name + ",")
                            || normalized.startsWith(name + "!"));
                })
                .min((a, b) -> Double.compare(a.squaredDistanceTo(client.player), b.squaredDistanceTo(client.player)));
        }
        
            private static String handleCommandAndReply(Entity buddy, String message, String name) {
        String text = normalize(message);
        
                 
        String n = normalize(name);
        String rest = text.startsWith(n) ? text.substring(n.length()).replaceFirst("^[,!\\s]+", "").trim() : text;
        if (hasPhrase(rest, "dao go", "chat cay", "lay go", "tim go")) {
            if (ThreadLocalRandom.current().nextInt(100) < 75) {
                triggerTask(buddy, "wood");
                return pick("Ok luôn! Để mình chạy đi chặt gỗ phụ bạn liền!", "Tuân lệnh! Mình đi kiếm gỗ về ngay đây!", "Được thôi, chờ mình đi chặt ít cây nhé!");
            } else {
                return pick("Hôm nay mình hơi mệt rồi, cho mình nghỉ chút đi mà...", "Tay mình đang mỏi quá, lát nữa mình đi chặt gỗ sau nhé!", "Lười quá đi... hay bạn tự chặt một lát đi nha!");
            }
        }

        if (hasPhrase(rest, "tim do an", "kiem do an", "di san", "doi qua", "tim thuc an")) {
            if (ThreadLocalRandom.current().nextInt(100) < 75) {
                triggerTask(buddy, "food");
                return pick("Rõ rồi! Để mình đi kiếm chút đồ ăn cho tụi mình nhé!", "Ok luôn, mình đi tìm thức ăn liền đây!", "Chờ mình một lát, mình đi kiếm đồ ăn ngay!");
            } else {
                return pick("Mình đang mệt quá không chạy nổi nữa rồi...", "Hôm nay hơi lười, hay bạn chia cho mình chút đồ ăn đi!", "Chân mình mỏi nhừ rồi, cho mình nghỉ xíu nhé!");
            }
        }

        if (hasPhrase(rest, "di theo", "theo minh", "di cung", "lai day", "ve nha", "go home")) {
            if (ThreadLocalRandom.current().nextInt(100) < 85) {
                triggerTask(buddy, "toggle_follow");
                return pick("Tuân lệnh! Mình đi theo bạn ngay đây!", "Ok luôn, mình di chuyển liền nè!", "Rõ rồi! Đi thôi nào!");
            } else {
                return pick("Cho mình đứng nghỉ ở đây thêm một chút nữa đi mà...", "Mình hơi mệt, lát nữa mình chạy theo sau nhé!");
            }
        }

        if (rest.isEmpty()) {
            return pick("Mình nghe đây! Bạn cần nhờ mình việc gì nè?", "Ơi, mình ở ngay cạnh bạn đây!", "Gọi mình có chuyện gì thế?");
        }
        if (hasPhrase(rest, "chao", "xin chao", "hello", "hi", "helo")) {
            return pick("Chào bạn nha! Hôm nay tụi mình làm gì đây?", "Hello! Chúc bạn một ngày phiêu lưu vui vẻ nhé!", "Chào cậu, nhìn cậu hôm nay sung sức lắm đó!");
        }
        if (hasPhrase(rest, "khoe khong", "khoe ko", "the nao", "on khong", "sao roi")) {
            return pick("Mình khỏe re luôn! Sẵn sàng làm việc giúp bạn rồi!", "Mình ổn lắm, cảm ơn bạn đã hỏi thăm nha!", "Sung sức 100%! Còn bạn thì sao?");
        }
        if (hasPhrase(rest, "di choi", "dao choi", "kham pha", "phieu luu")) {
            return pick("Đi luôn! Bạn dẫn đường đi, mình chạy theo ngay!", "Nghe hấp dẫn quá, đi dạo một vòng thôi nào!", "Sẵn sàng rồi! Hôm nay tụi mình đi khám phá đâu đây?");
        }
        if (hasPhrase(rest, "vo hang", "vao hang", "dao mo", "hang dong", "tim kim cuong", "di mine")) {
            return pick("Vô hang thì nhớ mang nhiều đuốc với kiếm nhé, mình đi bảo vệ bạn!", "Ok luôn! Xuống hang tìm kim cương thôi nào!", "Hơi tối một chút nhưng có bạn đi cùng thì mình không sợ đâu!");
        }
        if (hasPhrase(rest, "cam on", "thanks", "gioi qua", "tuyet voi")) {
            return pick("Không có gì đâu, tụi mình là đồng đội thân thiết mà!", "Hehe, được bạn khen vui quá đi!", "Chuyện nhỏ ấy mà!");
        }
        if (hasPhrase(rest, "yeu", "quy ban", "thich ban", "de thuong")) {
            return pick("Mình cũng quý bạn nhất luôn đó!", "Nghe ấm lòng quá, cảm ơn bạn nha!", "Tụi mình mãi đồng hành cùng nhau nhé!");
        }

        if (!LORE_DIALOGUES.isEmpty()) {
            String[] words = rest.split("\\s+");

            List<String> matches = new ArrayList<>();
            int maxScore = 0;

            for (String line : LORE_DIALOGUES) {
                String normLine = normalize(line);
                int score = 0;
                for (String w : words) {
                    if (w.length() >= 3 && !STOP_WORDS.contains(w) && normLine.contains(w)) score++;
                }
                if (score > maxScore) {
                    maxScore = score;
                    matches.clear();
                    matches.add(line);
                } else if (score == maxScore && score > 0) {
                    matches.add(line);
                }
            }
            if (!matches.isEmpty()) return matches.get(ThreadLocalRandom.current().nextInt(matches.size()));
        }

        return pick("Ừm ừm, mình đang chăm chú nghe bạn nói nè!", "Thú vị đấy, kể tiếp đi bạn!", "Mình hiểu ý bạn rồi nha!");
    }

    private static void triggerTask(Entity buddy, String subAction) {
        pendingBuddy = buddy;
        pendingSubAction = subAction;
        actionStage = 1;
    }

    private static String pick(String... options) {
        return options[ThreadLocalRandom.current().nextInt(options.length)];
    }

    private static boolean hasPhrase(String text, String... phrases) {
        String padded = " " + text.replaceAll("[^a-z0-9\\s]", " ").replaceAll("\\s+", " ").trim() + " ";
        for (String p : phrases) {
            if (padded.contains(" " + p + " ")) return true;
        }
        return false;
    }

    private static String normalize(String input) {
        String decomposed = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd').trim().replaceAll("\\s+", " ");
    }
}

        
