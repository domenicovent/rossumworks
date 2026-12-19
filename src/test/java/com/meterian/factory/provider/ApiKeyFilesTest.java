package com.meterian.factory.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meterian.factory.file.PrivateFolderRule;
import com.meterian.factory.file.WindowsAccessControl;
import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ApiKeyFilesTest {

    private static final String KEY = "sk-ant-test-key";

    @TempDir
    Path workDirectory;

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void writesTheFilesForTheOwnerOnly() throws Exception {
        Path settings = ApiKeyFiles.write(workDirectory, KEY);

        Path folder = workDirectory.resolve("credentials");
        assertThat(settings).isEqualTo(folder.resolve("api-key-settings.json"));
        assertThat(permissionsOf(folder)).isEqualTo("rwx------");
        assertThat(permissionsOf(folder.resolve("api-key-helper.sh"))).isEqualTo("rwx------");
        assertThat(permissionsOf(settings)).isEqualTo("rw-------");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void writesTheFilesForTheOwnerOnlyOnWindows() throws Exception {
        Path settings = ApiKeyFiles.write(workDirectory, KEY);

        Path folder = workDirectory.resolve("credentials");
        for (Path path : List.of(folder, folder.resolve("api-key-helper.sh"), settings)) {
            assertThat(WindowsAccessControl.readOwner(path)).isEqualTo(WindowsAccessControl.currentUser());
            assertThat(WindowsAccessControl.listAccounts(path)).containsOnly(WindowsAccessControl.currentUser());
        }
        assertThat(WindowsAccessControl.hasNoInheritedEntries(folder)).isTrue();
    }

    @Test
    void theHelperPrintsTheKey() throws Exception {
        ApiKeyFiles.write(workDirectory, KEY);

        Process process = new ProcessBuilder(createHelperCommand(workDirectory.resolve("credentials/api-key-helper.sh")))
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        process.waitFor();
        assertThat(output).isEqualTo(KEY + "\n");
    }

    @Test
    void theSettingsFileNamesTheHelperAndNotTheKey() throws Exception {
        Path settings = ApiKeyFiles.write(workDirectory, KEY);

        assertThat(new ObjectMapper().readTree(settings.toFile()).get("apiKeyHelper").asText())
                .isEqualTo(workDirectory.resolve("credentials/api-key-helper.sh").toString());
        assertThat(Files.readString(settings)).doesNotContain(KEY);
    }

    @Test
    void theSettingsFileDeniesTheFileToolsAtTheKeyFolder() throws Exception {
        Path settings = ApiKeyFiles.write(workDirectory, KEY);

        String folderPattern = "/" + workDirectory.resolve("credentials") + "/**";
        assertThat(new ObjectMapper().readTree(settings.toFile()).at("/permissions/deny"))
                .extracting(rule -> rule.asText())
                .containsExactly("Read(" + folderPattern + ")", "Edit(" + folderPattern + ")");
    }

    @Test
    void deletesTheFilesOfAnEarlierStart() throws Exception {
        ApiKeyFiles.write(workDirectory, KEY);

        ApiKeyFiles.delete(workDirectory);

        assertThat(workDirectory.resolve("credentials")).doesNotExist();
    }

    @Test
    void deletesNothingWithoutTheFolder() throws Exception {
        ApiKeyFiles.delete(workDirectory);

        assertThat(workDirectory).isEmptyDirectory();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void makesAFolderThatExistsPrivate() throws Exception {
        Path folder = Files.createDirectory(workDirectory.resolve("credentials"));
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwxr-xr-x"));

        ApiKeyFiles.write(workDirectory, KEY);

        assertThat(permissionsOf(folder)).isEqualTo("rwx------");
    }

    @Test
    void refusesASymbolicLink() throws Exception {
        Path target = Files.createDirectory(workDirectory.resolve("elsewhere"));
        Files.createSymbolicLink(workDirectory.resolve("credentials"), target);

        assertThatThrownBy(() -> ApiKeyFiles.write(workDirectory, KEY))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("is a symbolic link");
    }

    /**
     * On Windows, the temporary folder can be on another drive, so the relative folder is in the build folder.
     * The write creates it as a private folder.
     */
    @Test
    void writesAbsolutePathsForARelativeWorkFolder() throws Exception {
        Path relativeWorkDirectory = Path.of("target", "relative-work-" + UUID.randomUUID());
        try {
            Path settings = ApiKeyFiles.write(relativeWorkDirectory, KEY);

            assertThat(settings).isAbsolute();
            Path helper = Path.of(new ObjectMapper().readTree(settings.toFile()).get("apiKeyHelper").asText());
            assertThat(helper).isAbsolute();
            assertThat(helper.normalize())
                    .isEqualTo(relativeWorkDirectory.toAbsolutePath().resolve("credentials/api-key-helper.sh"));
        } finally {
            ApiKeyFiles.delete(relativeWorkDirectory);
            Files.delete(relativeWorkDirectory);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void makesAFolderThatExistsPrivateOnWindows() throws Exception {
        Path folder = Files.createDirectory(workDirectory.resolve("credentials"));
        WindowsAccessControl.grantReadToUsers(folder);

        ApiKeyFiles.write(workDirectory, KEY);

        assertThat(WindowsAccessControl.listAccounts(folder)).containsOnly(WindowsAccessControl.currentUser());
        assertThat(WindowsAccessControl.hasNoInheritedEntries(folder)).isTrue();
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void refusesAWorkFolderThatOtherAccountsCanReadOnWindows() throws Exception {
        WindowsAccessControl.grantReadToUsers(workDirectory);

        assertThatThrownBy(() -> ApiKeyFiles.write(workDirectory, KEY))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("other accounts can open it");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void acceptsAWorkFolderThatOnlyThePrivateGroupOfTheUserCanWrite() throws Exception {
        assumeTrue(hasPrivateGroup(workDirectory), "The temporary folder must have the private group of the user");
        Files.setPosixFilePermissions(workDirectory, PosixFilePermissions.fromString("rwxrwxr-x"));

        Path settings = ApiKeyFiles.write(workDirectory, KEY);

        assertThat(settings).exists();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void refusesAWorkFolderThatOtherUsersCanWrite() throws Exception {
        Files.setPosixFilePermissions(workDirectory, PosixFilePermissions.fromString("rwx---rwx"));

        assertThatThrownBy(() -> ApiKeyFiles.write(workDirectory, KEY))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("is writable by other users");
    }

    private static boolean hasPrivateGroup(Path folder) throws IOException {
        PrivateFolderRule.ProcessIdentity identity = PrivateFolderRule.ProcessIdentity.current();
        return identity.groupId() == (Integer) Files.getAttribute(folder, "unix:gid", LinkOption.NOFOLLOW_LINKS)
                && identity.userName().equals(Files.readAttributes(folder, PosixFileAttributes.class,
                        LinkOption.NOFOLLOW_LINKS).group().getName());
    }

    /** Windows cannot start a shell script directly, so there the sh of Git for Windows runs it. */
    private static List<String> createHelperCommand(Path helper) {
        if (OperatingSystem.detect() == OperatingSystem.WINDOWS) {
            return List.of("sh", helper.toString());
        }
        return List.of(helper.toString());
    }

    private static String permissionsOf(Path path) throws IOException {
        return PosixFilePermissions.toString(Files.getPosixFilePermissions(path));
    }
}
