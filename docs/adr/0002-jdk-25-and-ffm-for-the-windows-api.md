# JDK 25 and the FFM API for the calls to the Windows API

On Windows, the worker ends a process and its descendants with a Job Object, and Java calls the Windows API for it
with the FFM API. The FFM API is final from JDK 22, so the project moves from JDK 21 to JDK 25, the current LTS.
The native programs for Linux and macOS move to GraalVM CE 25 with it. The jar declares
`Enable-Native-Access: ALL-UNNAMED` in its manifest, so `java -jar` prints no warning about native access.

## Considered Options

- **JNA on JDK 21.** It needs no JDK move. We rejected it for three reasons. The project must move to a supported
  LTS anyway, and the Windows work is a good time for that move. FFM is the standard Java API, and JNA is an older
  library. FFM is one dependency less, also when live mode later adds a library for the pseudo-terminal.
- **No native call.** The worker reads the descendants with `ProcessHandle` and ends each one. A process that
  starts during the stop escapes, so we rejected it.

## Consequences

The build, the jar, and the CI workflows need a JDK 25 or later. The move is a separate first ticket, so that a
problem of GraalVM 25 shows before any Windows code exists.
