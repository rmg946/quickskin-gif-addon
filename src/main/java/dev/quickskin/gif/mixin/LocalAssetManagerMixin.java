package dev.quickskin.gif.mixin;

import com.quickskin.mod.client.services.LocalAssetManager;
import com.quickskin.mod.common.data.TextureQuality;
import dev.quickskin.gif.GifSkinClient;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalAssetManager.class)
abstract class LocalAssetManagerMixin {
    // Every skin texture Quick Skin shows (list tile, preview, the player) comes from here.
    @Inject(method = "getTextureLocation", at = @At("RETURN"), cancellable = true)
    private void gif$animated(String hash, TextureQuality quality, CallbackInfoReturnable<Identifier> cir) {
        Identifier gif = GifSkinClient.textureFor(hash);
        if (gif != null && cir.getReturnValue() != null) cir.setReturnValue(gif);
    }
}
