package net.swofty.swm.plugin.loader.loaders;

import com.google.common.reflect.TypeToken;
import net.swofty.swm.api.exceptions.UnknownWorldException;
import net.swofty.swm.api.exceptions.WorldInUseException;
import net.swofty.swm.api.world.data.WorldData;
import net.swofty.swm.plugin.config.WorldsConfig;
import net.swofty.swm.plugin.loader.LegacyFormatTest;
import ninja.leaping.configurate.ConfigurationNode;
import ninja.leaping.configurate.SimpleConfigurationNode;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;

import static org.junit.Assert.*;

public class FileLoaderTest {

    private static final byte[] MODERN = { 1, 2, 3 };
    private static final byte[] REWRITTEN = { 4, 5, 6, 7 };

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private File worldDir;
    private byte[] legacy;
    private FileLoader loader;

    @Before
    public void setUp() throws IOException {
        worldDir = folder.newFolder("slime_worlds");
        legacy = LegacyFormatTest.fixture("limbo-v9.slime");

        Files.write(file("legacy.slime").toPath(), legacy);
        Files.write(file("modern.swofty").toPath(), MODERN);

        loader = new FileLoader(worldDir);
    }

    @Test
    public void listsAndFindsLegacyFiles() throws Exception {
        assertEquals(new HashSet<>(Arrays.asList("legacy", "modern")), new HashSet<>(loader.listWorlds()));
        assertTrue(loader.worldExists("legacy"));
        assertTrue(loader.worldExists("modern"));
        assertFalse(loader.worldExists("missing"));
    }

    @Test
    public void loadsLegacyFiles() throws Exception {
        assertArrayEquals(legacy, loader.loadWorld("legacy", true));
        assertArrayEquals(legacy, loader.loadWorld("legacy", false));
        assertTrue(loader.isWorldLocked("legacy"));
    }

    @Test
    public void prefersTheCurrentExtensionWhenBothExist() throws Exception {
        Files.write(file("legacy.swofty").toPath(), MODERN);

        assertEquals(new HashSet<>(Arrays.asList("legacy", "modern")), new HashSet<>(loader.listWorlds()));
        assertArrayEquals(MODERN, loader.loadWorld("legacy", true));
    }

    @Test
    public void savingRewritesUnderTheCurrentExtensionAndKeepsTheLegacyFile() throws Exception {
        loader.loadWorld("legacy", false);
        loader.saveWorld("legacy", REWRITTEN, true);

        assertArrayEquals(legacy, Files.readAllBytes(file("legacy.slime").toPath()));
        assertArrayEquals(REWRITTEN, Files.readAllBytes(file("legacy.swofty").toPath()));
        assertArrayEquals(REWRITTEN, loader.loadWorld("legacy", true));
        assertTrue(loader.isWorldLocked("legacy"));
        assertTrue(isUnlocked(file("legacy.slime")));

        try {
            loader.loadWorld("legacy", false);
            fail();
        } catch (WorldInUseException ignored) {
        }

        loader.unlockWorld("legacy");

        assertFalse(loader.isWorldLocked("legacy"));
        assertArrayEquals(REWRITTEN, loader.loadWorld("legacy", false));
    }

    @Test
    public void savingWithoutALockKeepsTheLockHeldWhileLoaded() throws Exception {
        loader.loadWorld("legacy", false);
        loader.saveWorld("legacy", REWRITTEN, false);

        assertTrue(loader.isWorldLocked("legacy"));
        assertArrayEquals(REWRITTEN, Files.readAllBytes(file("legacy.swofty").toPath()));
    }

    @Test
    public void deletesBothFiles() throws Exception {
        Files.write(file("legacy.swofty").toPath(), MODERN);
        loader.deleteWorld("legacy");

        assertFalse(file("legacy.slime").exists());
        assertFalse(file("legacy.swofty").exists());
        assertFalse(loader.worldExists("legacy"));
    }

    @Test(expected = UnknownWorldException.class)
    public void unknownWorldsAreReported() throws Exception {
        loader.loadWorld("missing", false);
    }

    @Test
    public void savesLoadsAndListsArbitrarilyNestedSubfolders() throws Exception {
        String level1 = "bedwars/map1";
        String level2 = "bedwars/solo/map2";
        String level4 = "skywars/teams/ranked/season1/map3";

        loader.saveWorld(level1, MODERN, false);
        loader.saveWorld(level2, REWRITTEN, true);
        loader.saveWorld(level4, MODERN, false);

        assertTrue(file("bedwars/map1.swofty").isFile());
        assertTrue(file("bedwars/solo/map2.swofty").isFile());
        assertTrue(file("skywars/teams/ranked/season1/map3.swofty").isFile());

        assertTrue(loader.worldExists(level1));
        assertTrue(loader.worldExists(level2));
        assertTrue(loader.worldExists(level4));

        assertArrayEquals(MODERN, loader.loadWorld(level1, true));
        assertArrayEquals(REWRITTEN, loader.loadWorld(level2, true));
        assertArrayEquals(MODERN, loader.loadWorld(level4, true));
        assertTrue(loader.isWorldLocked(level2));
        assertFalse(loader.isWorldLocked(level1));

        // Add a non-world file and an empty subfolder to make sure listWorlds ignores them
        Files.createDirectories(file("empty/sub/dir").toPath());
        Files.write(file("bedwars/notes.txt").toPath(), MODERN);

        assertEquals(
                new HashSet<>(Arrays.asList("legacy", "modern", level1, level2, level4)),
                new HashSet<>(loader.listWorlds())
        );

        loader.unlockWorld(level2);
        assertFalse(loader.isWorldLocked(level2));
    }

