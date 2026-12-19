package com.meterian.factory.process;

import java.io.File;
import java.util.Locale;

/** The systems where the worker runs. */
public enum OperatingSystem {

    LINUX,
    MACOS,
    WINDOWS;

    private static final String NAME_PROPERTY = "os.name";
    private static final String MACOS_NAME_START = "mac";
    private static final String WINDOWS_NAME_START = "windows";
    private static final String POSIX_NULL_DEVICE = "/dev/null";
    private static final String WINDOWS_NULL_DEVICE = "NUL";

    /** The file that gives no input. Windows has no /dev/null, but it has the device NUL. */
    public File nullDevice() {
        return new File(this == WINDOWS ? WINDOWS_NULL_DEVICE : POSIX_NULL_DEVICE);
    }

    public static OperatingSystem detect() {
        return parseName(System.getProperty(NAME_PROPERTY));
    }

    /** The worker runs on Windows. */
    public static boolean isThisWindows() {
        return detect() == WINDOWS;
    }

    /**
     * Java gives the name "Mac OS X" on macOS, and a name such as "Windows 11" on Windows. Each other name gets
     * the way of Linux.
     */
    static OperatingSystem parseName(String name) {
        String lowerCaseName = name.toLowerCase(Locale.ROOT);
        if (lowerCaseName.startsWith(MACOS_NAME_START)) {
            return MACOS;
        }
        if (lowerCaseName.startsWith(WINDOWS_NAME_START)) {
            return WINDOWS;
        }
        return LINUX;
    }
}
