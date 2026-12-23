package com.meterian.factory.build;

import static org.assertj.core.api.Assertions.assertThat;

import com.meterian.factory.process.CommandLookup;
import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildShellTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void onWindowsUsesTheShOnThePath() throws IOException {
        Path binDirectory = Files.createDirectories(temporaryDirectory.resolve("bin"));
        writeProgram(binDirectory.resolve("git.exe"));
        writeProgram(binDirectory.resolve("sh.exe"));

        assertThat(BuildShell.locate(createWindowsLookup(binDirectory), OperatingSystem.WINDOWS)).contains("sh");
    }

    @Test
    void onWindowsFindsTheShOfGitForWindowsFromTheFolderCmdOfGit() throws IOException {
        Path gitForWindows = createGitForWindows();

        assertThat(BuildShell.locate(createWindowsLookup(gitForWindows.resolve("cmd")), OperatingSystem.WINDOWS))
                .contains(gitForWindows.resolve("bin").resolve("sh.exe").toString());
    }

    @Test
    void onWindowsFindsTheShOfGitForWindowsFromTheFolderMingw64OfGit() throws IOException {
        Path gitForWindows = createGitForWindows();
        Path mingwBin = Files.createDirectories(gitForWindows.resolve("mingw64").resolve("bin"));
        writeProgram(mingwBin.resolve("git.exe"));

        assertThat(BuildShell.locate(createWindowsLookup(mingwBin), OperatingSystem.WINDOWS))
                .contains(gitForWindows.resolve("bin").resolve("sh.exe").toString());
    }

    @Test
    void onWindowsFindsNoShWhenGitIsNotGitForWindows() throws IOException {
        Path binDirectory = Files.createDirectories(temporaryDirectory.resolve("other").resolve("bin"));
        writeProgram(binDirectory.resolve("git.exe"));

        assertThat(BuildShell.locate(createWindowsLookup(binDirectory), OperatingSystem.WINDOWS)).isEmpty();
    }

    @Test
    void onWindowsFindsNoShWithoutGit() {
        assertThat(BuildShell.locate(createWindowsLookup(temporaryDirectory), OperatingSystem.WINDOWS)).isEmpty();
    }

    @Test
    void onLinuxTheShellIsShOnThePath() {
        CommandLookup lookup = CommandLookup.createFromEnvironment(Map.of(), OperatingSystem.LINUX);

        assertThat(BuildShell.locate(lookup, OperatingSystem.LINUX)).contains("sh");
    }

    /** The folders of Git for Windows: git.exe in cmd, and sh.exe in bin and in usr\bin. */
    private Path createGitForWindows() throws IOException {
        Path gitForWindows = temporaryDirectory.resolve("Git");
        writeProgram(Files.createDirectories(gitForWindows.resolve("cmd")).resolve("git.exe"));
        writeProgram(Files.createDirectories(gitForWindows.resolve("bin")).resolve("sh.exe"));
        writeProgram(Files.createDirectories(gitForWindows.resolve("usr").resolve("bin")).resolve("sh.exe"));
        return gitForWindows;
    }

    private static CommandLookup createWindowsLookup(Path pathFolder) {
        return CommandLookup.createFromEnvironment(Map.of("PATH", pathFolder.toString(), "PATHEXT", ".EXE"),
                OperatingSystem.WINDOWS);
    }

    private static void writeProgram(Path program) throws IOException {
        Files.writeString(program, "program");
        assertThat(program.toFile().setExecutable(true)).isTrue();
    }
}
