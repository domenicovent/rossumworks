package com.meterian.factory.agent;

import com.meterian.factory.configuration.ClaudeSettings;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Opens the session of the agent in charge in tmux, with Remote Control, on the tmux server of the factory.
 * The worker answers the trust prompt on the tmux screen and reads the Remote Control link there.
 */
public final class TmuxLiveSessions implements LiveSessions {

    private static final String TERMINAL_VARIABLE = "TERM";
    private static final String TERMINAL_TYPE = "tmux-256color";
    private static final String SCREEN_WIDTH = "200";
    private static final String SCREEN_HEIGHT = "50";

    private final ClaudeSettings settings;
    private final LiveFiles liveFiles;
    private final Map<String, String> parentEnvironment;
    private final RemoteControlLinkWaiter linkWaiter;
    private final TmuxCommand tmux;
    private final TerminalWindow terminalWindow;

    public TmuxLiveSessions(ClaudeSettings settings, LiveFiles liveFiles, Map<String, String> parentEnvironment,
            Duration openTimeout, List<String> terminalCommand) {
        this(settings, liveFiles, parentEnvironment, openTimeout, new TmuxCommand(),
                new TerminalWindow(terminalCommand, TmuxCommand.FACTORY_SERVER, parentEnvironment));
    }

    /** Uses the private tmux server with this socket name, for the tests. */
    TmuxLiveSessions(ClaudeSettings settings, LiveFiles liveFiles, Map<String, String> parentEnvironment,
            Duration openTimeout, String socketName) {
        this(settings, liveFiles, parentEnvironment, openTimeout, new TmuxCommand(socketName),
                new TerminalWindow(List.of("false"), socketName, parentEnvironment));
    }

    TmuxLiveSessions(ClaudeSettings settings, LiveFiles liveFiles, Map<String, String> parentEnvironment,
            Duration openTimeout, TmuxCommand tmux, TerminalWindow terminalWindow) {
        this.settings = settings;
        this.liveFiles = liveFiles;
        this.parentEnvironment = Map.copyOf(parentEnvironment);
        this.linkWaiter = new RemoteControlLinkWaiter(openTimeout);
        this.tmux = tmux;
        this.terminalWindow = terminalWindow;
    }

    /**
     * On any failure after the start, the worker closes the session: the record never knows of a session that is
     * left.
     */
    @Override
    public String open(int issueNumber, UUID sessionId, Path worktree, List<String> allowedTools)
            throws LiveSessionException {
        clearContinueRequest(issueNumber);
        killSession(issueNumber);
        Path settingsFile = liveFiles.writeSettingsFile(issueNumber);
        Path launchScript = liveFiles.writeLaunchScript(issueNumber,
                createLaunchScript(issueNumber, sessionId, settingsFile, allowedTools));
        try {
            startSession(issueNumber, worktree, launchScript);
            return linkWaiter.waitForTheLink(new TmuxScreen(issueNumber));
        } catch (LiveSessionException | RuntimeException exception) {
            killSessionAfterAFailure(issueNumber, exception);
            throw exception;
        }
    }

    @Override
    public boolean isOpen(int issueNumber) {
        try {
            return hasSession(issueNumber);
        } catch (LiveSessionException exception) {
            throw new IllegalStateException(exception.getMessage(), exception);
        }
    }

    @Override
    public void close(int issueNumber) {
        try {
            killSession(issueNumber);
        } catch (LiveSessionException exception) {
            throw new IllegalStateException(exception.getMessage(), exception);
        }
    }

    @Override
    public void openTerminal(int issueNumber) throws LiveSessionException {
        if (!hasSession(issueNumber)) {
            throw new LiveSessionException("The live session of the issue #" + issueNumber + " is not open.");
        }
        terminalWindow.open(sessionName(issueNumber));
    }

    @Override
    public boolean isContinueRequested(int issueNumber) {
        return liveFiles.isContinueRequested(issueNumber);
    }

    @Override
    public void clearContinueRequest(int issueNumber) {
        liveFiles.clearContinueRequest(issueNumber);
    }

    @Override
    public void requestContinue(int issueNumber) {
        liveFiles.requestContinue(issueNumber);
    }

    /** The argument form runs bash directly: the shell of the user and the length limit of tmux do not apply. */
    private void startSession(int issueNumber, Path worktree, Path launchScript) throws LiveSessionException {
        tmux.run("new-session", "-d", "-s", sessionName(issueNumber), "-x", SCREEN_WIDTH, "-y", SCREEN_HEIGHT,
                "-c", worktree.toString(), "--", "/bin/bash", launchScript.toString());
        turnOffRemainOnExit(issueNumber);
        turnOnTheMouse(issueNumber);
    }

