# Plan 2 hand-off (from Plan 1)

Plan 1 (`core`) is complete at `f39be2f`: 201 tests, CI green on macOS, Windows and Linux. Plan 2
(`device` + `flows`) must take these into account.

## First task for Plan 2 (ruling R10)

`RestartEvaluator.holds()` should take both `ParseResult<PackageList>` reads (the full list and the
disabled list) and compute `nowEnabled` itself.
- Any `Partial` read → every logged app is `unknown`, and its record is kept.
- If `loggedOff` is non-empty and the disabled list is empty → all `unknown`.

Why: keeping a record is harmless, but wrongly dropping one breaks undo. Until then, the KDoc caller
convention applies (pass both sets empty when either read is untrustworthy).

## Signature and contract changes from the final review

- `Parsers.settingValue` returns `ParseResult<String?>`: `"null"` → `Ok(null)`, blank → `Partial`.
  - A `Partial` setting read blocks building a `TvSnapshot`, and blocks undo step 0.
  - Also treat a non-blank value that isn't `"null"` and can't be parsed (for example shell error
    text) as `Partial`, and check every command's exit code.
- `imePackages` / `a11yPackages` should move to taking `ParseResult`, so the compiler enforces the
  above.
- `UndoPlanner.LiveState.a11yList` is `ParseResult<String?>`. `RestoreA11yPrior` is emitted only on
  `Ok(null or blank)`.
- `TvFileCodec.encode` throws on an invalid file. Fail closed: if the TV-copy write can't be encoded,
  don't run the command.
- Store the prior accessibility list as `A11yList.normalised(current)`, never the raw read.
- `RestartEvaluator.holds(loggedOff, nowDisabled, nowEnabled)` returns `holding`, `wouldntStayOff`
  and `unknown`. Keep the records for `unknown`.
- `Parsers.packageFlags` merges duplicate records (a union; PERSISTENT wins). Empty flags → no entry,
  so the app is locked.
- `Merge` discards the computer copy when `tvId` or `generation` differs.

## Notes from the task reviews

- `TvSnapshot` takes plain sets and can't express an unreadable lock input. Never build a snapshot
  after a `Partial` / `Unreadable` read.
- `packageList(requireMarker = false)` → `Ok(empty)` doesn't prove the command succeeded. Check the
  exit status.
- `boundA11y` truncates labels containing `,` or `]`. Treat a label you can't map to a component as
  locked.
- `foregroundPackage` returning `null` means unknown, not "no app".
- `A11yList.withoutComponent` throws if the user later enabled a service with an invalid component.
  The flows' `RemoveA11yComponent` step must catch it and tell the user how to switch the Plainscreen
  helper off in TV Settings.
- Lock every enabled IME. A manual cleanup on 2026-12-20 missed TCL's MagiConnect keyboard
  (`com.tcl.MultiScreenInteraction_TV`).
- A phone is refused as `UNREADABLE` rather than `NOT_A_TV`, because an empty leanback query is
  `Partial`. That's safe; fix the wording.
- `Verdict.AlreadyOff` means "off at baseline", not "off now".

## Still to do

- **Task 14:** real-TV fixtures (owner + TV, read-only, scrubbed and shown to the owner before
  committing). Skipped by the owner on 2026-12-21.
- **Deferred minor test hardening** across tasks: listed in the Plan 1 final review. None of it is
  safety-blocking.
