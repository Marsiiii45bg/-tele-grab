package com.example.telegrab.mixin;

import com.example.telegrab.TeleGrabClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseMixin {

    @Shadow
    @Final
    private MinecraftClient client;

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void telegrab$handleScrollDistance(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (this.client.currentScreen == null && TeleGrabClient.isGrabbing()) {
            TeleGrabClient.adjustDistance(vertical);
            ci.cancel();
        }
    }

    @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
    private void telegrab$handleThrowClick(long window, int button, int action, int mods, CallbackInfo ci) {
        if (this.client.currentScreen == null
                && TeleGrabClient.isGrabbing()
                && button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && action == GLFW.GLFW_PRESS) {
            TeleGrabClient.throwGrabbedEntity();
            ci.cancel();
        }
    }
}
