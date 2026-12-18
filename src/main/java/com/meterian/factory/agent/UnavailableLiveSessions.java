package com.meterian.factory.agent;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * The live sessions of API key mode and of Windows: no session opens, so an issue that needs the owner waits on
 * GitHub. The message tells the reason.
 */
public final class UnavailableLiveSessions implements LiveSessions {

    private static final String API_KEY_MESSAGE =
            "The live mode is not available with the provider anthropic-api-key. Answer on GitHub.";
    private static final String WINDOWS_MESSAGE = "The live mode is not available on Windows yet. Answer on GitHub.";

    private final String unavailableMessage;

    private UnavailableLiveSessions(String unavailableMessage) {
        this.unavailableMessage = unavailableMessage;
    }

    public static UnavailableLiveSessions createForApiKey() {
        return new UnavailableLiveSessions(API_KEY_MESSAGE);
    }

    public static UnavailableLiveSessions createForWindows() {
        return new UnavailableLiveSessions(WINDOWS_MESSAGE);
    }

    @Override
    public String open(int issueNumber, UUID sessionId, Path worktree, List<String> allowedTools)
            throws LiveSessionException {
        throw new LiveSessionException(unavailableMessage);
    }

    @Override
    public boolean isOpen(int issueNumber) {
        return false;
    }

    @Override
    public void close(int issueNumber) {
    }

    @Override
    public boolean isContinueRequested(int issueNumber) {
        return false;
    }

    @Override
    public void openTerminal(int issueNumber) throws LiveSessionException {
        throw new LiveSessionException(unavailableMessage);
    }

    @Override
    public void clearContinueRequest(int issueNumber) {
    }

    @Override
    public void requestContinue(int issueNumber) {
    }
}
