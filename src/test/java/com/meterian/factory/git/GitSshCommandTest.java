package com.meterian.factory.git;

import static org.assertj.core.api.Assertions.assertThat;

import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GitSshCommandTest {

    private static final String OPTIONS =
            "-o BatchMode=yes -o ConnectTimeout=30 -o ServerAliveInterval=15 -o ServerAliveCountMax=4";

    @TempDir
    Path systemRoot;

    /** The Windows OpenSSH reads the keys of the Windows agent. The sh of git reads a / and keeps a quoted space. */
    @Test
    void onWindowsUsesTheWindowsOpenSshWhenItExists() throws IOException {
        Path openSsh = Files.createDirectories(systemRoot.resolve("System32").resolve("OpenSSH")).resolve("ssh.exe");
        Files.writeString(openSsh, "program");

        String command = GitSshCommand.create(OperatingSystem.WINDOWS, Map.of("SystemRoot", systemRoot.toString()));

        assertThat(command).isEqualTo("'" + openSsh.toString().replace('\\', '/') + "' " + OPTIONS);
    }

    @Test
    void onWindowsUsesTheSshOfThePathWithoutTheWindowsOpenSsh() {
        String command = GitSshCommand.create(OperatingSystem.WINDOWS, Map.of("SystemRoot", systemRoot.toString()));

        assertThat(command).isEqualTo("ssh " + OPTIONS);
    }

    @Test
    void onWindowsUsesTheSshOfThePathWithoutTheVariableSystemRoot() {
        assertThat(GitSshCommand.create(OperatingSystem.WINDOWS, Map.of())).isEqualTo("ssh " + OPTIONS);
    }

    @Test
    void onLinuxUsesTheSshOfThePath() throws IOException {
        Files.createDirectories(systemRoot.resolve("System32").resolve("OpenSSH"));
        Files.writeString(systemRoot.resolve("System32").resolve("OpenSSH").resolve("ssh.exe"), "program");

        String command = GitSshCommand.create(OperatingSystem.LINUX, Map.of("SystemRoot", systemRoot.toString()));

        assertThat(command).isEqualTo("ssh " + OPTIONS);
    }
}
