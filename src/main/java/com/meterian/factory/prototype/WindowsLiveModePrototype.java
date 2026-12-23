package com.meterian.factory.prototype;

import com.meterian.factory.agent.ClaudeCommand;
import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Throwaway prototype of #13. It answers one question: can the live mode work on Windows with Remote Control?
 * It starts claude.exe in ConPTY with pty4j, reads the screen with jediterm, answers the trust prompt, and prints
 * the Remote Control link. Run it from the shaded jar:
 * {@code java -cp target/rossumworks-*.jar com.meterian.factory.prototype.WindowsLiveModePrototype
 * <worktree> <session-id> <minutes-to-keep-open>}.
 */
public final class WindowsLiveModePrototype {

    private static final int SCREEN_WIDTH = 200;
    private static final int SCREEN_HEIGHT = 50;
    private static final Duration OPEN_TIMEOUT = Duration.ofSeconds(90);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(500);
    private static final Duration TRUST_PROMPT_SETTLE_TIME = Duration.ofSeconds(1);
    private static final Duration TRUST_ANSWER_RETRY_TIME = Duration.ofSeconds(3);
    private static final Pattern LINK = Pattern.compile("https://claude\\.ai/code/session_[A-Za-z0-9]+");
    private static final String LINK_LINE = "/remote-control is active";
    private static final String TRUST_PROMPT = "trust this folder";
    private static final String SELECTED_CHOICE_MARK = "\u276F";
    private static final int TRUST_PROMPT_LINES = 5;
    private static final String CHROME_DIALOG = "Claude in Chrome extension detected";
    private static final Path SCREEN_LOG = Path.of("target", "prototype-screens.log");

    private final ScreenEmulator screen;
    private final PtyProcess process;
    private String lastLoggedScreen = "";

    private WindowsLiveModePrototype(ScreenEmulator screen, PtyProcess process) {
        this.screen = screen;
        this.process = process;
    }

    public static void main(String[] arguments) throws Exception {
        Path worktree = Path.of(arguments[0]).toRealPath();
        UUID sessionId = UUID.fromString(arguments[1]);
        Duration keepOpenTime = Duration.ofMinutes(Long.parseLong(arguments[2]));
        Files.deleteIfExists(SCREEN_LOG);
        reportWherePty4jComesFrom();
        PtyProcess process = startClaude(worktree, sessionId);
        reportTheNativeFolder();
        ScreenEmulator screen = new ScreenEmulator(new ConPtyConnector(process), SCREEN_WIDTH, SCREEN_HEIGHT);
        screen.start();
        WindowsLiveModePrototype prototype = new WindowsLiveModePrototype(screen, process);
        try {
            report("LINK " + prototype.waitForTheLink());
            prototype.keepOpen(keepOpenTime);
        } finally {
            prototype.stopClaude();
        }
    }

    private static PtyProcess startClaude(Path worktree, UUID sessionId) throws IOException {
        List<String> command = createCommand(sessionId);
        report("COMMAND " + command);
        return new PtyProcessBuilder(command.toArray(String[]::new))
                .setDirectory(worktree.toString())
                .setEnvironment(ClaudeCommand.environment(System.getenv()))
                .setInitialColumns(SCREEN_WIDTH)
                .setInitialRows(SCREEN_HEIGHT)
                .setUseWinConPty(true)
                .start();
    }

    /** The same arguments as TmuxLiveSessions, without the settings file and the live plugin of the factory. */
    private static List<String> createCommand(UUID sessionId) {
        List<String> command = new ArrayList<>();
        command.add(findClaudeExecutable().toString());
        command.addAll(List.of("--resume", sessionId.toString()));
        command.addAll(List.of("--remote-control", "Fix #13"));
        command.addAll(ClaudeCommand.humanLanguageArguments());
        command.addAll(List.of("--allowedTools", "Read", "Bash(git status:*)"));
        command.addAll(List.of("--disallowedTools", "WebFetch"));
        return command;
    }

    private static Path findClaudeExecutable() {
        return Stream.of(System.getenv("PATH").split(File.pathSeparator))
                .map(folder -> Path.of(folder, "claude.exe"))
                .filter(Files::isRegularFile)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No claude.exe on the PATH."));
    }

    private static void reportWherePty4jComesFrom() {
        report("PTY4J FROM " + PtyProcessBuilder.class.getProtectionDomain().getCodeSource().getLocation());
    }

    private static void reportTheNativeFolder() throws IOException {
        try (Stream<Path> folders = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            folders.filter(folder -> folder.getFileName().toString().startsWith("pty4j-"))
                    .forEach(folder -> report("NATIVE FOLDER " + folder + " " + listFileNames(folder)));
        }
    }

