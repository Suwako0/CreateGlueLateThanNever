package com.suwako.creategluelatethannever;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.util.FileType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.data.event.GatherDataEvent;

@EventBusSubscriber(modid = "creategluelatethannever", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public class ProjectionCheck {
    private static final Path DIRECTORY = Path.of("projection-check");

    @SubscribeEvent
    public static void check(GatherDataEvent event) throws Exception {
        if (java.util.Arrays.stream(LitematicaSchematic.class.getDeclaredMethods())
                .noneMatch(method -> method.getName().contains("gltn$region")))
            throw new AssertionError("Forgematica hooks did not apply");
        Files.createDirectories(DIRECTORY);
        checkLitematic();
        checkBlocks("vanilla.nbt", """
                {DataVersion:3120, size:[2,1,1], entities:[],
                 palette:[{Name:"minecraft:stone"},{Name:"create:shaft"}],
                 blocks:[{pos:[0,0,0],state:0},{pos:[1,0,0],state:1}]}
                """);
        checkBlocks("sponge.schem", """
                {Version:2, DataVersion:3120, Width:2s, Height:1s, Length:1s, Offset:[I;0,0,0],
                 PaletteMax:3, Palette:{"minecraft:air":0,"minecraft:stone":1,"create:shaft":2},
                 BlockData:[B;1b,2b], BlockEntities:[], Entities:[]}
                """);
        System.out.println("Verified Forgematica imports of .nbt, .schem and marked/unmarked .litematic files");
    }

    private static LitematicaSchematic load(String name) {
        var type = FileType.fromFile(DIRECTORY.resolve(name).toFile());
        var loaded = LitematicaSchematic.createFromFile(DIRECTORY.toFile(), name, type);
        if (loaded == null || loaded.getSubRegionCount() != 1)
            throw new AssertionError("Failed to import " + name);
        return loaded;
    }

    private static void checkBlocks(String name, String snbt) throws Exception {
        NbtIo.writeCompressed(TagParser.parseTag(snbt), DIRECTORY.resolve(name).toFile());
        var file = load(name);
        var blocks = file.getSubRegionContainer(file.getAreaPositions().keySet().iterator().next());
        if (!blocks.get(0, 0, 0).is(Blocks.STONE) || !AllBlocks.SHAFT.has(blocks.get(1, 0, 0)))
            throw new AssertionError("Projection changed blocks in " + name);
    }

    private static void checkLitematic() throws IOException {
        // Exported by Forgematica 0.1.10 without GLTN, with a reversed selection.
        try (var source = ProjectionCheck.class.getResourceAsStream("/unmarked.litematic")) {
            if (source == null) throw new IOException("Missing unmarked.litematic fixture");
            Files.copy(source, DIRECTORY.resolve("unmarked.litematic"), StandardCopyOption.REPLACE_EXISTING);
        }
        var file = load("unmarked.litematic");
        verifyLitematic(file, false);

        var plan = new CompoundTag();
        plan.putInt("Count", 9);
        file.getBlockEntityMapForRegion("test").get(BlockPos.ZERO).put(Snapshot.RESTART, plan);
        file.getEntityListForRegion("test").get(0).nbt.putBoolean(Snapshot.GLUE, true);
        if (!file.writeToFile(DIRECTORY.toFile(), "roundtrip", true))
            throw new IOException("Could not save projection");
        verifyLitematic(load("roundtrip.litematic"), true);
    }

    private static void verifyLitematic(LitematicaSchematic loaded, boolean marked) {
        var blocks = loaded.getSubRegionContainer("test");
        var savedTile = loaded.getBlockEntityMapForRegion("test").get(BlockPos.ZERO);
        var entities = loaded.getEntityListForRegion("test");
        if (!AllBlocks.WINDMILL_BEARING.has(blocks.get(0, 0, 0)) || !blocks.get(1, 0, 0).is(Blocks.STONE)
                || savedTile == null || savedTile.getFloat("Angle") != 30
                || savedTile.contains(Snapshot.RESTART) != marked
                || (marked && savedTile.getCompound(Snapshot.RESTART).getInt("Count") != 9))
            throw new AssertionError("Projection changed blocks or bearing data, marked=" + marked);
        if (entities.size() != 1) throw new AssertionError("Missing or duplicate glue, marked=" + marked);
        var entity = entities.get(0);
        if (!new Vec3(-1, -2, -1.5).equals(entity.posVec) || !"create:super_glue".equals(entity.nbt.getString("id"))
                || !new AABB(-1, 0, -.5, 1, 1, .5).equals(SuperGlueEntity.readBoundingBox(entity.nbt))
                || entity.nbt.contains(Snapshot.GLUE) != marked || entity.nbt.getBoolean(Snapshot.GLUE) != marked)
            throw new AssertionError("Projection changed glue, marked=" + marked);
    }
}
