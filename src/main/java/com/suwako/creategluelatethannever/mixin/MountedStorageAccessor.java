package com.suwako.creategluelatethannever.mixin;

import java.util.Map;
import com.simibubi.create.content.contraptions.MountedFluidStorage;
import com.simibubi.create.content.contraptions.MountedStorage;
import com.simibubi.create.content.contraptions.MountedStorageManager;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = MountedStorageManager.class, remap = false)
public interface MountedStorageAccessor {
    @Accessor("fluidStorage")
    Map<BlockPos, MountedFluidStorage> gltn$getFluidStorage();

    @Accessor("storage")
    Map<BlockPos, MountedStorage> gltn$getStorage();
}
