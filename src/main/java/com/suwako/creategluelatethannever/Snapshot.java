package com.suwako.creategluelatethannever;

import java.lang.ref.WeakReference;
import java.util.*;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllEntityTypes;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.gantry.GantryContraptionEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.contraptions.piston.MechanicalPistonBlock;
import com.simibubi.create.content.contraptions.piston.PistonContraption;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.IRotate;
import net.createmod.catnip.nbt.NBTHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureEntityInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

/** One selection in world coordinates. Never disassemble or modify a live contraption. */
public final class Snapshot {
    public static final String GLUE = "gltn:glue";
    public static final String RESTART = "gltn:bearing";
    public static final String CYCLE = "gltn:cycle";
    private final Level level;
    private final AABB bounds;
    private final AABB chunk;
    private final Set<AABB> glue = new LinkedHashSet<>();
    private final Map<BlockPos, StructureBlockInfo> blocks = new LinkedHashMap<>();
    private final Map<BlockPos, BearingContraption> bearings = new HashMap<>();
    private final Set<BlockPos> extended = new HashSet<>();

    public Snapshot(Level level, BlockPos first, BlockPos last) {
        this(level, first, last, null);
    }

    public Snapshot(Level level, BlockPos first, BlockPos last, AABB chunk) {
        this(level, first, last, chunk, null);
    }

    // Entity queries are indexed by the section containing the anchor. Remember
    // distant anchors for this region without retaining the world or copying NBT.
    public static final class MovingIndex {
        private final List<WeakReference<AbstractContraptionEntity>> candidates = new ArrayList<>();

        public MovingIndex(Level level, BlockPos first, BlockPos last) {
            var area = SuperGlueEntity.span(first, last).inflate(16);
            for (var entity : level.getEntitiesOfClass(AbstractContraptionEntity.class, area)) {
                if (entity instanceof ControlledContraptionEntity || entity instanceof GantryContraptionEntity)
                    candidates.add(new WeakReference<>(entity));
            }
        }
    }

    public Snapshot(Level level, BlockPos first, BlockPos last, AABB chunk, MovingIndex index) {
        this.level = level;
        this.bounds = SuperGlueEntity.span(first, last);
        this.chunk = chunk;
        // A box can intersect the selection while its entity's owning section is outside.
        AABB scanArea = (chunk == null ? bounds : chunk).inflate(16);
        for (SuperGlueEntity entity : level.getEntitiesOfClass(SuperGlueEntity.class, scanArea))
            clip(entity.getBoundingBox());
        if (chunk == null) {
            for (var entity : level.getEntitiesOfClass(AbstractContraptionEntity.class, scanArea))
                if (entity instanceof ControlledContraptionEntity || entity instanceof GantryContraptionEntity)
                    capture(entity);
        } else {
            if (index == null) index = new MovingIndex(level, first, last);
            // Keep the local query for chunks loaded after the save began.
            var nearby = new LinkedHashSet<>(level.getEntitiesOfClass(AbstractContraptionEntity.class, scanArea));
            var target = chunk.inflate(1); // include the bearing behind the anchor
            for (var ref : index.candidates) {
                var entity = ref.get();
                if (entity != null && entity.isAlive() && target.intersects(entity.getBoundingBox()))
                    nearby.add(entity);
            }
            for (var entity : nearby)
                if (entity instanceof ControlledContraptionEntity || entity instanceof GantryContraptionEntity)
                    capture(entity);
        }
        if (chunk != null) blocks.values().removeIf(Objects::isNull);
    }

