package com.meterian.factory.testing;

import com.meterian.factory.agent.ShellQuoting;
import java.nio.file.Path;

/** Writes a path into a command for sh. Without quotes, sh reads each backslash of a Windows path as an escape. */
public final class ShellPaths {

    private ShellPaths() {
    }

    public static String quote(Path path) {
        return ShellQuoting.quote(path.toString());
    }

    /** The sh of Git for Windows reads a path with forward slashes. */
    public static String toForwardSlashes(Path path) {
        return path.toString().replace('\\', '/');
    }
}
