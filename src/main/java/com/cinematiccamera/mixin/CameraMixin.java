package com.cinematiccamera.mixin;

import com.cinematiccamera.CinematicCamera;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.world.BlockView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow protected abstract void setPos(double x, double y, double z);
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    // Dritte Person erzwingen, damit der Spieler gerendert und die Hand ausgeblendet wird.
    @ModifyVariable(method = "update", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private boolean ccam$forceThirdPerson(boolean thirdPerson) {
        return CinematicCamera.active || thirdPerson;
    }

    // Echte Renderkamera ueberschreiben (Bildschirm und OBS sehen dasselbe).
    @Inject(method = "update", at = @At("TAIL"))
    private void ccam$override(BlockView area, Entity focusedEntity, boolean thirdPerson,
                               boolean inverseView, float tickDelta, CallbackInfo ci) {
        if (!CinematicCamera.active || focusedEntity == null) return;
        double[] r = CinematicCamera.compute(focusedEntity, tickDelta);
        if (r == null) return;
        this.setPos(r[0], r[1], r[2]);
        this.setRotation((float) r[3], (float) r[4]);
    }
}
