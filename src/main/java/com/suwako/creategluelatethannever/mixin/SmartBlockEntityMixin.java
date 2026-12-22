package com.suwako.creategluelatethannever.mixin;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.press.PressingBehaviour;
import com.simibubi.create.content.processing.basin.BasinOperatingBlockEntity;
import com.suwako.creategluelatethannever.BearingRestore;
import com.suwako.creategluelatethannever.Snapshot;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SmartBlockEntity.class, remap = false)
public abstract class SmartBlockEntityMixin {
    @Unique private int gltn$cycle;
    @Unique private int gltn$remaining;
    @Unique private int gltn$mode;

    @Inject(method = "loadAdditional", at = @At("RETURN"))
    private void gltn$loadCycle(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (!((Object) this instanceof BasinOperatingBlockEntity machine)) return;
        gltn$cycle = tag.getInt(Snapshot.CYCLE);
        gltn$remaining = gltn$cycle > 0 ? 20 : 0;
        gltn$mode = tag.getInt("Mode");
        if (gltn$remaining > 0) machine.basinChecker.scheduleUpdate();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void gltn$resumeCycle(CallbackInfo ci) {
        if (gltn$remaining <= 0) return;
        --gltn$remaining;
        var machine = (BasinOperatingBlockEntity) (Object) this;
        if (machine.getLevel().isClientSide || machine.getSpeed() == 0 || !machine.isSpeedRequirementFulfilled()) return;
        // Never skip past the point where Create consumes inputs and produces outputs.
        if (machine instanceof MechanicalMixerBlockEntity mixer && mixer.running) {
            if (gltn$cycle < 20) mixer.runningTicks = gltn$cycle;
        } else if (machine instanceof MechanicalPressBlockEntity press && press.pressingBehaviour.running) {
            var behaviour = press.pressingBehaviour;
            if (behaviour.mode.ordinal() == gltn$mode && gltn$cycle < PressingBehaviour.CYCLE / 2)
                behaviour.runningTicks = behaviour.prevRunningTicks = Math.max(behaviour.runningTicks, gltn$cycle);
        } else return;
        gltn$remaining = 0;
        machine.sendData();
    }

    // Only copy our numeric fields through Create's safe NBT filter.
    @Inject(method = "writeSafe", at = @At("RETURN"))
    private void gltn$transfer(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if (this instanceof BearingRestore bearing) bearing.gltn$writePlan(tag);
    }
}
