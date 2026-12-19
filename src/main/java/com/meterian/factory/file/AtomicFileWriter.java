package com.meterian.factory.file;

import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Arrays;

/** Writes a file in one step: a reader never sees a missing or a half written file. */
public final class AtomicFileWriter {

    private static final Duration REPLACE_RETRY_TIME = Duration.ofSeconds(3);
    private static final Duration REPLACE_RETRY_PAUSE = Duration.ofMillis(50);

    private AtomicFileWriter() {
    }

    /**
     * Writes the content to a temporary file in the same folder and moves it in place. A file that
     * already has the same content and the same permissions stays as it is.
     */
    public static void write(Path file, byte[] content, String permissions) throws IOException {
        if (isUpToDate(file, content, permissions)) {
            return;
        }
        Path directory = file.toAbsolutePath().getParent();
        Path temporaryFile = null;
        try {
            Files.createDirectories(directory);
            temporaryFile = Files.createTempFile(directory, "." + file.getFileName() + "-", ".tmp");
            FilePermissions.apply(temporaryFile, permissions);
            Files.write(temporaryFile, content);
            moveInPlace(temporaryFile, file);
        } finally {
            deleteIfPresent(temporaryFile);
        }
    }

    private static boolean isUpToDate(Path file, byte[] content, String permissions) {
        try {
            return Files.isRegularFile(file)
                    && FilePermissions.matches(file, permissions)
                    && Arrays.equals(Files.readAllBytes(file), content);
        } catch (IOException exception) {
            return false;
        }
    }

    /** Windows refuses to replace a file that another process holds open, so the move tries again for a short time. */
    private static void moveInPlace(Path temporaryFile, Path file) throws IOException {
        long deadline = System.nanoTime() + REPLACE_RETRY_TIME.toNanos();
        while (true) {
            try {
                Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (FileSystemException exception) {
                if (!isRefusalOfWindows(exception) || System.nanoTime() > deadline) {
                    throw exception;
                }
                pauseBeforeTheNextMove(exception);
            }
        }
    }

    /** The JDK gives the error "access denied" its own exception, and a sharing violation a plain one. */
    private static boolean isRefusalOfWindows(FileSystemException exception) {
        return OperatingSystem.isThisWindows() && (exception instanceof AccessDeniedException
                || exception.getClass() == FileSystemException.class);
    }

    private static void pauseBeforeTheNextMove(FileSystemException refusal) throws InterruptedIOException {
        try {
            Thread.sleep(REPLACE_RETRY_PAUSE);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            InterruptedIOException interruption = new InterruptedIOException(
                    "The replacement of " + refusal.getOtherFile() + " stopped: " + refusal.getMessage());
            interruption.initCause(refusal);
            throw interruption;
        }
    }

    /** After a successful move the temporary file is gone, so this deletes only what a failure leaves. */
    private static void deleteIfPresent(Path temporaryFile) {
        if (temporaryFile == null) {
            return;
        }
        try {
            Files.deleteIfExists(temporaryFile);
        } catch (IOException ignored) {
            // The first failure is the one to report, so this one stays quiet.
        }
    }
}
