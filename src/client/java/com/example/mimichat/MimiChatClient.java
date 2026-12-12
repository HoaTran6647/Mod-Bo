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

public final class MimiChatClient implements ClientModInitializer, net.fabricmc.api.ModInitializer {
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

        

                    private static int suppressWheelTicks = 0;
    private static long lastAutoHelpWoodTime = 0;
    public record GuidePayload(String targetType) implements net.minecraft.network.packet.CustomPayload {
        public static final Id<GuidePayload> ID = new Id<>(net.minecraft.util.Identifier.of("mimichat", "guide_request"));
        public static final net.minecraft.network.codec.PacketCodec<net.minecraft.network.RegistryByteBuf, GuidePayload> CODEC =
                net.minecraft.network.codec.PacketCodec.tuple(
                        net.minecraft.network.codec.PacketCodecs.STRING, GuidePayload::targetType, GuidePayload::new
                );
        @Override public Id<? extends net.minecraft.network.packet.CustomPayload> getId() { return ID; }
    }

        private record GuideSession(java.util.UUID buddyId, net.minecraft.util.math.BlockPos destination, String label, int ticksLeft, int waterWarnCooldown, int stuckTicks) {}
    private static final java.util.Map<java.util.UUID, GuideSession> ACTIVE_GUIDES = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public void onInitialize() {
        net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.playC2S().register(GuidePayload.ID, GuidePayload.CODEC);
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(GuidePayload.ID, (payload, context) -> {
            net.minecraft.server.network.ServerPlayerEntity player = context.player();
            context.server().execute(() -> handleGuideCommand(player, payload.targetType()));
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
    }

    private void handleGuideCommand(net.minecraft.server.network.ServerPlayerEntity player, String targetType) {
        net.minecraft.server.world.ServerWorld world = player.getServerWorld();
        if ("status".equals(targetType)) {
            GuideSession s = ACTIVE_GUIDES.get(player.getUuid());
            if (s == null) {
                player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Hiện tại mình chưa dẫn đường đi đâu cả, bạn muốn mình tìm làng hay đi khám phá không?"), false);
            } else {
                int rem = (int) Math.sqrt(player.getBlockPos().getSquaredDistance(s.destination()));
                String dir = getDirectionName(player.getBlockPos(), s.destination());
                player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Còn cách §e" + s.label() + "§f khoảng §a" + rem + " block§f nữa về hướng §b" + dir + "§f nhé!"), false);
            }
            return;
        }

        net.minecraft.entity.mob.MobEntity buddy = world.getEntitiesByClass(net.minecraft.entity.mob.MobEntity.class, player.getBoundingBox().expand(24.0),
                e -> e.isAlive() && e.getClass().getSimpleName().equals("BoryaEntity"))
                .stream().findFirst().orElse(null);
        if (buddy == null) return;

        if ("stop".equals(targetType)) {
            ACTIVE_GUIDES.remove(player.getUuid());
            buddy.getNavigation().stop();
            player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Được rồi, mình dừng dẫn đường tại đây nhé!"), false);
            return;
        }

        net.minecraft.util.math.BlockPos origin = player.getBlockPos();
        net.minecraft.util.math.BlockPos found = null;
        String label = "vùng đất mới";

        if ("village".equals(targetType)) {
            found = world.locateStructure(net.minecraft.registry.tag.StructureTags.VILLAGE, origin, 64, false);
            label = "ngôi làng gần nhất";
        } else if ("mineshaft".equals(targetType)) {
            found = world.locateStructure(net.minecraft.registry.tag.StructureTags.MINESHAFT, origin, 64, false);
            label = "hầm mỏ bỏ hoang";
        } else {
            found = world.locateStructure(net.minecraft.registry.tag.StructureTags.VILLAGE, origin, 40, false);
            if (found != null) {
                label = "ngôi làng gần đây";
            } else {
                double angle = world.random.nextDouble() * Math.PI * 2;
                found = new net.minecraft.util.math.BlockPos(
                        origin.getX() + (int) (Math.cos(angle) * 120),
                        origin.getY(),
                        origin.getZ() + (int) (Math.sin(angle) * 120)
                );
                label = "vùng đất mới phía xa";
            }
        }

        if (found == null) {
            player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Khu vực quanh đây rộng quá, mình chưa dò ra dấu vết nào cả!"), false);
            return;
        }

        int dist = (int) Math.sqrt(origin.getSquaredDistance(found));
        String dir = getDirectionName(origin, found);
        ACTIVE_GUIDES.put(player.getUuid(), new GuideSession(buddy.getUuid(), found, label, 3600, 0, 0));
        player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Mình tìm thấy §e" + label + "§f cách đây khoảng §a" + dist + " block§f về hướng §b" + dir + "§f (X:" + found.getX() + ", Z:" + found.getZ() + ")! Đi theo mình nào!"), false);
    }

    private void onServerTick(net.minecraft.server.MinecraftServer server) {
        if (ACTIVE_GUIDES.isEmpty()) return;
        for (var entry : ACTIVE_GUIDES.entrySet()) {
            net.minecraft.server.network.ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            GuideSession session = entry.getValue();
            if (player == null || session.ticksLeft() == 0) {
                ACTIVE_GUIDES.remove(entry.getKey());
                continue;
            }
            net.minecraft.server.world.ServerWorld world = player.getServerWorld();
            net.minecraft.entity.Entity ent = world.getEntity(session.buddyId());
            if (!(ent instanceof net.minecraft.entity.mob.MobEntity buddy) || !buddy.isAlive()) {
                ACTIVE_GUIDES.remove(entry.getKey());
                continue;
            }

            double distToDest = Math.sqrt(buddy.squaredDistanceTo(session.destination().getX(), buddy.getY(), session.destination().getZ()));
            if (14.0 > distToDest) {
                player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Tới nơi rồi bạn ơi! Đây chính là §e" + session.label() + "§f nè!"), false);
                ACTIVE_GUIDES.remove(entry.getKey());
                continue;
            }

            int warnCd = Math.max(0, session.waterWarnCooldown() - 1);
            int stuck = session.stuckTicks();

            // 1. Phản ứng cảnh báo quái vật chặn đường
            if (warnCd == 0 && session.ticksLeft() % 40 == 0) {
                boolean hasMonster = !world.getEntitiesByClass(net.minecraft.entity.mob.HostileEntity.class, buddy.getBoundingBox().expand(8.0), net.minecraft.entity.Entity::isAlive).isEmpty();
                if (hasMonster) {
                    player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Cẩn thận! Có quái vật đang lảng vảng phía trước, chuẩn bị vũ khí nào!"), false);
                    warnCd = 240;
                }
            }

            // 2. Đợi nếu bạn đi chậm hơn 14 block
            if (buddy.squaredDistanceTo(player) > 196.0) {
                buddy.getNavigation().stop();
                buddy.getLookControl().lookAt(player, 30.0f, 30.0f);
            } else if (session.ticksLeft() % 20 == 0) {
                double dx = session.destination().getX() - buddy.getX();
                double dz = session.destination().getZ() - buddy.getZ();
                double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
                double stepX = buddy.getX() + (dx / len) * Math.min(14.0, len);
                double stepZ = buddy.getZ() + (dz / len) * Math.min(14.0, len);

                // Kiểm tra nước sâu phía trước hoặc Borya đang chạm nước
                net.minecraft.util.math.BlockPos frontPos = net.minecraft.util.math.BlockPos.ofFloored(
                        buddy.getX() + (dx / len) * 2.5, buddy.getY() - 0.5, buddy.getZ() + (dz / len) * 2.5
                );
                boolean waterAhead = buddy.isTouchingWater() || world.getFluidState(frontPos).isIn(net.minecraft.registry.tag.FluidTags.WATER);

                if (waterAhead) {
                    buddy.getNavigation().stop();
                    buddy.getLookControl().lookAt(player, 30.0f, 30.0f);
                    if (warnCd == 0) {
                        player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Meow... trước mặt là nước sâu rồi! Mình sợ ướt lông lắm, bạn chèo thuyền hoặc bắc cầu qua bờ bên kia rồi mình dẫn tiếp nhé!"), false);
                        warnCd = 260;
                    }
                } else {
                    boolean moved = buddy.getNavigation().startMovingTo(stepX, buddy.getY(), stepZ, 1.15);
                    if (!moved && buddy.getNavigation().isIdle()) {
                        stuck++;
                        if (stuck >= 4 && warnCd == 0) {
                            player.sendMessage(net.minecraft.text.Text.literal("§d[Borya]§f Phía trước vướng vách đá hoặc vực cao quá, bạn thử tìm đường vòng hoặc bắc lối đi giúp mình nhé!"), false);
                            warnCd = 260;
                            stuck = 0;
                        }
                    } else {
                        stuck = 0;
                    }
                }
            }

            ACTIVE_GUIDES.put(entry.getKey(), new GuideSession(session.buddyId(), session.destination(), session.label(), session.ticksLeft() - 1, warnCd, stuck));
        }
    }

    private static String getDirectionName(net.minecraft.util.math.BlockPos from, net.minecraft.util.math.BlockPos to) {
        double angle = Math.toDegrees(Math.atan2(to.getZ() - from.getZ(), to.getX() - from.getX()));
        if (angle >= -22.5 && angle < 22.5) return "Đông";
        if (angle >= 22.5 && angle < 67.5) return "Đông Nam";
        if (angle >= 67.5 && angle < 112.5) return "Nam";
        if (angle >= 112.5 && angle < 157.5) return "Tây Nam";
        if (angle >= 157.5 || angle < -157.5) return "Tây";
        if (angle >= -157.5 && angle < -112.5) return "Tây Bắc";
        if (angle >= -112.5 && angle < -67.5) return "Bắc";
        return "Đông Bắc";
    }


    private static void onClientTick(MinecraftClient client) {
        if (suppressWheelTicks > 0) {
            suppressWheelTicks--;
            if (client.currentScreen != null && client.currentScreen.getClass().getSimpleName().contains("Wheel")) {
                client.setScreen(null);
            }
        }
        // Cảm biến chủ động: Thấy chủ nhân đập gỗ là Borya tự chạy lại phụ một tay
              if (client.player != null && client.world != null && actionStage == 0
              && client.interactionManager != null && client.interactionManager.isBreakingBlock()
              && client.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit
              && client.world.getBlockState(hit.getBlockPos()).isIn(net.minecraft.registry.tag.BlockTags.LOGS)) {
            long now = System.currentTimeMillis();
            if (now - lastAutoHelpWoodTime > 15000) {
                Box near = client.player.getBoundingBox().expand(14.0);
                client.world.getOtherEntities(client.player, near, e -> e.isAlive() && e.getClass().getSimpleName().equals("BoryaEntity"))
                        .stream().findFirst().ifPresent(buddy -> {
                            lastAutoHelpWoodTime = now;
                            String name = buddy.hasCustomName() ? buddy.getCustomName().getString() : buddy.getName().getString();
                            showInWorldSpeech(client, buddy, name, "Thấy bạn đang chặt cây kìa, để mình chạy lại phụ một tay nhé!");
                            triggerTask(buddy, name, "wood");
                        });
            }
        }

        if (actionStage == 0 || pendingBuddy == null || client.player == null) return;
        try {
            if (actionStage == 1) {
                suppressWheelTicks = 20; // Chặn tuyệt đối bảng Wheel trong 1 giây sau khi chat lệnh
                Class<?> wheelAskClass = Class.forName("net.donila.friend.wheel.WheelAsk");
                Object askPayload = wheelAskClass.getConstructor(long.class).newInstance(Long.MIN_VALUE);
                net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                        (net.minecraft.network.packet.CustomPayload) askPayload
                );
                actionStage = 2; // Đợi 1 tick cho Server mở phiên WheelAsk xong mới bắn WheelPick
            } else if (actionStage == 2) {
                String pickId = switch (pendingSubAction) {
                    case "wood" -> "дерево";
                    case "food" -> "еда";
                    case "fish" -> "рыба";
                    case "mine" -> "шахта";
                    case "farm" -> "урожай";
                    case "breed" -> "животные";
                    case "build" -> "строить";
                    case "cook" -> "готовить";
                    case "guard" -> "защищать";
                    case "store" -> "сундук";
                    case "home" -> "домой";
                    case "stay" -> "не_ходи";
                    case "follow" -> "иди_за_мной";
                    default -> "";
                };
                if (!pickId.isEmpty()) {
                    Class<?> wheelPickClass = Class.forName("net.donila.friend.wheel.WheelPick");
                    Object pickPayload = wheelPickClass.getConstructor(String.class, long.class)
                            .newInstance(pickId, Long.MIN_VALUE);
                    net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                            (net.minecraft.network.packet.CustomPayload) pickPayload
                    );
                }
                pendingBuddy = null;
                pendingSubAction = null;
                actionStage = 0;
            }
        } catch (Exception e) {
            pendingBuddy = null;
            pendingSubAction = null;
            actionStage = 0;
        }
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
        for (String t : List.of("WOOD", "MINE", "FOOD", "FISH", "FARM", "BREED", "BUILD", "GUARD", "COOK", "HOME",
                "GREETING", "FEELING", "JOKE", "WEATHER", "PRAISE", "MONSTER", "WORLD", "QUESTION", "CHAT")) {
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
                    if (clean.length() >= 6) uniqueAll.add(clean);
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
            if (norm.contains("vong co") || norm.contains("bat tay") || norm.contains("phim k")) continue;
            TOPIC_LINES.get(classifyTopic(norm)).add(line);
        }
    }

