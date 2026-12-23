package com.meterian.factory.git;

import com.meterian.factory.process.EnvironmentVariableName;
import com.meterian.factory.process.OperatingSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * The ssh command of the git of the worker. The options never wait for an answer. On Windows, the command uses the
 * Windows OpenSSH when it exists, because only that ssh reads the keys of the Windows agent.
 */
final class GitSshCommand {

    private static final String OPTIONS =
            "-o BatchMode=yes -o ConnectTimeout=30 -o ServerAliveInterval=15 -o ServerAliveCountMax=4";
    private static final String SSH_OF_THE_PATH = "ssh";
    private static final String SYSTEM_ROOT_VARIABLE = "SYSTEMROOT";

    private GitSshCommand() {
    }

    static String create() {
        return create(OperatingSystem.detect(), System.getenv());
    }

    static String create(OperatingSystem operatingSystem, Map<String, String> environment) {
        String program = operatingSystem == OperatingSystem.WINDOWS
                ? findWindowsOpenSsh(environment).map(GitSshCommand::quoteForSh).orElse(SSH_OF_THE_PATH)
                : SSH_OF_THE_PATH;
        return program + " " + OPTIONS;
    }

    private static Optional<Path> findWindowsOpenSsh(Map<String, String> environment) {
        return EnvironmentVariableName.readValue(environment, SYSTEM_ROOT_VARIABLE, OperatingSystem.WINDOWS)
                .map(systemRoot -> Path.of(systemRoot, "System32", "OpenSSH", "ssh.exe"))
                .filter(Files::isRegularFile);
    }

    /** Git runs the command with its sh, where a backslash is an escape and a space splits the words. */
    private static String quoteForSh(Path program) {
        return "'" + program.toString().replace('\\', '/') + "'";
    }
}
