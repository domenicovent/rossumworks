package com.meterian.factory.process;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class CommandLookupTest {

    @TempDir
    Path binDirectory;

    private Path writeExecutable(String fileName) throws IOException {
        Path file = Files.writeString(binDirectory.resolve(fileName), "#!/bin/sh\n");
        assertThat(file.toFile().setExecutable(true)).isTrue();
        return file;
    }

    private CommandLookup createLookup(OperatingSystem operatingSystem) {
        return CommandLookup.createFromEnvironment(Map.of("PATH", binDirectory.toString()), operatingSystem);
    }

    @Test
    void onWindowsFindsAProgramWithAnExtensionOfPathext() throws IOException {
        writeExecutable("claude.exe");
        CommandLookup lookup = CommandLookup.createFromEnvironment(
                Map.of("PATH", binDirectory.toString(), "PATHEXT", ".COM;.EXE"), OperatingSystem.WINDOWS);

        assertThat(lookup.isExecutable("claude")).isTrue();
    }

    /** PowerShell and cmd give the variable the name Path, and the map of System.getenv() is case-sensitive. */
    @Test
    void onWindowsReadsTheVariablesWhateverTheCaseOfTheirNames() throws IOException {
        writeExecutable("claude.exe");
        CommandLookup lookup = CommandLookup.createFromEnvironment(
                Map.of("Path", binDirectory.toString(), "PathExt", ".EXE"), OperatingSystem.WINDOWS);

        assertThat(lookup.isExecutable("claude")).isTrue();
    }

    @Test
    void onLinuxReadsOnlyTheVariableWithTheNamePathInUpperCase() throws IOException {
        writeExecutable("tool");
        CommandLookup lookup = CommandLookup.createFromEnvironment(
                Map.of("Path", binDirectory.toString()), OperatingSystem.LINUX);

        assertThat(lookup.isExecutable("tool")).isFalse();
    }

    @Test
    void onWindowsUsesTheExtensionsOfWindowsWhenPathextIsMissing() throws IOException {
        writeExecutable("git.exe");
        writeExecutable("sh.cmd");

        assertThat(createLookup(OperatingSystem.WINDOWS).findMissing(List.of("git", "sh", "claude")))
                .containsExactly("claude");
    }

    @Test
    void onWindowsIgnoresAnExtensionThatIsNotInPathext() throws IOException {
        writeExecutable("claude.ps1");
        CommandLookup lookup = CommandLookup.createFromEnvironment(
                Map.of("PATH", binDirectory.toString(), "PATHEXT", ".EXE"), OperatingSystem.WINDOWS);

        assertThat(lookup.isExecutable("claude")).isFalse();
    }

    @Test
    void onWindowsAFileWithoutExtensionIsNoProgram() throws IOException {
        writeExecutable("claude");

        assertThat(createLookup(OperatingSystem.WINDOWS).isExecutable("claude")).isFalse();
    }

    @Test
    void onWindowsFindsACommandThatHasItsExtension() throws IOException {
        writeExecutable("claude.exe");

        assertThat(createLookup(OperatingSystem.WINDOWS).isExecutable("claude.exe")).isTrue();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "Windows has no execute permission on a file.")
    void onLinuxFindsTheMissingCommands() throws IOException {
        Path tool = writeExecutable("tool");
        Files.writeString(binDirectory.resolve("not-executable"), "text");

        List<String> missing = createLookup(OperatingSystem.LINUX).findMissing(
                List.of("tool", "not-executable", "absent", tool.toString(), "/no/such/tool"));

        assertThat(missing).containsExactly("not-executable", "absent", "/no/such/tool");
    }

    @Test
    void onLinuxFindsOnlyTheExactName() throws IOException {
        writeExecutable("claude.exe");
        writeExecutable("git");

        assertThat(createLookup(OperatingSystem.LINUX).findMissing(List.of("claude", "git")))
                .containsExactly("claude");
    }
}
