package com.meterian.factory.agent;

import com.meterian.factory.configuration.ClaudeSettings;
import com.meterian.factory.process.CommandLookup;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Opens the session of the agent in charge on Windows, in a ConPTY pseudo-terminal, with Remote Control. The worker
 * answers the trust prompt on the screen and reads the Remote Control link there, as with tmux. The live process is
 * a child of the worker: a session is open while the worker holds its process. Remote Control is the only way in,
 * so no terminal window opens.
 */
public final class ConPtyLiveSessions implements LiveSessions {

    /** The system property of pty4j for the parent folder of its native files. */
    static final String NATIVE_FOLDER_PROPERTY = "pty4j.tmpdir";

    private static final String NO_TERMINAL_MESSAGE =
            "On Windows, the live conversation opens only through Remote Control. Use the button Browser.";

    private final ClaudeSettings settings;
    private final LiveFiles liveFiles;
    private final Map<String, String> parentEnvironment;
    private final RemoteControlLinkWaiter linkWaiter;
    private final Map<Integer, ConPtySession> sessions = new ConcurrentHashMap<>();

    /**
     * @param nativeFolder the folder where pty4j copies its native files from the jar. A fixed folder keeps one copy
     *                     only, so a stopped worker leaves no new folder at each start.
     */
    public ConPtyLiveSessions(ClaudeSettings settings, LiveFiles liveFiles, Map<String, String> parentEnvironment,
            Duration openTimeout, Path nativeFolder) {
        this.settings = settings;
        this.liveFiles = liveFiles;
        this.parentEnvironment = Map.copyOf(parentEnvironment);
        this.linkWaiter = new RemoteControlLinkWaiter(openTimeout);
        useNativeFolder(nativeFolder);
    }

    /**
     * On any failure after the start, the worker closes the session: the record never knows of a session that is
     * left.
     */
    @Override
    public String open(int issueNumber, UUID sessionId, Path worktree, List<String> allowedTools)
            throws LiveSessionException {
        clearContinueRequest(issueNumber);
        close(issueNumber);
        Path settingsFile = liveFiles.writeSettingsFile(issueNumber);
        Map<String, String> environment = ClaudeCommand.environment(parentEnvironment);
        List<String> command = createCommand(issueNumber, sessionId, settingsFile, allowedTools, environment);
        ConPtySession session = ConPtySession.start(issueNumber, command, ClaudeSessionFile.toCanonicalForm(worktree),
                environment);
        sessions.put(issueNumber, session);
        try {
            return linkWaiter.waitForTheLink(session);
        } catch (LiveSessionException | RuntimeException exception) {
            close(issueNumber);
            throw exception;
        }
    }

    @Override
    public boolean isOpen(int issueNumber) {
        ConPtySession session = sessions.get(issueNumber);
        return session != null && session.isRunning();
    }

    /** A close of a session that does not exist is not an error. */
    @Override
    public void close(int issueNumber) {
        ConPtySession session = sessions.remove(issueNumber);
        if (session != null) {
            session.close();
        }
    }

    @Override
    public boolean isContinueRequested(int issueNumber) {
        return liveFiles.isContinueRequested(issueNumber);
    }

    @Override
    public void openTerminal(int issueNumber) throws LiveSessionException {
        throw new LiveSessionException(NO_TERMINAL_MESSAGE);
    }

    @Override
    public void clearContinueRequest(int issueNumber) {
        liveFiles.clearContinueRequest(issueNumber);
    }

    @Override
    public void requestContinue(int issueNumber) {
        liveFiles.requestContinue(issueNumber);
    }

    /** Without --no-chrome, Claude asks about the Chrome extension, and the conversation does not open. */
    private List<String> createCommand(int issueNumber, UUID sessionId, Path settingsFile, List<String> allowedTools,
                                       Map<String, String> environment) {
        List<String> command = new ArrayList<>();
        command.add(locateProgram(environment));
        command.add("--no-chrome");
        command.addAll(ClaudeCommand.createLiveArguments(settings, issueNumber, sessionId, settingsFile,
                liveFiles.pluginDirectory(), allowedTools));
        return command;
    }

    /** ConPTY finds only a program with the extension .exe, so a name such as claude gets its full path here. */
    private String locateProgram(Map<String, String> environment) {
        String program = settings.command();
        if (program.contains("/") || program.contains("\\")) {
            return program;
        }
        return CommandLookup.createFromEnvironment(environment).locateInPath(program)
                .map(Path::toString)
                .orElse(program);
    }

    /** pty4j reads the property at its first start. It needs a folder that exists. */
    private static void useNativeFolder(Path nativeFolder) {
        try {
            Files.createDirectories(nativeFolder);
        } catch (IOException exception) {
            throw new UncheckedIOException("The folder " + nativeFolder + " for pty4j cannot be created.", exception);
        }
        System.setProperty(NATIVE_FOLDER_PROPERTY, nativeFolder.toAbsolutePath().toString());
    }
}
