package com.example.mimichat;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.StructureTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.gen.structure.Structure;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MimiChatMod implements ModInitializer {
    public record GuidePayload(String targetType) implements CustomPayload {
        public static final Id<GuidePayload> ID = new Id<>(Identifier.of("mimichat", "guide_request"));
        public static final PacketCodec<RegistryByteBuf, GuidePayload> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, GuidePayload::targetType, GuidePayload::new
        );
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    private record GuideSession(UUID buddyId, BlockPos destination, String label, int ticksLeft) {}
    private static final Map<UUID, GuideSession> ACTIVE_GUIDES = new ConcurrentHashMap<>();

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playC2S().register(GuidePayload.ID, GuidePayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(GuidePayload.ID, (payload, context) -> {
            ServerPlayerEntity player = context.player();
            context.server().execute(() -> startGuiding(player, payload.targetType()));
        });

        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
    }

    private void startGuiding(ServerPlayerEntity player, String targetType) {
        ServerWorld world = player.getServerWorld();
        MobEntity buddy = world.getEntitiesByClass(MobEntity.class, player.getBoundingBox().expand(24.0),
                e -> e.isAlive() && e.getClass().getSimpleName().equals("BoryaEntity"))
                .stream().findFirst().orElse(null);

        if (buddy == null) return;

        if ("stop".equals(targetType)) {
            ACTIVE_GUIDES.remove(player.getUuid());
            buddy.getNavigation().stop();
            player.sendMessage(Text.literal("§d[Borya]§f Được rồi, mình dừng dẫn đường tại đây nhé!"), false);
            return;
        }

        BlockPos origin = player.getBlockPos();
        BlockPos found = null;
        String label = "vùng đất mới";

        if ("village".equals(targetType)) {
            found = world.locateStructure(StructureTags.VILLAGE, origin, 64, false);
            label = "ngôi làng gần nhất";
        } else if ("temple".equals(targetType)) {
            TagKey<Structure> templeTag = TagKey.of(RegistryKeys.STRUCTURE, Identifier.of("minecraft", "on_ocean_explorer_maps"));
            found = world.locateStructure(StructureTags.SHIPWRECK, origin, 64, false);
            if (found == null) found = world.locateStructure(templeTag, origin, 64, false);
            label = "di tích / công trình cổ";
        } else if ("mineshaft".equals(targetType)) {
            found = world.locateStructure(StructureTags.MINESHAFT, origin, 64, false);
            label = "hầm mỏ bỏ hoang";
        } else {
            // Phiêu lưu tự do: tìm làng trước, nếu xa quá thì chọn điểm khám phá cách 120 block
            found = world.locateStructure(StructureTags.VILLAGE, origin, 40, false);
            if (found != null) {
                label = "ngôi làng gần đây";
            } else {
                double angle = world.random.nextDouble() * Math.PI * 2;
                int tx = origin.getX() + (int) (Math.cos(angle) * 120);
                int tz = origin.getZ() + (int) (Math.sin(angle) * 120);
                found = new BlockPos(tx, origin.getY(), tz);
                label = "vùng đất mới phía xa";
            }
        }

        if (found == null) {
            player.sendMessage(Text.literal("§d[Borya]§f Khu vực quanh đây rộng quá, mình chưa dò ra dấu vết nào cả!"), false);
            return;
        }

        int dist = (int) Math.sqrt(origin.getSquaredDistance(found));
        String dir = getDirectionName(origin, found);
        ACTIVE_GUIDES.put(player.getUuid(), new GuideSession(buddy.getUuid(), found, label, 2400)); // Dẫn tối đa 2 phút

        player.sendMessage(Text.literal("§d[Borya]§f Mình tìm thấy §e" + label + "§f cách đây khoảng §a" + dist + " block§f về hướng §b" + dir + "§f (tọa độ X:" + found.getX() + ", Z:" + found.getZ() + ")! Đi theo mình nào!"), false);
    }

    private void onServerTick(MinecraftServer server) {
        if (ACTIVE_GUIDES.isEmpty()) return;
        for (Map.Entry<UUID, GuideSession> entry : ACTIVE_GUIDES.entrySet()) {
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());
            GuideSession session = entry.getValue();
            if (player == null || session.ticksLeft() <= 0) {
                ACTIVE_GUIDES.remove(entry.getKey());
                continue;
            }
            ServerWorld world = player.getServerWorld();
            Entity ent = world.getEntity(session.buddyId());
            if (!(ent instanceof MobEntity buddy) || !buddy.isAlive()) {
                ACTIVE_GUIDES.remove(entry.getKey());
                continue;
            }

            double distToDest = Math.sqrt(buddy.squaredDistanceTo(session.destination().getX(), buddy.getY(), session.destination().getZ()));
            if (distToDest < 12.0) {
                player.sendMessage(Text.literal("§d[Borya]§f Tới nơi rồi bạn ơi! Đây chính là §e" + session.label() + "§f nè!"), false);
                ACTIVE_GUIDES.remove(entry.getKey());
                continue;
            }

            // Nếu người chơi tụt lại quá 14 block -> Borya dừng lại quay đầu chờ bạn
            if (buddy.squaredDistanceTo(player) > 196.0) {
                buddy.getNavigation().stop();
                buddy.getLookControl().lookAt(player, 30.0f, 30.0f);
            } else if (session.ticksLeft() % 20 == 0) {
                // Tính điểm dừng trung gian cách Borya 16 block về phía đích để AI tìm đường mượt
                double dx = session.destination().getX() - buddy.getX();
                double dz = session.destination().getZ() - buddy.getZ();
                double len = Math.max(1.0, Math.sqrt(dx * dx + dz * dz));
                double stepX = buddy.getX() + (dx / len) * Math.min(16.0, len);
                double stepZ = buddy.getZ() + (dz / len) * Math.min(16.0, len);
                buddy.getNavigation().startMovingTo(stepX, buddy.getY(), stepZ, 1.15);
            }

            ACTIVE_GUIDES.put(entry.getKey(), new GuideSession(session.buddyId(), session.destination(), session.label(), session.ticksLeft() - 1));
        }
    }

    private static String getDirectionName(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        double angle = Math.toDegrees(Math.atan2(dz, dx));
        if (angle >= -22.5 && angle < 22.5) return "Đông";
        if (angle >= 22.5 && angle < 67.5) return "Đông Nam";
        if (angle >= 67.5 && angle < 112.5) return "Nam";
        if (angle >= 112.5 && angle < 157.5) return "Tây Nam";
        if (angle >= 157.5 || angle < -157.5) return "Tây";
        if (angle >= -157.5 && angle < -112.5) return "Tây Bắc";
        if (angle >= -112.5 && angle < -67.5) return "Bắc";
        return "Đông Bắc";
    }
}
