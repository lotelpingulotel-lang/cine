package de.cumulus.mixin;

import de.cumulus.Cumulus;
import de.cumulus.data.PlayerRecord;
import de.cumulus.data.PlayerState;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerEntityMixin {
    // onDeath läuft erst, nachdem ein Totem NICHT gegriffen hat.
    @Inject(method = "onDeath", at = @At("HEAD"), cancellable = true)
    private void cumulus$onDeath(DamageSource source, CallbackInfo ci) {
        if (Cumulus.deaths() != null && Cumulus.deaths().onDeath((ServerPlayerEntity) (Object) this, source)) {
            ci.cancel();
        }
    }

    @Inject(method = "getPlayerListName", at = @At("HEAD"), cancellable = true)
    private void cumulus$listName(CallbackInfoReturnable<Text> cir) {
        if (Cumulus.deaths() == null) return;
        ServerPlayerEntity self = (ServerPlayerEntity) (Object) this;
        PlayerRecord r = Cumulus.deaths().record(self.getUuid());
        if (r == null || r.state == PlayerState.ALIVE) return;
        cir.setReturnValue(Text.literal((r.state == PlayerState.DOWNED ? "☠ " : "✖ ") + self.getGameProfile().getName())
                .formatted(Formatting.RED));
    }
}
