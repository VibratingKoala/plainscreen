# Spike findings (feeds the v1 design)

Mac: macOS 26.5.2, arm64 (Apple Silicon), JDK 27.0.1, Gradle 9.9.3, Kotlin 2.4.21.
Libraries: Kadb 2.1.5, kadb-mdns 2.1.4 (2.1.5 isn't published), Conscrypt 2.10.0.
TV: Google TV (model and Android version TBD, filled in from `info`).

## Build-time findings (no TV needed)

1. **`kadb-mdns` 2.1.5 doesn't exist on Maven Central;** 2.1.4 does. Kadb's README is wrong. Pin
   2.1.4.
2. **Kadb depends on `com.github.Flyfish233:spake2-java:1.1.1` from JitPack,** not Maven Central.
   - JitPack builds from GitHub on demand. That's a supply-chain risk.
   - v1 must restrict JitPack to that one group (`exclusiveContent`) and turn on Gradle
     dependency verification (`verification-metadata.xml` with SHA-256), or vendor the jar.
   - It's also the pairing crypto, so it's security-critical. It needs a license and source review.
3. **Kotlin 2.4.21 can't target JVM bytecode 27.** v1 compiles to JVM 21 bytecode and runs on the
   bundled current JDK.
4. **`KadbMdnsJvm.close()` blocks for a long time, or hangs,** after a discovery. v1 must close it
   off the UI thread and never block shutdown on it.
5. **JmDNS logs through SLF4J** with no provider, so it prints a warning. Add `slf4j-nop` or route it
   to the app log.
6. **Discovery started on macOS with no Local Network prompt shown** for a Homebrew-JDK CLI run.
   Whether results arrive is unknown until the TV is advertising. Check this with the TV.

## TV findings — "Smart TV Pro", Google TV, Android 11 (SDK 30), 2026-12-20

7. **No Wireless debugging on this Android 11 Google TV.** The vendor removed it. Only USB
   debugging, which also serves network ADB on port 5555. **Wireless-debugging pairing (Kadb +
   Conscrypt 2.10.0 on Apple Silicon) is still untested;** it needs an Android 11+ phone or
   another TV.
8. **macOS 26 Local Network permission blocks everything,** including the router, with
   `NoRouteToHostException` / "No route to host" while internet works. It blocked the terminal
   (kitty) until the user enabled it in System Settings → Privacy & Security → Local Network and
   relaunched. **v1 must detect this exact error and show the guided fix.** The packaged app needs
   `NSLocalNetworkUsageDescription`.
9. **Separate exit code, stdout and stderr: PASS** (`exit=3`, `to-stdout`, `to-stderr`).
10. **Persistent trust: PASS.** After "Always allow", a reconnect (about 3.8 s) needed no prompt.
    It also survived the restart.
11. **`enabled_accessibility_services` reads the literal string `null`** when unset. The design's
    null handling is needed.
12. **`persist.adb.tcp.port=5555`:** port 5555 came back by itself after the restart, so this TV
    qualifies for the strong rescue tier.
13. **Restart proof works.** `boot_id` changed (`8fee684d…` → `2dfe5618…`), `sys.boot_completed=1`,
    Home unchanged (`launcherx/.home.HomeActivity`).
14. **CRITICAL: Kadb has no read timeout.** `shell("reboot")` blocked forever (15+ min) on the dead
    socket after the TV rebooted. v1 must wrap **every** `TvConnection` call in a timeout
    (coroutine `withTimeout` plus closing the connection), and send `reboot` fire-and-forget with a
    short timeout.
15. **The separate `adb` CLI uses a different key,** so running it triggers a new "Allow" prompt on
    the TV. v1 never shells out to `adb`; everything goes through Kadb with the app's own key.
16. **Home-button takeover: works on Android 11, but only after two extra steps.**
    - Writing `enabled_accessibility_services` and `accessibility_enabled 1` left the service
      **enabled but not bound** (`Bound services:{}`).
    - Cause: a freshly installed package is in the **stopped** state (`stopped=true
      notLaunched=true`).
    - Fix that worked: **(a)** launch the app once (`am start -n <pkg>/.MainActivity`), then
      **(b)** re-toggle: clear the service list and `accessibility_enabled 0`, then restore both.
      Then `Bound services:{Home button}`, and pressing Home brings up `com.ansub.tvhome/.MainActivity`.
    - Launching alone wasn't enough; the re-toggle was also needed. 0TV's code uses the same
      re-toggle.
    - **v1 must verify binding** (`dumpsys accessibility` → Bound services), not just the setting.
    - The re-toggle briefly clears **all** accessibility services, which would interrupt TalkBack.
      v1 must restore the exact prior list straight away, and warn if TalkBack is on.
17. **This TV has a second Android user (User 10).** Package state is per user. v1 must act on
    the current user (`am get-current-user`) and not assume user 0.
18. **Restart-test timing** (second run, with the `reboot` fix):
    - reachable again after 36 s, and `sys.boot_completed=1` straight away;
    - `boot_id` changed, and it was stable through the 60 s window;
    - Home resolved the same as before.
    One restart test took about 2 minutes end to end on this TV.
19. **The TV is a TCL** (`TclPhoneWindowManager`, `TGuard` memory manager, and the
    `com.tcl.suspension` app manager).
    - **The Home-button takeover does NOT survive a restart here.** After reboot,
      `accessibility_enabled` was reset to `0` and the service wasn't bound. That happened both
      when it was enabled by `settings put` and when **the user enabled it in the TV's own
      Settings → Accessibility menu**. In the second case it was set back to `0` straight away and
      never bound.
    - It only bound when (a) the app's process was running and (b) the enabled list was
      re-toggled.
    - Likely cause: TCL's auto-start or background restrictions stop the system starting the
      service's process, so Android drops it. Not proven, but the behaviour matches every
      observation.
    - **Design impact:** option B ("Home-button takeover") isn't reliable on TCL Google TVs. Expect
      the same on other vendors with aggressive app managers.
20. **TCL's Settings app sends usage analytics** (`BI_SDK`), including when the user opens
    Accessibility. That's a good candidate for the bloat lists and data-file notes.
21. **Naming:** "Home button" as a service label confused the user. v1 labels it clearly, e.g.
    "<App> — open clean Home", with a one-line description.
22. **The stray `adb` server re-prompts after a restart.** A leftover `adb` server, using its own
    key, kept reconnecting and re-raised "Allow USB debugging?" after the reboot. The user ticked
    "Always allow", so the Mac's standard `~/.android/adbkey` is now trusted by this TV too
    (low risk; revoke with "Revoke USB debugging authorizations" when done). v1 never runs or
    leaves the `adb` CLI.
23. **The TV was restored after the test:** launcher uninstalled; accessibility cleared for users 0
    and 10; Home = `launcherx/.home.HomeActivity`.

## Still unverified

- **Wireless-debugging pairing** with Kadb + Conscrypt 2.10.0 on Apple Silicon. No device with
  Wireless debugging was available; an Android 11+ phone would do.
- **The 5555 authorization lapse period** (about 7 days on Android 11+). It needs time, not a test.
- **The takeover on a non-TCL Google TV.** It may survive restarts where there's no aggressive app
  manager.
