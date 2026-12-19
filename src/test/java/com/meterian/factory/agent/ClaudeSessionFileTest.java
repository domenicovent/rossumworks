package com.meterian.factory.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ClaudeSessionFileTest {

    @TempDir
    Path directory;

    /** Windows compares paths without case, so the test compares the folder names as text. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void onWindowsTheFolderNameHasTheDriveLetterOfTheRealPath() throws Exception {
        String realWorktree = Files.createDirectories(directory.resolve("issue_7")).toRealPath().toString();
        Path worktreeWithLowerCaseDrive = Path.of(realWorktree.substring(0, 1).toLowerCase(Locale.ROOT)
                + realWorktree.substring(1));

        Path sessionFile = ClaudeSessionFile.locate(directory, UUID.randomUUID(), worktreeWithLowerCaseDrive);

        String folderName = sessionFile.getParent().getFileName().toString();
        assertThat(folderName).startsWith(realWorktree.substring(0, 1).toUpperCase(Locale.ROOT) + "--");
    }
}
