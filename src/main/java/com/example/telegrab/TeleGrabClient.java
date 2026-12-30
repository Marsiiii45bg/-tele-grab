package com.example.telegrab;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

public class TeleGrabClient implements ClientModInitializer {

    private static KeyBinding grabKey;
    private static int grabbedEntityId = -1;
    private static double grabDistance = 5.0;

    @Override
    public void onInitializeClient() {
        grabKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Захват существа (TeleGrab)",
                InputUtil.Type.MOUSE,
                GLFW.GLFW_MOUSE_BUTTON_4,
                "TeleGrab"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.world == null || client.currentScreen != null) {
                if (grabbedEntityId != -1) {
                    sendReleasePacket();
                    grabbedEntityId = -1;
                }
                return;
            }

            if (grabKey.isPressed()) {
                if (grabbedEntityId == -1) {
                    tryGrabEntity(client);
                }
                if (grabbedEntityId != -1) {
                    Entity target = client.world.getEntityById(grabbedEntityId);
                    if (target == null || !target.isAlive()) {
                        sendReleasePacket();
                        grabbedEntityId = -1;
                        return;
                    }
                    Vec3d eyePos = client.player.getCameraPosVec(1.0f);
                    Vec3d lookVec = client.player.getRotationVec(1.0f);
                    Vec3d holdPos = eyePos.add(lookVec.multiply(grabDistance));
                    sendGrabPacket(grabbedEntityId, holdPos);
                }
            } else if (grabbedEntityId != -1) {
                sendReleasePacket();
                grabbedEntityId = -1;
            }
        });
    }

    private static void tryGrabEntity(MinecraftClient client) {
        if (client.player == null) return;
        Vec3d eyePos = client.player.getCameraPosVec(1.0f);
        Vec3d lookVec = client.player.getRotationVec(1.0f);
        double maxDist = 24.0;

        HitResult blockHit = client.player.raycast(maxDist, 1.0f, false);
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxDist = blockHit.getPos().distanceTo(eyePos);
        }

        Vec3d endPos = eyePos.add(lookVec.multiply(maxDist));
        Box searchBox = client.player.getBoundingBox().stretch(lookVec.multiply(maxDist)).expand(1.0);

        EntityHitResult entityHit = ProjectileUtil.raycast(
                client.player,
                eyePos,
                endPos,
                searchBox,
                entity -> entity instanceof LivingEntity living && living.isAlive() && !entity.isSpectator(),
                maxDist * maxDist
        );

        if (entityHit != null) {
            grabbedEntityId = entityHit.getEntity().getId();
            grabDistance = Math.max(2.5, eyePos.distanceTo(entityHit.getPos()));
        }
    }

    private static void sendGrabPacket(int entityId, Vec3d pos) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(entityId);
        buf.writeDouble(pos.x);
        buf.writeDouble(pos.y);
        buf.writeDouble(pos.z);
        ClientPlayNetworking.send(TeleGrabMod.GRAB_PACKET_ID, buf);
    }

    private static void sendReleasePacket() {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(-1);
        ClientPlayNetworking.send(TeleGrabMod.GRAB_PACKET_ID, buf);
    }
}
