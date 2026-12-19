package com.meterian.factory.process;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Removes the Anthropic credentials from the environment of a child process, so that only claude gets the key,
 * and only through the provider.
 */
public final class ChildEnvironment {

    private static final List<String> CREDENTIAL_PREFIXES = List.of("ANTHROPIC_", "CLAUDE_CODE_USE_");

    private ChildEnvironment() {
    }

    /** Removes, in place, each variable that has a credential prefix. */
    public static void removeAnthropicCredentials(Map<String, String> environment) {
        removeAnthropicCredentials(environment, OperatingSystem.detect());
    }

    static void removeAnthropicCredentials(Map<String, String> environment, OperatingSystem operatingSystem) {
        environment.keySet().removeIf(name -> hasCredentialPrefix(name, operatingSystem));
    }

    /** True when the name starts with a credential prefix. */
    public static boolean hasCredentialPrefix(String name, OperatingSystem operatingSystem) {
        String comparableName = toComparableName(name, operatingSystem);
        return CREDENTIAL_PREFIXES.stream().anyMatch(comparableName::startsWith);
    }

    /**
     * The form of a variable name to compare with an upper-case name. On Windows, the names of the environment
     * variables are not case-sensitive, so gh_token and GH_TOKEN are the same variable.
     */
    public static String toComparableName(String name, OperatingSystem operatingSystem) {
        return operatingSystem == OperatingSystem.WINDOWS ? name.toUpperCase(Locale.ROOT) : name;
    }
}
