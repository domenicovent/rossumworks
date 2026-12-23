package com.meterian.factory.process;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Finds the commands in the folders of the PATH. On Windows, a command name gets the extensions of PATHEXT, so
 * the name claude finds the program claude.exe.
 */
public final class CommandLookup {

    private static final String PATH_VARIABLE = "PATH";
    private static final String EXTENSIONS_VARIABLE = "PATHEXT";
    private static final String DEFAULT_WINDOWS_EXTENSIONS = ".COM;.EXE;.BAT;.CMD";
    private static final String EXTENSIONS_SEPARATOR = ";";

    private final List<String> folders;
    private final List<String> extensions;

    /** An empty list of extensions means that a command name is the exact file name. */
    private CommandLookup(List<String> folders, List<String> extensions) {
        this.folders = folders;
        this.extensions = extensions;
    }

    public static CommandLookup createFromEnvironment(Map<String, String> environment) {
        return createFromEnvironment(environment, OperatingSystem.detect());
    }

    public static CommandLookup createFromEnvironment(Map<String, String> environment,
                                                      OperatingSystem operatingSystem) {
        if (operatingSystem != OperatingSystem.WINDOWS) {
            List<String> folders = splitList(environment.getOrDefault(PATH_VARIABLE, ""), File.pathSeparator);
            return new CommandLookup(folders, List.of());
        }
        List<String> folders = splitList(readWindowsVariable(environment, PATH_VARIABLE, ""), File.pathSeparator);
        String extensions = readWindowsVariable(environment, EXTENSIONS_VARIABLE, DEFAULT_WINDOWS_EXTENSIONS);
        return new CommandLookup(folders, splitList(extensions.toLowerCase(Locale.ROOT), EXTENSIONS_SEPARATOR));
    }

    /**
     * Windows ignores the case of a variable name, but the map of System.getenv() does not. PowerShell and cmd
     * give the name Path, and Git Bash gives the name PATH.
     */
    private static String readWindowsVariable(Map<String, String> environment, String name, String defaultValue) {
        return environment.entrySet().stream()
                .filter(variable -> variable.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(defaultValue);
    }

    private static List<String> splitList(String list, String separator) {
        return Arrays.stream(list.split(separator))
                .filter(item -> !item.isBlank())
                .toList();
    }

    public List<String> findMissing(List<String> commands) {
        List<String> missing = new ArrayList<>();
        for (String command : commands) {
            if (!isExecutable(command)) {
                missing.add(command);
            }
        }
        return missing;
    }

    /** A command with a slash or a backslash is a file path. Another command must be a program in a PATH folder. */
    public boolean isExecutable(String command) {
        if (command.contains("/") || command.contains("\\")) {
            return isExecutableFile(Path.of(command));
        }
        return locateInPath(command).isPresent();
    }

    /** The first program in the PATH folders for the command name, as the system finds it. */
    public Optional<Path> locateInPath(String command) {
        List<String> fileNames = listFileNames(command);
        return folders.stream()
                .map(Path::of)
                .flatMap(folder -> fileNames.stream().map(folder::resolve))
                .filter(CommandLookup::isExecutableFile)
                .findFirst();
    }

    /** A command that already ends with one of the extensions keeps its name. */
    private List<String> listFileNames(String command) {
        String lowerCaseCommand = command.toLowerCase(Locale.ROOT);
        if (extensions.isEmpty() || extensions.stream().anyMatch(lowerCaseCommand::endsWith)) {
            return List.of(command);
        }
        return extensions.stream().map(extension -> command + extension).toList();
    }

    private static boolean isExecutableFile(Path file) {
        return Files.isRegularFile(file) && Files.isExecutable(file);
    }
}
