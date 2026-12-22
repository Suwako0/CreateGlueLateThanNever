package com.suwako.creategluelatethannever.mixin;

import com.simibubi.create.content.schematics.SchematicAndQuillItem;
import com.suwako.creategluelatethannever.Snapshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SchematicAndQuillItem.class, remap = false)
public abstract class SchematicAndQuillMixin {
    // The stock pass replaces all boxes with a second query of stationary entities.
    @Inject(method = "clampGlueBoxes", at = @At("HEAD"), cancellable = true)
    private static void gltn$keepCroppedGlue(Level level, AABB area, CompoundTag file, CallbackInfo ci) {
        for (Tag entry : file.getList("entities", Tag.TAG_COMPOUND)) {
            if (((CompoundTag) entry).getCompound("nbt").getBoolean(Snapshot.GLUE)) {
                ci.cancel();
                return;
            }
        }
    }
}
