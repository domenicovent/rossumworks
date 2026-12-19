package com.meterian.factory.build;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.meterian.factory.definition.BuildDefinition;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildRunnerTest {

    @TempDir
    Path worktree;

    @Test
    void stopBuildEndsTheRunningBuildOfTheWorktreeWithAllItsProcesses() throws Exception {
        BuildRunner runner = new BuildRunner();
        CompletableFuture<BuildOutcome> running = CompletableFuture.supplyAsync(
                () -> runner.run(worktree, target("sleep 60 & touch started; wait", Map.of())));
        waitForFile(worktree.resolve("started"));
        List<ProcessHandle> childProcessesOfTheTest = ProcessHandle.current().descendants().toList();

        runner.stopBuild(worktree);

        BuildOutcome outcome = running.get(5, TimeUnit.SECONDS);
        assertTrue(outcome.stopped());
        assertFalse(outcome.passed());
        assertAllEnded(childProcessesOfTheTest);
    }

    @Test
    void runsNoBuildAfterTheStopOfAllBuilds() {
        BuildRunner runner = new BuildRunner();
        runner.stopAllBuilds();

        BuildOutcome outcome = runner.run(worktree, target("touch ran", Map.of()));

        assertTrue(outcome.stopped());
        assertFalse(Files.exists(worktree.resolve("ran")));
    }

    @Test
    void aFinishedBuildIsNotStopped() {
        BuildOutcome outcome = new BuildRunner().run(worktree, target("exit 1", Map.of()));

        assertFalse(outcome.stopped());
    }

    @Test
    void passesOnExitZero() {
        BuildOutcome outcome = new BuildRunner().run(worktree, target("true", Map.of()));

        assertTrue(outcome.passed());
    }

    @Test
    void failsOnANonZeroExitWithTheTail() {
        BuildOutcome outcome = new BuildRunner().run(worktree, target("seq 1 500; exit 1", Map.of()));

        assertFalse(outcome.passed());
        assertTrue(outcome.outputTail().startsWith("301\n"));
        assertEquals(200, outcome.outputTail().lines().count());
    }

    @Test
    void addsTheBuildEnvironment() {
        BuildOutcome outcome = new BuildRunner().run(worktree,
                target("test \"$LANG\" = C.utf8", Map.of("LANG", "C.utf8")));

        assertTrue(outcome.passed());
    }

    @Test
    void removesTheCredentialVariables() {
        BuildRunner runner = new BuildRunner(Map.of("PATH", System.getenv("PATH"), "GH_TOKEN", "secret",
                "ANTHROPIC_API_KEY", "secret"));

        BuildOutcome outcome = runner.run(worktree,
                target("test -z \"$GH_TOKEN\" && test -z \"$ANTHROPIC_API_KEY\"", Map.of()));

        assertTrue(outcome.passed());
    }

    @Test
    void doesNotWaitForABackgroundProcess() {
        BuildOutcome outcome = new BuildRunner().run(worktree, target("sleep 30 & echo done", Map.of()));

        assertTrue(outcome.passed());
        assertTrue(outcome.outputTail().contains("done"));
    }

    @Test
    void removesCredentialVariablesGivenByTheBuildEnvironment() {
        BuildOutcome outcome = new BuildRunner().run(worktree,
                target("test -z \"$GH_TOKEN\" && test -z \"$ANTHROPIC_API_KEY\"",
                        Map.of("GH_TOKEN", "x", "ANTHROPIC_API_KEY", "y")));

        assertTrue(outcome.passed());
    }

    @Test
    void endsTheBuildWithAllItsProcessesWhenTheCallingThreadIsInterrupted() throws Exception {
        CompletableFuture<BuildOutcome> running = new CompletableFuture<>();
        Thread caller = Thread.ofVirtual().start(() -> running.complete(new BuildRunner().run(worktree,
                target("sleep 30 & touch started; wait", Map.of()))));
        waitForFile(worktree.resolve("started"));
        List<ProcessHandle> childProcessesOfTheTest = ProcessHandle.current().descendants().toList();

        caller.interrupt();

        BuildOutcome outcome = running.get(5, TimeUnit.SECONDS);
        assertFalse(outcome.passed());
        assertEquals("The build was interrupted.", outcome.outputTail());
        assertAllEnded(childProcessesOfTheTest);
    }

    @Test
    void runsACommandWithTheSyntaxOfSh() {
        BuildOutcome outcome = new BuildRunner().run(worktree,
                target("for word in a b; do printf '%s' \"$word\" >> words; done; test \"$(cat words)\" = ab",
                        Map.of()));

        assertTrue(outcome.passed(), outcome.outputTail());
    }

    @Test
    void capsAnEndlessLine() {
        BuildOutcome outcome = new BuildRunner().run(worktree,
                target("head -c 1000000 /dev/zero | tr '\\0' x", Map.of()));

        assertTrue(outcome.passed());
        assertEquals(10_000, outcome.outputTail().length());
    }

    @Test
    void letsTheMachineReplaceAVariableOfTheDefinition() {
        BuildDefinition build = new BuildDefinition("test \"$LANG\" = C.utf8 && test \"$JAVA_HOME\" = /opt/jdk",
                Map.of("LANG", "en_US.UTF-8", "JAVA_HOME", "/opt/jdk"));

        BuildOutcome outcome = new BuildRunner().run(worktree,
                BuildSettings.combine(build, Map.of("LANG", "C.utf8")));

        assertTrue(outcome.passed());
    }

    /** The tests run one after the other, so the child processes of the test are the processes of the build. */
    private void assertAllEnded(List<ProcessHandle> processes) throws InterruptedException {
        assertFalse(processes.isEmpty());
        for (int attempt = 0; attempt < 40 && processes.stream().anyMatch(ProcessHandle::isAlive); attempt++) {
            Thread.sleep(50);
        }
        assertTrue(processes.stream().noneMatch(ProcessHandle::isAlive));
    }

    private void waitForFile(Path file) throws InterruptedException {
        for (int attempt = 0; attempt < 400 && Files.notExists(file); attempt++) {
            Thread.sleep(50);
        }
        assertTrue(Files.exists(file));
    }

    private BuildSettings target(String buildCommand, Map<String, String> buildEnvironment) {
        return new BuildSettings(buildCommand, buildEnvironment);
    }
}
