package com.suwako.creategluelatethannever;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.press.PressingBehaviour;
import com.simibubi.create.content.schematics.SchematicAndQuillItem;
import com.simibubi.create.content.schematics.SchematicProcessor;
import com.simibubi.create.foundation.utility.BlockHelper;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("creategluelatethannever")
@PrefixGameTestTemplate(false)
public class StructureTests {
    private static StructureTemplate roundTrip(ServerLevel level, BlockPos origin, BlockPos size, boolean quill) {
        StructureTemplate source = new StructureTemplate();
        source.fillFromWorld(level, origin, size, quill, quill ? Blocks.AIR : Blocks.STRUCTURE_VOID);
        CompoundTag tag = source.save(new CompoundTag());
        if (quill) SchematicAndQuillItem.clampGlueBoxes(level,
                SuperGlueEntity.span(origin, origin.offset(size).offset(-1, -1, -1)), tag);
        StructureTemplate result = new StructureTemplate();
        result.load(level.holderLookup(Registries.BLOCK), tag);
        return result;
    }

    private static BlockPos clean(GameTestHelper h) {
        BlockPos start = h.absolutePos(new BlockPos(0, 2, 0));
        for (BlockPos pos : BlockPos.betweenClosed(start, start.offset(6, 3, 6)))
            h.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        return start;
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void rotatedCroppedGlue(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos a = clean(h);
        for (int i = 0; i < 4; i++) level.setBlockAndUpdate(a.east(i), Blocks.STONE.defaultBlockState());
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(a, a.east(3))));
        var file = roundTrip(level, a.east(), new BlockPos(2, 1, 1), false);
        BlockPos target = a.south(3);
        file.placeInWorld(level, target, target, new StructurePlaceSettings().setIgnoreEntities(true)
                .setRotation(Rotation.CLOCKWISE_90), level.random, 3);
        h.assertTrue(SuperGlueEntity.isGlued(level, target, Direction.SOUTH, null), "rotated bond missing");
        h.assertTrue(!SuperGlueEntity.isGlued(level, target, Direction.NORTH, null)
                && !SuperGlueEntity.isGlued(level, target.south(), Direction.SOUTH, null), "bond escaped selection");
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void windmillRoundTrip(GameTestHelper h) {
        windmill(h, false, false);
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void quillRoundTrip(GameTestHelper h) {
        windmill(h, true, false);
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void cutWindmill(GameTestHelper h) {
        windmill(h, false, true);
    }

    private static void windmill(GameTestHelper h, boolean quill, boolean cut) {
        var level = h.getLevel();
        BlockPos start = clean(h);
        BlockPos bearing = start.offset(1, 1, 1);
        level.setBlockAndUpdate(bearing, AllBlocks.WINDMILL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.SOUTH));
        level.setBlockAndUpdate(bearing.north(), AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        BlockPos low = start.south(2);
        BlockPos high = low.offset(2, 2, 0);
        for (BlockPos pos : BlockPos.betweenClosed(low, high))
            level.setBlockAndUpdate(pos, AllBlocks.SAIL.getDefaultState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(low, high)));
        var motor = (MechanicalBearingBlockEntity) level.getBlockEntity(bearing);
        motor.assemble();
        h.assertTrue(motor.isRunning() && motor.getGeneratedSpeed() != 0, "test windmill did not assemble");
        h.runAfterDelay(4, () -> {
            var file = roundTrip(level, start, new BlockPos(cut ? 2 : 3, 3, 3), quill);
            var settings = new StructurePlaceSettings().setIgnoreEntities(!quill);
            if (quill) settings.addProcessor(SchematicProcessor.INSTANCE);
            BlockPos target = start.east(4);
            if (quill) {
                var preview = new SchematicLevel(target, level);
                file.placeInWorld(preview, target, target, settings, level.random, 2);
                for (BlockPos rel : preview.getAllPositions()) {
                    BlockPos dest = target.offset(rel);
                    var state = preview.getBlockState(dest);
                    var data = BlockHelper.prepareBlockEntityData(state, preview.getBlockEntity(dest));
                    BlockHelper.placeSchematicBlock(level, state, dest, null, data);
                }
                h.runAfterDelay(6, () -> {
                    var copy = (MechanicalBearingBlockEntity) level.getBlockEntity(bearing.east(4));
                    h.assertTrue(!copy.isRunning(), "assembled before the glue arrived");
                    preview.getEntityList().forEach(level::addFreshEntity);
                });
            } else file.placeInWorld(level, target, target, settings, level.random, 3);
            h.assertTrue(motor.isRunning(), "source was modified");
            h.runAfterDelay(28, () -> {
                var copy = (MechanicalBearingBlockEntity) level.getBlockEntity(bearing.east(4));
                var shaft = (KineticBlockEntity) level.getBlockEntity(bearing.east(4).north());
                if (cut) {
                    h.assertTrue(!copy.isRunning() && copy.getGeneratedSpeed() == 0 && shaft.getSpeed() == 0,
                            "partial windmill retained power");
                    h.assertTrue(AllBlocks.SAIL.has(level.getBlockState(low.east(4))), "partial sail discarded");
                } else {
                    h.assertTrue(copy.isRunning() && copy.getGeneratedSpeed() != 0 && shaft.getSpeed() != 0,
                            "complete copy did not power its output " + copy.saveWithFullMetadata()
                            + " shaft=" + shaft.getSpeed() + " glue=" + SuperGlueEntity.isGlued(level, low.east(4), Direction.EAST, null));
                    var moving = copy.getMovedContraption().getContraption();
                    h.assertTrue(moving.getBlocks().size() == 9 && ((GlueAccess) moving).gltn$glue().size() == 1,
                            "missing or duplicate moving parts or glue");
                    var synced = moving.writeNBT(true).getList("Superglue", CompoundTag.TAG_COMPOUND);
                    h.assertTrue(synced.size() == 1 && SuperGlueEntity.readBoundingBox(synced.getCompound(0))
                            .equals(((GlueAccess) moving).gltn$glue().get(0)), "client spawn data lost moving glue");
                }
                h.succeed();
            });
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void unpoweredBearing(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos motor = clean(h);
        var drive = AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.EAST);
        level.setBlockAndUpdate(motor, drive);
        level.setBlockAndUpdate(motor.east(), AllBlocks.MECHANICAL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        level.setBlockAndUpdate(motor.east(2), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(motor.east(2).above(), Blocks.BARREL.defaultBlockState());
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(motor.east(2), motor.east(2).above())));
        h.runAfterDelay(6, () -> {
            var source = (MechanicalBearingBlockEntity) level.getBlockEntity(motor.east());
            h.assertTrue(source.isRunning(), "source bearing not moving");
            var storage = source.getMovedContraption().getContraption().getStorage()
                    .getAllItemStorages().get(BlockPos.ZERO.above());
            storage.setStackInSlot(0, new ItemStack(Items.OAK_LOG, 7));
            var file = roundTrip(level, motor.east(), new BlockPos(2, 2, 1), false);
            BlockPos dest = motor.east().south(4);
            file.placeInWorld(level, dest, dest, new StructurePlaceSettings().setIgnoreEntities(true), level.random, 3);
            h.runAfterDelay(6, () -> {
                var copy = (MechanicalBearingBlockEntity) level.getBlockEntity(dest);
                h.assertTrue(!copy.isRunning() && copy.getSpeed() == 0, "unpowered bearing moved");
                h.assertTrue(SuperGlueEntity.isGlued(level, dest.east(), Direction.UP, null), "missing bond");
                var barrel = (Container) level.getBlockEntity(dest.east().above());
                h.assertTrue(barrel.getItem(0).is(Items.OAK_LOG) && barrel.getItem(0).getCount() == 7
                        && storage.getStackInSlot(0).getCount() == 7, "moving inventory missing or source modified");
                level.setBlockAndUpdate(dest.west(), drive);
                h.runAfterDelay(8, () -> {
                    h.assertTrue(copy.isRunning() && copy.getMovedContraption().getContraption().getBlocks().size() == 2,
                            "bearing failed to reconnect");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void incompleteProcessingMachines(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos start = clean(h).above(2);
        level.setBlockAndUpdate(start, AllBlocks.MECHANICAL_MIXER.getDefaultState());
        level.setBlockAndUpdate(start.east(2), AllBlocks.MECHANICAL_PRESS.getDefaultState());
        var mixer = (MechanicalMixerBlockEntity) level.getBlockEntity(start);
        var press = (MechanicalPressBlockEntity) level.getBlockEntity(start.east(2));
        mixer.running = true;
        mixer.runningTicks = 10;
        press.pressingBehaviour.start(PressingBehaviour.Mode.BASIN);
        press.pressingBehaviour.runningTicks = 50;
        var file = roundTrip(level, start, new BlockPos(3, 1, 1), false);
        BlockPos dest = start.south(4);
        file.placeInWorld(level, dest, dest, new StructurePlaceSettings(), level.random, 3);
        h.runAfterDelay(5, () -> {
            var loadedMixer = (MechanicalMixerBlockEntity) level.getBlockEntity(dest);
            var loadedPress = (MechanicalPressBlockEntity) level.getBlockEntity(dest.east(2));
            h.assertTrue(!loadedMixer.running && !loadedPress.pressingBehaviour.running, "processing without power or basin");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void disconnectedShaft(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos motor = clean(h);
        level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        level.setBlockAndUpdate(motor.east(), AllBlocks.SHAFT.getDefaultState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        h.runAfterDelay(5, () -> {
            var shaft = (KineticBlockEntity) level.getBlockEntity(motor.east());
            h.assertTrue(shaft.getSpeed() != 0, "source shaft not driven");
            var file = roundTrip(level, motor.east(), new BlockPos(1, 1, 1), false);
            BlockPos dest = motor.south(3);
            file.placeInWorld(level, dest, dest, new StructurePlaceSettings(), level.random, 3);
            h.runAfterDelay(5, () -> {
                var copy = (KineticBlockEntity) level.getBlockEntity(dest);
                h.assertTrue(!copy.hasNetwork() && !copy.hasSource() && copy.getSpeed() == 0, "phantom power");
                h.succeed();
            });
        });
    }
}
