package com.suwako.creategluelatethannever.mixin;

import java.util.List;
import java.util.Set;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.MountedStorageManager;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.suwako.creategluelatethannever.GlueAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Contraption.class, remap = false)
public abstract class ContraptionMixin implements GlueAccess {
    @Shadow protected List<AABB> superglue;
    @Shadow private Set<SuperGlueEntity> glueToRemove;
    @Shadow protected MountedStorageManager storage;

    @Override
    public IFluidHandler gltn$tank(BlockPos localPos) {
        var mounted = ((MountedStorageAccessor) storage).gltn$getFluidStorage().get(localPos);
        return mounted != null && mounted.isValid() ? mounted.getFluidHandler() : null;
    }

    @Override
    public IItemHandler gltn$inventory(BlockPos localPos) {
        var mounted = ((MountedStorageAccessor) storage).gltn$getStorage().get(localPos);
        return mounted != null && mounted.isValid() ? mounted.getItemHandler() : null;
    }

    @Override
    public int gltn$collectedGlueCount() {
        return glueToRemove.size();
    }

    @Override
    public List<AABB> gltn$glue() {
        return superglue;
    }

    // Create normally sends the moving blocks but omits the glue from spawn data.
    // Both the quill and multiplayer projection saves read the client-side copy.
    @Inject(method = "writeNBT", at = @At("RETURN"))
    private void gltn$syncGlue(boolean spawn,
                               CallbackInfoReturnable<CompoundTag> result) {
        if (!spawn || superglue.isEmpty()) return;
        ListTag boxes = new ListTag();
        for (AABB box : superglue) {
            CompoundTag tag = new CompoundTag();
            SuperGlueEntity.writeBoundingBox(tag, box);
            boxes.add(tag);
        }
        result.getReturnValue().put("Superglue", boxes);
    }
}
