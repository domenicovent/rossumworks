package com.meterian.factory.process;

import java.io.IOException;
import java.util.function.LongConsumer;

/**
 * Starts a process with a library other than ProcessBuilder, for example in a pseudo-terminal. On Windows, the library
 * creates the process suspended, calls the callback with its process ID, and then lets the process run.
 */
@FunctionalInterface
public interface SuspendedProcessStarter {

    /** @param suspendedProcessCallback the callback that gets the process ID before the process runs */
    Process start(LongConsumer suspendedProcessCallback) throws IOException;
}
