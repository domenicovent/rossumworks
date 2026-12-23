package com.meterian.factory.process;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The rule to compare the name of an environment variable with an upper-case name. On Windows, the names are not
 * case-sensitive, so gh_token and GH_TOKEN are the same variable.
 */
public final class EnvironmentVariableName {

    private EnvironmentVariableName() {
    }

    /** The form of the name to compare with an upper-case name on the given system. */
    public static String toComparableForm(String name, OperatingSystem operatingSystem) {
        return operatingSystem == OperatingSystem.WINDOWS ? name.toUpperCase(Locale.ROOT) : name;
    }

    /**
     * Reads the variable with the upper-case name. The map of System.getenv() is case-sensitive also on Windows,
     * where PowerShell and cmd give names such as Path.
     */
    public static Optional<String> readValue(Map<String, String> environment, String upperCaseName,
                                             OperatingSystem operatingSystem) {
        return environment.entrySet().stream()
                .filter(variable -> toComparableForm(variable.getKey(), operatingSystem).equals(upperCaseName))
                .map(Map.Entry::getValue)
                .findFirst();
    }
}
