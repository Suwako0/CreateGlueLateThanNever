package com.suwako.creategluelatethannever;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

public interface GlueAccess {
    List<AABB> gltn$glue();
    int gltn$collectedGlueCount();
    IFluidHandler gltn$tank(BlockPos localPos);
    IItemHandler gltn$inventory(BlockPos localPos);
}
