package com.meterian.factory.file;

import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Deletes a folder with all its content. On Windows, it tries again for a short time to delete a file that is
 * open.
 */
public final class FolderRemoval {

    private static final Duration DELETE_RETRY_TIME = Duration.ofSeconds(5);

    private FolderRemoval() {
    }

    /** A folder that does not exist is not an error. The method deletes a link, but not its target. */
    public static void deleteRecursively(Path folder) throws IOException {
        if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        for (Path path : listDeepestFirst(folder)) {
            WindowsRefusalRetry.run(() -> deletePath(path), DELETE_RETRY_TIME);
        }
    }

    private static List<Path> listDeepestFirst(Path folder) throws IOException {
        try (Stream<Path> paths = Files.walk(folder)) {
            return paths.sorted(Comparator.reverseOrder()).toList();
        }
    }

    /** Windows refuses to delete a read-only file, for example an object of git. Thus the method clears that flag. */
    private static void deletePath(Path path) throws IOException {
        if (OperatingSystem.isThisWindows() && Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            Files.setAttribute(path, "dos:readonly", false, LinkOption.NOFOLLOW_LINKS);
        }
        Files.deleteIfExists(path);
    }
}
