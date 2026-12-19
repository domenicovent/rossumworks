package com.meterian.factory.file;

import static org.assertj.core.api.Assertions.assertThat;

import com.meterian.factory.file.PrivateFolderRule.ProcessIdentity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class PrivateFolderRuleTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void aFolderOfTheCurrentUserWithThePrivateGroupMayBeWritableByTheGroup() {
        ProcessIdentity me = new ProcessIdentity(1000, 1000, "alice");

        assertThat(PrivateFolderRule.isSafe(0775, 1000, 1000, "alice", me)).isTrue();
    }

    @Test
    void aFolderWithAnotherGroupThatCanWriteIsNotSafe() {
        ProcessIdentity me = new ProcessIdentity(1000, 1000, "alice");

        assertThat(PrivateFolderRule.isSafe(0775, 1000, 4, "adm", me)).isFalse();
        assertThat(PrivateFolderRule.isSafe(0775, 1000, 1000, "staff", me)).isFalse();
        assertThat(PrivateFolderRule.isSafe(0775, 0, 1000, "alice", me)).isFalse();
    }

    @Test
    void aFolderThatOthersCanWriteIsNotSafeWithThePrivateGroup() {
        ProcessIdentity me = new ProcessIdentity(1000, 1000, "alice");

        assertThat(PrivateFolderRule.isSafe(0777, 1000, 1000, "alice", me)).isFalse();
        assertThat(PrivateFolderRule.isSafe(01777, 1000, 1000, "alice", me)).isTrue();
        assertThat(PrivateFolderRule.isSafe(01777, 0, 0, "root", me)).isTrue();
        assertThat(PrivateFolderRule.isSafe(01777, 1001, 1001, "bob", me)).isFalse();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aFolderThatOthersCanWriteIsNotPrivate() throws Exception {
        Files.setPosixFilePermissions(temporaryDirectory, PosixFilePermissions.fromString("rwx---rwx"));

        assertThat(PrivateFolderRule.isPrivate(temporaryDirectory)).isFalse();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aFolderThatOnlyTheOwnerCanWriteIsPrivate() throws Exception {
        Files.setPosixFilePermissions(temporaryDirectory, PosixFilePermissions.fromString("rwxr-xr-x"));

        assertThat(PrivateFolderRule.isPrivate(temporaryDirectory)).isTrue();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aFolderThatOtherAccountsCanReadIsNotPrivateOnWindows() throws Exception {
        Path folder = Files.createDirectory(temporaryDirectory.resolve("folder"));
        TestWindowsAcl.grantReadToUsers(folder);

        assertThat(PrivateFolderRule.isPrivate(folder)).isFalse();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aFolderThatGivesOtherAccountsTheReadOfItsChildrenIsNotPrivateOnWindows() throws Exception {
        Path folder = Files.createDirectory(temporaryDirectory.resolve("folder"));
        TestWindowsAcl.grantReadOfTheChildrenToUsers(folder);

        assertThat(PrivateFolderRule.isPrivate(folder)).isFalse();
        assertThat(PrivateFolderRule.isProtectedFromOtherAccountsOnWindows(folder)).isTrue();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aFolderOfTheUserThatOnlySystemAndAdministratorsCanAlsoOpenIsPrivateOnWindows() throws Exception {
        Path folder = Files.createDirectory(temporaryDirectory.resolve("folder"));

        assertThat(PrivateFolderRule.isPrivate(folder)).isTrue();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aNewPrivateFolderHasOnlyTheOwnerAndNoInheritedEntryOnWindows() throws Exception {
        Path folder = temporaryDirectory.resolve("parent/folder");

        FilePermissions.createPrivateDirectories(folder);

        for (Path path : List.of(folder.getParent(), folder)) {
            assertThat(TestWindowsAcl.listAccounts(path)).containsOnly(TestWindowsAcl.currentUser());
            assertThat(PrivateFolderRule.isPrivate(path)).isTrue();
        }
        assertThat(TestWindowsAcl.hasNoInheritedEntries(folder.getParent())).isTrue();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void theFoldersOfWindowsAboveTheTemporaryFolderAreProtectedFromOtherAccounts() throws Exception {
        for (Path folder = temporaryDirectory.toRealPath(); folder != null; folder = folder.getParent()) {
            assertThat(PrivateFolderRule.isProtectedFromOtherAccountsOnWindows(folder)).as(folder.toString()).isTrue();
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aFolderThatOtherAccountsCanChangeIsNotProtectedOnWindows() throws Exception {
        Path folder = Files.createDirectory(temporaryDirectory.resolve("folder"));
        TestWindowsAcl.grantToUsers(folder, AclEntryPermission.DELETE_CHILD);

        assertThat(PrivateFolderRule.isProtectedFromOtherAccountsOnWindows(folder)).isFalse();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aFolderThatOtherAccountsCanOnlyReadIsProtectedOnWindows() throws Exception {
        Path folder = Files.createDirectory(temporaryDirectory.resolve("folder"));
        TestWindowsAcl.grantReadToUsers(folder);

        assertThat(PrivateFolderRule.isProtectedFromOtherAccountsOnWindows(folder)).isTrue();
    }
}
