package com.meterian.factory.setup;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

class RunningProgramTest {

    private static final Path HOME = Path.of("/home/user");
    private static final String WINDOWS_PATHS_DIFFER = "On Windows, a path has a drive letter and backslashes.";

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WINDOWS_PATHS_DIFFER)
    void aJarStartsWithJava() {
        RunningProgram jar = new RunningProgram(Path.of("/opt/rossumworks-0.6.0.jar"), RunningProgram.Kind.JAR);

        assertThat(jar.startCommand()).isEqualTo("java -jar /opt/rossumworks-0.6.0.jar");
        assertThat(jar.cacheDirectory(HOME)).isEqualTo(Path.of("/home/user/.rossumworks/jars"));
        assertThat(jar.kind().description()).isEqualTo("jar");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aJarStartsWithJavaOnWindows() {
        RunningProgram jar = new RunningProgram(Path.of("C:\\tools\\rossumworks-0.6.0.jar"), RunningProgram.Kind.JAR);

        assertThat(jar.startCommand()).isEqualTo("java -jar C:\\tools\\rossumworks-0.6.0.jar");
        assertThat(jar.cacheDirectory(Path.of("C:\\Users\\user")))
                .isEqualTo(Path.of("C:\\Users\\user\\.rossumworks\\jars"));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WINDOWS_PATHS_DIFFER)
    void aNativeProgramStartsWithItsPath() {
        RunningProgram program = new RunningProgram(Path.of("/opt/rossumworks-0.6.0-linux-x64"),
                RunningProgram.Kind.NATIVE);

        assertThat(program.startCommand()).isEqualTo("/opt/rossumworks-0.6.0-linux-x64");
        assertThat(program.cacheDirectory(HOME)).isEqualTo(Path.of("/home/user/.rossumworks/native"));
        assertThat(program.kind().description()).isEqualTo("native program");
    }

    @Test
    void onlyTheFileNamesOfAReleaseAreCacheFileNames() {
        assertThat(nativeProgram("rossumworks-0.6.0-linux-x64").hasCacheFileName()).isTrue();
        assertThat(nativeProgram("rossumworks-0.6.0-linux-arm64").hasCacheFileName()).isTrue();
        assertThat(nativeProgram("rossumworks-0.6.0-macos-arm64").hasCacheFileName()).isTrue();
        assertThat(nativeProgram("rossumworks-0.6.0-macos-x64").hasCacheFileName()).isFalse();
        assertThat(nativeProgram("rossumworks").hasCacheFileName()).isFalse();
        assertThat(nativeProgram("rossumworks-0.6.0-linux-x64.partial").hasCacheFileName()).isFalse();
        assertThat(new RunningProgram(Path.of("/opt/rossumworks-0.6.0-SNAPSHOT.jar"), RunningProgram.Kind.JAR)
                .hasCacheFileName()).isTrue();
        assertThat(new RunningProgram(Path.of("/opt/factory.jar"), RunningProgram.Kind.JAR).hasCacheFileName())
                .isFalse();
    }

    private static RunningProgram nativeProgram(String fileName) {
        return new RunningProgram(Path.of("/opt").resolve(fileName), RunningProgram.Kind.NATIVE);
    }

    @Test
    void theClassesOfATestAreNoProgram() {
        assertThat(RunningProgram.find()).isEmpty();
    }

    @Test
    void withoutAProgramTheStartCommandNamesTheJar() {
        assertThat(RunningProgram.findStartCommand()).isEqualTo("java -jar rossumworks.jar");
    }
}
