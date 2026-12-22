package com.suwako.creategluelatethannever;

import java.util.*;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.contraptions.piston.MechanicalPistonBlock;
import com.simibubi.create.content.contraptions.piston.PistonContraption;
import com.simibubi.create.content.kinetics.base.IRotate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureEntityInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One selection in world coordinates. Never disassemble or modify a live contraption. */
public final class Snapshot {
    public static final String GLUE = "gltn:glue";
    public static final String RESTART = "gltn:bearing";
    public static final String CYCLE = "gltn:cycle";
    private final Level level;
    private final AABB bounds;
    private final Set<AABB> glue = new LinkedHashSet<>();
    private final Map<BlockPos, StructureBlockInfo> blocks = new LinkedHashMap<>();
    private final Map<BlockPos, BearingContraption> bearings = new HashMap<>();
    private final Set<BlockPos> extended = new HashSet<>();

    public Snapshot(Level level, BlockPos first, BlockPos last) {
        this(level, first, last, SuperGlueEntity.span(first, last));
    }

    public Snapshot(Level level, BlockPos first, BlockPos last, AABB scanArea) {
        this.level = level;
        bounds = SuperGlueEntity.span(first, last);
        // A box can intersect the selection while its entity's owning section is outside.
        for (SuperGlueEntity entity : level.getEntitiesOfClass(SuperGlueEntity.class, scanArea.inflate(16)))
            clip(entity.getBoundingBox());
        for (AbstractContraptionEntity entity : level.getEntitiesOfClass(AbstractContraptionEntity.class, scanArea.inflate(16))) {
            if (entity instanceof ControlledContraptionEntity || entity instanceof GantryContraptionEntity)
                capture(entity);
        }
    }

    private void clip(AABB box) {
        if (!bounds.intersects(box)) return;
        AABB clipped = bounds.intersect(box);
        if (clipped.getSize() > 1.01) glue.add(clipped);
    }

    private void capture(AbstractContraptionEntity entity) {
        Contraption contraption = entity.getContraption();
        if (contraption == null) return;
        // Record rotating assemblies at their original mounting angle. Linear machines
        // use the nearest grid position, just like Create when it stops moving.
        BlockPos anchor = BlockPos.containing(entity.getAnchorVec().add(.5, .5, .5));
        boolean complete = true;
        for (StructureBlockInfo part : contraption.getBlocks().values()) {
            BlockPos pos = anchor.offset(part.pos());
            if (!bounds.contains(pos.getCenter())) {
                complete = false;
                continue;
            }
            BlockState existing = level.getBlockState(pos);
            if (contraption instanceof PistonContraption && existing.getBlock() instanceof MechanicalPistonBlock) {
                if (AllBlocks.PISTON_EXTENSION_POLE.has(part.state())) extended.add(pos);
                continue;
            }
            if (!existing.canBeReplaced() || blocks.containsKey(pos)) {
                complete = false;
                continue;
            }
            CompoundTag tag = part.nbt() == null ? null : part.nbt().copy();
            if (tag != null && !level.isClientSide) copyStorage(contraption, part, tag);
            blocks.put(pos, new StructureBlockInfo(pos, part.state(), tag));
        }
        for (AABB box : ((GlueAccess) contraption).gltn$glue()) clip(box.move(anchor));
        if (complete && contraption instanceof BearingContraption bearing)
            bearings.put(anchor.relative(bearing.getFacing().getOpposite()), bearing);
    }

