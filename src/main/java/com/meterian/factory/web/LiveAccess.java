package com.meterian.factory.web;

import com.meterian.factory.process.OperatingSystem;

/** The ways into a live conversation on this worker. The board shows only the live buttons that can work. */
public enum LiveAccess {

    /** API key mode: no live mode, so the board shows no live button. */
    NONE,

    /** Windows: only Remote Control, so the board shows the button Browser and no button Terminal. */
    REMOTE_CONTROL,

    /** Linux and macOS: Remote Control, and a terminal window that attaches to the tmux session. */
    REMOTE_CONTROL_AND_TERMINAL;

    /** @param liveMode true when the provider has the live mode */
    public static LiveAccess find(boolean liveMode, OperatingSystem operatingSystem) {
        if (!liveMode) {
            return NONE;
        }
        return operatingSystem == OperatingSystem.WINDOWS ? REMOTE_CONTROL : REMOTE_CONTROL_AND_TERMINAL;
    }

    public boolean hasLiveMode() {
        return this != NONE;
    }

    public boolean hasTerminal() {
        return this == REMOTE_CONTROL_AND_TERMINAL;
    }
}
