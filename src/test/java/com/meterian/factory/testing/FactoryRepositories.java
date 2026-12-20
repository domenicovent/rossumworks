package com.meterian.factory.testing;

import static com.meterian.factory.testing.TemporaryRepository.createBare;
import static com.meterian.factory.testing.TemporaryRepository.createClone;
import static com.meterian.factory.testing.TemporaryRepository.run;

import com.meterian.factory.file.FolderRemoval;
import com.meterian.factory.git.Gatekeeper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * The repositories of a test of the worker: origin, the clone of the worker, the repository "github", and the
 * gatekeeper that forwards to "github". A git process starts slowly on Windows, so git creates the repositories only
 * once, in a template directory. Each test gets a copy of the template directory.
 */
public final class FactoryRepositories {

    private static final String GIT_CONFIG_FILE = "config";
    private static final Map<String, Path> TEMPLATES_BY_GITHUB_URL = new ConcurrentHashMap<>();

    private final Path directory;

    private FactoryRepositories(Path directory) {
        this.directory = directory;
    }

    /** Copies the repositories into the directory. The gatekeeper forwards the GitHub URL to "github". */
    public static FactoryRepositories createIn(Path directory, String githubUrl) {
        Path template = TEMPLATES_BY_GITHUB_URL.computeIfAbsent(githubUrl, FactoryRepositories::createTemplate);
        copyDirectory(template, directory);
        FactoryRepositories repositories = new FactoryRepositories(directory);
        for (Path configFile : repositories.listConfigFilesWithAbsolutePaths()) {
            replaceTemplateDirectory(configFile, template, directory);
        }
        return repositories;
    }

    public Path origin() {
        return directory.resolve("origin.git");
    }

    /** The clone in the work directory. Its branch main has one commit, also on origin. */
    public Path workerClone() {
        return directory.resolve("work").resolve("repository");
    }

    public Path githubRepository() {
        return directory.resolve("github.git");
    }

    public Path gatekeeper() {
        return directory.resolve("gatekeeper.git");
    }

    private static Path createTemplate(String githubUrl) {
        try {
            Path template = Files.createTempDirectory("factory-repositories");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteQuietly(template)));
            createRepositories(new FactoryRepositories(template), githubUrl);
            return template;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void createRepositories(FactoryRepositories repositories, String githubUrl) {
        createBare(repositories.origin());
        createClone(repositories.origin(), repositories.workerClone());
        createBare(repositories.githubRepository());
        Gatekeeper.ensure(repositories.gatekeeper(), githubUrl);
        // The gatekeeper forwards to the local "github" repository, not to the network.
        run(repositories.gatekeeper(), "config", "url." + repositories.githubRepository() + ".insteadOf", githubUrl);
    }

    /** The URL of origin, the hooks of the gatekeeper and its forward to "github" are absolute paths. */
    private List<Path> listConfigFilesWithAbsolutePaths() {
        return List.of(workerClone().resolve(".git").resolve(GIT_CONFIG_FILE), gatekeeper().resolve(GIT_CONFIG_FILE));
    }

    /** The copy keeps the attributes, for example the executable hooks of the gatekeeper. */
    private static void copyDirectory(Path source, Path target) {
        try (Stream<Path> paths = Files.walk(source)) {
            for (Path sourcePath : paths.toList()) {
                Path targetPath = target.resolve(source.relativize(sourcePath).toString());
                if (Files.isDirectory(sourcePath)) {
                    Files.createDirectories(targetPath);
                } else {
                    Files.copy(sourcePath, targetPath, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** A path of the template that stays in the copy makes the test use the template, so the copy fails then. */
    private static void replaceTemplateDirectory(Path configFile, Path template, Path directory) {
        try {
            String configuration = Files.readString(configFile)
                    .replace(escapeForGitConfig(template), escapeForGitConfig(directory));
            if (configuration.contains(template.getFileName().toString())) {
                throw new IllegalStateException("The file " + configFile + " still names the template " + template);
            }
            Files.writeString(configFile, configuration);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** Git writes each backslash of a value as two backslashes. */
    private static String escapeForGitConfig(Path directory) {
        return directory.toString().replace("\\", "\\\\");
    }

    private static void deleteQuietly(Path template) {
        try {
            FolderRemoval.deleteRecursively(template);
        } catch (IOException ignored) {
            // The template is in the temporary directory of the system.
        }
    }
}
