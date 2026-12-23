package com.meterian.factory.agent;

import com.jediterm.core.input.KeyEvent;
import com.jediterm.terminal.TerminalOutputStream;
import com.jediterm.terminal.TtyBasedArrayDataStream;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.emulator.JediEmulator;
import com.jediterm.terminal.model.JediTerminal;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.TerminalTextBuffer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Turns the raw VT output of ConPTY into screen text with the core of jediterm, as tmux capture-pane does. The
 * answers of the terminal, for example to a query of the cursor position, go back to the process.
 */
final class ScreenEmulator {

    private static final System.Logger LOGGER = System.getLogger(ScreenEmulator.class.getName());
    private static final byte[] ENTER_KEY = "\r".getBytes(StandardCharsets.US_ASCII);

    private final TtyConnector connector;
    private final TerminalTextBuffer textBuffer;
    private final JediTerminal terminal;
    private final JediEmulator emulator;

    ScreenEmulator(TtyConnector connector, int columns, int rows) {
        this.connector = connector;
        StyleState styleState = new StyleState();
        this.textBuffer = new TerminalTextBuffer(columns, rows, styleState);
        this.terminal = new JediTerminal(new HeadlessDisplay(), textBuffer, styleState);
        this.terminal.setTerminalOutput(new ConnectorOutput());
        this.emulator = new JediEmulator(new TtyBasedArrayDataStream(connector), terminal);
    }

    /** The emulator thread reads the output of the process until the output ends. */
    void start(String threadName) {
        Thread thread = new Thread(this::emulateUntilTheEnd, threadName);
        thread.setDaemon(true);
        thread.start();
    }

    /** The emulator thread changes the buffer, so the read holds the lock of the buffer. */
    String readScreenText() {
        textBuffer.lock();
        try {
            return textBuffer.getScreenLines();
        } finally {
            textBuffer.unlock();
        }
    }

    /** The terminal gives the code of the current cursor mode, as tmux send-keys does. */
    void pressDown() throws IOException {
        send(terminal.getCodeForKey(KeyEvent.VK_DOWN, 0));
    }

    void pressEnter() throws IOException {
        send(ENTER_KEY);
    }

    /** A process that ends closes its output, and the read then fails or ends. Both are the normal end. */
    private void emulateUntilTheEnd() {
        try {
            while (emulator.hasNext()) {
                emulator.next();
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.log(System.Logger.Level.DEBUG, "The screen emulator stops: {0}", exception.toString());
        }
    }

    /** The emulator thread sends the answers of the terminal, and the worker sends the keys: one lock for both. */
    private synchronized void send(byte[] bytes) throws IOException {
        connector.write(bytes);
    }

    /** The answers of the terminal. A process that ended cannot read them, so a failure only goes to the log. */
    private final class ConnectorOutput implements TerminalOutputStream {

        @Override
        public void sendBytes(byte[] response, boolean userInput) {
            sendAnswer(response);
        }

        @Override
        public void sendString(String text, boolean userInput) {
            sendAnswer(text.getBytes(StandardCharsets.UTF_8));
        }

        private void sendAnswer(byte[] answer) {
            try {
                send(answer);
            } catch (IOException exception) {
                LOGGER.log(System.Logger.Level.DEBUG, "The answer of the terminal is lost: {0}",
                        exception.getMessage());
            }
        }
    }
}
