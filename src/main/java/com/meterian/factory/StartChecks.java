package com.meterian.factory;

import com.meterian.factory.Main.StartupException;
import com.meterian.factory.build.BuildShell;
import com.meterian.factory.configuration.ProviderName;
import com.meterian.factory.process.ChildEnvironment;
import com.meterian.factory.process.CommandLookup;
import com.meterian.factory.process.OperatingSystem;
import com.meterian.factory.process.ProcessGroupLauncher;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/** The checks that the commands run and create make before they start: the credential, the programs, the token. */
public final class StartChecks {

    private static final String API_KEY_VARIABLE = "ANTHROPIC_API_KEY";
    private static final String TOKEN_VARIABLE = "FACTORY_GITHUB_TOKEN";
    static final String NO_BUILD_SHELL_MESSAGE = "The factory needs the sh of Git for Windows to run the build "
            + "command. Install Git for Windows, or put sh on the PATH.";
    private static final Duration TOKEN_COMMAND_TIMEOUT = Duration.ofSeconds(30);
    private static final System.Logger LOGGER = System.getLogger(StartChecks.class.getName());

    private StartChecks() {
    }

    /** A source of the token that can stop the start, for example a command that does not answer. */
    @FunctionalInterface
    public interface TokenSource {
        Optional<String> read() throws StartupException;
    }

    /** The variable ANTHROPIC_API_KEY must agree with the provider of the configuration. */
    public static void verifyCredential(Map<String, String> environment, ProviderName provider)
            throws StartupException {
        boolean hasApiKey = !environment.getOrDefault(API_KEY_VARIABLE, "").isBlank();
        if (provider == ProviderName.SUBSCRIPTION && hasApiKey) {
            throw new StartupException("Remove ANTHROPIC_API_KEY: the provider is subscription. "
                    + "To use the key, set claude.provider to anthropic-api-key.");
        }
        if (provider == ProviderName.ANTHROPIC_API_KEY && !hasApiKey) {
            throw new StartupException("Set ANTHROPIC_API_KEY: the provider is anthropic-api-key. "
                    + "To use the claude login, remove claude.provider.");
        }
    }

    public static List<String> listRequiredCommands(String claudeCommand) {
        return listRequiredCommands(claudeCommand, OperatingSystem.detect());
    }

    /**
     * The commands that the factory finds on the PATH. On Windows, the live mode uses ConPTY and not tmux, and
     * BuildShell finds the sh of Git for Windows. On Linux and macOS, the program that starts a process group differs.
     */
    public static List<String> listRequiredCommands(String claudeCommand, OperatingSystem operatingSystem) {
        if (operatingSystem == OperatingSystem.WINDOWS) {
            return List.of(claudeCommand, "git");
        }
        String processGroupProgram = new ProcessGroupLauncher(operatingSystem).program();
        return List.of(claudeCommand, "git", processGroupProgram, "kill", "tmux", "jq");
    }

    public static void verifyCommandsOnPath(List<String> commands, CommandLookup lookup) throws StartupException {
        List<String> missing = lookup.findMissing(commands);
        if (!missing.isEmpty()) {
            throw new StartupException("The factory needs these commands on the PATH: " + String.join(", ", missing));
        }
    }

    /** Gives the sh that runs the build command. Call it after verifyCommandsOnPath, which checks git. */
    public static String verifyBuildShell(Map<String, String> environment) throws StartupException {
        return BuildShell.locate(environment).orElseThrow(() -> new StartupException(NO_BUILD_SHELL_MESSAGE));
    }

    public static String readToken(Map<String, String> environment, TokenSource ghToken) throws StartupException {
        String fromEnvironment = environment.getOrDefault(TOKEN_VARIABLE, "");
        if (!fromEnvironment.isBlank()) {
            return fromEnvironment.strip();
        }
        return ghToken.read()
                .filter(token -> !token.isBlank())
                .orElseThrow(() -> new StartupException("Set FACTORY_GITHUB_TOKEN, or log in with gh auth login."));
    }

    public static Optional<String> readTokenFromGh() throws StartupException {
        return readTokenFromCommand(List.of("gh", "auth", "token"), TOKEN_COMMAND_TIMEOUT);
    }

    /**
     * Runs the command and returns its output. A missing command or a failure gives no token. A command that
     * does not end in the timeout stops the start.
     */
    static Optional<String> readTokenFromCommand(List<String> command, Duration timeout) throws StartupException {
        Path outputFile = null;
        try {
            outputFile = Files.createTempFile("factory-token", ".out");
            ProcessBuilder builder = new ProcessBuilder(command)
                    .redirectOutput(outputFile.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD);
            ChildEnvironment.removeAnthropicCredentials(builder.environment());
            Process process = builder.start();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new StartupException("The command " + String.join(" ", command) + " did not answer in "
                        + describeSeconds(timeout) + " seconds. Set FACTORY_GITHUB_TOKEN.");
            }
            String output = Files.readString(outputFile, StandardCharsets.UTF_8).strip();
            return process.exitValue() == 0 ? Optional.of(output) : Optional.empty();
        } catch (IOException exception) {
            return Optional.empty();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            deleteQuietly(outputFile);
        }
    }

    private static String describeSeconds(Duration duration) {
        long millis = duration.toMillis();
        return millis % 1000 == 0 ? Long.toString(millis / 1000) : Double.toString(millis / 1000.0);
    }

    /** The file can hold the token, so it must not stay on the disk. */
    private static void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException exception) {
            LOGGER.log(System.Logger.Level.WARNING, "Cannot delete the temporary file {0}", file);
        }
    }
}
