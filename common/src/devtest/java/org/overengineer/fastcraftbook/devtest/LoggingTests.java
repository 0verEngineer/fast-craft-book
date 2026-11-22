package org.overengineer.fastcraftbook.devtest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.level.block.Blocks;
import org.overengineer.fastcraftbook.DebugLog;
import org.overengineer.fastcraftbook.Diagnostics;
import org.overengineer.fastcraftbook.DiagnosticsReport;
import org.overengineer.fastcraftbook.FastCraftBookConfig;
import org.overengineer.fastcraftbook.FastCraftBookConfig.LogLevel;
import org.overengineer.fastcraftbook.query.StationResolver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * M19: the {@code logLevel} option. NORMAL writes nothing into the debug log, DEBUG and TRACE
 * write their lines there (and only there), the change takes effect without a restart. The test
 * client runs with {@code -Dfastcraftbook.diag=true}, which forces DEBUG; the test switches that
 * floor off for its NORMAL checks. Also {@code /fastcraftbook diag}.
 */
final class LoggingTests {
    private LoggingTests() {
    }

    static void add(Scenario s) {
        long[] before = new long[2];
        s.run("logging: NORMAL", mc -> {
            Diagnostics.debugIgnoreProperty(true);
            FastCraftBookConfig.setValue(FastCraftBookConfig.LOG_LEVEL, LogLevel.NORMAL);
        });
        s.step("logging: level NORMAL", 40, mc -> Diagnostics.level() == Diagnostics.NORMAL);
        s.run("logging: open at NORMAL", mc -> {
            before[0] = Diagnostics.debugLines();
            before[1] = size();
            StationResolver.clear(); // the station is resolved again: a DEBUG line if the level allowed it
            DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2);
        });
        s.step("logging: crafting screen (NORMAL)", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null);
        s.sleep(10);
        s.run("logging: nothing at NORMAL", mc -> {
            s.check(Diagnostics.debugLines() == before[0] && size() == before[1], "logLevel=NORMAL writes nothing into the debug log ("
                    + (Diagnostics.debugLines() - before[0]) + " lines, " + (size() - before[1]) + " bytes)");
            mc.player.closeContainer();
        });
        s.run("logging: DEBUG", mc -> FastCraftBookConfig.setValue(FastCraftBookConfig.LOG_LEVEL, LogLevel.DEBUG));
        s.step("logging: level DEBUG", 40, mc -> Diagnostics.level() == Diagnostics.DEBUG);
        s.run("logging: open at DEBUG", mc -> {
            before[0] = Diagnostics.debugLines();
            StationResolver.clear();
            DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2);
        });
        s.step("logging: crafting screen (DEBUG)", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null);
        s.sleep(10);
        s.run("logging: DEBUG lines", mc -> {
            String log = read();
            s.check(log.contains("/DEBUG] log level DEBUG"), "switching to DEBUG takes effect at once and is logged");
            s.check(log.contains("config changed: logLevel=NORMAL->DEBUG"), "the config change is in the debug log");
            s.check(log.contains("/DEBUG] station CraftingMenu"), "the station resolution of the opened screen is in the debug log");
            s.check(!latestLogContains("station CraftingMenu"), "and not in latest.log");
            mc.player.closeContainer();
        });
        s.run("logging: TRACE", mc -> FastCraftBookConfig.setValue(FastCraftBookConfig.LOG_LEVEL, LogLevel.TRACE));
        s.step("logging: level TRACE", 40, mc -> Diagnostics.level() == Diagnostics.TRACE);
        s.run("logging: open at TRACE", mc -> DevTest.openBlock(mc, Blocks.CRAFTING_TABLE, 2));
        s.step("logging: crafting screen (TRACE)", 100, mc -> mc.gui.screen() instanceof CraftingScreen && Scenarios.panel() != null);
        s.sleep(10);
        s.run("logging: TRACE lines", mc -> {
            s.check(read().contains("/TRACE] screen " + CraftingScreen.class.getName() + " opened"),
                    "TRACE adds a line per screen open");
            mc.player.closeContainer();
        });
        s.run("logging: back to NORMAL", mc -> FastCraftBookConfig.setValue(FastCraftBookConfig.LOG_LEVEL, LogLevel.NORMAL));
        s.step("logging: level NORMAL again", 40, mc -> Diagnostics.level() == Diagnostics.NORMAL);
        s.run("logging: closed", mc -> {
            s.check(read().contains("log level NORMAL, debug log closed"), "back at NORMAL the debug log is closed");
            Diagnostics.debugIgnoreProperty(false); // the timings of the later steps need DEBUG again
            s.check(Diagnostics.level() == Diagnostics.DEBUG, "-Dfastcraftbook.diag=true forces DEBUG again");
        });
        command(s);
    }

    /** {@code /fastcraftbook diag}: a client command, so it also works without the mod on the server. */
    static void command(Scenario s) {
        int[] runs = new int[1];
        s.run("diag command", mc -> {
            runs[0] = DiagnosticsReport.debugCommandRuns;
            mc.player.connection.sendCommand("fastcraftbook diag");
        });
        s.step("diag command ran", 40, mc -> DiagnosticsReport.debugCommandRuns > runs[0]);
        s.run("diag command report", mc -> {
            s.check(DiagnosticsReport.debugCommandRuns > runs[0], "/fastcraftbook diag runs on the client");
            s.check(latestLogContains("Fast Craft Book diagnostics"), "and writes the report into latest.log");
        });
    }

    private static long size() {
        Path p = DebugLog.path();
        try {
            return p != null && Files.exists(p) ? Files.size(p) : 0;
        } catch (IOException e) {
            return -1;
        }
    }

    private static String read() {
        Path p = DebugLog.path();
        try {
            return p != null && Files.exists(p) ? Files.readString(p, StandardCharsets.UTF_8) : "";
        } catch (IOException e) {
            return "";
        }
    }

    private static boolean latestLogContains(String text) {
        Path p = Minecraft.getInstance().gameDirectory.toPath().resolve("logs").resolve("latest.log");
        try {
            return Files.exists(p) && new String(Files.readAllBytes(p), StandardCharsets.UTF_8).contains(text);
        } catch (IOException e) {
            return false;
        }
    }
}
