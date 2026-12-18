package com.meterian.factory.testing;

import static org.assertj.core.api.Assertions.assertThat;

import com.meterian.factory.process.OperatingSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes the fake programs that the start checks find on the PATH. */
public final class FakePrograms {

    private FakePrograms() {
    }

    /** On Windows, the start check finds a program only with an extension of PATHEXT. */
    public static String createFileName(String command) {
        return OperatingSystem.detect() == OperatingSystem.WINDOWS ? command + ".exe" : command;
    }

    public static Path write(Path folder, String command) throws IOException {
        Path program = Files.writeString(folder.resolve(createFileName(command)), "#!/bin/sh\n");
        assertThat(program.toFile().setExecutable(true)).isTrue();
        return program;
    }
}
