# On Windows, the sh of Git for Windows runs the build command and the hooks

The worker on Windows requires Git for Windows, and it runs the build command and the gatekeeper hooks with the
`sh` of Git for Windows, not with `cmd /c`. Thus one definition, for example `build.command: ./mvnw verify`, works
for factories on Linux, macOS, and Windows that share one repository.

The worker finds this `sh` itself. A `sh` on the `PATH` comes first. Else, the worker goes up from the folder of
`git.exe` to the root of Git for Windows, and it uses `bin\sh.exe`. That program puts the folders of the Unix
programs on the `PATH` of the build. Git runs the hooks with its own `sh`, so the hooks need no `sh` on the `PATH`.

## Considered Options

- **`cmd /c` on Windows.** We rejected it. A definition for `cmd` does not run on Linux or macOS, so the factories of
  one repository would need a different definition for each operating system.
- **`sh` on the `PATH` only.** We rejected it. The installer of Git for Windows puts only its folder `cmd` on the
  `PATH` by default, and that folder has no `sh.exe`. Thus a worker that starts from PowerShell or cmd did not
  find `sh`.
- **The output of `git --exec-path`.** We rejected it. The start check would run `git` before the worker starts,
  and the folder of `git.exe` gives the same root of Git for Windows.
