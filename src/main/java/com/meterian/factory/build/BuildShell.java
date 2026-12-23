package com.meterian.factory.build;

import com.meterian.factory.process.CommandLookup;
import com.meterian.factory.process.OperatingSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the sh that runs the build command. On Windows, it is the sh on the PATH, or else the sh of Git for
 * Windows, so that the PATH needs only git. See docs/adr/0001-git-for-windows-sh-on-windows.md.
 */
public final class BuildShell {

    static final String SHELL_COMMAND = "sh";
    private static final String GIT_COMMAND = "git";

    private BuildShell() {
    }

    public static Optional<String> locate(Map<String, String> environment) {
        OperatingSystem operatingSystem = OperatingSystem.detect();
        return locate(CommandLookup.createFromEnvironment(environment, operatingSystem), operatingSystem);
    }

    static Optional<String> locate(CommandLookup lookup, OperatingSystem operatingSystem) {
        if (operatingSystem != OperatingSystem.WINDOWS || lookup.isExecutable(SHELL_COMMAND)) {
            return Optional.of(SHELL_COMMAND);
        }
        return lookup.locateInPath(GIT_COMMAND)
                .flatMap(BuildShell::findShellOfGitForWindows)
                .map(Path::toString);
    }

    /**
     * Git for Windows has git.exe in cmd, bin, or mingw64\bin. Its root folder has bin\sh.exe and usr\bin\sh.exe.
     * The bin\sh.exe puts the folders of the Unix programs on the PATH of the build.
     */
    private static Optional<Path> findShellOfGitForWindows(Path gitProgram) {
        for (Path folder = gitProgram.getParent(); folder != null; folder = folder.getParent()) {
            if (isRootOfGitForWindows(folder)) {
                return Optional.of(folder.resolve("bin").resolve("sh.exe"));
            }
        }
        return Optional.empty();
    }

    private static boolean isRootOfGitForWindows(Path folder) {
        return Files.isRegularFile(folder.resolve("bin").resolve("sh.exe"))
                && Files.isRegularFile(folder.resolve("usr").resolve("bin").resolve("sh.exe"));
    }
}
