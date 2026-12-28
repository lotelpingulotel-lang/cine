package de.cumulus.mixin;

import com.mojang.authlib.GameProfile;
import de.cumulus.Cumulus;
import net.minecraft.server.PlayerManager;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

@Mixin(PlayerManager.class)
public abstract class PlayerManagerMixin {
    @Inject(method = "checkCanJoin", at = @At("HEAD"), cancellable = true)
    private void cumulus$checkCanJoin(SocketAddress address, GameProfile profile, CallbackInfoReturnable<Text> cir) {
        if (Cumulus.deaths() == null) return;
        boolean op = ((PlayerManager) (Object) this).isOperator(profile);
        Text denial = Cumulus.deaths().loginDenial(profile.getId(), op);
        if (denial != null) cir.setReturnValue(denial);
    }
}
