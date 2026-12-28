package de.cumulus.mixin;

import de.cumulus.Cumulus;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import net.minecraft.world.explosion.Explosion;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow @Final private World world;

    @Inject(method = "affectWorld", at = @At("HEAD"))
    private void cumulus$protectGraves(boolean particles, CallbackInfo ci) {
        if (Cumulus.deaths() != null && world instanceof ServerWorld sw) {
            ((Explosion) (Object) this).getAffectedBlocks().removeIf(p -> Cumulus.deaths().graveAt(sw, p) != null);
        }
    }
}
