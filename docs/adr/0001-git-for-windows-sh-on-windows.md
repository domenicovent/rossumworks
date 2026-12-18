# On Windows, the sh of Git for Windows runs the build command and the hooks

The worker on Windows requires Git for Windows, and it runs the build command and the gatekeeper hooks with the
`sh` of Git for Windows, not with `cmd /c`. Thus one definition, for example `build.command: ./mvnw verify`, works
for factories on Linux, macOS, and Windows that share one repository.

## Considered Options

- **`cmd /c` on Windows.** We rejected it. A definition for `cmd` does not run on Linux or macOS, so the factories of
  one repository would need a different definition for each operating system.
