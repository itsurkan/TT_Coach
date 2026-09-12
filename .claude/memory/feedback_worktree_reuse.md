---
name: feedback-worktree-reuse
description: Work3 means reuse one of the three warmed worktrees (drills/pose/ui) and align it with main before starting — never create a new worktree
metadata:
  type: feedback
---

Selecting the **Work3** option does NOT mean "create a new worktree". It means: run in one of the
three pre-warmed worktrees under `TT_Coach/.claude/worktrees/` — `drills` (`wt/drills`),
`pose` (`wt/pose`), `ui` (`wt/ui`). And before doing any work in one, verify it is aligned with
`main`.

**Why:** fresh per-session worktrees pile up and each one starts from whatever base it was forked at;
a warmed worktree left behind `main` silently re-introduces already-fixed code and produces conflicting
merges. See [[project-concurrent-session-git-contamination]].

**How to apply:** if the session opened in a fresh harness-created worktree
(`.claude/worktrees/<task-slug>-<hash>`), that is the wrong place — `EnterWorktree` with
`path: .claude/worktrees/{drills|pose|ui}`, then remove the stray worktree and delete its branch once
its commits are on `main` (this happened 2026-09-12 and is what prompted the rule). Note: inside an
`EnterWorktree`-entered worktree the session is git-isolated — cross-worktree git (including merging
into `main`) is refused until `ExitWorktree` with `keep`.
Then, first actions in the chosen worktree — `git -C <worktree> status --short` (dirty → commit
the in-flight work, never discard, see [[feedback-never-revert-uncommitted]]), then
`git -C <worktree> log --oneline main..HEAD HEAD..main`; if behind, `git merge --ff-only main`
(else `git merge main`) before touching anything. Pick the warmed worktree whose name matches the task.
Rule is also written into the project `CLAUDE.md` Conventions section.
