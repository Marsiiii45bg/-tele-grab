package com.example.telegrab;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TeleGrabMod implements ModInitializer {

    public static final Identifier GRAB_PACKET_ID = new Identifier("telegrab", "grab_update");
    public static final Identifier THROW_PACKET_ID = new Identifier("telegrab", "throw_entity");

    private static final Map<UUID, GrabData> ACTIVE_GRABS = new ConcurrentHashMap<>();
    private static final Set<UUID> GRABBED_PLAYERS = ConcurrentHashMap.newKeySet();

    public static boolean isPlayerGrabbed(UUID playerUuid) {
        return GRABBED_PLAYERS.contains(playerUuid);
    }

    @Override
    public void onInitialize() {
        ServerPlayNetworking.registerGlobalReceiver(GRAB_PACKET_ID, (server, player, handler, buf, responseSender) -> {
            int entityId = buf.readInt();
            if (entityId < 0) {
                server.execute(() -> ACTIVE_GRABS.remove(player.getUuid()));
                return;
            }
            double x = buf.readDouble();
            double y = buf.readDouble();
            double z = buf.readDouble();
            server.execute(() -> ACTIVE_GRABS.put(player.getUuid(), new GrabData(entityId, new Vec3d(x, y, z))));
        });

        ServerPlayNetworking.registerGlobalReceiver(THROW_PACKET_ID, (server, player, handler, buf, responseSender) -> {
            int entityId = buf.readInt();
            double vx = buf.readDouble();
            double vy = buf.readDouble();
            double vz = buf.readDouble();

            server.execute(() -> {
                ACTIVE_GRABS.remove(player.getUuid());
                Entity target = player.getServerWorld().getEntityById(entityId);
                if (target != null && target.isAlive() && !target.isRemoved()) {
                    Vec3d launchVel = new Vec3d(vx, vy, vz);
                    target.setVelocity(launchVel);
                    target.velocityModified = true;
                    target.fallDistance = 0.0f;

                    if (target instanceof ServerPlayerEntity targetPlayer) {
                        targetPlayer.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(targetPlayer));
                    }

                    player.getServerWorld().playSound(
                            null,
                            player.getBlockPos(),
                            SoundEvents.ENTITY_ENDER_DRAGON_FLAP,
                            SoundCategory.PLAYERS,
                            0.8f,
                            1.5f
                    );
                }
            });
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ACTIVE_GRABS.remove(handler.player.getUuid());
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            GRABBED_PLAYERS.clear();
            Iterator<Map.Entry<UUID, GrabData>> iterator = ACTIVE_GRABS.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<UUID, GrabData> entry = iterator.next();
                ServerPlayerEntity holder = server.getPlayerManager().getPlayer(entry.getKey());
                if (holder == null || !holder.isAlive() || holder.isDisconnected()) {
                    iterator.remove();
                    continue;
                }

                GrabData data = entry.getValue();
                Entity target = holder.getServerWorld().getEntityById(data.entityId);
                if (target == null || !target.isAlive() || target.isRemoved()) {
                    iterator.remove();
                    continue;
                }

                Vec3d centerPos = target.getPos().add(0.0, target.getHeight() * 0.5, 0.0);
                Vec3d diff = data.targetPos.subtract(centerPos);
                if (diff.lengthSquared() > 3600.0) {
                    iterator.remove();
                    continue;
                }

                Vec3d velocity = diff.multiply(0.45);
                target.setVelocity(velocity);
                target.velocityModified = true;
                target.fallDistance = 0.0f;

                if (target instanceof ServerPlayerEntity targetPlayer) {
                    GRABBED_PLAYERS.add(targetPlayer.getUuid());
                    targetPlayer.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(targetPlayer));
                }
            }
        });
    }

    private record GrabData(int entityId, Vec3d targetPos) {
    }
}
