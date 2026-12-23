package com.meterian.factory.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.meterian.factory.configuration.ClaudeSettings;
import com.meterian.factory.testing.ShellPaths;
import com.meterian.factory.testing.TestTools;
import com.meterian.factory.testing.WindowsCommandFiles;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The live sessions of Windows, through the LiveSessions interface, with a fake claude in ConPTY. */
@EnabledOnOs(OS.WINDOWS)
class ConPtyLiveSessionsTest {

    private static final int ISSUE_NUMBER = 7;
    private static final Duration SUCCESS_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration FAILURE_TIMEOUT = Duration.ofSeconds(5);
    private static final String FAKE_LINK = "https://claude.ai/code/session_FAKE123";

    /** pty4j keeps its native files open while the JVM runs, so the folder cannot be a temporary folder of a test. */
    private static final Path NATIVE_FOLDER = Path.of("target", "pty4j-natives").toAbsolutePath();

    @TempDir
    Path directory;

    private LiveFiles liveFiles;
    private Path worktree;
    private LiveSessions sessions;

    @BeforeEach
    void createTheLiveFiles() throws IOException {
        liveFiles = new LiveFiles(directory.resolve("live"));
        liveFiles.install();
        worktree = Files.createDirectories(directory.resolve("worktree"));
    }

    /** The fake claude waits 60 seconds after the link: the close ends it, so the temporary folder can go. */
    @AfterEach
    void closeTheSession() {
        if (sessions != null) {
            sessions.close(ISSUE_NUMBER);
        }
    }

    @Test
    void openAnswersTheTrustPromptAndReturnsTheLink() throws Exception {
        sessions = sessionsFor(Map.of(), System.getenv(), SUCCESS_TIMEOUT);

        String link = sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS);

