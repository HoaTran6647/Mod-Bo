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
import java.lang.reflect.Field;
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
                    if ("follow".equals(pendingSubAction)) {
                        clickWheelSlice(screen, "đi theo tôi", "follow me", "иди за мной");
                        actionStage = 4;
                    } else if ("home".equals(pendingSubAction)) {
                        clickWheelSlice(screen, "về nhà", "go home", "иди домой");
                        actionStage = 4;
                    } else {
                        if (clickWheelSlice(screen, "yêu cầu", "ask for", "попросить")) {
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
                        clickWheelSlice(screen, "kiếm ít gỗ", "kiếm gỗ", "gather wood", "добудь дерева");
                    } else if ("food".equals(pendingSubAction)) {
                        clickWheelSlice(screen, "tìm thức ăn", "find some food", "найди еды");
                    } else if ("fish".equals(pendingSubAction)) {
                        clickWheelSlice(screen, "câu cá", "поймай рыбы");
                    } else if ("mine".equals(pendingSubAction)) {
                        clickWheelSlice(screen, "đi đến mỏ", "сходи в шахту");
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

    private static boolean clickWheelSlice(Screen screen, String... keywords) {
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

        double cx = screen.width / 2.0;
        double cy = screen.height / 2.0;
        double radius = 65.0;

        for (int i = 0; i < 24; i++) {
            double angle = (2.0 * Math.PI * i) / 24.0;
            double mx = cx + radius * Math.cos(angle);
            double my = cy + radius * Math.sin(angle);
            screen.mouseMoved(mx, my);

            String hoveredText = extractHoveredWheelText(screen).toLowerCase(Locale.ROOT);
            if (!hoveredText.isEmpty()) {
                for (String kw : keywords) {
                    if (hoveredText.contains(kw.toLowerCase(Locale.ROOT))) {
                        screen.mouseClicked(mx, my, 0);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String extractHoveredWheelText(Screen screen) {
        StringBuilder sb = new StringBuilder();
        try {
            List<?> items = null;
            int hoveredIdx = -1;
            for (Field f : screen.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object val = f.get(screen);
                if (val instanceof List<?> list && !list.isEmpty()) {
                    items = list;
                } else if (val instanceof Integer idx && idx >= 0) {
                    hoveredIdx = idx;
                } else if (val instanceof Text t) {
                    sb.append(t.getString()).append(' ');
                } else if (val instanceof String s) {
                    sb.append(s).append(' ');
                }
            }
            if (items != null && hoveredIdx >= 0 && hoveredIdx < items.size()) {
                Object entry = items.get(hoveredIdx);
                if (entry != null) {
                    sb.append(entry.toString()).append(' ');
                    for (Field ef : entry.getClass().getDeclaredFields()) {
                        ef.setAccessible(true);
                        Object ev = ef.get(entry);
                        if (ev instanceof Text t) sb.append(t.getString()).append(' ');
                        else if (ev instanceof String s) sb.append(s).append(' ');
                    }
                }
            }
        } catch (Exception ignored) {}
        return sb.toString();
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
        String name = buddy.hasCustomName() ? buddy.getCustomName().getString() : buddy.getName().getString();

        String answer = handleCommandAndReply(buddy, trimmed, name);
        client.player.sendMessage(Text.literal("§d" + name + "§f: " + answer), false);
        return false;
    }

    private static Optional<Entity> findAddressedCompanion(MinecraftClient client, String message) {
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

                if (hasPhrase(rest, "dao go", "chat cay", "lay go", "tim go", "kiem go")) {
            String deny = BoryaConditionChecker.checkActionCondition(buddy, "wood");
            if (deny != null) return deny;
            if (ThreadLocalRandom.current().nextInt(100) < 75) {
                triggerTask(buddy, "wood");
                return pick("Ok luôn! Để mình chạy đi chặt gỗ phụ bạn liền!", "Tuân lệnh! Mình đi kiếm gỗ về ngay đây!", "Được thôi, chờ mình đi chặt ít cây nhé!");
            } else {
                return pick("Hôm nay mình hơi mệt rồi, cho mình nghỉ chút đi mà...", "Tay mình đang mỏi quá, lát nữa mình đi chặt gỗ sau nhé!", "Lười quá đi... hay bạn tự chặt một lát đi nha!");
            }
        }

        if (hasPhrase(rest, "di san", "tim do an", "kiem do an", "doi qua", "tim thuc an")) {
            String deny = BoryaConditionChecker.checkActionCondition(buddy, "food");
            if (deny != null) return deny;
            if (ThreadLocalRandom.current().nextInt(100) < 75) {
                triggerTask(buddy, "food");
                return pick("Rõ rồi! Để mình đi săn kiếm chút đồ ăn cho tụi mình nhé!", "Ok luôn, mình đi tìm thức ăn liền đây!", "Chờ mình một lát, mình đi kiếm đồ ăn ngay!");
            } else {
                return pick("Mình đang mệt quá không chạy nổi nữa rồi...", "Hôm nay hơi lười, hay bạn chia cho mình chút đồ ăn đi!", "Chân mình mỏi nhừ rồi, cho mình nghỉ xíu nhé!");
            }
        }

        if (hasPhrase(rest, "cau ca", "bat ca")) {
            String deny = BoryaConditionChecker.checkActionCondition(buddy, "fish");
            if (deny != null) return deny;
            if (ThreadLocalRandom.current().nextInt(100) < 75) {
                triggerTask(buddy, "fish");
                return pick("Ok luôn! Để mình ra bờ sông câu ít cá về nhé!", "Đi câu cá ngay đây, chờ mình mang cá về nha!");
            } else {
                return pick("Hôm nay mình hơi lười ngồi câu cá rồi...", "Mình đang mỏi tay quá, lát nữa đi câu sau nhé!");
            }
        }

        if (hasPhrase(rest, "dao mo", "vo hang", "vao hang", "xuong ham", "tim kim cuong", "di mine")) {
            String deny = BoryaConditionChecker.checkActionCondition(buddy, "mine");
            if (deny != null) return deny;
            if (ThreadLocalRandom.current().nextInt(100) < 75) {
                triggerTask(buddy, "mine");
                return pick("Ok luôn! Mình xuống mỏ đào ít quặng về ngay đây!", "Tuân lệnh! Để mình đi khám phá hang mỏ nhé!");
            } else {
                return pick("Trong mỏ tối lắm, hôm nay mình hơi mệt nên chưa muốn xuống...", "Cho mình nghỉ ngơi chút rồi lát xuống mỏ sau nhé!");
            }
        }
        if (hasPhrase(rest, "lam ruong", "trong cay", "trong lua", "lam vuon", "thu hoach")) {
            String deny = BoryaConditionChecker.checkActionCondition(buddy, "farm");
            if (deny != null) return deny;
            triggerTask(buddy, "farm");
            return pick("Ok luôn! Để mình ra ruộng chăm sóc cây trồng nhé!", "Tuân lệnh! Mình đi làm vườn ngay đây!");
        }

        if (hasPhrase(rest, "chan nuoi", "cho an", "nuoi thu", "nhan giong")) {
            String deny = BoryaConditionChecker.checkActionCondition(buddy, "breed");
            if (deny != null) return deny;
            triggerTask(buddy, "breed");
            return pick("Ok luôn! Để mình đi cho đám vật nuôi ăn nhé!", "Rõ rồi, mình đi chăm sóc đàn thú ngay đây!");
        }

        if (hasPhrase(rest, "xay nha", "xay dung", "dung nha", "xay cong trinh")) {
            String deny = BoryaConditionChecker.checkActionCondition(buddy, "build");
            if (deny != null) return deny;
            triggerTask(buddy, "build");
            return pick("Tuân lệnh! Để mình bắt tay vào xây dựng ngay đây!", "Ok luôn, chuẩn bị gạch đá xây nhà thôi nào!");
        }


        if (hasPhrase(rest, "di theo", "theo minh", "di cung", "lai day")) {
            triggerTask(buddy, "follow");
            return pick("Tuân lệnh! Mình đi theo bạn ngay đây!", "Ok luôn, mình bám sát bạn liền nè!");
        }

        if (hasPhrase(rest, "ve nha", "go home")) {
            triggerTask(buddy, "home");
            return pick("Rõ rồi! Mình chạy về nhà trước đây!", "Ok, mình về nhà nghỉ ngơi chút nhé!");
        }

        if (rest.isEmpty()) {
            return pick("Mình nghe đây! Bạn cần nhờ mình việc gì nè?", "Ơi, mình ở ngay cạnh bạn đây!", "Gọi mình có chuyện gì thế?");
        }
        if (hasPhrase(rest, "chao", "xin chao", "hello", "hi", "helo")) {
            return pick("Chào bạn nha! Hôm nay tụi mình làm gì đây?", "Hello! Chúc bạn một ngày phiêu lưu vui vẻ nhé!");
        }
        if (hasPhrase(rest, "khoe khong", "khoe ko", "the nao", "on khong", "sao roi")) {
            return pick("Mình khỏe re luôn! Sẵn sàng làm việc giúp bạn rồi!", "Mình ổn lắm, cảm ơn bạn đã hỏi thăm nha!");
        }
        if (hasPhrase(rest, "di choi", "dao choi", "kham pha", "phieu luu")) {
            return pick("Đi luôn! Bạn dẫn đường đi, mình chạy theo ngay!", "Nghe hấp dẫn quá, đi dạo một vòng thôi nào!");
        }
        if (hasPhrase(rest, "cam on", "thanks", "gioi qua", "tuyet voi")) {
            return pick("Không có gì đâu, tụi mình là đồng đội thân thiết mà!", "Hehe, được bạn khen vui quá đi!");
        }
        if (hasPhrase(rest, "yeu", "quy ban", "thich ban", "de thuong")) {
            return pick("Mình cũng quý bạn nhất luôn đó!", "Nghe ấm lòng quá, cảm ơn bạn nha!");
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
