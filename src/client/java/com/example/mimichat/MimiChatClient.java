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
    private static final List<String> LORE_DIALOGUES = new ArrayList<>();
    private static final Set<String> STOP_WORDS = Set.of(
            "di", "khong", "ko", "ban", "toi", "minh", "cau", "oi", "nay", "nha", "nhe", "ve", "cho", "la", "co", "gi", "sao", "the", "vay", "duoc", "roi", "qua", "lam", "vo", "vao"
    );

    @Override
    public void onInitializeClient() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> loadFromResourcePack(client));
        ClientSendMessageEvents.ALLOW_CHAT.register(MimiChatClient::onChat);
    }

    private static void loadFromResourcePack(MinecraftClient client) {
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

        Optional<Resource> jsonRes = manager.getResource(Identifier.of("borya_colors", "dialogue/vi_vn.json"));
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

        if (LORE_DIALOGUES.isEmpty()) loadFromResourcePack(client);

        Entity buddy = target.get();
        String name = buddy.getCustomName() == null ? buddy.getName().getString() : buddy.getCustomName().getString();

        String answer = replyContextAware(trimmed, name);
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

    private static String replyContextAware(String message, String name) {
        String text = normalize(message);
        String n = normalize(name);
        String rest = text.startsWith(n) ? text.substring(n.length()).replaceFirst("^[,!\\s]+", "").trim() : text;

        // 1. Gọi tên hoặc chào hỏi
        if (rest.isEmpty()) {
            return pick("Mình nghe đây! Bạn cần gì ở mình nè?", "Ơi, mình ở ngay cạnh bạn đây!", "Gọi mình có chuyện gì thế?");
        }
        if (hasPhrase(rest, "chao", "xin chao", "hello", "hi", "helo")) {
            return pick("Chào bạn nha! Hôm nay tụi mình đi đâu chơi đây?", "Hello! Chúc bạn một ngày phiêu lưu vui vẻ nhé!", "Chào cậu, nhìn cậu hôm nay sung sức lắm đó!");
        }
        if (hasPhrase(rest, "oi", "alo", "hey", "nay")) {
            return pick("Ơi, sao thế bạn?", "Nghe rõ! Bạn muốn rủ mình làm gì à?", "Có mặt! Chuyện gì thế?");
        }

        // 2. Hỏi thăm sức khỏe / trạng thái
        if (hasPhrase(rest, "khoe khong", "khoe ko", "the nao", "on khong", "sao roi")) {
            return pick("Mình khỏe re luôn! Sẵn sàng chạy khắp bản đồ với bạn rồi!", "Mình ổn lắm, cảm ơn bạn đã hỏi thăm nha!", "Sung sức 100%! Còn bạn thì sao?");
        }
        if (hasPhrase(rest, "dang lam gi", "lam gi do", "dang lam gi vay", "ban khong")) {
            return pick("Mình đang đứng ngắm cảnh và đợi lệnh của bạn nè!", "Đang rảnh rỗi lắm, bạn có kèo gì vui rủ mình đi!", "Đang canh chừng quái vật xung quanh cho bạn đó!");
        }

        // 3. Rủ đi chơi / đi hang / đào mỏ / câu cá / đào gỗ
        if (hasPhrase(rest, "di choi", "dao choi", "kham pha", "phieu luu")) {
            return pick("Đi luôn! Bạn dẫn đường đi, mình chạy theo ngay!", "Nghe hấp dẫn quá, đi dạo một vòng thôi nào!", "Sẵn sàng rồi! Hôm nay tụi mình đi khám phá đâu đây?");
        }
        if (hasPhrase(rest, "vo hang", "vao hang", "dao mo", "hang dong", "tim kim cuong", "di mine")) {
            return pick("Vô hang thì nhớ mang nhiều đuốc với kiếm nhé, mình đi bảo vệ bạn!", "Ok luôn! Xuống hang tìm kim cương thôi nào!", "Hơi tối một chút nhưng có bạn đi cùng thì mình không sợ đâu!");
        }
        if (hasPhrase(rest, "cau ca", "can cau", "bat ca")) {
            return pick("Đi câu cá thư giãn cũng vui đó! Bạn chuẩn bị cần câu chưa?", "Ok, ra bờ sông câu ít cá về nướng ăn thôi!", "Mình thích câu cá lắm, đi thôi nào!");
        }
        if (hasPhrase(rest, "dao go", "chat cay", "lay go")) {
            return pick("Được thôi! Bạn chặt gỗ đi mình đứng canh chừng xung quanh cho!", "Ok luôn, đi kiếm ít gỗ về xây nhà nào!", "Mình phụ bạn một tay nhé!");
        }
        if (hasPhrase(rest, "danh quai", "chien dau", "di san", "bao ve")) {
            return pick("Xông lên thôi! Gặp quái là mình xử lý phụ bạn liền!", "Sẵn sàng chiến đấu rồi, chỉ mục tiêu đi!", "Có mình ở đây, bạn cứ yên tâm!");
        }

        // 4. Ăn uống / nghỉ ngơi / đi theo
        if (hasPhrase(rest, "doi", "an", "thuc an", "thit", "banh")) {
            return pick("Nghe nhắc tới đồ ăn là bụng mình cũng kêu rồi nè!", "Bạn nhớ ăn uống đầy đủ để hồi đầy máu nhé!", "Có món gì ngon cho mình xin một miếng với!");
        }
        if (hasPhrase(rest, "ngu", "toi roi", "dem roi", "met", "giuong")) {
            return pick("Trời tối dễ có quái lắm, mau đặt giường đi ngủ thôi bạn ơi!", "Nghỉ ngơi một chút cho lại sức đi nào!", "Ngủ ngon nhé, mình thức canh đêm cho!");
        }
        if (hasPhrase(rest, "di theo", "theo minh", "di cung", "lai day")) {
            return pick("Tuân lệnh! Mình bám sát gót bạn đây.", "Ok, bạn đi đâu mình theo đó!", "Chờ mình chút, tới liền đây!");
        }
        if (hasPhrase(rest, "dung yen", "o day", "ngoi xuong", "doi ti")) {
            return pick("Ok, mình ngồi yên ở đây đợi bạn quay lại nha!", "Rõ rồi, đi đâu nhớ sớm quay lại đón mình đó!", "Mình giữ vị trí này cho!");
        }

        // 5. Cảm xúc / khen / trêu / tạm biệt
        if (hasPhrase(rest, "cam on", "thanks", "gioi qua", "tuyet voi")) {
            return pick("Không có gì đâu, tụi mình là đồng đội thân thiết mà!", "Hehe, được bạn khen vui quá đi!", "Chuyện nhỏ ấy mà!");
        }
        if (hasPhrase(rest, "yeu", "quy ban", "thich ban", "de thuong")) {
            return pick("Mình cũng quý bạn nhất luôn đó!", "Nghe ấm lòng quá, cảm ơn bạn nha!", "Tụi mình mãi đồng hành cùng nhau nhé!");
        }
        if (hasPhrase(rest, "tam biet", "bye", "hen gap lai")) {
            return pick("Tạm biệt nhé! Hẹn gặp lại bạn lần sau nha!", "Bye bye, nhớ sớm quay lại chơi với mình đó!", "Chào tạm biệt, giữ gìn sức khỏe nhé!");
        }

        // 6. Tận dụng kho 8.120 câu gốc khi nhắc tới chủ đề/vật phẩm tự do
        if (!LORE_DIALOGUES.isEmpty()) {
            String[] words = rest.split("\\s+");
            List<String> matches = new ArrayList<>();
            int maxScore = 0;

            for (String line : LORE_DIALOGUES) {
                String normLine = normalize(line);
                int score = 0;
                for (String w : words) {
                    if (w.length() >= 3 && !STOP_WORDS.contains(w) && normLine.contains(w)) {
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
                return matches.get(ThreadLocalRandom.current().nextInt(matches.size()));
            }
        }

        if (rest.endsWith("?") || hasPhrase(rest, "khong", "sao", "gi vay", "tai sao")) {
            return pick("Hmm... câu này thú vị đấy, bạn kể rõ hơn cho mình nghe đi!", "Ý bạn là sao nhỉ, mình đang tò mò đây!", "Mình cũng đang nghĩ giống bạn nè!");
        }

        return pick("Ừm ừm, mình đang chăm chú nghe bạn nói nè!", "Thú vị đấy, kể tiếp đi bạn!", "Mình hiểu ý bạn rồi nha!");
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


