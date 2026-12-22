package com.suwako.creategluelatethannever;

import java.util.List;
import net.minecraft.world.phys.AABB;

public interface GlueAccess {
    List<AABB> gltn$glue();
    int gltn$collectedGlueCount();
}
