package com.meterian.factory.process;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The expected values follow the rules of the Microsoft C runtime for the command line. */
class WindowsCommandLineTest {

    @Test
    void aSafeArgumentGetsNoQuotes() {
        assertThat(WindowsCommandLine.quote("-c")).isEqualTo("-c");
        assertThat(WindowsCommandLine.quote("./mvnw")).isEqualTo("./mvnw");
    }

    @Test
    void anArgumentWithASpaceGetsQuotes() {
        assertThat(WindowsCommandLine.quote("./mvnw verify")).isEqualTo("\"./mvnw verify\"");
    }

    @Test
    void anEmptyArgumentGetsQuotes() {
        assertThat(WindowsCommandLine.quote("")).isEqualTo("\"\"");
    }

    @Test
    void aQuoteInTheArgumentGetsABackslash() {
        assertThat(WindowsCommandLine.quote("say \"hi\"")).isEqualTo("\"say \\\"hi\\\"\"");
    }

    @Test
    void theBackslashesBeforeAQuoteAreDoubled() {
        assertThat(WindowsCommandLine.quote("a\\\"b")).isEqualTo("\"a\\\\\\\"b\"");
    }

    @Test
    void theBackslashesAtTheEndAreDoubled() {
        assertThat(WindowsCommandLine.quote("folder\\")).isEqualTo("\"folder\\\\\"");
    }

    @Test
    void aBackslashInTheMiddleStaysSingle() {
        assertThat(WindowsCommandLine.quote("C:\\work folder")).isEqualTo("\"C:\\work folder\"");
    }
}
