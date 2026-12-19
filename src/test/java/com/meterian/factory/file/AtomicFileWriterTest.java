package com.meterian.factory.file;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class AtomicFileWriterTest {

    private static final String PATH_VARIABLE = "FACTORY_HELD_FILE";
    private static final String HOLD_FILE_SCRIPT = "$file = [System.IO.File]::Open($env:" + PATH_VARIABLE
            + ", 'Open', 'Read', 'Read'); Write-Output open; Start-Sleep -Milliseconds 700; $file.Close()";

    @TempDir
    Path temporaryDirectory;

    @Test
    void writesTheContentWithThePermissions() throws Exception {
        Path file = temporaryDirectory.resolve("folder/file.txt");

        AtomicFileWriter.write(file, "new".getBytes(StandardCharsets.UTF_8), "rw-------");

        assertThat(file).hasContent("new");
        assertThat(FilePermissions.matches(file, "rw-------")).isTrue();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void replacesAFileThatAnotherProcessHoldsOpenForAShortTime() throws Exception {
        Path file = Files.writeString(temporaryDirectory.resolve("status.json"), "old");
        Process holder = startProcessThatHoldsOpen(file);

        AtomicFileWriter.write(file, "new".getBytes(StandardCharsets.UTF_8), "rw-r--r--");

        assertThat(file).hasContent("new");
        assertThat(holder.waitFor()).isZero();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aPrivateFileHasOnlyTheOwnerOnWindows() throws Exception {
        Path file = temporaryDirectory.resolve("private.txt");

        AtomicFileWriter.write(file, "secret".getBytes(StandardCharsets.UTF_8), "rw-------");

        assertThat(WindowsAccessControl.listAccounts(file)).containsOnly(WindowsAccessControl.currentUser());
        assertThat(WindowsAccessControl.hasNoInheritedEntries(file)).isTrue();
    }

    /** The process opens the file without the share mode Delete, so Windows refuses to replace the file. */
    private static Process startProcessThatHoldsOpen(Path file) throws Exception {
        ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                HOLD_FILE_SCRIPT);
        builder.environment().put(PATH_VARIABLE, file.toAbsolutePath().toString());
        builder.redirectErrorStream(true);
        Process holder = builder.start();
        BufferedReader output = new BufferedReader(new InputStreamReader(holder.getInputStream(),
                StandardCharsets.UTF_8));
        assertThat(output.readLine()).isEqualTo("open");
        return holder;
    }
}
