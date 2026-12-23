package com.meterian.factory.agent;

import com.meterian.factory.configuration.ClaudeSettings;
import com.meterian.factory.process.ChildEnvironment;
import com.meterian.factory.process.EnvironmentVariableName;
import com.meterian.factory.process.OperatingSystem;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ClaudeCommand {

    private static final Set<String> REMOVED_NAMES = Set.of("GH_TOKEN", "GITHUB_TOKEN", "FACTORY_GITHUB_TOKEN");

    /**
     * The variables that a parent Claude Code session gives to the worker. With them, each session of the worker
     * thinks that it is a child of that parent session. A fixed list, so that other CLAUDE_CODE_ variables stay.
     */
    public static final Set<String> PARENT_SESSION_NAMES = Set.of(
            "CLAUDECODE",
            "CLAUDE_CODE_CHILD_NOTES_DIR",
            "CLAUDE_CODE_CHILD_SESSION",
            "CLAUDE_CODE_ENTRYPOINT",
            "CLAUDE_CODE_EXECPATH",
            "CLAUDE_CODE_MESSAGING_SOCKET",
            "CLAUDE_CODE_MESSAGING_TOKEN",
            "CLAUDE_CODE_SESSION_ATTENDED",
            "CLAUDE_CODE_SESSION_ID",
            "CLAUDE_EFFORT",
            "CLAUDE_PID");

    /** The rule for each text that an agent writes to a human: a question, a description, or a conversation. */
    public static final String HUMAN_LANGUAGE_RULE = "When you write to a human, write in Simplified Technical "
            + "English (ASD-STE100): short sentences, active voice, simple tenses, and one word for one thing.";

    private ClaudeCommand() {
    }

    /** The prompt is not an argument: the runner writes it to the standard input, after the tool lists. */
    public static List<String> arguments(ClaudeSettings settings, PhaseRequest request) {
        return arguments(settings, request, List.of());
    }

    /** @param providerArguments the arguments of the provider; they come before the tool lists */
    public static List<String> arguments(ClaudeSettings settings, PhaseRequest request,
                                         List<String> providerArguments) {
        List<String> arguments = new ArrayList<>();
        arguments.add(settings.command());
        arguments.add("-p");
        arguments.add(request.newSession() ? "--session-id" : "--resume");
        arguments.add(request.sessionId().toString());
        arguments.addAll(List.of("--output-format", "stream-json", "--verbose"));
        arguments.addAll(List.of("--permission-mode", "acceptEdits"));
        arguments.addAll(humanLanguageArguments());
        arguments.addAll(providerArguments);
        arguments.add("--allowedTools");
        arguments.addAll(request.allowedTools());
        arguments.add("--disallowedTools");
        arguments.addAll(settings.disallowedTools());
        return arguments;
    }

    /**
     * The arguments of a live session, after the program: the same session of the agent, with Remote Control, and
     * the live files of the issue. The tool lists come last, because they take every later word.
     *
     * @param settingsFile the settings file of the issue, with the continue hook
     * @param pluginDirectory the live plugin, with the command /factory:continue
     * @param allowedTools the allowed tools of the definition of the issue
     */
    public static List<String> createLiveArguments(ClaudeSettings settings, int issueNumber, UUID sessionId,
                                             Path settingsFile, Path pluginDirectory, List<String> allowedTools) {
        List<String> arguments = new ArrayList<>();
        arguments.addAll(List.of("--resume", sessionId.toString()));
        arguments.addAll(List.of("--remote-control", "Fix #" + issueNumber));
        arguments.addAll(List.of("--settings", settingsFile.toString()));
        arguments.addAll(List.of("--plugin-dir", pluginDirectory.toString()));
        arguments.addAll(humanLanguageArguments());
        arguments.add("--allowedTools");
        arguments.addAll(allowedTools);
        arguments.add("--disallowedTools");
        arguments.addAll(settings.disallowedTools());
        return arguments;
    }

    /** The arguments that give the agent the language rule. They come before the tool lists, which take every later word. */
    public static List<String> humanLanguageArguments() {
        return List.of("--append-system-prompt", HUMAN_LANGUAGE_RULE);
    }

    public static Map<String, String> environment(Map<String, String> parent) {
        return environment(parent, OperatingSystem.detect());
    }

    static Map<String, String> environment(Map<String, String> parent, OperatingSystem operatingSystem) {
        Map<String, String> environment = new LinkedHashMap<>(parent);
        environment.keySet().removeIf(name -> isRemoved(name, operatingSystem));
        return environment;
    }

    private static boolean isRemoved(String name, OperatingSystem operatingSystem) {
        String comparableName = EnvironmentVariableName.toComparableForm(name, operatingSystem);
        return REMOVED_NAMES.contains(comparableName) || PARENT_SESSION_NAMES.contains(comparableName)
                || ChildEnvironment.hasCredentialPrefix(name, operatingSystem);
    }
}
