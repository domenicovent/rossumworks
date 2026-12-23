package com.meterian.factory.agent;

import com.meterian.factory.process.ProcessGroup;
import com.meterian.factory.process.ProcessGroupLauncher;
import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * One claude process in a ConPTY pseudo-terminal of Windows, with the emulator that reads its screen. The process
 * is in a Job Object, so the close ends it with all its descendants.
 */
final class ConPtySession implements LiveScreen {

    private static final int SCREEN_WIDTH = 200;
    private static final int SCREEN_HEIGHT = 50;

    private final PtyProcess process;
    private final ScreenEmulator emulator;

    private ConPtySession(PtyProcess process, ScreenEmulator emulator) {
        this.process = process;
        this.emulator = emulator;
    }

    /**
     * The default of pty4j is WinPty, so the start asks for ConPTY. The process joins its Job Object while it is
     * suspended.
     *
     * @param command the program and its arguments, with no quotes: pty4j writes the command line of Windows
     */
    static ConPtySession start(int issueNumber, List<String> command, Path worktree,
                               Map<String, String> environment) throws LiveSessionException {
        PtyProcess process;
        try {
            process = (PtyProcess) ProcessGroupLauncher.createForThisSystem().startSuspended(callback ->
                    new PtyProcessBuilder(command.toArray(String[]::new))
                            .setDirectory(worktree.toString())
                            .setEnvironment(environment)
                            .setInitialColumns(SCREEN_WIDTH)
                            .setInitialRows(SCREEN_HEIGHT)
                            .setUseWinConPty(true)
                            .setWindowsSuspendedProcessCallback(callback)
                            .start());
        } catch (IOException | RuntimeException exception) {
            throw new LiveSessionException("The live session cannot start in ConPTY: " + exception.getMessage(),
                    exception);
        }
        ScreenEmulator emulator = new ScreenEmulator(new ConPtyConnector(process), SCREEN_WIDTH, SCREEN_HEIGHT);
        emulator.start("live-screen-issue-" + issueNumber);
        return new ConPtySession(process, emulator);
    }

    boolean isRunning() {
        return process.isAlive();
    }

    /** Also after a normal exit: the end releases the Job Object of the process. */
    void close() {
        ProcessGroup.terminate(process);
    }

    @Override
    public String readText() throws LiveSessionException {
        if (!isRunning()) {
            throw new LiveSessionException(ENDED_MESSAGE);
        }
        return emulator.readScreenText();
    }

    @Override
    public void pressDown() throws LiveSessionException {
        try {
            emulator.pressDown();
        } catch (IOException exception) {
            throw createKeyFailure("Down", exception);
        }
    }

    @Override
    public void pressEnter() throws LiveSessionException {
        try {
            emulator.pressEnter();
        } catch (IOException exception) {
            throw createKeyFailure("Enter", exception);
        }
    }

    /** A process that ended cannot take keys: then the message of an ended session tells the real reason. */
    private LiveSessionException createKeyFailure(String key, IOException exception) {
        if (!isRunning()) {
            return new LiveSessionException(ENDED_MESSAGE, exception);
        }
        return new LiveSessionException("The key " + key + " did not reach the live session: "
                + exception.getMessage(), exception);
    }
}
