package com.suwako.creategluelatethannever;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.selection.AreaSelection;
import fi.dy.masa.litematica.selection.Box;
import fi.dy.masa.malilib.util.NBTUtils;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.nio.file.Path;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.data.event.GatherDataEvent;

@EventBusSubscriber(modid = "creategluelatethannever", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public class ProjectionCheck {
    @SubscribeEvent
    public static void check(GatherDataEvent event) throws Exception {
        AreaSelection area = new AreaSelection();
        area.addSubRegionBox(new Box(new BlockPos(2, 2, 2), BlockPos.ZERO, "test"), false);
        var file = LitematicaSchematic.createEmptySchematic(area, "GameTest");
        if (file.getSubRegionContainer("test") == null) throw new AssertionError("Missing region");
        if (java.util.Arrays.stream(LitematicaSchematic.class.getDeclaredMethods())
                .noneMatch(method -> method.getName().contains("gltn$region")))
            throw new AssertionError("Forgematica hooks did not apply");
        var tile = new CompoundTag();
        tile.putString("id", "create:windmill_bearing");
        var plan = new CompoundTag();
        plan.putInt("Count", 9);
        tile.put(Snapshot.RESTART, plan);
        NBTUtils.writeBlockPosToTag(BlockPos.ZERO, tile);
        file.getSubRegionContainer("test").set(0, 0, 0, AllBlocks.WINDMILL_BEARING.getDefaultState());
        file.getBlockEntityMapForRegion("test").put(BlockPos.ZERO, tile);
        var glue = new CompoundTag();
        glue.putString("id", "create:super_glue");
        glue.putBoolean(Snapshot.GLUE, true);
        var relative = new Vec3(-1, -2, -1.5);
        SuperGlueEntity.writeBoundingBox(glue, new AABB(-1, 0, -.5, 1, 1, .5));
        NBTUtils.writeEntityPositionToTag(relative, glue);
        file.getEntityListForRegion("test").add(new LitematicaSchematic.EntityInfo(relative, glue));
        var path = Path.of("projection-check", "roundtrip.litematic");
        java.nio.file.Files.createDirectories(path.getParent());
        if (!file.writeToFile(path.getParent().toFile(), "roundtrip", true))
            throw new AssertionError("Could not save projection");
        // The full GUI loader needs a running Minecraft client for its config directory.
        var region = NbtIo.readCompressed(path.toFile()).getCompound("Regions").getCompound("test");
        var savedGlue = region.getList("Entities", CompoundTag.TAG_COMPOUND).getCompound(0);
        var savedTile = region.getList("TileEntities", CompoundTag.TAG_COMPOUND).getCompound(0);
        if (!relative.equals(NBTUtils.readEntityPositionFromTag(savedGlue)) || !savedGlue.getBoolean(Snapshot.GLUE)
                || !plan.equals(savedTile.getCompound(Snapshot.RESTART)))
            throw new AssertionError("Projection lost bearing or glue");
        System.out.println("Verified Forgematica save hooks and compressed .litematic data");
    }
}
