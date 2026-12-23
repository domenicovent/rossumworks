package com.meterian.factory.agent;

import com.jediterm.core.util.TermSize;
import com.jediterm.terminal.TtyConnector;
import com.pty4j.PtyProcess;
import com.pty4j.WinSize;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

/** Connects the emulator of jediterm to a process of pty4j. ConPTY gives UTF-8, and takes UTF-8. */
final class ConPtyConnector implements TtyConnector {

    private final PtyProcess process;
    private final Reader output;

    ConPtyConnector(PtyProcess process) {
        this.process = process;
        this.output = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8);
    }

    @Override
    public int read(char[] buffer, int offset, int length) throws IOException {
        return output.read(buffer, offset, length);
    }

    @Override
    public void write(byte[] bytes) throws IOException {
        process.getOutputStream().write(bytes);
        process.getOutputStream().flush();
    }

    @Override
    public void write(String text) throws IOException {
        write(text.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public boolean isConnected() {
        return process.isAlive();
    }

    @Override
    public void resize(TermSize size) {
        process.setWinSize(new WinSize(size.getColumns(), size.getRows()));
    }

    @Override
    public int waitFor() throws InterruptedException {
        return process.waitFor();
    }

    @Override
    public boolean ready() throws IOException {
        return output.ready();
    }

    @Override
    public String getName() {
        return "claude";
    }

    /** The live session ends the process: the emulator only stops its reads. */
    @Override
    public void close() {
    }
}
