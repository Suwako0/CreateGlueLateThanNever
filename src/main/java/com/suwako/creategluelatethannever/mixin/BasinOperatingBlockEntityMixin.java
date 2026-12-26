package com.suwako.creategluelatethannever.mixin;

import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.press.PressingBehaviour;
import com.simibubi.create.content.processing.basin.BasinOperatingBlockEntity;
import com.suwako.creategluelatethannever.CycleRestore;
import com.suwako.creategluelatethannever.Snapshot;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BasinOperatingBlockEntity.class, remap = false)
public abstract class BasinOperatingBlockEntityMixin implements CycleRestore {
    @Unique private int gltn$cycle;
    @Unique private int gltn$remaining;
    @Unique private int gltn$mode;

    @Override
    public void gltn$loadCycle(CompoundTag tag) {
        gltn$cycle = tag.getInt(Snapshot.CYCLE);
        gltn$remaining = gltn$cycle > 0 ? 20 : 0;
        if (gltn$remaining == 0) return;
        gltn$mode = tag.getInt("Mode");
        ((BasinOperatingBlockEntity) (Object) this).basinChecker.scheduleUpdate();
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
}
