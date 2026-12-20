package com.meterian.factory.testing;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes a command file that gives an sh script to the sh of Git for Windows, because Windows cannot start an sh
 * script directly. A process with no PATH cannot find sh, so the command file then uses the PATH of the test.
 */
public final class WindowsCommandFiles {

    private WindowsCommandFiles() {
    }

    /**
     * @param commandFile the command file to write, with the extension .cmd
     * @param script the sh script that the command file starts, with the arguments of the command file
     */
    public static Path write(Path commandFile, Path script) throws IOException {
        return Files.writeString(commandFile, "@if not defined PATH set \"PATH=" + escapePercentSigns(testPath())
                + "\"\r\n@sh \"" + ShellPaths.toForwardSlashes(script) + "\" %*\r\n");
    }

    private static String testPath() {
        return System.getenv("PATH");
    }

    /** A command file reads %% as one percent sign. */
    private static String escapePercentSigns(String value) {
        return value.replace("%", "%%");
    }
}
