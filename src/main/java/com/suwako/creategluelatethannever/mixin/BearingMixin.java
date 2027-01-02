package com.suwako.creategluelatethannever.mixin;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.suwako.creategluelatethannever.BearingRestore;
import com.suwako.creategluelatethannever.GlueAccess;
import com.suwako.creategluelatethannever.Snapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MechanicalBearingBlockEntity.class, remap = false)
public abstract class BearingMixin implements BearingRestore {
    @Shadow protected abstract boolean isWindmill();
    @Shadow public abstract void assemble();
    @Shadow protected boolean running;
    @Shadow protected float angle;
    @Unique private int gltn$count;
    @Unique private long gltn$shape;
    @Unique private boolean gltn$legacyShape;
    @Unique private int gltn$glue;
    @Unique private float gltn$angle;
    @Unique private int gltn$age;

    @Inject(method = "read", at = @At("RETURN"))
    private void gltn$read(CompoundTag tag, HolderLookup.Provider registries, boolean packet, CallbackInfo ci) {
        if (packet) return;
        gltn$count = 0;
        if (running || !(tag.get(Snapshot.RESTART) instanceof CompoundTag plan)) return;
        gltn$count = plan.getInt("Count");
        gltn$legacyShape = !plan.contains("ShapeV2");
        gltn$shape = plan.getLong(gltn$legacyShape ? "Shape" : "ShapeV2");
        gltn$glue = plan.getInt("Glue");
        gltn$angle = plan.getFloat("Angle");
        gltn$age = 0;
    }

    @Override
    public void gltn$writePlan(CompoundTag tag) {
        if (gltn$count <= 0 || running) return;
        CompoundTag plan = new CompoundTag();
        plan.putInt("Count", gltn$count);
        plan.putLong(gltn$legacyShape ? "Shape" : "ShapeV2", gltn$shape);
        plan.putInt("Glue", gltn$glue);
        plan.putFloat("Angle", gltn$angle);
        tag.put(Snapshot.RESTART, plan);
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void gltn$write(CompoundTag tag, HolderLookup.Provider registries, boolean packet, CallbackInfo ci) {
        if (!packet) gltn$writePlan(tag);
    }

    // Reuse Create's assembly search and minimum sail rule. A delayed printer may
    // have placed only a subset even if the original selection was complete.
    @Redirect(method = "assemble", at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/contraptions/bearing/BearingContraption;assemble(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z"))
    private boolean gltn$checkAssembly(BearingContraption candidate, Level level, BlockPos pos) throws AssemblyException {
        if (gltn$count <= 0) return candidate.assemble(level, pos);
        var bearing = (MechanicalBearingBlockEntity) (Object) this;
        if (gltn$age < 2 || (!isWindmill() && bearing.getSpeed() == 0)) return false;
        return candidate.assemble(level, pos) && candidate.getBlocks().size() == gltn$count
                && ((GlueAccess) candidate).gltn$collectedGlueCount() >= gltn$glue
                && Snapshot.shape(candidate, gltn$legacyShape) == gltn$shape;
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void gltn$restart(CallbackInfo ci) {
        if (gltn$count <= 0) return;
        var bearing = (MechanicalBearingBlockEntity) (Object) this;
        if (bearing.getLevel().isClientSide || bearing.isRemoved()) return;
        ++gltn$age;
        if (!running && (gltn$age == 2 || gltn$age % 20 == 0)
                && (isWindmill() || bearing.getSpeed() != 0)) assemble();
        if (running || gltn$age >= 1200) {
            if (running && Float.isFinite(gltn$angle)) angle = gltn$angle % 360;
            gltn$count = 0;
            bearing.setChanged();
            bearing.sendData();
        }
    }
}