    @Test
    public void loadsAndRewritesLegacyWorldInNestedSubfolder() throws Exception {
        String nestedLegacy = "minigames/bedwars/classic/legacy_arena";
        File legacyFile = file(nestedLegacy + ".slime");
        Files.createDirectories(legacyFile.getParentFile().toPath());
        Files.write(legacyFile.toPath(), legacy);

        assertTrue(loader.worldExists(nestedLegacy));
        assertTrue(loader.listWorlds().contains(nestedLegacy));
        assertArrayEquals(legacy, loader.loadWorld(nestedLegacy, false));
        assertTrue(loader.isWorldLocked(nestedLegacy));

        loader.saveWorld(nestedLegacy, REWRITTEN, true);

        assertArrayEquals(legacy, Files.readAllBytes(legacyFile.toPath()));
        assertArrayEquals(REWRITTEN, Files.readAllBytes(file(nestedLegacy + ".swofty").toPath()));
        assertEquals(1, loader.listWorlds().stream().filter(nestedLegacy::equals).count());
        assertTrue(isUnlocked(legacyFile));
        assertTrue(loader.isWorldLocked(nestedLegacy));

        loader.unlockWorld(nestedLegacy);
        assertFalse(loader.isWorldLocked(nestedLegacy));
    }

    @Test
    public void deletesNestedWorldAndPrunesEmptyParentDirectories() throws Exception {
        String sibling = "bedwars/solo/keep";
        String target = "bedwars/solo/remove";
        String deepOnly = "skywars/teams/ranked/only";

        loader.saveWorld(sibling, MODERN, false);
        loader.saveWorld(target, REWRITTEN, false);
        loader.saveWorld(deepOnly, MODERN, false);

        // Deleting target leaves sibling and shared parent dirs intact
        loader.deleteWorld(target);
        assertFalse(loader.worldExists(target));
        assertTrue(loader.worldExists(sibling));
        assertTrue(file("bedwars/solo").isDirectory());

        // Deleting the only world in a deep tree prunes empty parents up to worldDir
        loader.deleteWorld(deepOnly);
        assertFalse(loader.worldExists(deepOnly));
        assertFalse(file("skywars").exists());
        assertTrue(worldDir.isDirectory());
    }

    @Test
    public void rejectsPathTraversalAndInvalidWorldNames() {
        String[] invalidNames = {
                null,
                "",
                ".",
                "..",
                "../escape",
                "a/../../escape",
                "a/./b",
                "/abs",
                "/abs/world",
                "a/b/",
                "a//b",
                "a\\b",
                "..\\escape",
                "a\0b"
        };

        for (String invalid : invalidNames) {
            assertThrowsIllegalArgument(() -> loader.worldExists(invalid), "worldExists(" + invalid + ")");
            assertThrowsIllegalArgument(() -> loader.loadWorld(invalid, true), "loadWorld(" + invalid + ")");
            assertThrowsIllegalArgument(() -> loader.saveWorld(invalid, MODERN, false), "saveWorld(" + invalid + ")");
            assertThrowsIllegalArgument(() -> loader.deleteWorld(invalid), "deleteWorld(" + invalid + ")");
            assertThrowsIllegalArgument(() -> loader.unlockWorld(invalid), "unlockWorld(" + invalid + ")");
            assertThrowsIllegalArgument(() -> loader.isWorldLocked(invalid), "isWorldLocked(" + invalid + ")");
        }
    }

    @Test
    public void worldsConfigRoundTripsNestedWorldNames() throws Exception {
        WorldsConfig config = new WorldsConfig();
        WorldData bedwars = new WorldData();
        bedwars.setDataSource("file");
        bedwars.setReadOnly(true);
        bedwars.setLoadOnStartup(true);

        WorldData skywars = new WorldData();
        skywars.setDataSource("file");
        skywars.setReadOnly(false);

        config.getWorlds().put("bedwars/solo/map1", bedwars);
        config.getWorlds().put("skywars/teams/ranked/map2", skywars);

        ConfigurationNode node = SimpleConfigurationNode.root();
        node.setValue(TypeToken.of(WorldsConfig.class), config);
        WorldsConfig reloaded = node.getValue(TypeToken.of(WorldsConfig.class));

        assertNotNull(reloaded);
        assertTrue(reloaded.getWorlds().containsKey("bedwars/solo/map1"));
        assertTrue(reloaded.getWorlds().containsKey("skywars/teams/ranked/map2"));
        assertTrue(reloaded.getWorlds().get("bedwars/solo/map1").isReadOnly());
        assertFalse(reloaded.getWorlds().get("skywars/teams/ranked/map2").isReadOnly());
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static void assertThrowsIllegalArgument(ThrowingRunnable action, String label) {
        try {
            action.run();
            fail("Expected IllegalArgumentException for " + label);
        } catch (IllegalArgumentException ignored) {
        } catch (Exception ex) {
            fail("Expected IllegalArgumentException for " + label + " but got " + ex);
        }
    }

    private File file(String name) {
        return new File(worldDir, name);
    }

    private static boolean isUnlocked(File file) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) {
            return raf.getChannel().tryLock() != null;
        }
    }
}
