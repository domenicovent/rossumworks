# Domain docs

This page tells the engineering skills how to use the domain documents of this repository when they explore the
code.

## Before you explore, read these documents

- **`docs/glossary.md`**: the glossary of the project. This repository has one context, so it has one glossary.
  The glossary is not at the root and is not called `GLOSSARY.md`: `CLAUDE.md` and the other documents link to
  `docs/glossary.md`.
- **`docs/adr/`**: the architecture decision records. Read the records about the area of your work.

When one of these does not exist, continue and say nothing about it. Do not suggest that you create it before it is
necessary. The `/domain-modeling` skill creates it when a term or a decision is agreed.

## File structure

```
/
├── docs/
│   ├── glossary.md
│   └── adr/
│       ├── 0001-<decision>.md
│       └── 0002-<decision>.md
└── src/
```

## Use the terms of the glossary

When your output names a domain concept, use the term of `docs/glossary.md`. This applies to an issue title, a
refactor proposal, a hypothesis, and a test name. Do not use a synonym of a term in the glossary.

When the glossary does not have the concept, it is one of two things. You use a term that the project does not use:
reconsider it. Or the glossary has a real gap: add the term to `docs/glossary.md` first, as `CLAUDE.md` requires.
Use the same table format: one row with the term and its meaning, in alphabetical order.

## Show conflicts with an ADR

When your output does not agree with an existing ADR, say so clearly. Do not ignore the ADR silently:

> _Contradicts ADR-0007 (the status comment is the database), but worth reopening because…_
