package com.meterian.factory.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * Linux has perl too, so the tests of the way of macOS run on the two systems. Windows has no process groups of
 * POSIX, so the tests that start a process with perl do not run there.
 */
class ProcessGroupLauncherTest {

    private static final String PATH = System.getenv("PATH");
    private static final String MISSING_LOCALE = "C.utf8";
    private static final String PRINT_PROCESS_GROUP = "ps -o pgid= -p $$";
    private static final ProcessGroupLauncher LINUX_LAUNCHER = new ProcessGroupLauncher(OperatingSystem.LINUX);
    private static final ProcessGroupLauncher MACOS_LAUNCHER = new ProcessGroupLauncher(OperatingSystem.MACOS);
    private static final ProcessGroupLauncher WINDOWS_LAUNCHER = new ProcessGroupLauncher(OperatingSystem.WINDOWS);
    private static final String WINDOWS_NEEDS_NO_PROGRAM =
            "On Windows, the factory starts the command directly, with no launcher program.";

    private record EndedProcess(long processId, int exitCode, String output) {

        List<String> outputLines() {
            return output.lines().toList();
        }
    }

    @Test
    void linuxNeedsSetsidAndMacosNeedsPerl() {
        assertThat(LINUX_LAUNCHER.program()).isEqualTo("setsid");
        assertThat(MACOS_LAUNCHER.program()).isEqualTo("perl");
    }

    @Test
    void onWindowsTheLauncherNeedsNoProgram() {
        assertThatThrownBy(WINDOWS_LAUNCHER::program)
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage(WINDOWS_NEEDS_NO_PROGRAM);
    }

    @Test
    void onWindowsTheCommandStartsDirectlyWithTheGivenEnvironment() {
        ProcessBuilder builder = WINDOWS_LAUNCHER.prepare(List.of("sh", "-c", "true"), Map.of("LANG", MISSING_LOCALE));

        assertThat(builder.command()).containsExactly("sh", "-c", "true");
        assertThat(builder.environment()).isEqualTo(Map.of("LANG", MISSING_LOCALE));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void onWindowsTheExitCodeIsTheExitCodeOfTheCommand() throws Exception {
        EndedProcess process = run(WINDOWS_LAUNCHER, List.of("sh", "-c", "exit 7"), System.getenv());

        assertThat(process.exitCode()).isEqualTo(7);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void onWindowsTheArgumentsArriveWithNoChange() throws Exception {
        List<String> arguments = List.of("a \"quoted\" word", "back\\slash", "end\\", "end with space\\",
                "\\\"", "", "it's");
        List<String> command = new ArrayList<>(List.of("sh", "-c", "printf '%s|' \"$@\"", "sh"));
        command.addAll(arguments);

        EndedProcess process = run(WINDOWS_LAUNCHER, command, System.getenv());

        assertThat(process.output()).isEqualTo(String.join("|", arguments) + "|");
    }

    @Test
    void onLinuxSetsidStartsTheCommandWithTheGivenEnvironment() {
        ProcessBuilder builder = LINUX_LAUNCHER.prepare(List.of("sh", "-c", "true"), Map.of("LANG", MISSING_LOCALE));

        assertThat(builder.command()).containsExactly("setsid", "--wait", "sh", "-c", "true");
        assertThat(builder.environment()).isEqualTo(Map.of("LANG", MISSING_LOCALE));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void onLinuxTheCommandLeadsItsProcessGroup() throws Exception {
        EndedProcess process = run(LINUX_LAUNCHER, List.of("sh", "-c", PRINT_PROCESS_GROUP), Map.of("PATH", PATH));

        assertThat(process.output().strip()).isEqualTo(Long.toString(process.processId()));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void onMacosTheCommandLeadsItsProcessGroup() throws Exception {
        EndedProcess process = run(MACOS_LAUNCHER, List.of("sh", "-c", PRINT_PROCESS_GROUP), Map.of("PATH", PATH));

        assertThat(process.output().strip()).isEqualTo(Long.toString(process.processId()));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void onMacosPerlStartsWithALocaleThatTheSystemDoesNotHave() throws Exception {
        EndedProcess process = run(MACOS_LAUNCHER, List.of("sh", "-c", "echo started"),
                Map.of("PATH", PATH, "LANG", MISSING_LOCALE));

        assertThat(process.exitCode()).isZero();
        assertThat(process.output()).isEqualTo("started\n");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void onMacosTheCommandGetsTheLocaleOfTheEnvironment() throws Exception {
        EndedProcess process = run(MACOS_LAUNCHER, List.of("env"),
                Map.of("PATH", PATH, "LANG", MISSING_LOCALE, "LC_ALL", "en_US.UTF-8"));

        assertThat(process.outputLines())
                .containsExactlyInAnyOrder("PATH=" + PATH, "LANG=" + MISSING_LOCALE, "LC_ALL=en_US.UTF-8");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void onMacosTheCommandGetsNoLocaleThatTheEnvironmentDoesNotHave() throws Exception {
        EndedProcess process = run(MACOS_LAUNCHER, List.of("env"), Map.of("PATH", PATH, "LANG", MISSING_LOCALE));

        assertThat(process.outputLines()).containsExactlyInAnyOrder("PATH=" + PATH, "LANG=" + MISSING_LOCALE);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void onMacosTheExitCodeIsTheExitCodeOfTheCommand() throws Exception {
        EndedProcess process = run(MACOS_LAUNCHER, List.of("sh", "-c", "exit 7"), Map.of("PATH", PATH));

        assertThat(process.exitCode()).isEqualTo(7);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void onMacosAMissingCommandGivesTheExitCodeOfTheShell() throws Exception {
        EndedProcess process = run(MACOS_LAUNCHER, List.of("no-such-command-of-the-factory"), Map.of("PATH", PATH));

        assertThat(process.exitCode()).isEqualTo(127);
        assertThat(process.output()).startsWith("Cannot run no-such-command-of-the-factory: ");
    }

    private static EndedProcess run(ProcessGroupLauncher launcher, List<String> command,
                                    Map<String, String> environment) throws IOException, InterruptedException {
        ProcessBuilder builder = launcher.prepare(command, environment);
        builder.redirectErrorStream(true);
        builder.redirectInput(ProcessBuilder.Redirect.from(OperatingSystem.detect().nullDevice()));
        Process process = launcher.start(builder);
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new EndedProcess(process.pid(), process.waitFor(), output);
    }
}
