package com.meterian.factory.agent;

import java.util.regex.Pattern;

/** The form of the link that Remote Control gives to a live session: a session page on claude.ai. */
public final class RemoteControlLink {

    static final Pattern PATTERN = Pattern.compile("https://claude\\.ai/code/session_[A-Za-z0-9]+");

    private RemoteControlLink() {
    }

    /** Tells if the full text is a Remote Control link, with the same pattern that reads the link on the screen. */
    public static boolean isRemoteControlLink(String text) {
        return text != null && PATTERN.matcher(text).matches();
    }
}
