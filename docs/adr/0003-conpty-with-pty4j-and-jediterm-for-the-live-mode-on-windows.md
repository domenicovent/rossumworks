# On Windows, the live session runs in ConPTY with pty4j, and jediterm reads its screen

On Windows there is no `tmux`, so the worker opens the live session in ConPTY, the pseudo-terminal of Windows.
The class `ConPtyLiveSessions` implements `LiveSessions`, next to `TmuxLiveSessions`. `pty4j` (JetBrains, EPL-1.0)
starts `claude.exe` in ConPTY. The core of `jediterm` (JetBrains, LGPL-3.0 or Apache-2.0) turns the raw VT output
into screen text, the same text that `tmux capture-pane` gives. The factory takes the Apache-2.0 option of
`jediterm`. The jar contains the license notices of both libraries in `META-INF/licenses/`.

The rule for the live mode on Windows: it gives the same features to the user as the live mode with `tmux`, with a
comparable result. It does not copy how `TmuxLiveSessions` works. The prototype #13 showed that Remote Control
works from a session in ConPTY, in claude.ai and in the phone app.

What is the same as with `tmux`:

- The command: `--resume` with the session ID of the record, `--remote-control`, the settings file, the live
  plugin, the language rule, and the tool lists. On Windows, the command also gets `--no-chrome`, because Claude
  shows a dialog about the Chrome extension, and then the conversation does not open.
- The environment: the filter of the agent sessions, with no GitHub token and no Anthropic credential.
- The rules for the screen, in `RemoteControlLinkWaiter`: the worker answers the trust prompt with Down and Enter,
  again when Claude loses the keys, and it reads the link on the status line of Remote Control.

What is different:

- The live process is a child of the worker, in a Job Object. `pty4j` starts the process suspended, so the process
  joins the job before it runs. A stop of the worker ends the process with all its descendants.
- A session is open while the worker holds its process. No session outlives the worker.
- Remote Control is the only way in. The board shows the button Browser, and no button Terminal.
- `pty4j` copies its native files from the jar into `<work folder>/pty4j`, and not into a new temporary folder at
  each start.

## Considered Options

- **WinPty, the default of `pty4j`.** We rejected it. ConPTY is the pseudo-terminal of Windows 10 and later, and
  the prototype used it.
- **A web terminal in the board.** We rejected it, because Remote Control works on Windows. It stays the
  alternative if Remote Control does not work on Windows in the future.
- **`tmux` in WSL or in the MSYS of Git for Windows.** We rejected it. `claude.exe` is a Windows program, and the
  worker would need one more environment to install and to check.
- **Our own VT parser.** We rejected it. Claude Code draws its screen with cursor moves and partial updates, so the
  text of the raw output is not the text of the screen.

## Consequences

- `jediterm-core` is not on Maven Central. The build gets it from the JetBrains repository `intellij-dependencies`.
- `pty4j` brings Kotlin, JNA, and the native files of all operating systems. The jar grows by about 8 MB.
- `pty4j` logs with SLF4J, so the jar contains the NOP provider of SLF4J.
- The native programs of Linux and macOS never start the classes of `pty4j`, because only Windows uses them.
