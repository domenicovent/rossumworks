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
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The ACL of a private file or folder on Windows: one entry for the owner, and no inherited entry. The JDK writes
 * an ACL that does not inherit the entries of the parent. Inside a private folder, Windows keeps the entry of the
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
        writeOwnerOnlyAcl(directory, ownerOnly);
    }

    /** Replaces the owner and the ACL of the path, without a link, by the current user only. */
    static void restrictToOwner(Path path) throws IOException {
        boolean isDirectory = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
        writeOwnerOnlyAcl(path, createOwnerOnlyAcl(isDirectory));
    }

    /** The current user owns the path, and each entry that applies to the path is for the current user. */
    static boolean isOwnerOnly(Path path) throws IOException {
        UserPrincipal currentUser = WindowsAccounts.currentUser();
        AclFileAttributeView view = readView(path);
        return view.getOwner().equals(currentUser)
                && listEntriesOfOtherAccounts(view.getAcl(), Set.of(currentUser), WindowsAcl::appliesToThePath)
                .isEmpty();
    }

    /**
     * The folder is a real folder that the current user owns. No account other than SYSTEM and Administrators can
     * open it, or gets an entry for the files that Windows later creates in it. A link or a junction is refused,
     * because the check reads the ACL of the link and not of its target.
     */
    static boolean isPrivate(Path folder) throws IOException {
        if (!isRealFolder(folder)) {
            return false;
        }
        UserPrincipal currentUser = WindowsAccounts.currentUser();
        AclFileAttributeView view = readView(folder);
        Set<UserPrincipal> trusted = collectTrustedAccounts(currentUser);
        trusted.add(WindowsAccounts.creatorOwner());
        return view.getOwner().equals(currentUser)
                && listEntriesOfOtherAccounts(view.getAcl(), trusted, entry -> true).isEmpty();
    }

    /**
     * No other account can rename or replace the folder or an entry in it. The owner of a folder can always change
     * its ACL, so the owner must be the current user or an account of Windows. An entry with rights that the JDK
     * cannot read counts as an entry that can replace.
     */
    static boolean isProtectedFromOtherAccounts(Path folder) throws IOException {
        UserPrincipal currentUser = WindowsAccounts.currentUser();
        AclFileAttributeView view = readView(folder);
        UserPrincipal owner = view.getOwner();
        if (!owner.equals(currentUser) && !WindowsAccounts.systemOwners().contains(owner)) {
            return false;
        }
        return listEntriesOfOtherAccounts(view.getAcl(), collectTrustedAccounts(currentUser),
                WindowsAcl::appliesToThePath).stream()
                .noneMatch(entry -> entry.permissions().isEmpty()
                        || entry.permissions().stream().anyMatch(REPLACE_PERMISSIONS::contains));
    }

    private static boolean isRealFolder(Path folder) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(folder, BasicFileAttributes.class,
                LinkOption.NOFOLLOW_LINKS);
        return attributes.isDirectory() && !attributes.isSymbolicLink() && !attributes.isOther();
    }

    private static Set<UserPrincipal> collectTrustedAccounts(UserPrincipal currentUser) throws IOException {
        Set<UserPrincipal> trusted = new HashSet<>(WindowsAccounts.administrativeAccounts());
        trusted.add(currentUser);
        return trusted;
    }

    /** An entry that applies only to the children of the folder does not give access to the folder itself. */
    private static boolean appliesToThePath(AclEntry entry) {
        return !entry.flags().contains(AclEntryFlag.INHERIT_ONLY);
    }

    private static List<AclEntry> listEntriesOfOtherAccounts(List<AclEntry> entries, Set<UserPrincipal> trusted,
                                                             Predicate<AclEntry> isRelevant) {
        return entries.stream()
                .filter(entry -> entry.type() == AclEntryType.ALLOW)
                .filter(isRelevant)
                .filter(entry -> !trusted.contains(entry.principal()))
                .toList();
    }

    private static void writeOwnerOnlyAcl(Path path, List<AclEntry> ownerOnly) throws IOException {
        AclFileAttributeView view = readView(path);
        view.setOwner(WindowsAccounts.currentUser());
        view.setAcl(ownerOnly);
    }

    /** The entry of a folder also goes to the files and folders that Windows later creates in it. */
    private static List<AclEntry> createOwnerOnlyAcl(boolean isDirectory) throws IOException {
        AclEntry.Builder entryBuilder = AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(WindowsAccounts.currentUser())
                .setPermissions(EnumSet.allOf(AclEntryPermission.class));
        if (isDirectory) {
            entryBuilder.setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT);
        }
        return List.of(entryBuilder.build());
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