        assertThat(link).isEqualTo(FAKE_LINK);
        assertThat(directory.resolve("answer.txt")).exists();
        assertThat(sessions.isOpen(ISSUE_NUMBER)).isTrue();
    }

    @Test
    void openResumesTheSameSessionWithTheFactoryFiles() throws Exception {
        UUID sessionId = UUID.randomUUID();
        sessions = sessionsFor(Map.of(), System.getenv(), SUCCESS_TIMEOUT);

        sessions.open(ISSUE_NUMBER, sessionId, worktree, TestTools.ALLOWED_TOOLS);

        List<String> arguments = Files.readAllLines(directory.resolve("arguments.txt"));
        assertThat(arguments).containsSubsequence("--resume", sessionId.toString());
        assertThat(arguments).containsSubsequence("--remote-control", "Fix #7");
        assertThat(arguments).contains("--no-chrome");
        assertThat(arguments).containsSubsequence("--settings",
                directory.resolve("live/issue-7.settings.json").toString());
        assertThat(arguments).containsSubsequence("--plugin-dir", liveFiles.pluginDirectory().toString());
        assertThat(arguments).containsSubsequence("--allowedTools", "Read", "Edit");
        assertThat(arguments).containsSubsequence("--disallowedTools", "Bash(git push*)");
        assertThat(arguments).containsSubsequence("--append-system-prompt", ClaudeCommand.HUMAN_LANGUAGE_RULE);
    }

    @Test
    void openStartsTheSessionInTheCanonicalWorktree() throws Exception {
        sessions = sessionsFor(Map.of(), System.getenv(), SUCCESS_TIMEOUT);

        sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS);

        assertThat(Files.readString(directory.resolve("directory.txt")).strip())
                .isEqualToIgnoringCase(ShellPaths.toForwardSlashes(worktree.toRealPath()));
    }

    @Test
    void theSessionGetsNoGitHubTokenAndNoAnthropicCredential() throws Exception {
        Map<String, String> parentEnvironment = new HashMap<>(System.getenv());
        parentEnvironment.put("ANTHROPIC_API_KEY", "a");
        parentEnvironment.put("anthropic_auth_token", "b");
        parentEnvironment.put("GH_TOKEN", "c");
        parentEnvironment.put("github_token", "d");
        sessions = sessionsFor(Map.of(), parentEnvironment, SUCCESS_TIMEOUT);

        sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS);

        assertThat(Files.readAllLines(directory.resolve("environment.txt")))
                .anyMatch(line -> line.startsWith("PATH="))
                .noneMatch(line -> line.toUpperCase().startsWith("ANTHROPIC_"))
                .noneMatch(line -> line.toUpperCase().startsWith("GH_TOKEN="))
                .noneMatch(line -> line.toUpperCase().startsWith("GITHUB_TOKEN="));
    }

    @Test
    void closeEndsTheSession() throws Exception {
        sessions = sessionsFor(Map.of(), System.getenv(), SUCCESS_TIMEOUT);
        sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS);

        sessions.close(ISSUE_NUMBER);

        assertThat(sessions.isOpen(ISSUE_NUMBER)).isFalse();
        sessions.close(ISSUE_NUMBER);
        sessions.close(8);
    }

    @Test
    void isOpenDoesNotMatchTheSessionOfAnotherIssue() throws Exception {
        sessions = sessionsFor(Map.of(), System.getenv(), SUCCESS_TIMEOUT);
        sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS);

        assertThat(sessions.isOpen(8)).isFalse();
        assertThat(sessions.isOpen(ISSUE_NUMBER)).isTrue();
    }

    @Test
    void openFailsAndClosesWhenNoLinkAppears() throws Exception {
        sessions = sessionsFor(Map.of("FAKE_CLAUDE_LIVE_NO_LINK", "1"), System.getenv(), FAILURE_TIMEOUT);

        assertThatThrownBy(() -> sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS))
                .isInstanceOf(LiveSessionException.class)
                .hasMessage("The live session did not show a Remote Control link in 5 seconds.");

        assertThat(sessions.isOpen(ISSUE_NUMBER)).isFalse();
    }

    @Test
    void openFailsWhenTheSessionEndsBeforeTheLink() throws Exception {
        sessions = sessionsFor(Map.of("FAKE_CLAUDE_LIVE_EXIT", "1"), System.getenv(), SUCCESS_TIMEOUT);

        assertThatThrownBy(() -> sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS))
                .isInstanceOf(LiveSessionException.class)
                .hasMessage("The live session ended before it showed a link.");

        assertThat(sessions.isOpen(ISSUE_NUMBER)).isFalse();
    }

    @Test
    void openClearsAnOldContinueRequest() throws Exception {
        Files.writeString(liveFiles.continueMarker(ISSUE_NUMBER), "old");
        sessions = sessionsFor(Map.of(), System.getenv(), SUCCESS_TIMEOUT);

        sessions.open(ISSUE_NUMBER, UUID.randomUUID(), worktree, TestTools.ALLOWED_TOOLS);

        assertThat(sessions.isContinueRequested(ISSUE_NUMBER)).isFalse();
    }

    @Test
    void openTerminalRefusesBecauseRemoteControlIsTheOnlyWayIn() throws Exception {
        sessions = sessionsFor(Map.of(), System.getenv(), SUCCESS_TIMEOUT);

        assertThatThrownBy(() -> sessions.openTerminal(ISSUE_NUMBER))
                .isInstanceOf(LiveSessionException.class)
                .hasMessage("On Windows, the live conversation opens only through Remote Control."
                        + " Use the button Browser.");
    }

    private ConPtyLiveSessions sessionsFor(Map<String, String> options, Map<String, String> parentEnvironment,
            Duration openTimeout) throws IOException, URISyntaxException {
        return new ConPtyLiveSessions(settingsFor(options), liveFiles, parentEnvironment, openTimeout, NATIVE_FOLDER);
    }

    /** Windows cannot start an sh script, so a command file gives the wrapper script to the sh of Git for Windows. */
    private ClaudeSettings settingsFor(Map<String, String> options) throws IOException, URISyntaxException {
        Path fakeClaudeScript = Path.of(getClass().getResource("/fake-claude-live.sh").toURI());
        Path wrapper = directory.resolve("claude-wrapper.sh");
        StringBuilder script = new StringBuilder("#!/bin/sh\n");
        Map<String, String> variables = new TreeMap<>(options);
        variables.put("FAKE_CLAUDE_ARGUMENTS", ShellPaths.toForwardSlashes(directory.resolve("arguments.txt")));
        variables.put("FAKE_CLAUDE_ENVIRONMENT", ShellPaths.toForwardSlashes(directory.resolve("environment.txt")));
        variables.put("FAKE_CLAUDE_DIRECTORY", ShellPaths.toForwardSlashes(directory.resolve("directory.txt")));
        variables.put("FAKE_CLAUDE_ANSWER", ShellPaths.toForwardSlashes(directory.resolve("answer.txt")));
        variables.forEach((name, value) -> script.append("export ").append(name).append("='").append(value)
                .append("'\n"));
        script.append("exec bash '").append(ShellPaths.toForwardSlashes(fakeClaudeScript)).append("' \"$@\"\n");
        Files.writeString(wrapper, script);
        Path commandFile = WindowsCommandFiles.write(directory.resolve("claude.cmd"), wrapper);
        return new ClaudeSettings(commandFile.toString(), ClaudeSettings.DEFAULT_DISALLOWED_TOOLS);
    }
}
