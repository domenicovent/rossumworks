package com.meterian.factory.file;

import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;

/**
 * Gives a file or a folder its permissions, as a POSIX text such as {@code rw-------}. On Linux and macOS the path
 * gets the POSIX permissions. Windows has no POSIX permissions: there a private path gets an ACL with only the
 * owner, and another path keeps the ACL that it inherits from its folder.
 */
public final class FilePermissions {

    private static final String PRIVATE_DIRECTORY_PERMISSIONS = "rwx------";
    private static final String NO_PERMISSIONS_FOR_GROUP_AND_OTHERS = "------";
    private static final int OWNER_PERMISSIONS_LENGTH = 3;

    private FilePermissions() {
    }

    /** The path is private when the group and the others get no permission. */
    public static boolean isPrivate(String permissions) {
        return permissions.substring(OWNER_PERMISSIONS_LENGTH).equals(NO_PERMISSIONS_FOR_GROUP_AND_OTHERS);
    }

    public static void apply(Path path, String permissions) throws IOException {
        if (isWindows()) {
            if (isPrivate(permissions)) {
                WindowsAcl.restrictToOwner(path);
            }
            return;
        }
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions));
    }

    /** On Windows, only a private path has permissions to compare: the ACL must have only the owner. */
    public static boolean matches(Path path, String permissions) throws IOException {
        if (isWindows()) {
            return !isPrivate(permissions) || WindowsAcl.isOwnerOnly(path);
        }
        return PosixFilePermissions.toString(Files.getPosixFilePermissions(path)).equals(permissions);
    }

    /** Creates the folder, and each missing folder above it, so that only the owner can open them. */
    public static void createPrivateDirectories(Path directory) throws IOException {
        Path parent = directory.toAbsolutePath().getParent();
        if (parent != null && !Files.exists(parent)) {
            createPrivateDirectories(parent);
        }
        createPrivateDirectory(directory);
    }

    public static void createPrivateDirectory(Path directory) throws IOException {
        if (isWindows()) {
            WindowsAcl.createPrivateDirectory(directory);
            return;
        }
        Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(
                PosixFilePermissions.fromString(PRIVATE_DIRECTORY_PERMISSIONS)));
    }

    /** Gives a folder that exists the permissions of a private folder. A link keeps the permissions of its target. */
    public static void makeDirectoryPrivate(Path directory) throws IOException {
        if (isWindows()) {
            WindowsAcl.restrictToOwner(directory);
            return;
        }
        Files.getFileAttributeView(directory, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                .setPermissions(PosixFilePermissions.fromString(PRIVATE_DIRECTORY_PERMISSIONS));
    }

    static boolean isWindows() {
        return OperatingSystem.detect() == OperatingSystem.WINDOWS;
    }
}
