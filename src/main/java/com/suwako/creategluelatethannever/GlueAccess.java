package com.suwako.creategluelatethannever;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.items.IItemHandler;

public interface GlueAccess {
    List<AABB> gltn$glue();
    int gltn$collectedGlueCount();
    IItemHandler gltn$inventory(BlockPos localPos);
}
