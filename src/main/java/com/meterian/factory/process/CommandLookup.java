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
        String path = EnvironmentVariableName.readValue(environment, PATH_VARIABLE, operatingSystem).orElse("");
        List<String> folders = splitList(path, File.pathSeparator);
        if (operatingSystem != OperatingSystem.WINDOWS) {
            return new CommandLookup(folders, List.of());
        }
        String extensions = EnvironmentVariableName.readValue(environment, EXTENSIONS_VARIABLE, operatingSystem)
                .orElse(DEFAULT_WINDOWS_EXTENSIONS);
        return new CommandLookup(folders, splitList(extensions.toLowerCase(Locale.ROOT), EXTENSIONS_SEPARATOR));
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