    private static List<String> listFileNames(Path folder) {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).toList();
        } catch (IOException exception) {
            return List.of(exception.getMessage());
        }
    }

    /** Claude loses the keys of the first moment, so the prototype answers only a prompt that stays. */
    private String waitForTheLink() throws IOException, InterruptedException {
        long deadline = System.nanoTime() + OPEN_TIMEOUT.toNanos();
        long promptSeenSince = 0;
        long lastAnswerAt = 0;
        long lastChromeAnswerAt = 0;
        while (System.nanoTime() < deadline) {
            String text = readTheScreen();
            Optional<String> link = findTheLink(text);
            if (link.isPresent()) {
                return link.get();
            }
            verifyThatClaudeRuns();
            long now = System.nanoTime();
            if (text.contains(CHROME_DIALOG) && isAnswerLost(now, lastChromeAnswerAt)) {
                screen.pressEscape();
                lastChromeAnswerAt = now;
                report("CHROME DIALOG ANSWERED WITH Escape");
            } else if (!showsTheTrustPrompt(text)) {
                promptSeenSince = 0;
            } else if (promptSeenSince == 0) {
                promptSeenSince = now;
                report("TRUST PROMPT SEEN");
            } else if (isTimeToAnswer(now, promptSeenSince, lastAnswerAt)) {
                answerTheTrustPrompt(text);
                lastAnswerAt = now;
            }
            Thread.sleep(POLL_INTERVAL.toMillis());
        }
        throw new IllegalStateException("No Remote Control link in " + OPEN_TIMEOUT.toSeconds() + " seconds.");
    }

    private void keepOpen(Duration keepOpenTime) throws IOException, InterruptedException {
        report("OPEN FOR " + keepOpenTime.toMinutes() + " MINUTES: open the link in claude.ai and on the phone");
        long deadline = System.nanoTime() + keepOpenTime.toNanos();
        while (System.nanoTime() < deadline && process.isAlive()) {
            readTheScreen();
            Thread.sleep(POLL_INTERVAL.toMillis());
        }
    }

    private void stopClaude() throws InterruptedException {
        process.destroy();
        boolean ended = process.waitFor(10, TimeUnit.SECONDS);
        report("CLAUDE ENDED " + ended + ", EXIT VALUE " + (ended ? process.exitValue() : "none"));
    }

    private void verifyThatClaudeRuns() {
        if (!process.isAlive()) {
            throw new IllegalStateException("Claude ended with the exit value " + process.exitValue() + ".");
        }
    }

    /** Each new screen goes to the screen log, so that the record shows what the worker saw. */
    private String readTheScreen() throws IOException {
        String text = screen.screenText().lines().map(String::stripTrailing)
                .reduce("", (screenSoFar, line) -> screenSoFar + line + "\n");
        if (!text.equals(lastLoggedScreen)) {
            lastLoggedScreen = text;
            Files.writeString(SCREEN_LOG, "===== " + LocalTime.now() + "\n" + text, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        return text;
    }

    private static Optional<String> findTheLink(String text) {
        Optional<String> link = Optional.empty();
        for (String line : text.lines().filter(line -> line.contains(LINK_LINE)).toList()) {
            Matcher matcher = LINK.matcher(line);
            if (matcher.find()) {
                link = Optional.of(matcher.group());
            }
        }
        return link;
    }

    private static boolean showsTheTrustPrompt(String text) {
        List<String> lines = text.lines().filter(line -> !line.isBlank()).toList();
        List<String> lastLines = lines.subList(Math.max(0, lines.size() - TRUST_PROMPT_LINES), lines.size());
        return lastLines.stream().anyMatch(line -> line.contains(TRUST_PROMPT));
    }

    private static boolean isTimeToAnswer(long now, long promptSeenSince, long lastAnswerAt) {
        boolean promptSettled = now - promptSeenSince >= TRUST_PROMPT_SETTLE_TIME.toNanos();
        return promptSettled && isAnswerLost(now, lastAnswerAt);
    }

    private static boolean isAnswerLost(long now, long lastAnswerAt) {
        return lastAnswerAt == 0 || now - lastAnswerAt >= TRUST_ANSWER_RETRY_TIME.toNanos();
    }

    private void answerTheTrustPrompt(String text) {
        boolean yesIsSelected = text.lines()
                .anyMatch(line -> line.contains(SELECTED_CHOICE_MARK) && line.contains(TRUST_PROMPT));
        if (!yesIsSelected) {
            screen.pressDown();
        }
        screen.pressEnter();
        report("TRUST PROMPT ANSWERED WITH " + (yesIsSelected ? "Enter" : "Down and Enter"));
    }

    private static void report(String message) {
        System.out.println(LocalTime.now() + " " + message);
    }
}
