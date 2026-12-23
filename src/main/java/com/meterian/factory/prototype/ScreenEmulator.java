package com.meterian.factory.prototype;

import com.jediterm.core.input.KeyEvent;
import com.jediterm.terminal.TerminalOutputStream;
import com.jediterm.terminal.TtyBasedArrayDataStream;
import com.jediterm.terminal.TtyConnector;
import com.jediterm.terminal.emulator.JediEmulator;
import com.jediterm.terminal.model.JediTerminal;
import com.jediterm.terminal.model.StyleState;
import com.jediterm.terminal.model.TerminalTextBuffer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Turns the raw VT output of ConPTY into screen text with the core of jediterm, as tmux capture-pane does.
 * The answers of the terminal, for example to a query of the cursor position, go back to the process.
 */
final class ScreenEmulator {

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

    void start() {
        Thread thread = new Thread(this::emulateUntilTheEnd, "screen-emulator");
        thread.setDaemon(true);
        thread.start();
    }

    String readScreenText() {
        return textBuffer.getScreenLines();
    }

    /** The terminal gives the code of the current cursor mode, as tmux send-keys does. */
    void pressDown() {
        send(terminal.getCodeForKey(KeyEvent.VK_DOWN, 0));
    }

    void pressEnter() {
        send("\r".getBytes(StandardCharsets.US_ASCII));
    }


    private void emulateUntilTheEnd() {
        try {
            while (emulator.hasNext()) {
                emulator.next();
            }
        } catch (IOException | RuntimeException exception) {
            System.out.println("The emulator stops: " + exception);
        }
    }

    /** The emulator thread sends the answers of the terminal, and the main thread sends the keys. */
    private synchronized void send(byte[] bytes) {
        try {
            connector.write(bytes);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private final class ConnectorOutput implements TerminalOutputStream {

        @Override
        public void sendBytes(byte[] response, boolean userInput) {
            send(response);
        }

        @Override
        public void sendString(String text, boolean userInput) {
            send(text.getBytes(StandardCharsets.UTF_8));
        }
    }
}
