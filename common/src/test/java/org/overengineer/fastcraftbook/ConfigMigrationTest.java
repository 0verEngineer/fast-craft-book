package org.overengineer.fastcraftbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** M32: the old boolean {@code instantCraft.enabled} becomes {@code instantCraft.mode}. */
class ConfigMigrationTest {
    private static final String HEAD = "#Show a settings button in the book header.\nsettingsButton = true\n\n";

    @Test
    void onBecomesInstantAndOffBecomesOff() {
        String on = HEAD + "[instantCraft]\n\t#State of the switch\n\tenabled = true\n\t#Show it\n\tshowButton = true\n\n[craftableOnly]\n\tenabled = false\n";
        String migrated = ConfigMigration.migrateInstantCraft(on);
        assertEquals(HEAD + "[instantCraft]\n\t#State of the switch\n\tenabled = true\n\tmode = \"INSTANT\"\n\t#Show it\n\tshowButton = true\n\n[craftableOnly]\n\tenabled = false\n",
                migrated, "only the instantCraft section is touched, indentation kept");

        String off = on.replace("enabled = true", "enabled = false");
        assertTrue(ConfigMigration.migrateInstantCraft(off).contains("\tmode = \"OFF\"\n"));
    }

    @Test
    void leavesFilesWithoutTheOldKeyOrWithAModeAlone() {
        assertNull(ConfigMigration.migrateInstantCraft(HEAD), "no section");
        assertNull(ConfigMigration.migrateInstantCraft("[instantCraft]\nshowButton = true\n[craftableOnly]\nenabled = true\n"),
                "another section's enabled is not the old key");
        assertNull(ConfigMigration.migrateInstantCraft("[instantCraft]\nenabled = true\nmode = \"OFF\"\n"),
                "a mode that is already there wins (the migration runs once)");
        assertNull(ConfigMigration.migrateInstantCraft(""));
    }

    @Test
    void keepsWindowsLineEndings() {
        String migrated = ConfigMigration.migrateInstantCraft("[instantCraft]\r\nenabled = true\r\nshowButton = true\r\n");
        assertEquals("[instantCraft]\r\nenabled = true\r\nmode = \"INSTANT\"\r\nshowButton = true\r\n", migrated);
    }

    @Test
    void migratesAFileOnDisk(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Path file = dir.resolve("fastcraftbook-client.toml");
        java.nio.file.Files.writeString(file, "[instantCraft]\n\tenabled = true\n");
        ConfigMigration.migrateFile(dir);
        assertEquals("[instantCraft]\n\tenabled = true\n\tmode = \"INSTANT\"\n", java.nio.file.Files.readString(file));
        ConfigMigration.migrateFile(dir.resolve("missing")); // no file, no error
    }
}
