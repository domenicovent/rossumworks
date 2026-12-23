package com.meterian.factory.agent;

/** The screen of a live session: its text, and the keys that the worker sends to it. */
interface LiveScreen {

    String ENDED_MESSAGE = "The live session ended before it showed a link.";

    /** The text of the screen. When the session ended, it fails with {@link #ENDED_MESSAGE}. */
    String readText() throws LiveSessionException;

    void pressDown() throws LiveSessionException;

    void pressEnter() throws LiveSessionException;
}
