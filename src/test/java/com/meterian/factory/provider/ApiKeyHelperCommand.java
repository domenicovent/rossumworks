package com.meterian.factory.provider;

import com.meterian.factory.process.OperatingSystem;
import java.nio.file.Path;
import java.util.List;

/** The command that runs the apiKeyHelper script in the tests. */
final class ApiKeyHelperCommand {

    private ApiKeyHelperCommand() {
    }

    /** Windows cannot start a shell script directly, so there the sh of Git for Windows runs it. */
    static List<String> create(Path helper) {
        if (OperatingSystem.isThisWindows()) {
            return List.of("sh", helper.toString());
        }
        return List.of(helper.toString());
    }
}
