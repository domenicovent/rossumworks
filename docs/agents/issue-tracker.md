# Issue tracker: GitHub (the fork)

The issues and the specs of this clone are GitHub issues of the fork `domenicovent/rossumworks`. Use the `gh` CLI
for all operations.

## The two remotes

- `origin` is the upstream repository `MeterianHQ/rossumworks`. Do not file issues there.
- `fork` is the fork `domenicovent/rossumworks`. The issues go there.

The default repository of `gh` in this clone is the fork (`gh repo set-default domenicovent/rossumworks`). Before
the first `gh issue create` of a session, run `gh repo view --json nameWithOwner`. Continue only when the result is
`domenicovent/rossumworks`. When it is a different repository, stop and ask the user. Never file an issue into
`MeterianHQ/rossumworks` or into `mattpocock/skills`.

## Conventions

- **Create an issue**: `gh issue create --title "..." --body "..."`. Use a heredoc for a body with more than one
  line.
- **Read an issue**: `gh issue view <number> --json number,title,body,labels,comments`.
- **List issues**: `gh issue list --state open --json number,title,body,labels,comments --jq '[.[] | {number, title, body, labels: [.labels[].name], comments: [.comments[].body]}]'`.
  Add the necessary `--label` and `--state` filters.
- **Make an issue a sub-issue of a parent**: `gh issue create --parent <parent> ...`, or
  `gh issue edit <parent> --add-sub-issue <child>` after the creation (`gh` 2.94 or later). With an older `gh`, use
  `gh api --method POST repos/domenicovent/rossumworks/issues/<parent>/sub_issues -F sub_issue_id=<child-db-id>`.
  The value is the database id, as in **Blocking** below. When sub-issues are not available, put
  `Part of #<parent>` at the top of the body of the child.
- **Blocking**: use the native issue dependencies of GitHub. The GitHub page shows them. Add a dependency with
  `gh issue create --blocked-by <n>,<n> ...` or `gh issue edit <child> --add-blocked-by <blocker>` (`gh` 2.94 or
  later). With an older `gh`, use
  `gh api --method POST repos/domenicovent/rossumworks/issues/<child>/dependencies/blocked_by -F issue_id=<blocker-db-id>`.
  `<blocker-db-id>` is the numeric database id of the blocker:
  `gh api repos/domenicovent/rossumworks/issues/<n> --jq .id`. It is not the `#number` and not the `node_id`. When
  dependencies are not available, put a line `Blocked by: #<n>, #<n>` at the top of the body of the child. A ticket
  is unblocked when all its blockers are closed.
- **Count open blockers**: `gh api repos/domenicovent/rossumworks/issues/<n> --jq .issue_dependencies_summary.blocked_by`.
  This counts only the open blockers. The value 0 means that the work can start. `gh issue view <n> --json blockedBy`
  also lists the closed blockers, so filter it:
  `--jq '[.blockedBy.nodes[] | select(.state == "OPEN")] | length'`.
- **Comment on an issue**: `gh issue comment <number> --body "..."`.
- **Add or remove labels**: `gh issue edit <number> --add-label "..."` or `--remove-label "..."`.
- **Close**: first write the explanation with `gh issue comment <number> --body "..."`, then run
  `gh issue close <number>`. On an issue that is already closed, `gh issue close --comment` does not write the
  comment, and it still exits with 0.

## Pull requests as a triage surface

**PRs as a request surface: no.** _(Set to `yes` if this repository treats external pull requests as feature
requests. `/triage` reads this flag.)_

When the flag is `yes`, pull requests go through the same labels and states as issues. Use the `gh pr` commands:

- **Read a pull request**: `gh pr view <number>`, then `gh pr view <number> --comments`, and `gh pr diff <number>`
  for the diff. Without a terminal, `--comments` shows only the comments, not the body.
- **List external pull requests for triage**: `gh api --paginate 'repos/{owner}/{repo}/pulls?state=open' --jq '.[] | select(.author_association | IN("OWNER","MEMBER","COLLABORATOR") | not) | {number, title, author: .user.login, author_association, labels: [.labels[].name]}'`.
- **Comment, label, or close**: `gh pr comment`, `gh pr edit --add-label` or `--remove-label`, `gh pr close`.

Issues and pull requests use the same numbers on GitHub, so `#42` can be either. Try `gh pr view 42` first, then
`gh issue view 42`.

## When a skill says "publish to the issue tracker"

Create a GitHub issue on the fork.

## When a skill says "fetch the relevant ticket"

Read it as in **Read an issue** above.

## Wayfinding operations

`/wayfinder` uses these operations. The **map** is one issue. Its **child** issues are the tickets.

- **Map**: one issue with the label `wayfinder:map`. Its body has the sections Notes, Decisions so far, and Fog.
  Create it with `gh issue create --label wayfinder:map`.
- **Child ticket**: an issue that is a GitHub sub-issue of the map. See **Make an issue a sub-issue of a parent**.
  When sub-issues are not available, add the child to a task list in the body of the map, and put `Part of #<map>`
  at the top of the body of the child. The labels are `wayfinder:<type>`: `research`, `prototype`, `grilling`, or
  `task`. When a developer claims the ticket, the ticket gets that developer as its assignee.
- **Blocking**: see **Blocking** in Conventions.
- **Frontier query**: list the open sub-issues of the map that have no assignee and no open blocker, in the order
  of the map. The first one is the next ticket.
  `gh api --paginate repos/{owner}/{repo}/issues/<map>/sub_issues --jq '.[] | select(.state == "open" and (.assignees | length) == 0 and .issue_dependencies_summary.blocked_by == 0) | "#\(.number) \(.title)"'`.
  Without sub-issues, read the children from the task list of the map. Do not count a child that has an assignee,
  or an open issue in its `Blocked by` line.
- **Claim**: `gh issue edit <n> --add-assignee @me`. This is the first write of the session.
- **Resolve**: run `gh issue comment <n> --body "<answer>"`, then `gh issue close <n>`. Then add a short summary and
  a link in the section `## Decisions so far` of the map.