    /** A configuration with remain-on-exit on must not keep a session that ended. */
    private void turnOffRemainOnExit(int issueNumber) throws LiveSessionException {
        setSessionOption(issueNumber, "remain-on-exit", "off");
    }

    /** Without the mouse, the wheel does not scroll the history of the terminal. */
    private void turnOnTheMouse(int issueNumber) throws LiveSessionException {
        setSessionOption(issueNumber, "mouse", "on");
    }

    private void setSessionOption(int issueNumber, String option, String value) throws LiveSessionException {
        try {
            tmux.run("set-option", "-t", windowTarget(issueNumber), option, value);
        } catch (LiveSessionException exception) {
            if (hasSession(issueNumber)) {
                throw exception;
            }
            throw new LiveSessionException(LiveScreen.ENDED_MESSAGE);
        }
    }

    /** The interrupt flag makes every tmux command fail at once, so the kill runs without it. */
    private void killSessionAfterAFailure(int issueNumber, Exception failure) {
        boolean interrupted = Thread.interrupted();
        try {
            killSession(issueNumber);
        } catch (LiveSessionException | RuntimeException killFailure) {
            failure.addSuppressed(killFailure);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private boolean hasSession(int issueNumber) throws LiveSessionException {
        return tmux.succeeds("has-session", "-t", sessionTarget(issueNumber));
    }

    /** A kill of a session that does not exist is not an error. */
    private void killSession(int issueNumber) throws LiveSessionException {
        try {
            tmux.run("kill-session", "-t", sessionTarget(issueNumber));
        } catch (LiveSessionException exception) {
            if (hasSession(issueNumber)) {
                throw exception;
            }
        }
    }

    private String createLaunchScript(int issueNumber, UUID sessionId, Path settingsFile,
                                      List<String> allowedTools) {
        List<String> words = new ArrayList<>();
        words.addAll(List.of("exec", "env", "-i"));
        words.addAll(createEnvironmentAssignments());
        words.add(settings.command());
        words.addAll(ClaudeCommand.createLiveArguments(settings, issueNumber, sessionId, settingsFile,
                liveFiles.pluginDirectory(), allowedTools));
        return "#!/bin/bash\n" + ShellQuoting.join(words) + "\n";
    }

    /** The same filter as a phase: no credential variable and no variable of a parent session reach the live session. */
    private List<String> createEnvironmentAssignments() {
        List<String> assignments = new ArrayList<>();
        ClaudeCommand.environment(parentEnvironment).forEach((name, value) -> {
            if (!name.equals(TERMINAL_VARIABLE)) {
                assignments.add(name + "=" + value);
            }
        });
        assignments.add(TERMINAL_VARIABLE + "=" + TERMINAL_TYPE);
        return assignments;
    }

    private static String sessionName(int issueNumber) {
        return "factory-issue-" + issueNumber;
    }

    /** The "=" asks tmux for the exact name: without it, "factory-issue-1" also finds "factory-issue-12". */
    private static String sessionTarget(int issueNumber) {
        return "=" + sessionName(issueNumber);
    }

    private static String windowTarget(int issueNumber) {
        return sessionTarget(issueNumber) + ":";
    }

    /** The screen of the tmux session of one issue: capture-pane reads it, and send-keys presses the keys. */
    private final class TmuxScreen implements LiveScreen {

        private final int issueNumber;

        private TmuxScreen(int issueNumber) {
            this.issueNumber = issueNumber;
        }

        @Override
        public String readText() throws LiveSessionException {
            Optional<String> screen = Optional.empty();
            if (hasSession(issueNumber)) {
                screen = captureScreenOfAnOpenSession();
            }
            return screen.orElseThrow(() -> new LiveSessionException(ENDED_MESSAGE));
        }

        @Override
        public void pressDown() throws LiveSessionException {
            tmux.run("send-keys", "-t", windowTarget(issueNumber), "Down");
        }

        @Override
        public void pressEnter() throws LiveSessionException {
            tmux.run("send-keys", "-t", windowTarget(issueNumber), "Enter");
        }

        /** The session can end between the check and the capture: then the screen is empty. */
        private Optional<String> captureScreenOfAnOpenSession() throws LiveSessionException {
            try {
                return Optional.of(tmux.run("capture-pane", "-p", "-J", "-t", windowTarget(issueNumber)));
            } catch (LiveSessionException exception) {
                if (hasSession(issueNumber)) {
                    throw exception;
                }
                return Optional.empty();
            }
        }
    }
}