    private void clip(AABB box) {
        if (!bounds.intersects(box)) return;
        AABB clipped = bounds.intersect(box);
        if (clipped.getSize() <= 1.01) return;
        // Create anchors a glue entity at the bottom centre of its clipped box.
        if (chunk != null && !chunk.contains((clipped.minX + clipped.maxX) * .5, clipped.minY,
                (clipped.minZ + clipped.maxZ) * .5)) return;
        glue.add(clipped);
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
            if (!bounds.contains(pos.getX(), pos.getY(), pos.getZ())) {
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
            // Reserve positions for collision checks across the whole selection.
            // Discard these reservations after scanning all contraptions.
            if (chunk != null && !chunk.contains(pos.getX(), pos.getY(), pos.getZ())) {
                blocks.put(pos, null);
                continue;
            }
            CompoundTag tag = part.nbt() == null ? null : part.nbt().copy();
            if (tag != null) {
                if (AllBlocks.FLUID_TANK.has(part.state())) copyTank(contraption, part.pos(), tag);
                else if (!level.isClientSide) copyStorage(contraption, part, tag);
            }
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

    // Mounted controllers use local coordinates. Split the current fluid across
    // individual blocks so a cropped or rotated copy can form its own multiblock.
    private void copyTank(Contraption contraption, BlockPos local, CompoundTag tag) {
        BlockPos controller = tag.contains("Controller")
                ? NBTHelper.readBlockPos(tag, "Controller") : local;
        var root = contraption.getBlocks().get(controller);
        var source = root == null ? null : root.nbt();
        int width = source == null ? 1 : Math.max(1, source.getInt("Size"));
        BlockPos offset = local.subtract(controller);
        int index = (offset.getY() * width + offset.getZ()) * width + offset.getX();
        int capacity = FluidTankBlockEntity.getCapacityMultiplier();
        var storage = contraption.getStorage().getFluids().storages.get(controller);
        var cell = new FluidTank(capacity);
        if (storage != null && index >= 0) {
            var stack = storage.getFluidInTank(0).copy();
            long remaining = stack.getAmount() - (long) index * capacity;
            if (remaining > 0) {
                stack.setAmount((int) Math.min(capacity, remaining));
                cell.setFluid(stack);
            }
        }
        tag.remove("Controller");
        // Use Create's moved-block marker. Placement can eagerly join a neighbour
        // before its tag loads. Reset every cell first, then reconnect on the next tick.
        tag.put("LastKnownPos", NbtUtils.writeBlockPos(BlockPos.ZERO.below(Integer.MAX_VALUE)));
        tag.remove("Uninitialized");
        tag.putInt("Size", 1);
        tag.putInt("Height", 1);
        if (source != null) tag.putBoolean("Window", source.getBoolean("Window"));
        tag.put("TankContent", cell.writeToNBT(level.registryAccess(), new CompoundTag()));
    }

    // Apply the same horizontal symmetry to every block. Folding each point
    // independently would, for example, turn an L and a straight line into a match.
    public static long shape(Contraption contraption, boolean legacy) {
        long[] totals = new long[legacy ? 1 : 8];
        var ids = new IdentityHashMap<Block, Integer>();
        for (var part : contraption.getBlocks().values()) {
            BlockPos p = part.pos();
            long id = ids.computeIfAbsent(part.state().getBlock(),
                    block -> BuiltInRegistries.BLOCK.getKey(block).toString().hashCode());
            if (legacy) {
                // Only pre-1.0.2 plans have no whole-structure fingerprint.
                int x = Math.abs(p.getX()), z = Math.abs(p.getZ());
                totals[0] += mixBlock(BlockPos.asLong(Math.min(x, z), p.getY(), Math.max(x, z)) ^ id);
                continue;
            }
            for (int i = 0; i < totals.length; i++) {
                int x = (i & 1) == 0 ? p.getX() : p.getZ();
                int z = (i & 1) == 0 ? p.getZ() : p.getX();
                long key = BlockPos.asLong((i & 2) == 0 ? x : -x, p.getY(), (i & 4) == 0 ? z : -z);
                totals[i] += mixBlock(key ^ id);
            }
        }
        long canonical = totals[0];
        for (long total : totals) canonical = Math.min(canonical, total);
        return canonical;
    }

    private static long mixBlock(long key) {
        key = (key ^ (key >>> 30)) * 0xbf58476d1ce4e5b9L;
        key = (key ^ (key >>> 27)) * 0x94d049bb133111ebL;
        return key ^ (key >>> 31);
    }

    // Exclude only the exact entity types that we replace, before the normal
    // writer serializes an entire contraption and its mounted storages.
    public static boolean keepEntity(Entity entity) {
        var type = entity.getType();
        return type != AllEntityTypes.SUPER_GLUE.get() && type != AllEntityTypes.CONTROLLED_CONTRAPTION.get()
                && type != AllEntityTypes.GANTRY_CONTRAPTION.get();
    }

    public List<StructureEntityInfo> entities(BlockPos origin) {
        if (glue.isEmpty()) return List.of();
        List<StructureEntityInfo> result = new ArrayList<>(glue.size());
        Vec3 offset = Vec3.atLowerCornerOf(origin);
        for (AABB box : glue) {
            SuperGlueEntity entity = new SuperGlueEntity(level, box);
            Vec3 pos = entity.position().subtract(offset);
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

    public boolean hasMovedBlock(BlockPos pos) {
        return blocks.containsKey(pos);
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
                start.putLong("ShapeV2", shape(bearing, false));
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
