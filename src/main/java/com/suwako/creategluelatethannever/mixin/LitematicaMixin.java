package com.suwako.creategluelatethannever.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import com.google.common.collect.ImmutableMap;
import com.suwako.creategluelatethannever.Snapshot;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.LitematicaSchematic.EntityInfo;
import fi.dy.masa.litematica.schematic.LitematicaSchematic.SchematicSaveInfo;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.EntityUtils;
import fi.dy.masa.litematica.util.PositionUtils;
import fi.dy.masa.malilib.util.IntBoundingBox;
import fi.dy.masa.malilib.util.NBTUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional Forgematica adapter. Its normal palette, tile and entity writers handle the file format. */
@Pseudo
@Mixin(targets = "fi.dy.masa.litematica.schematic.LitematicaSchematic", remap = false)
public abstract class LitematicaMixin {
    @Shadow @Final private Map<String, List<EntityInfo>> entities;
    @Shadow private int totalBlocksReadFromWorld;
    @Unique private final Map<Box, Snapshot.MovingIndex> gltn$moving = new WeakHashMap<>();

    // Target Forgematica's predicate, which has the same name in Forge dev and production.
    @Redirect(method = {"takeEntitiesFromWorld", "takeEntitiesFromWorldWithinChunk"}, require = 2,
            at = @At(value = "FIELD", target = "Lfi/dy/masa/litematica/util/EntityUtils;NOT_PLAYER:Ljava/util/function/Predicate;"))
    private Predicate<Entity> gltn$filterEntities() {
        return EntityUtils.NOT_PLAYER.and(Snapshot::keepEntity);
    }

    // The full-region entity pass replaces the list. Capture once, after the
    // last pass that actually runs, so both blocks and glue use the same snapshot.
    @Inject(method = "takeBlocksFromWorld", at = @At("RETURN"))
    private void gltn$blocks(Level level, List<Box> boxes, SchematicSaveInfo options, CallbackInfo ci) {
        if (!options.ignoreEntities) return;
        for (Box box : boxes) gltn$region(level, box, null);
    }

    @Inject(method = "takeEntitiesFromWorld", at = @At("RETURN"))
    private void gltn$entities(Level level, List<Box> boxes, BlockPos origin, CallbackInfo ci) {
        for (Box box : boxes) gltn$region(level, box, null);
    }

    @Inject(method = "takeBlocksFromWorldWithinChunk", at = @At("RETURN"))
    private void gltn$chunk(Level level, ImmutableMap<String, IntBoundingBox> volumes,
                            ImmutableMap<String, Box> boxes, SchematicSaveInfo options, CallbackInfo ci) {
        volumes.forEach((name, volume) -> gltn$region(level, boxes.get(name), volume));
    }

    @Unique
    private void gltn$region(Level level, Box box, IntBoundingBox chunk) {
        if (box == null) return;
        LitematicaSchematic file = (LitematicaSchematic) (Object) this;
        var container = file.getSubRegionContainer(box.getName());
        var tiles = file.getBlockEntityMapForRegion(box.getName());
        if (container == null || tiles == null) return;
        BlockPos min = PositionUtils.getMinCorner(box.getPos1(), box.getPos2());
        Snapshot snapshot = new Snapshot(level, box.getPos1(), box.getPos2(),
                chunk == null ? null : AABB.of(chunk.toVanillaBox()),
                chunk == null ? null : gltn$moving.computeIfAbsent(box,
                        key -> new Snapshot.MovingIndex(level, key.getPos1(), key.getPos2())));
        // Block coordinates use the minimum, entities use the first selected corner.
        var pos = new BlockPos.MutableBlockPos();
        tiles.forEach((rel, tag) -> {
            pos.setWithOffset(min, rel);
            if (chunk != null && !chunk.containsPos(pos)) return;
            int x = rel.getX(), y = rel.getY(), z = rel.getZ();
            var state = container.get(x, y, z);
            var prepared = snapshot.prepare(pos, state, tag);
            if (prepared != state) container.set(x, y, z, prepared);
        });
        for (var part : List.copyOf(snapshot.movedBlocks())) {
            if (chunk != null && !chunk.containsPos(part.pos())) continue;
            BlockPos rel = part.pos().subtract(min);
            int x = rel.getX(), y = rel.getY(), z = rel.getZ();
            if (container.get(x, y, z).isAir()) totalBlocksReadFromWorld++;
            container.set(x, y, z, snapshot.prepare(part.pos(), part.state(), part.nbt()));
            if (part.nbt() != null) {
                NBTUtils.writeBlockPosToTag(rel, part.nbt());
                tiles.put(rel, part.nbt());
            }
        }
        var list = entities.computeIfAbsent(box.getName(), name -> new ArrayList<>());
        for (var glue : snapshot.entities(box.getPos1())) {
            NBTUtils.writeEntityPositionToTag(glue.pos, glue.nbt);
            list.add(new EntityInfo(glue.pos, glue.nbt));
        }
    }
}
