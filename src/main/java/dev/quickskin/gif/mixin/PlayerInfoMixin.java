package dev.quickskin.gif.mixin;

import dev.quickskin.gif.GifSkinClient;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Same hook as Quick Skin (priority 500); a higher number runs later, so the GIF wins for players who share one.
@Mixin(value = PlayerInfo.class, priority = 1500)
abstract class PlayerInfoMixin {
    @Inject(method = "getSkin", at = @At("TAIL"), cancellable = true)
    private void gifskin$remote(CallbackInfoReturnable<PlayerSkin> cir) {
        Identifier gif = GifSkinClient.remoteTexture(((PlayerInfo) (Object) this).getProfile().id());
        if (gif == null) return;
        PlayerSkin s = cir.getReturnValue();
        cir.setReturnValue(new PlayerSkin(new ClientAsset.ResourceTexture(gif, gif),
                s.cape(), s.elytra(), s.model(), s.secure()));
    }
}
