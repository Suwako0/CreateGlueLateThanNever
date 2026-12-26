package com.suwako.creategluelatethannever.projectioncheck;

import java.nio.file.Path;
import fi.dy.masa.malilib.util.FileUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The data generator has no Minecraft client. Forgematica reads this path when
// initializing its config, before it can decode a schematic.
@Mixin(value = FileUtils.class, remap = false)
public abstract class HeadlessDirectoryMixin {
    @Inject(method = "getMinecraftDirectoryAsPath", at = @At("HEAD"), cancellable = true)
    private static void useRunDirectory(CallbackInfoReturnable<Path> result) {
        result.setReturnValue(Path.of("").toAbsolutePath());
    }
}
