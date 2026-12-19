#!/bin/sh
# Test double of the claude command. See the FAKE_CLAUDE_* variables.

# On Windows, the sh of Git for Windows gives the Windows process ID of a child in the file /proc/ID/winpid.
write_child_id() {
  if [ -r "/proc/$1/winpid" ]; then
    cat "/proc/$1/winpid" > "$FAKE_CLAUDE_CHILD_PID_FILE"
  else
    echo "$1" > "$FAKE_CLAUDE_CHILD_PID_FILE"
  fi
}

printf '%s\n' "$@" > "$FAKE_CLAUDE_ARGUMENTS"
env > "$FAKE_CLAUDE_ENVIRONMENT"
if [ -n "$FAKE_CLAUDE_PROMPT" ]; then
  cat > "$FAKE_CLAUDE_PROMPT"
fi
if [ "$FAKE_CLAUDE_BACKGROUND_CHILD" = 1 ]; then
  sleep 30 &
  write_child_id $!
fi
first_line=true
while IFS= read -r line; do
  printf '%s\n' "$line"
  if [ "$first_line" = true ] && [ -n "$FAKE_CLAUDE_SLEEP" ]; then
    sleep "$FAKE_CLAUDE_SLEEP"
  fi
  first_line=false
done < "$FAKE_CLAUDE_STREAM"
if [ "$FAKE_CLAUDE_LATE_CHILD" = 1 ]; then
  sleep 30 &
  write_child_id $!
  wait
fi
exit "${FAKE_CLAUDE_EXIT:-0}"
