package com.meterian.factory.file;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.UserPrincipal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/** Reads and changes the ACL of a file in the Windows tests. */
public final class TestWindowsAcl {

    private static final String USERS_GROUP_SID = "S-1-5-32-545";
    private static final String PATH_VARIABLE = "FACTORY_ACL_PATH";
    private static final String INHERITANCE_SCRIPT = "$acl = Get-Acl -LiteralPath $env:" + PATH_VARIABLE + ";"
            + " Write-Output $acl.AreAccessRulesProtected;"
            + " Write-Output @($acl.Access | Where-Object { $_.IsInherited }).Count";

    private TestWindowsAcl() {
    }

    /** The accounts that the entries of the ACL name, in the order of the ACL. */
    public static List<UserPrincipal> listAccounts(Path path) throws IOException {
        return readView(path).getAcl().stream().map(AclEntry::principal).toList();
    }

    public static UserPrincipal readOwner(Path path) throws IOException {
        return readView(path).getOwner();
    }

    /** The JDK does not show the inherited entries, so PowerShell reads them. */
    public static boolean hasNoInheritedEntries(Path path) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                INHERITANCE_SCRIPT);
        builder.environment().put(PATH_VARIABLE, path.toAbsolutePath().toString());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        List<String> lines = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                .strip().lines().map(String::strip).toList();
        if (process.waitFor() != 0 || lines.size() != 2) {
            throw new IOException("PowerShell cannot read the ACL of " + path + ": " + lines);
        }
        boolean isProtected = lines.get(0).equals("True");
        return isProtected && lines.get(1).equals("0");
    }

    /** Adds an entry that lets the group Users read the path. */
    public static void grantReadToUsers(Path path) throws IOException {
        grantToUsers(path, AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES,
                AclEntryPermission.EXECUTE);
    }

    /** Adds an entry with the permissions for the group Users. */
    public static void grantToUsers(Path path, AclEntryPermission first, AclEntryPermission... others)
            throws IOException {
        addEntry(path, AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(WindowsAccounts.lookupBySid(USERS_GROUP_SID))
                .setPermissions(EnumSet.of(first, others))
                .build());
    }

    /** Adds an entry that lets the group Users read the files and folders that Windows later creates in the folder. */
    public static void grantReadOfTheChildrenToUsers(Path folder) throws IOException {
        addEntry(folder, AclEntry.newBuilder()
                .setType(AclEntryType.ALLOW)
                .setPrincipal(WindowsAccounts.lookupBySid(USERS_GROUP_SID))
                .setPermissions(AclEntryPermission.READ_DATA, AclEntryPermission.READ_ATTRIBUTES)
                .setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT, AclEntryFlag.INHERIT_ONLY)
                .build());
    }

    private static void addEntry(Path path, AclEntry entry) throws IOException {
        AclFileAttributeView view = readView(path);
        List<AclEntry> entries = new ArrayList<>(view.getAcl());
        entries.add(entry);
        view.setAcl(entries);
    }

    public static UserPrincipal currentUser() throws IOException {
        return WindowsAccounts.currentUser();
    }

    private static AclFileAttributeView readView(Path path) {
        return Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
    }
}