    private static String classifyTopic(String norm) {
        if (hasAny(norm, "chat go", "don go", "cay coi", "rung", "riu", "than cay", "van go")) return "WOOD";
        if (hasAny(norm, "dao mo", "hang dong", "thit nguoi", "quang", "kim cuong", "sat", "han", "coc", "bong toi", "duoc")) return "MINE";
        if (hasAny(norm, "di san", "thit", "thuc an", "thien nhien", "dap", "banh mi", "tao", "doi bung", "no")) return "FOOD";
        if (hasAny(norm, "cau ca", "co the gay ra", "voi ca", "bai hat ho", "ho nuoc", "song", "bien")) return "FISH";
        if (hasAny(norm, "trong trot", "lam ruong", "lua mi", "hat giong", "thu hoach", "cuoc", "vuon", "hoa")) return "FARM";
        if (hasAny(norm, "chan nuoi", "con lon", "con bo", "con cuu", "con ga", "cho an", "thu cung")) return "BREED";
        if (hasAny(norm, "xay dung", "xay nha", "gach da", "cong trinh", "mai nha", "tuong", "cua")) return "BUILD";
        if (hasAny(norm, "bao ve", "quai vat", "chien dau", "dau nhau", "kiem", "cung", "zombie", "creeper", "skeleton")) return "MONSTER";
        if (hasAny(norm, "nau an", "nuong thit", "lo nung", "bep lua", "cam")) return "COOK";
        if (hasAny(norm, "ve nha", "can nha", "giuong", "nghi ngoi", "ngu")) return "HOME";
        if (hasAny(norm, "xin chao", "chao buoi", "gap lai", "tam biet", "hen gap")) return "GREETING";
        if (hasAny(norm, "buon", "vui", "met", "so hai", "co don", "cam giac", "tam su", "nho", "thich")) return "FEELING";
        if (hasAny(norm, "dua", "cuoi", "hai huoc", "ngoc", "luoi", "tro choi")) return "JOKE";
        if (hasAny(norm, "mua", "nang", "troi", "dem", "sang", "toi", "lanh", "nong", "gio")) return "WEATHER";
        if (hasAny(norm, "gioi", "tuyet", "cam on", "ban than", "tot bung", "giup do", "yeu quy")) return "PRAISE";
        if (hasAny(norm, "lang", "the gioi", "phieu luu", "kham pha", "duong di", "phuong huong")) return "WORLD";
        if (hasAny(norm, "tai sao", "la gi", "nhu the nao", "o dau", "khi nao", "co biet")) return "QUESTION";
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
        if (answer != null) {
    showInWorldSpeech(client, buddy, name, answer);
    return false;
}
    return true;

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
                if (hasPhrase(rest, "tim lang", "dan di lang", "ngoi lang", "village")) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new GuidePayload("village"));
            return pick("Để mình dò xem quanh đây có ngôi làng nào không nhé!", "Chờ chút, mình đang ngửi hướng gió tìm làng gần nhất đây!");
        }
        if (hasPhrase(rest, "tim ham mo", "tim mo", "mineshaft")) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new GuidePayload("mineshaft"));
            return pick("Để mình dò xem bên dưới có hầm mỏ bỏ hoang nào không nhé!");
        }
        if (hasPhrase(rest, "di phieu luu", "kham pha", "dan duong", "dan di tim", "dan minh di", "di choi", "dao choi")) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new GuidePayload("explore"));
            return pick("Đi thôi! Để mình chạy trước dẫn đường cho bạn khám phá vùng đất mới nhé!");
        }
        if (hasPhrase(rest, "dung dan", "ngung dan", "thoi khong tim nua")) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new GuidePayload("stop"));
            return pick("Ok, mình dừng dẫn đường tại đây nhé!");
        }        
        if (hasPhrase(rest, "bao xa", "sap toi chua", "toi chua", "con xa khong")) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new GuidePayload("status"));
            return pick("Để mình ngó xem còn bao xa nữa nhé!");
        }


                if (hasPhrase(rest, "di theo", "theo toi", "theo minh", "di cung", "lai day", "bam theo", "qua day")) {
            net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new GuidePayload("stop"));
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

        return null;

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
      lastAutoHelpWoodTime = System.currentTimeMillis();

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
             if (!bestMatches.isEmpty() && maxScore >= 2) return bestMatches.get(ThreadLocalRandom.current().nextInt(bestMatches.size()));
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
