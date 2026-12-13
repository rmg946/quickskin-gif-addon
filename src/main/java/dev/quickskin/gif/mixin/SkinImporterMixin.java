package dev.quickskin.gif.mixin;

import com.quickskin.mod.client.gui.util.SkinImporter;
import com.quickskin.mod.common.data.AssetMetadata;
import dev.quickskin.gif.GifSkinClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Files;
import java.nio.file.Path;

@Mixin(SkinImporter.class)
abstract class SkinImporterMixin {
    // The menu's drop handler keeps only files this returns true for.
    @Inject(method = "isSkinImage", at = @At("HEAD"), cancellable = true)
    private static void gif$isSkinImage(Path path, CallbackInfoReturnable<Boolean> cir) {
        if (GifSkinClient.isGif(path)) cir.setReturnValue(true);
    }

    @Inject(method = "importSkin", at = @At("HEAD"), cancellable = true)
    private static void gif$importSkin(Path source, CallbackInfoReturnable<AssetMetadata> cir) {
        if (GifSkinClient.isGif(source) && Files.isRegularFile(source)) {
            cir.setReturnValue(GifSkinClient.importGif(source));
        }
    }
}