    // A moving chest's original block tag predates any harvest or mining. Read the
    // live mounted slots without unmounting, and only for vanilla container formats.
    private void copyStorage(Contraption contraption, StructureBlockInfo part, CompoundTag tag) {
        var state = part.state();
        if (!state.is(Blocks.CHEST) && !state.is(Blocks.TRAPPED_CHEST) && !state.is(Blocks.BARREL)
                && !state.is(Blocks.DISPENSER) && !state.is(Blocks.DROPPER)) return;
        var storage = contraption.getStorage().getAllItemStorages().get(part.pos());
        if (storage == null) return;
        var items = NonNullList.withSize(storage.getSlots(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) items.set(i, storage.getStackInSlot(i).copy());
        ContainerHelper.saveAllItems(tag, items, level.registryAccess());
    }

    // Independent of iteration order, horizontal rotation, and mirror. Include
    // block identity as well as position so a neighbouring structure of equal
    // size cannot normally stand in for the missing parts.
    public static long shape(Contraption contraption) {
        long total = 0;
        for (var part : contraption.getBlocks().values()) {
            BlockPos p = part.pos();
            int x = Math.abs(p.getX()), z = Math.abs(p.getZ());
            long key = new BlockPos(Math.min(x, z), p.getY(), Math.max(x, z)).asLong();
            key ^= BuiltInRegistries.BLOCK.getKey(part.state().getBlock()).toString().hashCode();
            key = (key ^ (key >>> 30)) * 0xbf58476d1ce4e5b9L;
            key = (key ^ (key >>> 27)) * 0x94d049bb133111ebL;
            total += key ^ (key >>> 31);
        }
        return total;
    }

    public static boolean replacedEntity(CompoundTag tag) {
        return switch (tag.getString("id")) {
            case "create:super_glue", "create:stationary_contraption", "create:gantry_contraption" -> true;
            default -> false;
        };
    }

    public List<StructureEntityInfo> entities(BlockPos origin) {
        List<StructureEntityInfo> result = new ArrayList<>();
        for (AABB box : glue) {
            SuperGlueEntity entity = new SuperGlueEntity(level, box);
            Vec3 pos = entity.position().subtract(Vec3.atLowerCornerOf(origin));
            CompoundTag tag = new CompoundTag();
            entity.save(tag);
            tag.remove("UUID");
            tag.remove("Pos");
            tag.putBoolean(GLUE, true);
            result.add(new StructureEntityInfo(pos, BlockPos.containing(pos), tag));
        }
        return result;
    }

    public Collection<StructureBlockInfo> movedBlocks() {
        return blocks.values();
    }

    // Only touch the copied tag. Keep machine-specific configuration, filters,
    // inventories and processing progress, but never import old network membership.
    public BlockState prepare(BlockPos pos, BlockState state, CompoundTag tag) {
        if (tag == null || !(state.getBlock() instanceof IRotate)) return state;
        for (String key : KINETIC_KEYS) tag.remove(key);
        tag.putBoolean("NeedsSpeedUpdate", true);
        if (AllBlocks.WINDMILL_BEARING.has(state) || AllBlocks.MECHANICAL_BEARING.has(state)) {
            var bearing = bearings.get(pos);
            if (bearing != null && tag.getBoolean("Running")) {
                CompoundTag start = new CompoundTag();
                start.putInt("Count", bearing.getBlocks().size());
                start.putLong("Shape", shape(bearing));
                start.putInt("Glue", new HashSet<>(((GlueAccess) bearing).gltn$glue()).size());
                start.putFloat("Angle", tag.getFloat("Angle"));
                tag.put(RESTART, start);
            }
            tag.remove("Running");
            tag.remove("Angle");
            tag.remove("QueueAssembly");
            tag.remove("LastGenerated");
            tag.remove("SequencedAngleLimit");
        } else if (AllBlocks.MECHANICAL_PRESS.has(state) || AllBlocks.MECHANICAL_MIXER.has(state)) {
            // The selected recipe isn't serialized. Let the real basin, belt or
            // world item start the operation before resuming its animation.
            if (tag.getBoolean("Running")) {
                tag.putInt(CYCLE, tag.getInt("Ticks"));
                tag.remove("Running");
                tag.remove("Finished");
                tag.remove("Ticks");
            }
        } else if (AllBlocks.BELT.has(state)) {
            // Length zero asks Create to find the belt chain and its new controller.
            tag.remove("Length");
            tag.remove("Index");
            tag.remove("Controller");
        } else if (AllBlocks.CLOCKWORK_BEARING.has(state)) {
            tag.remove("Running");
            tag.remove("HourAngle");
            tag.remove("MinuteAngle");
        } else if (state.getBlock() instanceof MechanicalPistonBlock || AllBlocks.ROPE_PULLEY.has(state)
                || AllBlocks.ELEVATOR_PULLEY.has(state)) {
            if (AllBlocks.ROPE_PULLEY.has(state) && tag.getBoolean("Running")) rope(pos, tag.getFloat("Offset"));
            for (String key : ACTUATOR_KEYS) tag.remove(key);
            if (state.getBlock() instanceof MechanicalPistonBlock &&
                    state.getValue(MechanicalPistonBlock.STATE) == MechanicalPistonBlock.PistonState.MOVING)
                return state.setValue(MechanicalPistonBlock.STATE, extended.contains(pos)
                        ? MechanicalPistonBlock.PistonState.EXTENDED : MechanicalPistonBlock.PistonState.RETRACTED);
        }
        return state;
    }

    private void rope(BlockPos pos, float offset) {
        int length = Math.min(Math.round(offset), level.getHeight());
        for (int step = 1; step <= length; step++) {
            BlockPos target = pos.below(step);
            if (!bounds.contains(target.getCenter()) || !level.getBlockState(target).canBeReplaced()) break;
            BlockState state = (step == length ? AllBlocks.PULLEY_MAGNET : AllBlocks.ROPE).getDefaultState();
            blocks.putIfAbsent(target, new StructureBlockInfo(target, state, null));
        }
    }

    private static final List<String> KINETIC_KEYS = List.of("Network", "Speed", "Source", "Sequence",
            "FlowScore", "EnginePos", "EnginePower", "EngineType");
    private static final List<String> ACTUATOR_KEYS = List.of("Running", "Waiting", "Offset", "InitialOffset",
            "NeedsContraption", "MirrorParent", "MirrorChildren", "SequencedOffsetLimit", "ExtensionLength");
}
