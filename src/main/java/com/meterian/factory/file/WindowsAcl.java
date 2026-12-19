package com.meterian.factory.file;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The ACL of a private file or folder on Windows: one entry for the owner, and no inherited entry. The JDK writes
 * an ACL with the inheritance of the parent turned off. Inside a private folder, Windows keeps the entry of the
 * owner as an inherited entry, because it is equal to the entry that the private folder gives.
 */
final class WindowsAcl {

    private static final String ACL_ATTRIBUTE_NAME = "acl:acl";
    private static final Set<AclEntryPermission> REPLACE_PERMISSIONS = EnumSet.of(AclEntryPermission.DELETE,
            AclEntryPermission.DELETE_CHILD, AclEntryPermission.WRITE_ACL, AclEntryPermission.WRITE_OWNER);

    private WindowsAcl() {
    }

    /** The folder gets the ACL when Windows creates it, so no other account can open it before the ACL is set. */
    static void createPrivateDirectory(Path directory) throws IOException {
        List<AclEntry> ownerOnly = createOwnerOnlyAcl(true);
        Files.createDirectory(directory, createAclAttribute(ownerOnly));
        readView(directory).setAcl(ownerOnly);
    }

    /** Replaces the ACL of the path, without a link, by one entry for the owner. */
    static void restrictToOwner(Path path) throws IOException {
        boolean isDirectory = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
        readView(path).setAcl(createOwnerOnlyAcl(isDirectory));
    }

    /** The current user owns the path, and each entry that applies to the path is for the current user. */
    static boolean isOwnerOnly(Path path) throws IOException {
        UserPrincipal currentUser = WindowsAccounts.currentUser();
        AclFileAttributeView view = readView(path);
        return view.getOwner().equals(currentUser)
                && listEntriesOfOtherAccounts(view.getAcl(), Set.of(currentUser)).isEmpty();
    }

    /** The current user owns the folder, and no account other than SYSTEM and Administrators can open it. */
    static boolean isPrivate(Path folder) throws IOException {
        UserPrincipal currentUser = WindowsAccounts.currentUser();
        AclFileAttributeView view = readView(folder);
        return view.getOwner().equals(currentUser)
                && listEntriesOfOtherAccounts(view.getAcl(), listTrustedAccounts(currentUser)).isEmpty();
    }

    /**
     * No other account can rename or replace the folder or an entry in it. The owner of a folder can always change
     * its ACL, so the owner must be the current user or an account of Windows.
     */
    static boolean isProtectedFromOtherAccounts(Path folder) throws IOException {
        UserPrincipal currentUser = WindowsAccounts.currentUser();
        AclFileAttributeView view = readView(folder);
        UserPrincipal owner = view.getOwner();
        if (!owner.equals(currentUser) && !WindowsAccounts.systemOwners().contains(owner)) {
            return false;
        }
        return listEntriesOfOtherAccounts(view.getAcl(), listTrustedAccounts(currentUser)).stream()
                .noneMatch(entry -> entry.permissions().stream().anyMatch(REPLACE_PERMISSIONS::contains));
    }

    private static Set<UserPrincipal> listTrustedAccounts(UserPrincipal currentUser) throws IOException {
        Set<UserPrincipal> trusted = new HashSet<>(WindowsAccounts.administrativeAccounts());
        trusted.add(currentUser);
        return trusted;
    }

    /** An entry that applies only to the children of the folder does not give access to the folder itself. */
    private static List<AclEntry> listEntriesOfOtherAccounts(List<AclEntry> entries, Set<UserPrincipal> trusted) {
        return entries.stream()
                .filter(entry -> entry.type() == AclEntryType.ALLOW)
                .filter(entry -> !entry.flags().contains(AclEntryFlag.INHERIT_ONLY))
                .filter(entry -> !entry.permissions().isEmpty())
                .filter(entry -> !trusted.contains(entry.principal()))
                .toList();
    }

    /** The entry of a folder also goes to the files and folders that Windows later creates in it. */
    private static List<AclEntry> createOwnerOnlyAcl(boolean isDirectory) throws IOException {
        AclEntry.Builder entry = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(WindowsAccounts.currentUser())
                .setPermissions(EnumSet.allOf(AclEntryPermission.class));
        if (isDirectory) {
            entry.setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT);
        }
        return List.of(entry.build());
    }

    private static FileAttribute<List<AclEntry>> createAclAttribute(List<AclEntry> entries) {
        return new FileAttribute<>() {
            @Override
            public String name() {
                return ACL_ATTRIBUTE_NAME;
            }

            @Override
            public List<AclEntry> value() {
                return entries;
            }
        };
    }

    private static AclFileAttributeView readView(Path path) {
        return Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
    }
}
