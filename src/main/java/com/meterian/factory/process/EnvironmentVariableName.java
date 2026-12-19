package com.meterian.factory.process;

import java.util.Locale;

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
}
