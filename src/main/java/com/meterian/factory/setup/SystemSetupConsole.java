package com.meterian.factory.setup;

import java.io.Console;
import java.util.Optional;

/** The console of the process. It is not interactive when the process has no terminal. */
public final class SystemSetupConsole implements SetupConsole {

    private final Console console = System.console();

    /** The process can have a console also without a terminal, so the console must also be a terminal. */
    @Override
    public boolean isInteractive() {
        return console != null && console.isTerminal();
    }

    @Override
    public String ask(String question, String defaultAnswer) throws SetupException {
        String suffix = defaultAnswer.isEmpty() ? "" : " [" + defaultAnswer + "]";
        String answer = console.readLine("%s%s: ", question, suffix);
        if (answer == null) {
            throw new SetupException(INPUT_ENDED);
        }
        return answer.isBlank() ? defaultAnswer : answer.strip();
    }

    @Override
    public Optional<char[]> readPassword(String prompt) {
        return console == null ? Optional.empty() : Optional.ofNullable(console.readPassword("%s", prompt));
    }

    @Override
    public void show(String line) {
        System.out.println(line);
    }
}
