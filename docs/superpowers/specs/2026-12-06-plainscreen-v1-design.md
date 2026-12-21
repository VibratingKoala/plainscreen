# TV cleanup desktop app — v1 design

Name: **Plainscreen** (owner's decision, 2026-12-20, after name research in
`reports/TV debloat app name shortlist.md`).
- Repo `plainscreen`.
- Android/Kotlin package root `app.plainscreen`, with the launcher at `app.plainscreen.home`.
- Flathub ID `app.plainscreen.Plainscreen`.
- Domain `plainscreen.app`.
- The launcher's visible label is **"Plainscreen"**, not "Plainscreen Home", to avoid the existing
  "Plain Home" launchers.
- License: **MIT** (owner's decision).
- Positioning (owner's decision): five desktop rivals exist (CleanMyTV, UnbloatMyTV, Taxis, TV
  Slim, hushtv). Plainscreen leads with **how carefully** it works: restart-verified changes,
  rescue, locked unknown apps and verified undo. Date: 2026-12-06. Revision 6, after the design reviews and the real-TV spike (2026-12-20).

## Intent

An open-source desktop app for **macOS, Windows and Linux** that cleans up an Android TV or Google TV
for people who have never heard of ADB. The user installs it on their computer and is walked through:
- connecting to the TV;
- backing up its state;
- switching off bloatware;
- optionally adding a clean Home screen.
It can always undo what it did, and it gets a TV back if something goes wrong, within the limits
stated in Rescue.

It's the owner's own project, published for the community. It builds on **tv-detox**
(github.com/Ansub/tv-detox, MIT) but has its own name, branding and package ID, while crediting
tv-detox as MIT requires.

Why it exists: tv-detox needs a terminal or an AI agent to drive it, and 0TV (the polished app that
does this) runs only on Android phones. Nothing friendly exists on the desktop.

## Users

Non-technical TV owners on any desktop OS. They can follow on-screen steps and press buttons on the
TV remote. They can't be expected to read error logs, type commands, know package names, or judge
whether an unknown system app is safe to switch off. **That last point drives the safety model:**
tv-detox relies on a human or an AI reviewing every unknown app, and this app can't.

## Roadmap (only v1 is designed here)

1. **v1 — cleanup:** connect, back up, review, switch apps off, optional Home screen, undo, rescue.
2. **v2 — more tools:** uninstall (strong warnings), Fire TV, DNS ad filtering, sending files,
   choosing the Home screen's app row, the Philips Home-routing probe, and an advanced mode for
   unknown system apps.
3. **v3 — phone remote:** a mobile companion app; a separate product, designed later.
4. **v4 — iPhone/iPad mirroring (AirPlay):** research first. Likely by installing a third-party
   receiver app on the TV, not by implementing AirPlay ourselves.

v1 is built so later tools plug into a **tools hub** (new tiles), not a rewrite.

## Non-goals (v1)

Uninstalling apps, DNS/ad filtering, Fire TV, Samsung/LG (not Android), USB connections, a phone
remote, sending files, mirroring, choosing the Home screen's app row, switching off unknown system
apps, auto-update, accounts, cloud anything.

## Anti-goals: failure even if it "works"

- A TV that no longer boots to a usable screen, or loses its remote, keyboard, inputs or Wi-Fi.
- A user who can't get back to how things were.
- Undo that changes anything the user changed themselves since, such as turning on TalkBack.
- Promising a rescue the app can't deliver. The limits are stated **before** changes are made.
- Any network traffic except to the user's own TV. No analytics, telemetry or phone-home.
- Looking like a dev tool: jargon, logs and package names in the main flow. Package names are
  allowed in a "details" disclosure.

## The flow, in order

```
Hub ─ "Clean up my TV" ─┬─ 1 Connect   discovery / IP; pairing code (Wireless debugging) or "Allow" + "Always allow" (5555)
                        ├─ 2 Check     Android ≥ 7, device type, transport, persistent-trust test, Wi-Fi read
                        ├─ 3 Back up   TV ID + first snapshot (only after Check passes)
                        ├─ 4 Review    three groups; rescue limits shown as "not yet proven"
                        ├─ 5 Apply     Phase A: Recommended → restart test (if Phase A is empty, a plain restart probe)
                        │              Phase B: "Your call" picks (if any) → restart test
                        ├─ 6 Home      optional; Android TV swap → settle + re-assert → second restart test with auto-revert
                        └─ 7 Done      summary, Undo everything, advice on turning debugging off
Hub ─ "Rescue my TV"  (no wizard; see Rescue)
Hub ─ "Undo / check again"  (reconnect by TV ID; see Reconnecting later)
```

## Connect and Check

**Transports:**
- **Classic network debugging (port 5555).** This is persistent where the TV offers it in its
  settings. `adb tcpip`-style 5555 isn't persistent.
  - On some TVs there's no separate network toggle: **"USB debugging" alone opens 5555**, as on
    the spike's TCL TV, which had no Wireless debugging even on Android 11. Connect guidance says
    so.
- **Wireless debugging** (Android 11+): pairing code, then a connect port. After a reboot the port
  changes, and on many devices the toggle is off until the user turns it on again. Not yet verified
  on hardware; see the release gate under Approaches.

**Minimum Android version: 7 (API 24).** Separate exit codes need shell protocol v2, and
`cmd package resolve-activity` needs Android 7 or later. Older TVs are refused with an explanation.

**Device type** (tv-detox's rule, `supports.sh` 60 / `install.sh` 183):
- Determined at first Check and **persisted in the log**.
- The `LEANBACK_LAUNCHER` count always excludes our launcher and `com.ansub.tvhome`, so later
  re-checks aren't skewed.
- The types:
- **Google TV** = `com.google.android.apps.tv.launcherx` is installed.
- **Android TV** = has `LEANBACK_LAUNCHER` apps and no `launcherx`.
- **Refused, with a plain explanation:**
  - Fire OS (`ro.build.version.fireos` set, or the `com.amazon.tv.launcher` launcher present);
    planned for v2;
  - devices with no `LEANBACK_LAUNCHER` apps (phones, tablets).

**Persistent-trust test, per transport.** Changes are only allowed when the TV trusts this computer
without a new prompt, because a boot-looping TV can't answer one.
- **Classic 5555:** the "Allow debugging?" prompt. Check disconnects and reconnects. If it's
  authorized with no new prompt, "Always allow" is in effect. If not, the app shows how to tick it
  and repeats the test.
  - On Android 11+ an unused 5555 authorization lapses after a period, about seven days by default
    (unverified; the design handles both outcomes). Rescue's limits say so.
- **Wireless debugging:** there is no Allow prompt; trust comes from pairing, which stores this
  computer's key on the TV.
  - Check confirms a reconnect works without re-pairing.
  - The user is told that turning Wireless debugging off and on keeps the pairing, but that
    "Forget" or a factory reset removes it.

**Android user.** Check reads the current user (`am get-current-user`) and records it in the log.
- **Every per-user command** passes it explicitly: `pm disable-user`/`pm enable --user <u>`,
  `settings --user <u>`, `cmd role … --user <u>`, `cmd package resolve-activity --user <u>`,
  and the computed-lock reads.
- **Every log record stores its user,** so undo and Rescue target the recorded user, not
  whichever user is current later.
- If the current user changes between sessions, the app says so and acts only on the recorded
  user's records. The spike's TV had a second user (10).

**Permissions on the computer:**
- **macOS 15 and later:** the Local Network permission gates all LAN connections, not just
  discovery.
  - A guided step explains it before the first connection attempt.
  - The app declares `NSLocalNetworkUsageDescription`.
  - How the prompt behaves for unsigned or ad-hoc-signed builds is on the unverified list (see
    Approaches), since code signing is still open.
- **Windows and Linux:** a firewall may block mDNS discovery. The app explains the prompt or the
  block, and manual IP entry always works.

## Classification (enforced in `core`, re-checked before every command)

The starting point is tv-detox's lists from `candidates.sh` (`NEVER`, `KEEP`, `SAFE`). On
conflicts with `docs/debloat.md` (e.g. `com.tcl.videoplayer`, `mediashell`), **`candidates.sh`
wins**, because it's the code tv-detox actually runs. The lists live in a **data file** with
per-entry user-facing reasons and source notes, so contributors can add TV models by pull request.
Some Philips entries come from tvslim.app and tvdebloat.com; those credits carry over.

**Precedence:** the first matching rule wins, and every package lands in exactly one group.

1. **Computed locks → Keep (locked).** These are read live from the TV:
   - every package answering `MAIN` + `HOME`;
   - the current `default_input_method` and every enabled input method;
   - packages of enabled accessibility services (a literal `null` from `settings get` counts as
     empty);
   - packages providing TV inputs (`dumpsys tv_input`);
   - our own launcher.
2. **Flags unreadable** (no `pkgFlags` entry for the package) → Keep (locked).
3. **PERSISTENT** → Keep. Switching these off doesn't stick.
4. **Wi-Fi saver** (`dumpsys wifi` `cname=`) → Keep. Android erases networks saved by an app when
   it's switched off.
5. **`NEVER` list** → Keep.
6. **`KEEP` list** → Your call, with the feature it carries. For example, `com.tcl.micmanager`
   is in both `KEEP` and `SAFE`, and resolves here, matching `candidates.sh` 215-220.
7. **`SAFE` list** → Recommended.
8. **User-installed app** (`pm list packages -3`) with no list entry → Your call.
9. **Unknown system app** → Keep (locked) in v1: "We don't know what this does on your TV."

Packages **already off** before the app first ran are shown as "Already off". They are never
logged or re-enabled.

**Partial read** stops everything. It's detected when either:
- the connection drops, or any read command fails;
- an exit-0 output is missing its markers: `Package [` in `dumpsys package`, or `package:` in
  `pm list packages`, as `candidates.sh` 106-107 checks.

**Wi-Fi state:**
- **No Wi-Fi hardware** (`pm list features` lacks `android.hardware.wifi`): no saver can exist,
  so rule 4 doesn't apply.
- **Unreadable** (no `Wi-Fi is` line, a `DUMP TIMEOUT`, or a failed command): **every app is
  locked**, because any app could be the saver. That follows rule 4's precedence and tv-detox's
  assume-the-worst stance (`install.sh` 226-231). **Only a later successful read unlocks.**
  - The screen offers retry, and two pieces of advice before retrying: forget and re-join the
    Wi-Fi from the TV's settings, or use Ethernet.
  - Either step may change the TV's address or drop the session, so the app returns to Connect,
    matching the TV by TV ID.

**Package-name validation.** Every package or component name that enters a command plan must match
a strict pattern, whether it comes from `pm` output, our on-TV log or tv-detox's list:
- package: `^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`;
- component: `package/[A-Za-z0-9_.]+`. No `$`: components containing it are refused.

What happens to names that don't match:
- From reads, such as the single-segment `android` package: shown as Keep (locked), and never
  entered into a plan. They don't count as a partial read or a failure.
- From log parsing: rejected.

On top of validation, **every token is single-quoted** in the shell command. No other TV- or
file-derived text is ever spliced into a shell string.

## Applying safely

**The command** is `pm disable-user --user <u> '<package>'`, as tv-detox uses, where `<u>` is the
recorded user.

**Batches** are a progress and settle unit, not a diagnosis unit:
- at most 5 apps per batch;
- after each batch, **settle 15 seconds** (`install.sh` 166-168, because Android persists package
  state late);
- then verify each package's state.

**If a package fails verification after the settle** (it's still on), that's harmless: the TV is
unchanged for that app. Its record is removed once the package is verified on, and it's reported
as "Couldn't switch off".

**Before each command:**
- re-read the computed locks and skip any package that now matches one;
- write the change-log entry to the TV copy, then the computer copy;
- if the TV-copy write fails, the app stays on and the phase stops (`install.sh` 160-162).

**Phases and restart tests:**
- **Phase A:** the Recommended picks.
- **Phase B:** the "Your call" picks, if any.
- Each phase ends with a **restart test**.
- If Phase A is empty (nothing picked, or everything already off), a **plain restart probe** runs
  instead, with the same test and no changes. That way "debugging survives a restart" is still
  established before Phase B and the Home step.

**What a restart test proves.** Before the restart, the app records:
- Home's resolved component (`cmd package resolve-activity` for `HOME`);
- the **Home foreground package**: the app sends `input keyevent KEYCODE_HOME` and records the
  package that ends up in the foreground. This can differ from the resolved component: Philips'
  `homeintentresolver` forwards to the real launcher, and Google TV's Home-button takeover puts
  our launcher in front;
- the boot identity, `/proc/sys/kernel/random/boot_id`.

The app issues `reboot` itself over ADB, after a "Restart TV now" button and a warning. It then
waits and reconnects, and a **pass** requires all of:
1. A **different `boot_id`**, which proves a real reboot rather than standby.
2. `sys.boot_completed=1`.
3. A **60-second stability window** in which the same `boot_id` is still present, which catches a
   TV that comes up and then crashes.
4. Home resolves to **the same component recorded before** (or, after the Home step, to our
   launcher), and it's enabled.
5. **Home works:** the app sends `input keyevent KEYCODE_HOME`, then checks that the foreground
   **package** equals the Home foreground package recorded before the restart (or, after the Home
   step, our launcher's package). When an `accessibility-added` record exists, either `launcherx`
   or our launcher's package passes, because holding Back keeps Google's Home in front until the
   next restart. Packages are compared, not full components (`install.sh`
   117-124, 322). Some TVs open Live TV or an input at boot by their own setting
   (`docs/debloat.md` 101-105), so the foreground before pressing Home is not checked.
6. The logged changes still hold.

If an app has **turned itself back on**, that's harmless. Its record is dropped and it's reported
as "Wouldn't stay off"; it's not treated as a failure. Undo and Rescue are reserved for Home or
boot failures.

**Reconnecting after the restart, per transport:**
- **Classic 5555:** polls the last address plus mDNS for up to 4 minutes, confirmed by TV ID.
- **Wireless debugging:** first tries `_adb-tls-connect._tcp` rediscovery for the new port. If
  the toggle came back off, the app guides "When the TV shows its Home screen, turn Wireless
  debugging back on", then rediscovers.
- **Timeout,** in either case: the app asks "Did your TV reach its Home screen?"
  - **No** → Rescue.
  - **Yes, but no reconnect** → guide re-enabling debugging, reconnect, run checks 1–6 (including
    the `boot_id` change), and mark the TV **"debugging doesn't survive a restart"**.

**Persistence is proven, not assumed.** A TV counts as **"debugging survives a restart"** only if
the first restart test reconnected without the user re-enabling anything. Every other TV, including
Wireless-debugging TVs whose toggle resets and `adb tcpip`-style 5555, is marked **"doesn't
survive"**. The **strong rescue tier** needs both:
- **classic 5555**;
- the "survives" mark.

Every other TV, including Wireless-debugging TVs whose toggle happens to survive (Rescue would have
to rediscover a new port mid-boot, which isn't verified), is in the **limited tier**. The limited
tier:
- forces **tile-only** at the Home step. The Android TV swap already requires 5555;
- uses the weaker Rescue wording;
- requires one extra confirmation before Phase B: "If your TV stops starting, this app may not be
  able to fix it" (my call).

**Before Phase A,** the Review screen states the rescue limits as **not yet proven**, and says
which outcome is expected for this transport.

If a restart test fails Home or boot checks, the app offers **Undo this phase**, then Undo
everything, or Rescue if the TV is unreachable.

## Home screen

The launcher is the patched tv-detox launcher, under the owner's own package ID and branding.
**v1 ships without `ConfigReceiver`.** v1 sends no configuration, so the exported receiver would be
unused surface. It returns, DUMP-guarded, with the v2 app-row picker. The launcher's HOME activity
keeps ignoring intent extras.

The Home step runs **after Apply's restart tests pass**.

**Android TV swap:**
- **Allowed only when all of these hold:**
  - The session is on **classic 5555**, and the TV is marked **"debugging survives a restart"** by
    an earlier restart test.
  - **Home currently resolves to an allowlisted launcher itself:** `com.google.android.tvlauncher`,
    `com.google.android.leanbacklauncher` or `com.mitv.tvhome`. (`launcherx` is excluded as Google
    TV; `com.amazon.tv.launcher` as Fire OS.) On Philips, Home resolves to
    `org.droidtv.homeintentresolver`, so Philips TVs always get tile-only.
  - The launcher Home resolves to is itself **switchable**: it isn't PERSISTENT, and its flags are
    readable.
  - **Every HOME answerer** other than ours, and other than those `is_launcher` refuses, is on the
    allowlist. All of them are switched off, as `install.sh` does. `is_launcher` refuses the
    Settings, SystemUI, provision, setup, `wraith`, `tvcenter`, `.tv.framework` and `.tvinput`
    patterns, `homeintentresolver`, unreadable flags and PERSISTENT (`install.sh` 140-152).
  Otherwise it falls back to **tile-only**, with the reason shown.
- **Steps:**
  1. Install, with the Play Protect prompt guided on screen.
  2. Make it Home: `cmd role add-role-holder android.app.role.HOME` (SDK 29+) and
     `cmd package set-home-activity`, logged with the previous values.
  3. Switch off the qualifying launchers. These are logged as `launcher-off`. They're the only
     disables exempt from the computed launcher lock, because only the Home step may do them.
  4. Post-swap check: Home must resolve to our launcher, or automatically revert (`install.sh`
     263-320).
  5. **Settle and re-assert:** wait **30 seconds** (the patched README's step 8 value; longer than
     `install.sh`'s 15 seconds, on purpose). Then re-run `set-home-activity` (`install.sh`
     166-169). The restart button stays disabled until this completes.
  6. **Second restart test**, with the full pass criteria above and Home resolving to our
     launcher. Fail or timeout: **auto-revert** on contact (re-enable the switched-off launchers,
     restore the previous Home), or Rescue.
- **Why the strict gate:** tv-detox's "stuck at logo" reports (`install.sh` 263-265) are failures
  after a restart with a launcher off. tv-detox attributes a dropped Wireless-debugging session to
  switching off the setup app (`install.sh` 268-269), which v1 never does. The 5555-survives-reboot
  gate is there so a failed swap can always be reverted from the computer.

**Google TV (owner's decision): the user chooses.** `launcherx` is never switched off by this app,
so both options work over either transport.

**Before the Home step, on Google TV:**
- **`launcherx` must be verified on.** If an earlier tv-detox `GOOGLE_TV=1` run left it off,
  `HomeButton` can't work, because it only reacts to `launcherx`'s HomeActivity, and there's no
  apps row for a tile. The Home step is unavailable until the "earlier Home-screen change" undo
  (below) has run and `launcherx` is verified on.

**The two Google TV options:**
- **App tile only (default):** the launcher is installed and appears in Google TV's apps row. Only
  the install is logged.
- **Home-button takeover (opt-in, plain-words explanation):** turns on the launcher's `HomeButton`
  accessibility service, so Home opens the clean screen. Holding Back reaches Google's Home
  (`MainActivity.onKeyLongPress` → `HomeButton.openGoogleTv`).
  - **Precondition: validate the current list.** If any enabled service's component fails the
    component pattern (for example it contains `$`), the takeover is **not offered** on this TV
    ("Another accessibility service on your TV prevents this"). That's so the
    `accessibility-prior` record, which is log-derived, always holds only validated, quoted tokens.
  - **Enable** (spike finding 16):
    1. Launch our launcher once (`am start -n <pkg>/.MainActivity`), which clears Android's
       "stopped" state after install.
    2. Append only our component to `enabled_accessibility_services` if absent, and set
       `accessibility_enabled 1`.
    3. **Re-toggle:** writing the setting alone left the service enabled but not bound.
       - First, the prior list is written to the on-TV log as an `accessibility-prior` record.
       - Then **one shell command on the TV** does the whole toggle, holding the list in a shell
         variable: `a=$(settings --user <u> get secure enabled_accessibility_services); clear;
         accessibility_enabled 0; sleep 1; restore "$a"; accessibility_enabled 1`. This is
         tv-detox's README pattern.
       - So the list is never spliced into a command from outside, and a dropped connection can't
         split clear from restore.
       - If a timeout still leaves the list cleared, the next contact restores it from the
         `accessibility-prior` record before anything else.
    4. **Verify binding** through `dumpsys accessibility` → Bound services, then press Home and
       check the foreground.
    The re-toggle briefly unbinds **every** accessibility service. If TalkBack or another service
    is on, the app warns first and restores the exact prior list immediately. All writes target the
    **recorded user** (see Android user), since TVs can have more than one Android user.
  - **Disable:** remove only our component, in short and full forms, keep the rest, and delete the
    key if it's left empty.
  - It never writes back a saved snapshot, with **one exception:** restoring the
    `accessibility-prior` record after an interrupted re-toggle. That record is cleared once the
    toggle completes.
  - Logged as "accessibility component added".
  - **Honest detection (owner's decision, after spike finding 19).** On a TCL Google TV the
    takeover **didn't survive a restart**: Android reset `accessibility_enabled` to 0 at boot, even
    when the user switched it on in the TV's own Settings. So:
    - Enabling the takeover is followed by a **restart test**.
    - If the service isn't bound afterwards, or Home doesn't bring up our launcher, the app says
      in plain words: "Your TV turns this off when it restarts, so we've left the clean Home as an
      app tile."
    - It then removes our component, falling back to tile-only, and records the TV as
      "takeover doesn't persist", so it isn't offered again on that TV.
      - The mark is kept in the TV file header and the computer copy, beside the TV ID and device
        type.
      - It survives log archiving and Undo everything.
    - Where it survives, it stays on, and Re-check verifies it each time **by binding**
      (`dumpsys accessibility` Bound services), not by foreground, since holding Back
      legitimately shows Google's Home.
  - **Label:** the service is shown as "<App> — open clean Home", with a one-line description,
    not "Home button", which confused the test user.
  - Still unverified: Android 13/14 restricted settings, on a non-TCL Google TV.
- The user can switch between the two later.
- tv-detox's `setupwraith` and `GOOGLE_TV=1` paths aren't ported.

**Before the Home step, on any TV:** if `com.ansub.tvhome` is installed and the user declined the
earlier-change undo, the Home step is skipped, with the reason shown. Two launchers competing is
out of scope for v1.

**Install edge cases:**
- **`UPDATE_INCOMPATIBLE`** (an existing install signed with a different key): explain it, and
  offer exactly one action, "Replace it". That's allowed only when every launcher we switched off
  is verified on, and it uninstalls and reinstalls (the tile layout is lost, and the user is told).
- **Downgrades** are refused.

## Backup, change log and undo

**TV ID:** a UUID written to the on-TV file **after Check passes**, at the Back up step.
`ro.serialno` and the model are kept as a cross-check; on a mismatch, the app asks before using a
backup.

**Change-log record types.** Every one is written to **both** the TV copy and the computer copy
before its command runs:

Every record also holds the **user** it applies to.

| Record | Holds | Undo action |
|---|---|---|
| `accessibility-prior` | the exact prior `enabled_accessibility_services` value (validated components only) and `accessibility_enabled` | **first, on contact:** if the list is currently cleared, restore it; cleared after a re-toggle completes |
| `package-off` | package | `pm enable`, verify |
| `launcher-off` | package (Home step) | `pm enable`, verify; for `launcherx`, restore its notification listener as `undo.sh` 30-32 does (defensive; v1 never switches it off) |
| `home-set` | previous Home activity, previous role holder | restore both |
| `accessibility-added` | our component | remove our component only |
| `launcher-installed` | our package and version | uninstall, last |

**Copies:**
- **TV:** the app's own file under `/data/local/tmp/`, named after the project. It holds:
  - a **format version**;
  - the TV ID;
  - the device type;
  - a **log generation ID**, a fresh UUID each time the log is archived;
  - the full log.
  So **undo works from any computer the TV trusts.** A newer app reads older formats. An older
  app refuses a newer format and says to update.
- **Computer:** the per-user data folder, keyed by TV ID. It holds the log plus the **first
  snapshot**, which is used only for the "Already off" baseline and for display, never for
  writing settings back.

**When the copies disagree:**
- Computer records from a **different log generation** than the TV's are discarded, so undo from
  another computer can't resurrect them.
- Within the same generation, undo uses the union of records and verifies each against the TV's
  live state.
- If the TV file is missing (for example after a factory reset), the computer copy is shown, and
  used only after the user confirms. **Rescue is the one exception:** its guard proceeds
  automatically on a serial match, because the TV may be reachable only for seconds.

The first snapshot is never overwritten. After "Undo everything" completes, the log is archived,
the generation ID changes, and a later run takes a fresh snapshot.

**Undo order and failure rules** (`undo.sh` 56-61):
0. If an `accessibility-prior` record exists and the list is currently cleared, restore it first.
   This also runs on any contact, not just undo.
1. Re-enable every `package-off`. Verify each, telling "still off" apart from "couldn't ask".
   Not-installed counts as done.
2. Re-enable every `launcher-off` and verify. Restore `home-set`. Remove `accessibility-added`.
3. Remove each record only after its action is verified.
4. **`launcher-installed` last**, and only when every `launcher-off` is verified enabled.
   Otherwise keep our launcher, so the TV has a Home, and say so.
5. On any failure, keep the remaining records and offer to retry.

**Earlier tv-detox Home-screen change (my call).** If the TV has tv-detox's
`/data/local/tmp/tvhome-disabled.txt` or `com.ansub.tvhome`, Check says so and offers
**"Undo the earlier Home-screen change"**. It's scoped to what tv-detox's `install.sh` changed and
ports `undo.sh` fully:
- re-enable the listed apps, with validation and verification;
- restore the `launcherx` notification listener;
- re-enable `setupwraith` if it's off (`undo.sh` 47-54);
- remove `com.ansub.fakeinput`;
- only once every re-enable is verified (`undo.sh` 56-61):
  - delete `/data/local/tmp/tvhome-disabled.txt` (`undo.sh` 63);
  - remove `com.ansub.tvhome` last.
  Otherwise keep both, so Check can offer the undo again.
Apps that an earlier hand or AI cleanup switched off aren't on that list. They show as "Already
off", with an offer to list them; the user can turn them back on individually.

## Rescue

For a TV stuck restarting or without a usable screen. It's available from the hub without the
wizard.

**What it does:**
- **Finding the TV**, from three sources:
  - the last known address;
  - **manual IP entry**;
  - mDNS. mDNS candidates are **filtered by their advertised instance name or serial** before any
    connection, so other TVs on the network never see an "Allow debugging?" prompt.
- **First action on contact** comes from the **computer copy** of the log, which is already in
  hand; the TV may only be reachable for seconds. It's **one batched shell command**:
  - It **starts with a guard**: continue only if the on-TV file's TV ID **and log generation**
    match the computer copy, or if the file is absent and `ro.serialno` matches.
  - Then it re-enables launchers first, then every `package-off`, then restores Home.
  - All tokens are validated and quoted.
- **No local copy** (a different trusted computer): it reads the TV copy first, then sends the
  same batched command.
- **Then reconcile** with the TV copy and run the normal undo with verification.

**Limits, shown to the user before Apply on the Review screen:**
- Works only from **a computer the TV already trusts**: "Always allow" for 5555, or a stored
  pairing for Wireless debugging. Normally that's the one used for the cleanup.
- On Android 11+ an unused 5555 authorization lapses after about seven days (unverified). Rescue
  is strongest soon after the cleanup.
- **Strong tier** (classic 5555 with the "survives" mark): usually works. On many TVs network
  debugging comes up early in boot, so the app keeps polling and acts within seconds of contact.
  This wording ships only if the Rescue release gate is met (see Approaches); otherwise every TV
  gets the limited-tier wording.
- **Limited tier** (everything else, including all Wireless-debugging TVs): it needs the TV to
  reach Settings so the user can turn debugging back on. A TV that loops before that can't be rescued by this app. The last resort is
  the TV's factory reset, which the app explains.

## Reconnecting later

Undo and Re-check usually happen days or weeks later. By then:
- debugging may be off;
- the IP or the Wireless-debugging port may have changed;
- "Always allow" may have expired.

So:
- The app matches TVs by **TV ID**, not address. It tries mDNS, then the last address.
- It walks the user through turning debugging back on and approving again.
- **Re-check** re-runs the full classification, because an update can make an app PERSISTENT or
  the Wi-Fi saver. It only offers to switch off again what's still Recommended or Your call.
- **Done screen (my call):** recommends turning debugging off afterwards for security, as
  tv-detox's README does. It explains that undo, re-check and rescue need it on, and that Rescue
  is stronger if it stays on (classic 5555). The user decides.

## Approaches considered

- **A. Kotlin + Compose Multiplatform desktop + Kadb (chosen).** Dependencies:
  - Kadb, github.com/flyfishxu/Kadb (Apache-2.0), Maven `com.flyfishxu:kadb:2.1.5`;
  - `kadb-mdns` at its latest published version (2.1.4 at time of writing);
  - `org.conscrypt:conscrypt-openjdk-uber`, which Kadb requires for JVM pairing.
  Kadb speaks ADB itself, including pairing, so users install nothing else. 0TV's notice names
  Kadb (via a fork) as its ADB client; that isn't independently verified. It's the same language
  family as the launcher. Installers are about 60–80 MB with a bundled Java runtime.
  - **Known risk:** Kadb's docs name Conscrypt 2.5.2, which has no Apple Silicon or Linux arm64
    natives. `conscrypt-openjdk-uber` **2.10.0** ships `osx-aarch_64` and `linux-aarch_64`
    natives, but drops 32-bit Windows, which is fine for v1. **Still unverified:** that Kadb 2.1.5
    pairs using Conscrypt 2.10.0. No Wireless-debugging device was available in the spike.
    - **Mitigation:** classic 5555 needs no pairing and was fully verified.
    - If pairing fails at runtime, the app explains it and offers the 5555 path where the TV has it.
    - Pairing must be verified on a Wireless-debugging device for Wireless debugging to ship.
      Otherwise the release gate below applies (5555-only).
  - **Supply chain** (spike finding 2): Kadb pulls `com.github.Flyfish233:spake2-java` (the
    pairing crypto) from **JitPack**.
    - The build restricts JitPack to that one group (`exclusiveContent`).
    - It enables **Gradle dependency verification** (`verification-metadata.xml`, SHA-256) for
      all dependencies.
    - spake2-java's source and license are reviewed before release. Vendoring a reviewed copy is
      the fallback.
- **B. Tauri (Rust core + web UI).** About 10 MB installers and a strict security model. It needs
  Google's prebuilt `adb` bundled (redistribution terms unclear) or a less-proven Rust ADB library.
- **C. A single binary serving a local web UI.** Simplest to ship, but less app-like and confusing
  for this audience.

The owner handed the how to me. A is my call, contingent on the spike.

**Spike results, 2026-12-20** (full log in the spike's `FINDINGS.md`). Run from macOS 26 arm64 with
JDK 27, from an **unpackaged CLI**, against a **TCL Google TV, Android 11**, over classic 5555.
**Approach A holds for classic 5555 on Google TV.** Other paths are listed below as unverified.

| Check | Result |
|---|---|
| Separate exit code, stdout and stderr | **Pass** (`exit=3`, separated) |
| Persistent trust (5555 "Always allow") | **Pass**, and it survives a restart |
| `reboot` + `boot_id` + `boot_completed` + stability window | **Pass**. The TV was back in 36 s; a restart test took about 2 min |
| 5555 survives a restart (`persist.adb.tcp.port`) | **Pass**: this TV gets the strong tier |
| APK install and uninstall | **Pass** |
| mDNS discovery (JmDNS) | Starts. `close()` blocks, so it must close off the UI thread |
| Accessibility takeover | **Binds only after launch + re-toggle; doesn't survive a restart on TCL** (see Home screen) |
| macOS Local Network permission | **Blocks all LAN traffic** with `NoRouteToHostException`; guided fix needed |
| Wireless-debugging pairing (Conscrypt 2.10.0) | **Not tested**: no device |
| 5555 authorization lapse | **Not tested**: needs days |

**Rules added from the spike:**
- **Timeouts everywhere** (finding 14, critical). Kadb has **no read timeout**: `shell("reboot")`
  blocked for 15+ minutes on the dead socket. Every `TvConnection` call runs under a timeout
  (default 30 s, longer for install).
  - Each call runs on a **disposable worker thread**. On timeout the caller stops waiting and
    closes the connection, and the thread is abandoned. The spike showed a blocked Kadb read
    doesn't return; closing isn't relied on to unblock it.
  - Then a fresh connection is opened.
  - `reboot` is sent fire-and-forget, abandoned after 5 s.
  - `flows` treats a timeout as "couldn't ask", never as success.
- **Local Network detection** (finding 8). There's no internet probe, per the no-traffic
  anti-goal. On **macOS 15 or later**, `NoRouteToHostException`/`EHOSTUNREACH` to an address on
  a **directly connected subnet** (the TV's address within the Mac's interface subnet) is
  reported as "macOS is blocking this app from your home network". The app shows the System
  Settings path and asks the user to relaunch, not a raw error. In the spike even the router was
  blocked, so this signal is enough.
- **The shipped app never uses the `adb` CLI** (findings 15 and 22). Only Kadb, with the app's
  own key. Stray `adb` servers use a different key, re-prompt the TV after restarts, and confuse
  users. CI emulator tests may use `adb`.
- **Pins:** `kadb-mdns` 2.1.4 (2.1.5 isn't published). The build targets JVM 21 bytecode, because
  Kotlin can't emit 27 yet, and runs on the bundled current JDK. Add `slf4j-nop` or route JmDNS
  logging to the app log.

**Not yet verified on hardware**, all before release:
- Wireless-debugging **pairing** (Kadb + Conscrypt 2.10.0 on Apple Silicon), plus Wireless
  debugging's trust, port and toggle behaviour after a reboot.
- A **real Android TV:** the launcher swap, the second restart test and the auto-revert. This is
  the riskiest path in the design.
- **Rescue** against a TV during boot.
- **mDNS returning results.** In the spike it only started, because the TV doesn't advertise.
- **Packaged builds:** macOS arm64 and x64, signed and unsigned (including the Local Network
  behaviour of the packaged app, not a terminal), Windows x64, Linux x64.
- The takeover on a non-TCL Google TV (Android 13/14). The design already handles both outcomes.
- The 5555 authorization lapse period. Also handled either way.

**Gates, which replace "revisit B before building further":**
- **Building `core`, `flows` and the UI may start now.** The 5555 path they depend on is verified.
- **Release gate for Wireless debugging:** if pairing isn't verified on hardware by release, the
  release **ships 5555-only**, with Wireless debugging hidden behind a "coming soon" note. If it's
  verified and fails, revisit approach B for that transport only.
- **Release gate for the Android TV swap:** without a real Android TV run of the swap, its second
  restart test and its auto-revert, the release offers **tile-only on Android TV** too.
- **Release gate for the strong Rescue promise:** without a hardware run of Rescue against a TV
  during boot (polling, the guarded batched command, recovery), the release treats **every TV as
  limited tier** for wording and the Phase B confirmation. The Rescue tile still works best-effort,
  without the "usually works" claim.

**Original gating-spike list.** From **packaged** builds on macOS **arm64 and x64**, Windows
x64 and Linux x64, against a real Google TV and a real Android TV:
- pairing with a code;
- connecting over Wireless debugging and over 5555;
- mDNS discovery;
- shell commands with **separate exit code and output**;
- APK install;
- the persistent-trust test for both transports;
- the 5555 authorization lapse period;
- `reboot` over ADB, and reading `boot_id` and `sys.boot_completed`;
- the Wireless-debugging port and toggle behaviour after a reboot;
- the macOS Local Network prompt for signed and unsigned builds;
- the accessibility-service enable actually binding on Android 13/14 Google TV.
(This original list is superseded by the results and gates above.)

## Architecture (A)

Gradle multi-module project:
- **`core`** (pure Kotlin, no UI or device I/O):
  - parsers;
  - package-name validation;
  - classification with precedence;
  - safety rules;
  - log record types;
  - undo ordering;
  - command plans built from validated tokens.
- **`device`**: a `TvConnection` interface:
  - `shell` returns `{exitCode, stdout, stderr}`;
  - `install`, `uninstall`, `push`, `getprop`, `reboot`;
  - discovery and pairing over Kadb.
  **Every call has a timeout** (see Spike results) and reports `Timeout` distinctly. A fake
  implementation is used for tests; it can simulate success, failure, a **hang** and a dropped
  connection.
- **`flows`**: the stateful safety flows, which drive `core` plans through `TvConnection`:
  - Connect and Check;
  - Back up;
  - Apply with its phases and restart tests;
  - the Home step;
  - Undo;
  - Rescue;
  - Re-check.
  They're UI-free and fully testable against the fake.
- **`desktop`**: Compose Desktop UI — the tools-hub shell and screens only, observing `flows`.
- **`launcher`**: the Android Home screen, as described in Home screen.

**The ADB key:** generated on first run, stored in the per-user data folder with owner-only file
permissions, and never logged or exported.

## Build, signing and release

- **The launcher APK is built and signed once,** in one CI job with the release key. The identical
  artifact is embedded in all installers, and its SHA-256 is published.
- **Release key (my call):**
  - The owner creates a new key with a strong password and keeps an offline backup.
  - CI reads it from a GitHub Actions secret; CI never generates one.
  - The fork's test `key.jks` is not reused.
  - The key never changes.
- **Local and fork-PR builds** use a debug key and a `.dev` package suffix, so they never collide
  with a release-signed launcher.
- **Desktop installers** come from the Compose Gradle plugin and jpackage:
  - `.dmg` (macOS, arm64 and x64);
  - `.msi` (Windows);
  - `.deb` and `.rpm` plus a portable archive (Linux).
  Built per OS and architecture in CI and published to GitHub Releases with SHA-256 checksums.

## Licensing and own identity

- **A fresh repository** with fresh history, not a GitHub fork.
- **Branding and package ID:** the product's name, branding, icon and Android package ID are the
  owner's own. tv-detox is named only in credits and in the "earlier Home-screen change" screen.
- **Shell logic is ported to Kotlin,** not shipped.
- **Notices travel with the binaries:** an in-app **About → Licenses** screen, plus license files
  in every installer. They cover:
  - **tv-detox:** its full MIT copyright and permission notice ("Copyright (c) 2026 Ansub Khan"
    plus the permission text from its `LICENSE`);
  - **Kadb and kadb-mdns:** Apache-2.0 notices;
  - **Conscrypt:** Apache-2.0, plus BoringSSL's notices;
  - Kadb's other transitive dependencies;
  - Compose Multiplatform and Skiko;
  - the bundled OpenJDK runtime's legal files.
- **No code from 0TV** (GPL-3.0). Ideas and public behaviour only.
- **Separately, and first:** offer the launcher security fix upstream to tv-detox as a pull
  request.
- **Git and GitHub:** use the owner's personal GitHub account **VibratingKoala**, not their work
  account. Commits use a repo-local identity, `Vibrating Koala
  <60092964+VibratingKoala@users.noreply.github.com>`, with no AI co-author lines.

## Testing

- **`core` unit tests on fixture dumps from real TVs and emulators,** with named cases for:
  - each precedence step and computed lock;
  - unreadable flags;
  - duplicate list entries;
  - list conflicts (`candidates.sh` wins);
  - "already off";
  - Wi-Fi: unreadable, no hardware, and unlock only on a successful read;
  - partial reads, both the dropped connection and the exit 0 with missing markers;
  - unknown system app locked, user app selectable;
  - package-name validation rejecting injected or odd names from each source;
  - TV-ID mismatch;
  - re-check re-classification;
  - accessibility merge and removal (short and full forms, other services, empty result, `null`);
  - each log record type's undo;
  - undo ordering and partial failure (launcher kept);
  - a crash between the log write and the command;
  - Home-step gating (5555 must have survived a reboot, allowlist, `is_launcher` refusals);
  - the post-swap and second-restart auto-revert;
  - `UPDATE_INCOMPATIBLE`;
  - the tv-detox undo port (listener, `setupwraith`, fakeinput, list deletion only when verified);
  - restart-test pass criteria: unchanged `boot_id` fails, a crash inside the stability window
    fails, a changed Home fails; a Philips `homeintentresolver` fixture and a Google TV takeover
    fixture pass check 5 by foreground package;
  - the "wouldn't stay off" handling;
  - the persistence mark and its consequences (tile-only, wording, Phase B confirmation);
  - the empty-Phase-A restart probe;
  - Wi-Fi unreadable locking everything;
  - validation of `android` and of `$` components, plus quoting;
  - log generation and format-version handling;
  - Rescue's guard and its no-local-copy path;
  - the device-type count excluding our launchers;
  - **from the spike:**
    - a **hung** call times out and is treated as "couldn't ask", never success;
    - fire-and-forget `reboot` returns within 5 s even when the connection dies;
    - Local Network detection (macOS 15+, unreachable on a connected subnet), and no detection
      for an off-subnet or unreachable host on older macOS;
    - the takeover enable sequence (launch, prior-list record, single-command re-toggle, bind
      check);
    - the interrupted re-toggle restored from `accessibility-prior`;
    - "takeover doesn't persist" fallback to tile-only, with the mark surviving archive;
    - Re-check judging the takeover by binding;
    - current-user targeting: every per-user command carries the recorded user, and undo targets
      it after the current user changes.
- **Flows against the fake `TvConnection`**, including transport-specific restart tests and
  Rescue's batched first command.
- **CI integration on emulators:** `android-tv` and a **Google TV** image.
- **The launcher:** its HOME activity ignores intent extras; the accessibility service toggles
  correctly.
- **Before each release:** manual tests on at least one real Android TV and one Google TV,
  covering **each shipped transport**, both restart tests, and Rescue. Each release gate's
  hardware run, where met, is repeated before each release.

## Open for the owner

- The project **name**, which drives the package ID, branding and repo name.
- The **license**. I suggest MIT.
- **Code signing.** I recommend at least macOS notarization ($99/yr Apple Developer); unsigned apps
  on recent macOS need a trip into System Settings to open. Windows signing is optional.
- The **look**. Mockups come after the spike, before UI work.

## Left to the builder

- Library versions beyond those pinned here.
- Module internals and coroutine/state structure.
- The rule data-file format.
- CI layout.
- Error-message wording: plain language, no jargon.
- Launcher theming.
- The exact restart-test polling intervals within the stated timeout.
