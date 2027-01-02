package com.suwako.creategluelatethannever;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.press.PressingBehaviour;
import com.simibubi.create.content.schematics.SchematicAndQuillItem;
import com.simibubi.create.content.schematics.SchematicProcessor;
import com.simibubi.create.content.schematics.cannon.SchematicannonBlockEntity;
import com.simibubi.create.foundation.utility.BlockHelper;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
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

    private static SchematicLevel printBlocks(ServerLevel level, BlockPos target, StructureTemplate file) {
        var preview = new SchematicLevel(target, level);
        var settings = new StructurePlaceSettings().addProcessor(SchematicProcessor.INSTANCE);
        file.placeInWorld(preview, target, target, settings, level.random, 2);
        for (BlockPos rel : preview.getAllPositions()) {
            var dest = target.offset(rel);
            var state = preview.getBlockState(dest);
            var data = BlockHelper.prepareBlockEntityData(state, preview.getBlockEntity(dest));
            BlockHelper.placeSchematicBlock(level, state, dest, null, data);
        }
        return preview;
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void vanillaStructureImport(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var origin = clean(h);
        var file = level.getStructureManager().readStructure(TagParser.parseTag("""
                {DataVersion:3465, size:[2,1,1], entities:[],
                 palette:[{Name:"minecraft:stone"},{Name:"minecraft:barrel",Properties:{facing:"west"}}],
                 blocks:[{pos:[0,0,0],state:0},{pos:[1,0,0],state:1,
                          nbt:{id:"minecraft:barrel",Items:[{Slot:0b,id:"minecraft:oak_log",Count:7b}]}}]}
                """));
        var settings = new StructurePlaceSettings().setIgnoreEntities(true).setRotation(Rotation.CLOCKWISE_90);
        h.assertTrue(file.placeInWorld(level, origin, origin, settings, level.random, 2), "vanilla import failed");
        h.assertTrue(level.getBlockState(origin).is(Blocks.STONE)
                && level.getBlockState(origin.south()).is(Blocks.BARREL)
                && level.getBlockState(origin.south()).getValue(BlockStateProperties.FACING) == Direction.NORTH,
                "vanilla blocks did not rotate");
        var item = ((Container) level.getBlockEntity(origin.south())).getItem(0);
        h.assertTrue(item.is(Items.OAK_LOG) && item.getCount() == 7, "vanilla inventory changed");
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void unmarkedCreateImport(GameTestHelper h) {
        var level = h.getLevel();
        var origin = clean(h);
        // Both fixtures were exported on Create 6.0.8 without GLTN. The quill
        // version also went through SchematicAndQuillItem.clampGlueBoxes.
        var file = level.getStructureManager().get(new ResourceLocation("creategluelatethannever:unmarked/structure"))
                .orElseThrow();
        var ignored = origin.south(2);
        file.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, 2);
        file.placeInWorld(level, ignored, ignored, new StructurePlaceSettings().setIgnoreEntities(true), level.random, 2);
        h.assertTrue(SuperGlueEntity.isGlued(level, origin, Direction.EAST, null)
                && !SuperGlueEntity.isGlued(level, ignored, Direction.EAST, null), "ignored native entity setting");
        var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(ignored);
        var tag = bearing.saveWithFullMetadata();
        // Create itself resets the angle on placement, retaining the rotation direction.
        h.assertTrue(tag.getInt("ScrollValue") == 1 && tag.getFloat("Angle") == 0 && !tag.contains(Snapshot.RESTART),
                "changed native bearing data " + tag);

        var target = origin.south(4);
        var quill = level.getStructureManager().get(new ResourceLocation("creategluelatethannever:unmarked/quill"))
                .orElseThrow();
        var preview = printBlocks(level, target, quill);
        h.assertTrue(preview.getEntityList().size() == 1 && preview.getEntityList().get(0) instanceof SuperGlueEntity,
                "Create schematic lost or duplicated unmarked glue");
        preview.getEntityList().forEach(level::addFreshEntity);
        h.runAfterDelay(5, () -> {
            h.assertTrue(SuperGlueEntity.isGlued(level, target, Direction.EAST, null), "missing printed glue");
            h.assertTrue(level.getBlockEntity(target) instanceof MechanicalBearingBlockEntity copy && !copy.isRunning()
                    && level.getBlockEntity(target.east()) instanceof MechanicalPressBlockEntity press
                    && !press.pressingBehaviour.running, "unmarked machines missing or unexpectedly started");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void filterBeforeSavingEntities(GameTestHelper h) {
        var level = h.getLevel();
        var origin = clean(h);
        level.setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(origin.east(), Blocks.STONE.defaultBlockState());
        var glue = new SuperGlueEntity(level, SuperGlueEntity.span(origin, origin.east())) {
            int saves;

            @Override
            public void addAdditionalSaveData(CompoundTag tag) {
                saves++;
                super.addAdditionalSaveData(tag);
            }
        };
        level.addFreshEntity(glue);
        level.addFreshEntity(new ArmorStand(level, origin.getX() + .5, origin.getY() + 1, origin.getZ() + .5));
        var template = new StructureTemplate();
        template.fillFromWorld(level, origin, new BlockPos(2, 3, 1), true, Blocks.STRUCTURE_VOID);
        var entities = template.save(new CompoundTag()).getList("entities", CompoundTag.TAG_COMPOUND);
        h.assertTrue(glue.saves == 0, "serialized the original glue before replacing it");
        h.assertTrue(entities.size() == 2 && entities.getCompound(0).getCompound("nbt").getString("id")
                .equals("minecraft:armor_stand") && entities.getCompound(1).getCompound("nbt").getBoolean(Snapshot.GLUE),
                "expected one ordinary entity and one captured glue box");
        h.succeed();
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
            BlockPos target = start.east(4);
            if (quill) {
                var preview = printBlocks(level, target, file);
                h.runAfterDelay(6, () -> {
                    var copy = (MechanicalBearingBlockEntity) level.getBlockEntity(bearing.east(4));
                    h.assertTrue(!copy.isRunning(), "assembled before the glue arrived");
                    preview.getEntityList().forEach(level::addFreshEntity);
                });
            } else file.placeInWorld(level, target, target, new StructurePlaceSettings().setIgnoreEntities(true),
                    level.random, 3);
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
            // Simulate a projection split between the bearing and its moving blocks.
            var first = motor.east();
            var last = motor.east(2).above();
            var left = new Snapshot(level, first, last, SuperGlueEntity.span(first, first.above()));
            var right = new Snapshot(level, first, last, SuperGlueEntity.span(last.below(), last));
            var tag = source.saveWithFullMetadata();
            left.prepare(first, source.getBlockState(), tag);
            h.assertTrue(tag.getCompound(Snapshot.RESTART).getInt("Count") == 2
                    && left.movedBlocks().isEmpty() && left.entities(first).isEmpty(),
                    "projection split lost assembly information or duplicated data");
            var barrelTag = right.movedBlocks().stream().filter(part -> part.pos().equals(last))
                    .findFirst().orElseThrow().nbt();
            h.assertTrue(right.movedBlocks().size() == 2 && right.entities(first).size() == 1
                    && barrelTag.getList("Items", CompoundTag.TAG_COMPOUND).getCompound(0).getInt("Count") == 7,
                    "projection split lost moving blocks, glue or inventory");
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

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void cannonBelt(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var start = clean(h);
        var shaft = AllBlocks.SHAFT.getDefaultState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
        level.setBlockAndUpdate(start, shaft);
        level.setBlockAndUpdate(start.east(3), shaft);
        BeltConnectorItem.createBelts(level, start, start.east(3));
        BeltBlock.initBelt(level, start);
        var cannonPos = start.south(6);
        level.setBlockAndUpdate(cannonPos, AllBlocks.SCHEMATICANNON.getDefaultState());
        var cannon = (SchematicannonBlockEntity) level.getBlockEntity(cannonPos);
        var launch = SchematicannonBlockEntity.class.getDeclaredMethod("launchBlockOrBelt",
                BlockPos.class, ItemStack.class, BlockState.class, BlockEntity.class);
        launch.setAccessible(true);
        for (int cut = 0; cut <= 1; cut++) {
            var file = roundTrip(level, start.east(cut), new BlockPos(4 - cut, 1, 1), true);
            var dest = start.south(2 + cut * 2).east(cut);
            var preview = new SchematicLevel(dest, level);
            file.placeInWorld(preview, dest, dest, new StructurePlaceSettings()
                    .addProcessor(SchematicProcessor.INSTANCE), level.random, 2);
            var end = dest.east(3 - cut);
            if (cut == 0) level.setBlockAndUpdate(dest, shaft);
            else level.setBlockAndUpdate(dest.west(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(end.east(), Blocks.STONE.defaultBlockState());
            launch.invoke(cannon, end, ItemStack.EMPTY, preview.getBlockState(end), preview.getBlockEntity(end));
            var shot = cannon.flyingBlocks.remove(0);
            int ticks = 0;
            while (!shot.update(level) && ++ticks < 200) {
                // Advance the projectile without waiting for server ticks.
            }
            h.assertTrue(level.getBlockState(end.east()).is(Blocks.STONE), "belt overshot the selection");
            if (cut == 0) {
                for (int i = 0; i < 4; i++)
                    h.assertTrue(AllBlocks.BELT.has(level.getBlockState(dest.east(i))), "missing printed belt");
            } else {
                h.assertTrue(level.getBlockState(dest.west()).is(Blocks.STONE)
                        && AllBlocks.SHAFT.has(level.getBlockState(end)), "cut belt escaped selection");
            }
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void movingTank(GameTestHelper h) {
        var level = h.getLevel();
        var motor = clean(h);
        var base = motor.east(2);
        level.setBlockAndUpdate(base, AllBlocks.FLUID_TANK.getDefaultState());
        level.setBlockAndUpdate(base.above(), AllBlocks.FLUID_TANK.getDefaultState());
        h.runAfterDelay(6, () -> {
            var tank = (FluidTankBlockEntity) level.getBlockEntity(base);
            h.assertTrue(tank.isController() && tank.getTotalTankSize() == 2, "source tanks did not join");
            level.setBlockAndUpdate(motor.east(), AllBlocks.MECHANICAL_BEARING.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.EAST));
            level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(base, base.above())));
            level.setBlockAndUpdate(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.EAST));
            h.runAfterDelay(6, () -> {
                var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(motor.east());
                var fluid = bearing.getMovedContraption().getContraption().getStorage().getFluids();
                int amount = FluidTankBlockEntity.getCapacityMultiplier() + 1000;
                h.assertTrue(fluid.fill(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE) == amount,
                        "failed to fill moving tank");
                var file = roundTrip(level, base, new BlockPos(1, 2, 1), false);
                var dest = base.south(4);
                file.placeInWorld(level, dest, dest, new StructurePlaceSettings().setIgnoreEntities(true), level.random, 3);
                h.runAfterDelay(6, () -> {
                    var lower = (FluidTankBlockEntity) level.getBlockEntity(dest);
                    var upper = (FluidTankBlockEntity) level.getBlockEntity(dest.above());
                    h.assertTrue(lower.isController() && upper.getController().equals(dest)
                            && lower.getTankInventory().getFluidAmount() == amount
                            && fluid.getFluidInTank(0).getAmount() == amount, "tank connection or fluid lost");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void bearingShape(GameTestHelper h) {
        var level = h.getLevel();
        var bearing = clean(h).offset(1, 1, 1);
        var drive = AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, Direction.UP);
        level.setBlockAndUpdate(bearing.below(), drive);
        level.setBlockAndUpdate(bearing, AllBlocks.MECHANICAL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        var head = bearing.above();
        for (var pos : java.util.List.of(head, head.east(), head.south()))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(head, head.east().south())));
        h.runAfterDelay(5, () -> {
            var file = roundTrip(level, bearing, new BlockPos(2, 2, 2), false);
            var dest = bearing.east(4);
            file.placeInWorld(level, dest, dest, new StructurePlaceSettings().setIgnoreEntities(true), level.random, 3);
            var copy = (MechanicalBearingBlockEntity) level.getBlockEntity(dest);
            h.assertTrue(copy.saveWithFullMetadata().contains(Snapshot.RESTART), "no bearing plan");
            var top = dest.above();
            level.setBlockAndUpdate(top.south(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(top.west(), Blocks.STONE.defaultBlockState());
            level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(top.west(), top)));
            level.setBlockAndUpdate(dest.below(), drive);
            h.runAfterDelay(8, () -> {
                h.assertTrue(!copy.isRunning(), "accepted a line in place of an L");
                level.setBlockAndUpdate(top.east(), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(top.south(), Blocks.STONE.defaultBlockState());
                h.runAfterDelay(20, () -> {
                    h.assertTrue(copy.isRunning(), "rejected the mirrored L");
                    h.succeed();
                });
            });
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void legacyBearingPlan(GameTestHelper h) {
        var level = h.getLevel();
        var pos = clean(h).offset(2, 1, 2);
        level.setBlockAndUpdate(pos, AllBlocks.MECHANICAL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(pos);
        var head = pos.above();
        for (int i = -1; i <= 1; i++) level.setBlockAndUpdate(head.east(i), Blocks.STONE.defaultBlockState());
        level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(head.west(), head.east())));
        // 1.0.1 fingerprint for three stone blocks centred on the bearing.
        var tag = bearing.saveWithFullMetadata();
        var plan = new CompoundTag();
        plan.putInt("Count", 3);
        plan.putInt("Glue", 1);
        plan.putLong("Shape", -4855705264241121935L);
        tag.put(Snapshot.RESTART, plan);
        bearing.load(tag);
        level.setBlockAndUpdate(pos.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        h.runAfterDelay(8, () -> {
            h.assertTrue(bearing.isRunning(), "could not read legacy bearing plan");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "minecraft", template = "igloo/top")
    public static void distantAnchor(GameTestHelper h) {
        var level = h.getLevel();
        var base = clean(h).above(12);
        var end = base.east(47);
        level.setBlockAndUpdate(base.below(), AllBlocks.MECHANICAL_BEARING.getDefaultState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        for (int i = 0; i < 48; i++) level.setBlockAndUpdate(base.east(i), Blocks.STONE.defaultBlockState());
        for (int i = 0; i < 47; i += 12)
            level.addFreshEntity(new SuperGlueEntity(level, SuperGlueEntity.span(base.east(i), base.east(Math.min(47, i + 12)))));
        var bearing = (MechanicalBearingBlockEntity) level.getBlockEntity(base.below());
        bearing.assemble();
        h.assertTrue(bearing.isRunning() && bearing.getMovedContraption().getContraption().getBlocks().size() == 48,
                "failed to assemble long arm");
        var corner = new BlockPos(end.getX() & ~15, end.getY(), end.getZ());
        var last = new Snapshot(level, base.below(), end, SuperGlueEntity.span(corner.below(), end));
        h.assertTrue(last.hasMovedBlock(end) && last.movedBlocks().size() == end.getX() - corner.getX() + 1,
                "projection lost the far end or included another chunk");
        bearing.getMovedContraption().discard();
        level.setBlockAndUpdate(base.below(), Blocks.AIR.defaultBlockState());
        h.succeed();
    }
}
