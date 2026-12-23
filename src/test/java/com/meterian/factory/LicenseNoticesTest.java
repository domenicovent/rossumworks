package com.meterian.factory;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** The jar takes the resources of the classpath, so the license notices of the libraries must be there. */
class LicenseNoticesTest {

    @Test
    void theJarHasTheEclipsePublicLicenseOfPty4j() throws IOException {
        assertThat(readResource("/META-INF/licenses/pty4j/LICENSE.txt")).startsWith("Eclipse Public License - v 1.0");
        assertThat(readResource("/META-INF/licenses/pty4j/NOTICE.txt")).contains("JNA");
    }

    @Test
    void theJarHasTheApacheLicenseOfJediterm() throws IOException {
        assertThat(readResource("/META-INF/licenses/jediterm/LICENSE-APACHE-2.0.txt"))
                .contains("Apache License", "Version 2.0, January 2004");
        assertThat(readResource("/META-INF/licenses/jediterm/NOTICE.txt"))
                .contains("RossumWorks selects the Apache 2.0 License.");
    }

    private static String readResource(String name) throws IOException {
        try (InputStream input = LicenseNoticesTest.class.getResourceAsStream(name)) {
            assertThat(input).as(name).isNotNull();
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
