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
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

public class TeleGrabClient implements ClientModInitializer {

    private static KeyBinding grabKey;
    private static int grabbedEntityId = -1;
    private static double grabDistance = 5.0;

    public static boolean isGrabbing() {
        return grabbedEntityId != -1;
    }

    public static void adjustDistance(double scrollDelta) {
        if (grabbedEntityId == -1) return;
        grabDistance = MathHelper.clamp(grabDistance + scrollDelta * 1.2, 2.0, 40.0);
    }

    public static void throwGrabbedEntity() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (grabbedEntityId == -1 || client.player == null) return;

        Vec3d lookVec = client.player.getRotationVec(1.0f).normalize();
        Vec3d launchVel = lookVec.multiply(2.8).add(0.0, 0.35, 0.0);

        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(grabbedEntityId);
        buf.writeDouble(launchVel.x);
        buf.writeDouble(launchVel.y);
        buf.writeDouble(launchVel.z);
        ClientPlayNetworking.send(TeleGrabMod.THROW_PACKET_ID, buf);

        grabbedEntityId = -1;
    }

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
                    spawnPhysgunBeam(client, target);
                }
            } else if (grabbedEntityId != -1) {
                sendReleasePacket();
                grabbedEntityId = -1;
            }
        });
    }

    private static void spawnPhysgunBeam(MinecraftClient client, Entity target) {
        if (client.player == null || client.world == null) return;

        Vec3d eyePos = client.player.getCameraPosVec(1.0f);
        Vec3d lookVec = client.player.getRotationVec(1.0f);
        Vec3d rightVec = lookVec.crossProduct(new Vec3d(0.0, 1.0, 0.0));
        if (rightVec.lengthSquared() > 0.0001) {
            rightVec = rightVec.normalize();
        }
        Vec3d startPos = eyePos.add(lookVec.multiply(0.6)).add(rightVec.multiply(0.32)).add(0.0, -0.22, 0.0);
        Vec3d endPos = target.getPos().add(0.0, target.getHeight() * 0.5, 0.0);

        double dist = startPos.distanceTo(endPos);
        int points = Math.min(45, Math.max(8, (int) (dist * 2.5)));

        for (int i = points; i >= 1; i--) {
            double t = (double) i / (double) points;
            Vec3d p = startPos.lerp(endPos, t);
            client.world.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 0.0, 0.0, 0.0);
        }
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
            grabDistance = MathHelper.clamp(eyePos.distanceTo(entityHit.getPos()), 2.0, 40.0);
            client.player.playSound(SoundEvents.BLOCK_BEACON_ACTIVATE, 0.5f, 1.8f);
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
