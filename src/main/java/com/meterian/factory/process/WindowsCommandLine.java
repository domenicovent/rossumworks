package com.meterian.factory.process;

import java.util.regex.Pattern;

/**
 * Quotes the arguments of a command for the command line of Windows. Windows gives a program one command line, and
 * the program splits it with the rules of the Microsoft C runtime. The sh of Git for Windows uses the same rules.
 * Java does not escape a double quote in an argument, but it passes an argument in double quotes with no change.
 * The property jdk.lang.Process.allowAmbiguousCommands=false of Java refuses such an argument, so the worker needs
 * the default value of that property.
 */
final class WindowsCommandLine {

    private static final Pattern SAFE_ARGUMENT = Pattern.compile("[A-Za-z0-9_./:=,+@%-]+");
    private static final char QUOTE = '"';
    private static final char BACKSLASH = '\\';

    private WindowsCommandLine() {
    }

    /** An argument of only safe characters needs no quotes, for example -c. */
    static String quote(String argument) {
        if (SAFE_ARGUMENT.matcher(argument).matches()) {
            return argument;
        }
        StringBuilder quoted = new StringBuilder().append(QUOTE);
        int backslashes = 0;
        for (char character : argument.toCharArray()) {
            if (character == BACKSLASH) {
                backslashes++;
                continue;
            }
            if (character == QUOTE) {
                appendBackslashes(quoted, 2 * backslashes + 1);
            } else {
                appendBackslashes(quoted, backslashes);
            }
            quoted.append(character);
            backslashes = 0;
        }
        appendBackslashes(quoted, 2 * backslashes);
        return quoted.append(QUOTE).toString();
    }

    private static void appendBackslashes(StringBuilder quoted, int count) {
        quoted.repeat(BACKSLASH, count);
    }
}
