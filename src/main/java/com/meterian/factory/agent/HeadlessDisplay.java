package com.meterian.factory.agent;

import com.jediterm.terminal.CursorShape;
import com.jediterm.terminal.TerminalDisplay;
import com.jediterm.terminal.emulator.mouse.MouseFormat;
import com.jediterm.terminal.emulator.mouse.MouseMode;
import com.jediterm.terminal.model.TerminalSelection;

/** A display that shows nothing: the worker reads only the text buffer of the terminal. */
final class HeadlessDisplay implements TerminalDisplay {

    private volatile String windowTitle = "";

    @Override
    public void setCursor(int column, int row) {
    }

    @Override
    public void setCursorShape(CursorShape cursorShape) {
    }

    @Override
    public void beep() {
    }

    @Override
    public void scrollArea(int scrollRegionTop, int scrollRegionSize, int scrollDistance) {
    }

    @Override
    public void setCursorVisible(boolean isCursorVisible) {
    }

    @Override
    public void useAlternateScreenBuffer(boolean useAlternateScreenBuffer) {
    }

    @Override
    public String getWindowTitle() {
        return windowTitle;
    }

    @Override
    public void setWindowTitle(String windowTitle) {
        this.windowTitle = windowTitle;
    }

    @Override
    public TerminalSelection getSelection() {
        return null;
    }

    @Override
    public void terminalMouseModeSet(MouseMode mouseMode) {
    }

    @Override
    public void setMouseFormat(MouseFormat mouseFormat) {
    }

    @Override
    public boolean ambiguousCharsAreDoubleWidth() {
        return false;
    }
}
