package com.meterian.factory.process;

import java.util.List;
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
        String comparableName = EnvironmentVariableName.toComparableForm(name, operatingSystem);
        return CREDENTIAL_PREFIXES.stream().anyMatch(comparableName::startsWith);
    }
}
