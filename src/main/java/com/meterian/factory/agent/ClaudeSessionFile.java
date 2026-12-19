package com.meterian.factory.agent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

/**
 * The place of the file where Claude Code saves a session. Claude Code names the folder of the file from the working
 * directory, and it keeps the case of the drive letter. So the session and the lookup use one canonical form of the
 * worktree path.
 */
final class ClaudeSessionFile {

    private ClaudeSessionFile() {
    }

    static Path locate(Path claudeHome, UUID sessionId, Path worktree) {
        String folderName = toCanonicalForm(worktree).toString().replaceAll("[^A-Za-z0-9]", "-");
        return claudeHome.resolve("projects").resolve(folderName).resolve(sessionId + ".jsonl");
    }

    /** The real path that the file system reports. A worktree that does not exist keeps its absolute path. */
    static Path toCanonicalForm(Path worktree) {
        try {
            return worktree.toRealPath();
        } catch (IOException exception) {
            return worktree.toAbsolutePath();
        }
    }
}
