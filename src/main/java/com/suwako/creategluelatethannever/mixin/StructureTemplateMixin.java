package com.suwako.creategluelatethannever.mixin;

import java.util.List;
import java.util.function.Predicate;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.suwako.creategluelatethannever.Snapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StructureTemplate.class)
public abstract class StructureTemplateMixin {
    @Shadow @Final private List<Palette> palettes;
    @Shadow @Final private List<StructureEntityInfo> entityInfoList;

    @ModifyArg(method = "fillEntityList", index = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private Predicate<Entity> gltn$filterEntities(Predicate<Entity> original) {
        return original.and(Snapshot::keepEntity);
    }

    @Inject(method = "fillFromWorld", at = @At("TAIL"))
    private void gltn$capture(Level level, BlockPos start, Vec3i size, boolean includeEntities, Block ignore,
                              CallbackInfo ci) {
        if (size.getX() < 1 || size.getY() < 1 || size.getZ() < 1 || palettes.isEmpty()) return;
        Snapshot snapshot = new Snapshot(level, start, start.offset(size).offset(-1, -1, -1));
        List<StructureBlockInfo> list = palettes.getFirst().blocks();
        list.replaceAll(block -> {
            if (block.nbt() == null) return block;
            var state = snapshot.prepare(start.offset(block.pos()), block.state(), block.nbt());
            return state == block.state() ? block : new StructureBlockInfo(block.pos(), state, block.nbt());
        });

        // Quill omits air entirely. A structure block normally includes it.
        if (!snapshot.movedBlocks().isEmpty()) {
            var cursor = new BlockPos.MutableBlockPos();
            list.removeIf(block -> snapshot.hasMovedBlock(cursor.setWithOffset(start, block.pos())));
            for (var block : List.copyOf(snapshot.movedBlocks())) {
                if (ignore != null && block.state().is(ignore)) continue;
                var state = snapshot.prepare(block.pos(), block.state(), block.nbt());
                list.add(new StructureBlockInfo(block.pos().subtract(start), state, block.nbt()));
            }
        }
        entityInfoList.addAll(snapshot.entities(start));
    }

    // Structure blocks ignore ordinary entities by default. Only reconstruct
    // boxes written by this mod, without changing that setting or spawning mobs.
    @Inject(method = "placeInWorld", at = @At("RETURN"))
    private void gltn$placeGlue(ServerLevelAccessor world, BlockPos start, BlockPos pivot,
                                StructurePlaceSettings settings, RandomSource random, int flags,
                                CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValue() || !settings.isIgnoreEntities()) return;
        for (var info : entityInfoList) {
            if (!info.nbt.getBoolean(Snapshot.GLUE) || !"create:super_glue".equals(info.nbt.getString("id"))) continue;
            AABB box = SuperGlueEntity.readBoundingBox(info.nbt).move(info.pos);
            Vec3 a = StructureTemplate.transformedVec3d(settings, new Vec3(box.minX, box.minY, box.minZ));
            Vec3 b = StructureTemplate.transformedVec3d(settings, new Vec3(box.maxX, box.maxY, box.maxZ));
            AABB placed = new AABB(a, b).move(start);
            var clip = settings.getBoundingBox();
            if (clip != null) {
                AABB area = AABB.of(clip);
                if (!placed.intersects(area)) continue;
                placed = placed.intersect(area);
            }
            if (placed.getSize() > 1.01)
                world.addFreshEntity(new SuperGlueEntity(world.getLevel(), placed));
        }
    }
}
