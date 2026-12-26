package com.suwako.creategluelatethannever.mixin;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.suwako.creategluelatethannever.BearingRestore;
import com.suwako.creategluelatethannever.CycleRestore;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SmartBlockEntity.class, remap = false)
public abstract class SmartBlockEntityMixin {
    @Inject(method = "read", at = @At("RETURN"))
    private void gltn$readCycle(CompoundTag tag, boolean packet, CallbackInfo ci) {
        if (!packet && this instanceof CycleRestore machine) machine.gltn$loadCycle(tag);
    }

    // Only copy our numeric fields through Create's safe NBT filter.
    @Inject(method = "writeSafe", at = @At("RETURN"))
    private void gltn$transfer(CompoundTag tag, CallbackInfo ci) {
        if (this instanceof BearingRestore bearing) bearing.gltn$writePlan(tag);
    }
}
