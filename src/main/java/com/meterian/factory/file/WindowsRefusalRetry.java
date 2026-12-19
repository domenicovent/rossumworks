package com.meterian.factory.file;

import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.time.Duration;

/**
 * Windows refuses to delete or to replace a file that another process holds open. A file operation then tries
 * again for a short time, because the other process can close the file.
 */
final class WindowsRefusalRetry {

    private static final Duration PAUSE_BEFORE_THE_NEXT_TRY = Duration.ofMillis(50);

    /** A file operation that can fail with an IOException. */
    @FunctionalInterface
    interface FileOperation {
        void run() throws IOException;
    }

    private WindowsRefusalRetry() {
    }

    /** Runs the operation. On a refusal of Windows, it tries again until the retry time ends. */
    static void run(FileOperation operation, Duration retryTime) throws IOException {
        long deadline = System.nanoTime() + retryTime.toNanos();
        while (true) {
            try {
                operation.run();
                return;
            } catch (FileSystemException exception) {
                if (!isRefusalOfWindows(exception) || System.nanoTime() > deadline) {
                    throw exception;
                }
                pauseBeforeTheNextTry(exception);
            }
        }
    }

    /** The JDK gives the error "access denied" its own exception, and a sharing violation a plain one. */
    private static boolean isRefusalOfWindows(FileSystemException exception) {
        return OperatingSystem.isThisWindows() && (exception instanceof AccessDeniedException
                || exception.getClass() == FileSystemException.class);
    }

    private static void pauseBeforeTheNextTry(FileSystemException refusal) throws InterruptedIOException {
        try {
            Thread.sleep(PAUSE_BEFORE_THE_NEXT_TRY);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            InterruptedIOException interruption = new InterruptedIOException(
                    "The retry of a file operation stopped: " + refusal.getMessage());
            interruption.initCause(refusal);
            throw interruption;
        }
    }
}
