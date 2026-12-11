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
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class MimiChatClient implements ClientModInitializer {
    private static final double RANGE = 32.0;
    private static final Map<String, List<String>> TOPIC_LINES = new HashMap<>();
    private static final Set<String> STOP_WORDS = Set.of(
            "di", "khong", "ko", "ban", "toi", "minh", "cau", "oi", "nay", "nha", "nhe", "ve", "cho", "la", "co", "gi", "sao", "the", "vay", "duoc", "roi", "qua", "lam", "vo", "vao", "nao", "nua", "chua", "het", "tim", "choi", "dang", "thay"
    );

    private static Entity pendingBuddy = null;
    private static String pendingSubAction = null;
    private static String pendingBuddyName = "Borya";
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
                        selectWheelOptionByKey(client, screen, "следовать", "đi theo", "follow");
                        actionStage = 4;
                    } else if ("stay".equals(pendingSubAction)) {
                        selectWheelOptionByKey(client, screen, "ждать", "стой", "đứng yên", "chờ", "stay");
                        actionStage = 4;
                    } else if ("call".equals(pendingSubAction)) {
                        selectWheelOptionByKey(client, screen, "позвать", "lại đây", "call");
                        actionStage = 4;
                    } else {
                        if (selectWheelOptionByKey(client, screen, "просьбы", "попросить", "yêu cầu", "ask")) {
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
                boolean clicked = false;
                if (screen != null && screen.getClass().getSimpleName().contains("Wheel")) {
                    clicked = switch (pendingSubAction) {
                        case "wood" -> selectWheelOptionByKey(client, screen, "добудь", "дерев", "руб", "gỗ", "wood");
                        case "food" -> selectWheelOptionByKey(client, screen, "ед", "охот", "thức ăn", "săn", "food");
                        case "fish" -> selectWheelOptionByKey(client, screen, "рыб", "cá", "fish");
                        case "mine" -> selectWheelOptionByKey(client, screen, "шахт", "руду", "mỏ", "mine");
                        case "farm" -> selectWheelOptionByKey(client, screen, "урожай", "садов", "огород", "trồng", "ruộng", "farm");
                        case "breed" -> selectWheelOptionByKey(client, screen, "животн", "корм", "chăn nuôi", "breed");
                        case "build" -> selectWheelOptionByKey(client, screen, "строит", "xây", "build");
                        case "guard" -> selectWheelOptionByKey(client, screen, "защищ", "бой", "bảo vệ", "guard");
                        case "cook" -> selectWheelOptionByKey(client, screen, "готов", "жар", "nấu", "cook");
                        case "home" -> selectWheelOptionByKey(client, screen, "домой", "дом", "nhà", "home");
                        case "store" -> selectWheelOptionByKey(client, screen, "сундук", "слож", "rương", "cất", "store");
                        default -> false;
                    };
                }
                if (!clicked) {
                    showInWorldSpeech(client, pendingBuddy, pendingBuddyName, "Yêu cầu này chưa mở khóa trong bảng kỹ năng (phím K) đâu, bạn nâng cấp giúp mình trước nhé!");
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

    private static boolean selectWheelOptionByKey(MinecraftClient client, Screen screen, String... keywords) {
        try {
            for (Field f : screen.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object val = f.get(screen);
                if (val instanceof List<?> list && !list.isEmpty()) {
                    for (int i = 0; i < list.size() && i < 9; i++) {
                        String entryText = readAllTextFromObject(list.get(i)).toLowerCase(Locale.ROOT);
                        for (String kw : keywords) {
                            if (entryText.contains(kw.toLowerCase(Locale.ROOT))) {
                                pressRealKey(client, 49 + i); // Tự bấm đúng phím số (1 -> 49, 2 -> 50, ..., 5 -> 53)
                                pressRealKey(client, 257);    // Bấm Enter xác nhận
                                return true;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static String readAllTextFromObject(Object obj) {
        if (obj == null) return "";
        StringBuilder sb = new StringBuilder(obj.toString()).append(' ');
        try {
            for (Field f : obj.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object v = f.get(obj);
                if (v instanceof Text t) sb.append(t.getString()).append(' ');
                else if (v instanceof String s) sb.append(s).append(' ');
            }
        } catch (Exception ignored) {}
        return sb.toString();
    }

    private static void pressRealKey(MinecraftClient client, int keyCode) {
        long window = client.getWindow().getHandle();
        client.keyboard.onKey(window, keyCode, 0, 1, 0);
        client.keyboard.onKey(window, keyCode, 0, 0, 0);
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
            if (child instanceof ClickableWidget widget && widget.active) {
                String label = widget.getMessage().getString().toLowerCase(Locale.ROOT);
                for (String kw : keywords) {
                    if (label.contains(kw.toLowerCase(Locale.ROOT))) {
                        widget.onClick(widget.getX() + 2, widget.getY() + 2);
                        return true;
                    }
                }
            }
        }
        double cx = screen.width / 2.0, cy = screen.height / 2.0, radius = 65.0;
        for (int i = 0; i < 24; i++) {
            double angle = (2.0 * Math.PI * i) / 24.0;
            double mx = cx + radius * Math.cos(angle), my = cy + radius * Math.sin(angle);
            screen.mouseMoved(mx, my);
            String hoveredText = extractHoveredWheelText(screen).toLowerCase(Locale.ROOT);
            if (!hoveredText.isEmpty() && !hoveredText.contains("khóa") && !hoveredText.contains("locked") && !hoveredText.contains("заблок")) {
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
                if (val instanceof List<?> list && !list.isEmpty()) items = list;
                else if (val instanceof Integer idx && idx >= 0) hoveredIdx = idx;
                else if (val instanceof Text t) sb.append(t.getString()).append(' ');
                else if (val instanceof String s) sb.append(s).append(' ');
            }
            if (items != null && hoveredIdx >= 0 && hoveredIdx < items.size() && items.get(hoveredIdx) != null) {
                Object entry = items.get(hoveredIdx);
                sb.append(entry).append(' ');
                for (Field ef : entry.getClass().getDeclaredFields()) {
                    ef.setAccessible(true);
                    Object ev = ef.get(entry);
                    if (ev instanceof Text t) sb.append(t.getString()).append(' ');
                    else if (ev instanceof String s) sb.append(s).append(' ');
                }
            }
        } catch (Exception ignored) {}
        return sb.toString();
    }
    private static void showInWorldSpeech(MinecraftClient client, Entity buddy, String name, String message) {
        boolean injected = false;
        try {
            for (Method m : buddy.getClass().getMethods()) {
                String mName = m.getName().toLowerCase(Locale.ROOT);
                Class<?>[] p = m.getParameterTypes();
                if ((mName.contains("say") || mName.contains("speak") || mName.contains("chat") || mName.contains("bubble") || mName.contains("dialogue") || mName.contains("message")) && p.length >= 1) {
                    if (p.length == 1 && p[0] == String.class) {
                        m.invoke(buddy, message);
                        injected = true;
                        break;
                    } else if (p.length == 1 && p[0] == Text.class) {
                        m.invoke(buddy, Text.literal(message));
                        injected = true;
                        break;
                    } else if (p.length == 2 && p[0] == String.class && p[1] == int.class) {
                        m.invoke(buddy, message, 120);
                        injected = true;
                        break;
                    } else if (p.length == 2 && p[0] == Text.class && p[1] == int.class) {
                        m.invoke(buddy, Text.literal(message), 120);
                        injected = true;
                        break;
                    }
                }
            }
            if (!injected) {
                for (Field f : buddy.getClass().getDeclaredFields()) {
                    f.setAccessible(true);
                    String fName = f.getName().toLowerCase(Locale.ROOT);
                    if (fName.contains("speech") || fName.contains("bubble") || fName.contains("dialogue") || fName.contains("chat") || fName.contains("phrase") || fName.contains("subtitle")) {
                        if (f.getType() == String.class) {
                            f.set(buddy, message);
                            injected = true;
                        } else if (f.getType() == Text.class) {
                            f.set(buddy, Text.literal(message));
                            injected = true;
                        }
                    } else if (fName.contains("timer") || fName.contains("tick") || fName.contains("duration")) {
                        if (f.getType() == int.class && f.getInt(buddy) == 0) {
                            f.setInt(buddy, 120);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}

        if (client.inGameHud != null) {
            client.inGameHud.setOverlayMessage(Text.literal("§d[" + name + "] §f" + message), false);
        }
    }

    private static void loadFromModAssets(MinecraftClient client) {
        TOPIC_LINES.clear();
        for (String t : List.of("WOOD", "MINE", "FOOD", "FISH", "FARM", "BREED", "BUILD", "GUARD", "COOK", "HOME", "CHAT")) {
            TOPIC_LINES.put(t, new ArrayList<>());
        }
        Set<String> uniqueAll = new LinkedHashSet<>();
        ResourceManager manager = client.getResourceManager();

        Map<Identifier, Resource> mdFiles = manager.findResources("lines", id -> id.getNamespace().equals("mcfriend") && id.getPath().endsWith(".md"));
        for (Resource res : mdFiles.values()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String clean = cleanDialogueLine(line);
                    if (clean.length() >= 8) uniqueAll.add(clean);
                }
            } catch (Exception ignored) {}
        }

        manager.getResource(Identifier.of("mcfriend", "lang/vi_vn.json")).ifPresent(res -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(res.getInputStream(), StandardCharsets.UTF_8))) {
                extractJsonStrings(JsonParser.parseReader(reader), uniqueAll);
            } catch (Exception ignored) {}
        });

        for (String line : uniqueAll) {
            String norm = normalize(line);
            if (norm.contains("vong co") || norm.contains("bat tay") || norm.contains("phim k") || norm.contains("mo khoa")) continue;
            TOPIC_LINES.get(classifyTopic(norm)).add(line);
        }
    }

    private static String classifyTopic(String norm) {
        if (hasAny(norm, "chat go", "don go", "cay coi", "rung", "riu", "than cay", "van go")) return "WOOD";
        if (hasAny(norm, "dao mo", "hang dong", "ham", "quang", "kim cuong", "sat", "than", "cup", "bong toi", "duoc")) return "MINE";
        if (hasAny(norm, "di san", "thit", "thuc an", "do an", "doi bung", "banh mi", "tao")) return "FOOD";
        if (hasAny(norm, "cau ca", "can cau", "con ca", "bo song", "ho nuoc")) return "FISH";
        if (hasAny(norm, "trong trot", "lam ruong", "lua mi", "hat giong", "thu hoach", "cuoc", "vuon")) return "FARM";
        if (hasAny(norm, "chan nuoi", "con lon", "con bo", "con cuu", "con ga", "cho an")) return "BREED";
        if (hasAny(norm, "xay dung", "xay nha", "gach da", "cong trinh", "mai nha")) return "BUILD";
        if (hasAny(norm, "bao ve", "quai vat", "chien dau", "danh nhau", "kiem", "cung")) return "GUARD";
        if (hasAny(norm, "nau an", "nuong thit", "lo nung", "bep lua", "chin")) return "COOK";
        if (hasAny(norm, "ve nha", "can nha", "giuong", "nghi ngoi", "ngu")) return "HOME";
        return "CHAT";
    }

    private static boolean hasAny(String text, String... keys) {
        for (String k : keys) if (text.contains(k)) return true;
        return false;
    }

    private static String cleanDialogueLine(String raw) {
        String s = raw.replaceAll("^[-*>#\\d.]+\\s*", "")
                      .replaceAll("\\[[^\\]]*\\]", "")
                      .replaceAll("<[^>]*>", "")
                      .replaceAll("\\s+", " ")
                      .trim();
        if (s.startsWith("\u0060\u0060\u0060") || s.startsWith("---") || s.matches(".*[а-яА-ЯёЁ]+.*") || s.contains("%s") || s.contains("{0}")) return "";
        return s;
    }

    private static void extractJsonStrings(JsonElement el, Set<String> uniqueAll) {
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String clean = cleanDialogueLine(el.getAsString());
            if (clean.length() >= 8) uniqueAll.add(clean);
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

        if (TOPIC_LINES.isEmpty() || TOPIC_LINES.get("CHAT").isEmpty()) loadFromModAssets(client);

        Entity buddy = target.get();
        String name = buddy.hasCustomName() ? buddy.getCustomName().getString() : buddy.getName().getString();
        String answer = handleCommandAndReply(buddy, trimmed, name);
        showInWorldSpeech(client, buddy, name, answer);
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

        if (hasPhrase(rest, "dao go", "chat go", "chat cay", "lay go", "tim go", "kiem go", "don go")) {
            String woodAccept = BoryaConditionChecker.hasAxe(buddy)
                    ? "Ok luôn! Để mình cầm rìu chạy đi chặt gỗ phụ bạn liền!"
                    : "Được, mình sẽ phụ chặt cây ngay! Nếu có rìu thì sẽ càng tốt hơn nữa đó!";
            return executeTaskWithContext(buddy, name, "wood", "WOOD", rest, woodAccept,
                    "Hôm nay mình hơi mệt rồi, cho mình nghỉ chút rồi lát chặt gỗ sau nhé!");
        }
        if (hasPhrase(rest, "di san", "tim do an", "kiem do an", "doi qua", "tim thuc an", "san thit", "kiem thit"))
            return executeTaskWithContext(buddy, name, "food", "FOOD", rest, "Rõ rồi! Để mình đi săn kiếm chút đồ ăn cho tụi mình nhé!", "Mình đang hơi lười chạy nhảy, cho mình nghỉ xíu rồi đi săn sau nha!");
        if (hasPhrase(rest, "cau ca", "bat ca"))
            return executeTaskWithContext(buddy, name, "fish", "FISH", rest, "Ok luôn! Để mình ra bờ sông câu ít cá về nhé!", "Hôm nay mình hơi lười ngồi câu cá rồi, lát nữa đi sau nhé!");
        if (hasPhrase(rest, "dao mo", "vo hang", "vao hang", "xuong ham", "vo da", "dao da", "tim kim cuong", "di mine"))
            return executeTaskWithContext(buddy, name, "mine", "MINE", rest, "Ok luôn! Mình xuống hầm đào ít quặng về ngay đây!", "Dưới hầm tối lắm, hôm nay mình hơi mệt nên chưa muốn xuống...");
        if (hasPhrase(rest, "lam ruong", "trong cay", "trong lua", "lam vuon", "thu hoach"))
            return executeTaskWithContext(buddy, name, "farm", "FARM", rest, "Ok luôn! Để mình ra ruộng chăm sóc cây trồng nhé!", "Tay mình đang mỏi quá, lát nữa mình ra vườn làm sau nhé!");
        if (hasPhrase(rest, "chan nuoi", "cho an", "nuoi thu", "nhan giong"))
            return executeTaskWithContext(buddy, name, "breed", "BREED", rest, "Ok luôn! Để mình đi cho đám vật nuôi ăn nhé!", "Hôm nay mình hơi mệt, lát nữa mình đi chăm đàn thú sau nhé!");
        if (hasPhrase(rest, "xay nha", "xay dung", "dung nha", "xay cong trinh", "cu tru"))
            return executeTaskWithContext(buddy, name, "build", "BUILD", rest, "Tuân lệnh! Để mình bắt tay vào xây dựng ngay đây!", "Xây dựng tốn sức lắm, cho mình nghỉ ngơi chút rồi làm nhé!");
        if (hasPhrase(rest, "bao ve", "danh quai", "chien dau", "ho ve", "canh gac"))
            return executeTaskWithContext(buddy, name, "guard", "GUARD", rest, "Rõ rồi! Mình sẽ đứng cạnh bảo vệ bạn hết mình!", "Mình đang hơi run, để mình lấy lại bình tĩnh rồi chiến đấu nhé!");
        if (hasPhrase(rest, "nau an", "nuong thit", "nuong ca", "nau do an", "lam do an"))
            return executeTaskWithContext(buddy, name, "cook", "COOK", rest, "Ok luôn! Để mình nhóm lửa nướng đồ ăn thơm phức cho nhé!", "Hôm nay mình hơi mỏi tay, lát nữa mình nấu ăn sau nhé!");

        if (hasPhrase(rest, "cat do", "don tui", "bo vao ruong", "cat vao ruong")) {
            triggerTask(buddy, name, "store");
            return pick("Ok luôn! Để mình chạy đi cất bớt đồ vào rương cho gọn nhé!", "Tuân lệnh! Mình dọn túi ngay đây!");
        }
        if (hasPhrase(rest, "dung yen", "cho o day", "doi o day", "cho minh", "dung lai")) {
            triggerTask(buddy, name, "stay");
            return pick("Rõ rồi! Mình sẽ đứng yên ở đây chờ bạn quay lại!", "Ok, mình không chạy lung tung đâu!");
        }
        if (hasPhrase(rest, "di choi", "dao choi", "tim lang", "kham pha", "phieu luu", "di tim")) {
            triggerTask(buddy, name, "follow");
            return pick("Đi luôn! Bạn dẫn đường đi, mình đi theo bạn tìm làng với khám phá cùng nhé!", "Nghe hấp dẫn quá, tụi mình lên đường phiêu lưu thôi nào!");
        }
        if (hasPhrase(rest, "di theo", "theo minh", "di cung", "lai day")) {
            triggerTask(buddy, name, "follow");
            return pick("Tuân lệnh! Mình đi theo bạn ngay đây!", "Ok luôn, mình bám sát bạn liền nè!");
        }
        if (hasPhrase(rest, "ve nha", "go home", "nghi ngoi")) {
            triggerTask(buddy, name, "home");
            return pick("Rõ rồi! Mình chạy về nhà nghỉ ngơi đây!", "Ok, mình về nhà trước nhé!");
        }

        if (rest.isEmpty()) return pick("Mình nghe đây! Bạn cần nhờ mình việc gì nè?", "Ơi, mình ở ngay cạnh bạn đây!");
        if (hasPhrase(rest, "chao", "xin chao", "hello", "hi", "helo")) return pick("Chào bạn nha! Hôm nay tụi mình làm gì đây?", "Hello! Chúc bạn một ngày phiêu lưu vui vẻ nhé!");
        if (hasPhrase(rest, "khoe khong", "khoe ko", "the nao", "on khong", "sao roi")) return pick("Mình khỏe re luôn! Sẵn sàng làm việc giúp bạn rồi!", "Mình ổn lắm, cảm ơn bạn đã hỏi thăm nha!");

        String loreReply = findBestLoreLine(classifyTopic(rest), rest);
        if (loreReply != null) return loreReply;

        return pick("Ừm ừm, mình đang chăm chú nghe bạn nói nè!", "Thú vị đấy, kể tiếp đi bạn!", "Mình hiểu ý bạn rồi nha!");
    }

    private static String executeTaskWithContext(Entity buddy, String name, String action, String topic, String rest, String fallbackAccept, String fallbackRefuse) {
        String denyReason = BoryaConditionChecker.checkActionCondition(buddy, action);
        if (denyReason != null) return denyReason;
        if (ThreadLocalRandom.current().nextInt(100) < 75) {
            triggerTask(buddy, name, action);
            if ("wood".equals(action) && !BoryaConditionChecker.hasAxe(buddy)) return fallbackAccept;
            String contextualLine = findBestLoreLine(topic, rest);
            return contextualLine != null ? contextualLine : fallbackAccept;
        }
        return fallbackRefuse;
    }

    private static String findBestLoreLine(String topic, String queryNorm) {
        List<String> pool = TOPIC_LINES.getOrDefault(topic, Collections.emptyList());
        if (pool.isEmpty()) pool = TOPIC_LINES.getOrDefault("CHAT", Collections.emptyList());
        if (pool.isEmpty()) return null;

        String[] words = Arrays.stream(queryNorm.split("\\s+"))
                .filter(w -> w.length() >= 2 && !STOP_WORDS.contains(w))
                .toArray(String[]::new);

        List<String> bestMatches = new ArrayList<>();
        int maxScore = 0;

        for (String line : pool) {
            String normLine = normalize(line);
            int score = 0;
            for (int i = 0; i < words.length; i++) {
                if (normLine.contains(words[i])) score += 2;
                if (i + 1 < words.length && normLine.contains(words[i] + " " + words[i + 1])) score += 5;
            }
            if (score > maxScore) {
                maxScore = score;
                bestMatches.clear();
                bestMatches.add(line);
            } else if (score == maxScore && score > 0) {
                bestMatches.add(line);
            }
        }
             if (!bestMatches.isEmpty() && maxScore >= 4) return bestMatches.get(ThreadLocalRandom.current().nextInt(bestMatches.size()));
             return null;


    }

    private static void triggerTask(Entity buddy, String name, String subAction) {
        pendingBuddy = buddy;
        pendingBuddyName = name;
        pendingSubAction = subAction;
        actionStage = 1;
    }

    private static String pick(String... options) {
        return options[ThreadLocalRandom.current().nextInt(options.length)];
    }

    private static boolean hasPhrase(String text, String... phrases) {
        String padded = " " + text.replaceAll("[^a-z0-9\\s]", " ").replaceAll("\\s+", " ").trim() + " ";
        for (String p : phrases) if (padded.contains(" " + p + " ")) return true;
        return false;
    }

    private static String normalize(String input) {
        String decomposed = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd').trim().replaceAll("\\s+", " ");
    }
}
