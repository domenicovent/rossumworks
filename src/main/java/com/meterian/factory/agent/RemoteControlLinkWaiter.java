package com.meterian.factory.agent;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;

/**
 * Waits until the screen of a live session shows the Remote Control link, and answers the trust prompt of Claude
 * Code before the link shows. The rules are the same with tmux and with ConPTY.
 */
final class RemoteControlLinkWaiter {

    private static final Duration POLL_INTERVAL = Duration.ofMillis(500);
    private static final String LINK_LINE = "/remote-control is active";
    private static final String TRUST_PROMPT = "trust this folder";
    private static final String SELECTED_CHOICE_MARK = "\u276F";
    private static final int TRUST_PROMPT_LINES = 5;
    private static final Duration TRUST_PROMPT_SETTLE_TIME = Duration.ofSeconds(1);
    private static final Duration TRUST_ANSWER_RETRY_TIME = Duration.ofSeconds(3);

    private final Duration openTimeout;

    RemoteControlLinkWaiter(Duration openTimeout) {
        this.openTimeout = openTimeout;
    }

    /**
     * Claude shows the trust prompt before it reads the keys, and it loses the keys of that time. So the worker
     * answers only a prompt that stays on the screen, and it answers again when the prompt does not go away.
     */
    String waitForTheLink(LiveScreen screen) throws LiveSessionException {
        long deadline = System.nanoTime() + openTimeout.toNanos();
        long promptSeenSince = 0;
        long lastAnswerAt = 0;
        while (true) {
            String text = screen.readText();
            Optional<String> link = findTheLink(text);
            if (link.isPresent()) {
                return link.get();
            }
            long now = System.nanoTime();
            if (!showsTheTrustPrompt(text)) {
                promptSeenSince = 0;
            } else if (promptSeenSince == 0) {
                promptSeenSince = now;
            } else if (isTimeToAnswer(now, promptSeenSince, lastAnswerAt)) {
                answerTheTrustPrompt(screen, text);
                lastAnswerAt = now;
            }
            if (now >= deadline) {
                throw new LiveSessionException("The live session did not show a Remote Control link in "
                        + openTimeout.toSeconds() + " seconds.");
            }
            pauseBeforeTheNextPoll();
        }
    }

    /** Only the status line of Remote Control counts: an old link in the conversation does not. */
    private static Optional<String> findTheLink(String text) {
        Optional<String> link = Optional.empty();
        for (String line : text.lines().filter(line -> line.contains(LINK_LINE)).toList()) {
            Matcher matcher = RemoteControlLink.PATTERN.matcher(line);
            if (matcher.find()) {
                link = Optional.of(matcher.group());
            }
        }
        return link;
    }

    /** Only the last lines count: old text about the trust prompt does not. */
    private static boolean showsTheTrustPrompt(String text) {
        List<String> lines = text.lines().filter(line -> !line.isBlank()).toList();
        List<String> lastLines = lines.subList(Math.max(0, lines.size() - TRUST_PROMPT_LINES), lines.size());
        return lastLines.stream().anyMatch(line -> line.contains(TRUST_PROMPT));
    }

    private static boolean isTimeToAnswer(long now, long promptSeenSince, long lastAnswerAt) {
        boolean promptSettled = now - promptSeenSince >= TRUST_PROMPT_SETTLE_TIME.toNanos();
        boolean answerLost = lastAnswerAt == 0 || now - lastAnswerAt >= TRUST_ANSWER_RETRY_TIME.toNanos();
        return promptSettled && answerLost;
    }

    /**
     * Claude Code accepts the trust prompt with Down, then Enter. When the yes is already selected, the worker sends
     * only Enter.
     */
    private static void answerTheTrustPrompt(LiveScreen screen, String text) throws LiveSessionException {
        if (!isTheYesSelected(text)) {
            screen.pressDown();
        }
        screen.pressEnter();
    }

    private static boolean isTheYesSelected(String text) {
        return text.lines().anyMatch(line -> line.contains(SELECTED_CHOICE_MARK) && line.contains(TRUST_PROMPT));
    }

    private static void pauseBeforeTheNextPoll() throws LiveSessionException {
        try {
            Thread.sleep(POLL_INTERVAL.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new LiveSessionException("The open of the live session was interrupted.", exception);
        }
    }
}
