package com.suwako.creategluelatethannever.mixin;

import java.util.*;
import com.google.common.collect.ImmutableMap;
import com.suwako.creategluelatethannever.Snapshot;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.LitematicaSchematic.EntityInfo;
import fi.dy.masa.litematica.schematic.LitematicaSchematic.SchematicSaveInfo;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.litematica.util.PositionUtils;
import fi.dy.masa.malilib.util.IntBoundingBox;
import fi.dy.masa.malilib.util.NBTUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional Forgematica adapter. Its normal palette, tile and entity writers handle the file format. */
@Pseudo
@Mixin(targets = "fi.dy.masa.litematica.schematic.LitematicaSchematic", remap = false)
public abstract class LitematicaMixin {
    @Shadow @Final private Map<String, List<EntityInfo>> entities;
    @Shadow private int totalBlocksReadFromWorld;

    @Inject(method = "takeBlocksFromWorld", at = @At("RETURN"))
    private void gltn$blocks(Level level, List<Box> boxes, SchematicSaveInfo options, CallbackInfo ci) {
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
        Snapshot snapshot = chunk == null ? new Snapshot(level, box.getPos1(), box.getPos2())
                : new Snapshot(level, box.getPos1(), box.getPos2(), AABB.of(chunk.toVanillaBox()));
        // Block coordinates use the minimum, entities use the first selected corner.
        tiles.forEach((rel, tag) -> {
            BlockPos pos = min.offset(rel);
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
        gltn$glue(snapshot, box, chunk);
    }

    @Unique
    private void gltn$glue(Snapshot snapshot, Box box, IntBoundingBox chunk) {
        var list = entities.computeIfAbsent(box.getName(), name -> new ArrayList<>());
        list.removeIf(e -> !e.nbt.getBoolean(Snapshot.GLUE) && Snapshot.replacedEntity(e.nbt));
        for (var glue : snapshot.entities(box.getPos1())) {
            if (chunk != null && !chunk.containsPos(glue.blockPos.offset(box.getPos1()))) continue;
            NBTUtils.writeEntityPositionToTag(glue.pos, glue.nbt);
            list.add(new EntityInfo(glue.pos, glue.nbt));
        }
    }

    @Inject(method = "takeEntitiesFromWorld", at = @At("RETURN"))
    private void gltn$entities(Level level, List<Box> boxes, BlockPos origin, CallbackInfo ci) {
        // The non-chunked path replaces the list allocated in takeBlocksFromWorld.
        for (Box box : boxes) gltn$glue(new Snapshot(level, box.getPos1(), box.getPos2()), box, null);
    }

    @Inject(method = "takeEntitiesFromWorldWithinChunk", at = @At("RETURN"))
    private void gltn$chunkEntities(Level level, int x, int z, ImmutableMap<String, IntBoundingBox> volumes,
                                    ImmutableMap<String, Box> boxes, Set<UUID> saved, BlockPos origin, CallbackInfo ci) {
        for (String name : volumes.keySet()) {
            var list = entities.get(name);
            if (list != null) list.removeIf(e -> !e.nbt.getBoolean(Snapshot.GLUE) && Snapshot.replacedEntity(e.nbt));
        }
    }
}
