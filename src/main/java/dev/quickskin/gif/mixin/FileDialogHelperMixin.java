package dev.quickskin.gif.mixin;

import com.quickskin.mod.client.gui.util.FileDialogHelper;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Adds *.gif to Quick Skin's skin dialog. Quick Skin opens it with SDL from 26.3 and with TinyFD before, and
 * the TinyFD call sits in a lambda, hence the regex. Each injector matches in one of the two cases only, so
 * all are require = 0: with neither, the dialog stays as it was and dropping a .gif on the menu still works.
 */
@Mixin(FileDialogHelper.class)
abstract class FileDialogHelperMixin {
    private static final String DIALOG = "/^(openSkinFileDialog|lambda\\$openSkinFileDialog\\$\\d+)$/";

    // 26.3: SDL takes a name and a "png;webp;..." pattern.
    @ModifyConstant(method = DIALOG, require = 0, constant = @Constant(stringValue = "png;webp;jpg;jpeg;cpmmodel"))
    private static String gif$pattern(String pattern) {
        return pattern + ";gif";
    }

    // 26.3 and before: the label shown in the dialog.
    @ModifyConstant(method = DIALOG, require = 0,
            constant = @Constant(stringValue = "Skin Files (PNG, WebP, JPG, CPM Model)"))
    private static String gif$label(String label) {
        return "Skin Files (PNG, WebP, JPG, GIF, CPM Model)";
    }

    // Before 26.3: TinyFD takes a PointerBuffer of "*.ext" filters, one more entry for gif.
    @ModifyArg(method = DIALOG, require = 0, index = 2,
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/util/tinyfd/TinyFileDialogs;tinyfd_openFileDialog("
                    + "Ljava/lang/CharSequence;Ljava/lang/CharSequence;Lorg/lwjgl/PointerBuffer;"
                    + "Ljava/lang/CharSequence;Z)Ljava/lang/String;"))
    private static PointerBuffer gif$filters(PointerBuffer filters) {
        // Quick Skin pushed a frame on this thread's stack around the call: it frees what we allocate here.
        MemoryStack stack = MemoryStack.stackGet();
        PointerBuffer all = stack.mallocPointer(filters.remaining() + 1);
        all.put(filters).put(stack.UTF8("*.gif")).flip();
        return all;
    }
}
