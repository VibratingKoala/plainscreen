# Plan 2a: Plan 1 Hand-off Fixes and the `device` Module Implementation Plan (rev 3)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended)
> or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`)
> syntax for tracking.

**Goal:** Close the Plan 1 hand-off items in `core`, then build `device`: the only code that talks to a
TV.
- It's a `TvConnection` over Kadb in which **every call returns within its timeout and a failure never
  leaves a half-dead session in use**.
- It also has a scriptable fake and connector for Plan 2b, mDNS discovery, Wireless-debugging pairing,
  a private ADB key store, and network-error classification, including macOS's Local Network block.

**Architecture:** `device` is a Kotlin/JVM module depending on `core`.
- It sends only `core.shell.Cmd.text` and never spawns processes.
- Kadb sits behind internal seams (`AdbSession`, `SessionFactory`, `CallRunner`, `MdnsBackend`, a
  pair function and a key provider), so timeout, locking, error-mapping and discovery logic is
  unit-tested with stubs. Real Kadb is exercised only by an owner-gated hardware test.
- Plan 2b programs against `TvConnection` and `TvConnector`, using `FakeTvConnection` and
  `FakeTvConnector` from `testFixtures`.

**Tech Stack:**
- Kotlin 2.4.21 (JVM bytecode 21), Gradle 9.9.3
- `com.flyfishxu:kadb:2.1.5`, `com.flyfishxu:kadb-mdns:2.1.4`
- `org.conscrypt:conscrypt-openjdk-uber:2.10.0`
- `org.slf4j:slf4j-nop:2.0.20`
- kotlin-test on JUnit 6.1.3, and the `java-test-fixtures` plugin

**Spec:** `docs/superpowers/specs/2026-12-06-plainscreen-v1-design.md`. Sections:
- Connect and Check;
- Approaches considered → Spike results (timeouts everywhere, Local Network detection, the shipped app
  never uses the `adb` CLI, pins);
- Architecture.

Binding hand-off: `docs/superpowers/plans/2026-12-22-plan-2-handoff.md`. Spike evidence:
`docs/research/2026-12-20-spike-findings.md` and `/Users/koalamac/Documents/0tv/spike/src/main/kotlin/Spike.kt`.

**Verified facts:** checked with `javap` against Kadb 2.1.5, kadb-mdns 2.1.4 and Conscrypt 2.10.0 on
2026-12-23.
- `Kadb.Companion.create(String, int, int, int, KadbOptions)`.
- `Kadb.shell(String): AdbShellResponse(output, errorOutput, exitCode)`.
- `install(File, vararg String)`, `uninstall(String)`, `push(File, String, int, long)`.
- `Kadb.Companion.pair(host, port, code, name)` is `suspend`.
- `KadbCertPolicy(keySizeBits, certValidityDays, autoHealInvalidPrivateKey, subject)`, with auto-heal
  defaulting to true.
- `KadbCertException` subtypes: `PrivateKeyParseFailed`, `StoreReadFailed`, `StoreWriteFailed`,
  `PolicyViolation`.
- `com.flyfishxu.kadb.exception.AdbPairAuthException` is thrown by `tls.TlsErrorMapper` for TLS alerts
  meaning "this TV doesn't trust our key". `AdbAuthException` is never constructed in 2.1.5.
- `KadbCert.loadOrGenerateState` regenerates a **null or empty** key before checking auto-heal.
- The transport is `AsynchronousSocketChannel`. A drop surfaces as `EOFException`,
  `ClosedChannelException`, `AsynchronousCloseException`, `InterruptedByTimeoutException`, or a plain
  `IOException` ("Connection reset by peer", "Broken pipe").
- Pairing failures, including a wrong code, surface as plain `IOException` from `PairingConnectionCtx`.
  Which message a wrong code gives is **unverified**, because no Wireless-debugging device was
  available.
- `MdnsServiceType` is `{ADB, TLS_CONNECT, TLS_PAIRING}` with `dnsType`.
  `MdnsStatus {STOPPED, STARTING, STARTED, FAILED}`.
- `Conscrypt.isAvailable()` is true on macOS arm64 with JDK 27. 2.10.0 ships osx-aarch_64,
  osx-x86_64, linux-aarch_64, linux-x86_64 and windows-x86_64.

## Roadmap

| Plan | Scope |
|---|---|
| 1 | `core` ✅ (5e802bf, 201 tests) |
| **2a (this)** | hand-off fixes in `core` · `device` |
| 2b | `flows`: Connect/Check, Back up, Apply, Home step, Undo, Rescue, Re-check, `ComputerCopy`. Written after 2a, against `device`'s real interfaces (Task 12 writes its hand-off) |
| 3–5 | launcher · desktop UI · packaging and release |

Deferred: the Plan 1 hand-off's "deferred minor test hardening" isn't in 2a. It's a later `core`
hardening item; none of it is safety-blocking.

## Global Constraints

- **Identity:** repo-local `Vibrating Koala <60092964+VibratingKoala@users.noreply.github.com>`.
  - Check `git config user.name` and `git config user.email` before every commit, and stop if they
    differ.
  - No AI attribution.
  - Never fall back to the machine's name.
- **Outward actions:**
  - Pushing reviewed waves to `VibratingKoala/plainscreen` `main` has the owner's standing approval.
  - Nothing else outward: never PRs, forks or issues on others' repos.
  - The hardware run (Task 10) needs the owner's yes at the time.
- **Packages:** `app.plainscreen.device.<area>`, with the directory mirroring the package. JVM 21
  bytecode, as in `core`.
- **Supply chain:**
  - Maven Central, plus JitPack only for group `com.github.Flyfish233` (already configured).
  - Dependency verification stays on. Regenerate `gradle/verification-metadata.xml` **from an empty
    `GRADLE_USER_HOME`** whenever dependencies change, and never hand-edit it.
  - Only Task 3 changes dependencies.
- **Commands:**
  - Always prefix Gradle with `JAVA_HOME=/opt/homebrew/opt/openjdk`.
  - Run from the task's worktree root.
  - Focused: `./gradlew :device:test --tests '<FQCN pattern>'` (or `:core:test`). Full: `./gradlew
    :core:test :device:test`.
- **Shell safety:**
  - `device` sends only `core.shell.Cmd.text`; new command texts are added to `core.Cmds`.
  - **No `ProcessBuilder` or `Runtime.exec` in `device`.**
- **Endpoints are IPv4 literals only.**
  - `Endpoint.host` must match `^(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(\.(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3}$`,
    and `port ∈ 1..65535`. Otherwise `IllegalArgumentException`.
  - `Endpoint.address()` builds an `Inet4Address` with `InetAddress.getByAddress(bytes)`, never with
    `getByName`. **No DNS lookups anywhere.**
- **Calls:**
  1. Every `TvConnection` call first does `lock.tryLock(timeoutS, SECONDS)`. If it can't get the lock →
     `Failed(TIMEOUT, "busy")`, and the connection is **not** closed.
  2. With the lock held, it calls `runner.run(timeoutS * 1000L − lockWaitMs, …)`, which gives the
     **remaining** milliseconds, at least 1. `ThreadCallRunner` runs the work on a **fresh daemon
     `Thread`** (name `plainscreen-call`) that completes a `CompletableFuture`, waiting
     `future.get(timeoutMs, MILLISECONDS)`. So a call's total wait, lock included, stays within
     `timeoutS`.
  3. On timeout it closes the session on a separate daemon thread (never awaited), sets `isOpen =
     false`, and returns `Failed(TIMEOUT)`.
  4. On **any** exception from the session it closes the connection the same way and returns
     `Failed(NetErrors.classify(…))`. Kadb's session state is unknown after an exception. **Fail
     closed.**
  5. A non-zero shell exit code is `Ok(ShellOutput)`, not a failure. Callers judge exit codes.
  6. After close, calls return `Failed(CLOSED)` immediately, without touching the lock or the session.
     `close()` never takes the lock.
- **Timeouts** come from `core.Timing`: `CALL_TIMEOUT_S = 30`, `REBOOT_FIRE_TIMEOUT_S = 5`. Install is
  `DeviceTiming.INSTALL_TIMEOUT_S = 180`.
- **`detail` strings** are never raw exception messages, shell output, pairing codes or key material.
  `detail` is the exception's simple class name.
  - For `INSTALL_REFUSED` only, it's the first `INSTALL_(FAILED|PARSE_FAILED)_[A-Z_]+` token found in
    the exception message.
- **Local Network detection** (design): no internet probe.
  - **macOS** means `os.name` starts with `Mac` (case-insensitive).
  - On macOS with major `os.version` ≥ 15, any of these to `endpoint.address()` inside a directly
    connected IPv4 subnet → `LOCAL_NETWORK_BLOCKED`:
    - `NoRouteToHostException`;
    - `ConnectException`, `SocketException` or `IOException` whose message contains `No route to host`
      or `EHOSTUNREACH`.
  - Otherwise → `NO_ROUTE`.
- **ADB key:**
  - Per-user app-data folder, with folder mode `700` and file mode `600` on POSIX.
  - Never overwritten, never logged, never exported.
  - Pairing code: exactly 6 ASCII digits.
- **Test JVM:** `device` tests run with `jvmArgs("--enable-native-access=ALL-UNNAMED")`, which silences
  Conscrypt's JDK 27 native-access warnings.

## Review Focus

1. **A TV that stops answering mid-call.** The call returns within its timeout, and the next call fails
   fast instead of reusing the dead session.
   → Task 5 `hangingShellTimesOutAndClosesSession`, `callAfterTimeoutFailsFastAsClosed`,
   `eachDropExceptionClosesConnection`.
2. **macOS blocking the app from the LAN.** The user gets Local Network guidance, not "TV not found".
   → Task 6 `macos15SubnetNoRouteIsLocalNetworkBlocked`.
3. **Two screens calling at once.** No interleaving, and no caller waits beyond its own timeout.
   → Task 5 `concurrentCallsAreSerialised`, `busyConnectionTimesOutWithoutClosing`.
4. **A corrupt, empty or loosely permissioned key file.** It's reported, never silently replaced, and
   connect doesn't proceed.
   → Task 7 `corruptKeyIsReportedNotReplaced`, `emptyKeyFileIsCorruptNotRegenerated`,
   `permissionsTightenedOnLoad`; Task 5 `corruptKeyFailsConnectWithoutOpeningSession`.
5. **Hostile mDNS records** (empty name, port 0 or 70000, a hostname that would need DNS) are dropped,
   never resolved, never offered. → Task 8 `invalidRecordsDropped`.

## Execution waves

| Wave | Tasks (parallel) | Needs merged first |
|---|---|---|
| 0 | the coordinator commits this plan file to `main` | — |
| 1 | Task 1 · Task 2 · Task 3 | — |
| 2 | Task 4 · Task 6 | Tasks 2 and 3 (`FailReason` comes from Task 3, so Task 6 doesn't need Task 4) |
| 3 | Task 7 · Task 8 | Task 7: Task 6 · Task 8: Task 4 |
| 4 | Task 5 · Task 9 | Tasks 4, 6 and 7 (`CallRunner` comes from Task 4) |
| 5 | Task 10 (hardware, owner-gated) | Tasks 5, 8 and 9 |
| 6 | Task 12 (2b hand-off doc) | Task 10 (passed or skipped) |

Same-wave rule: a task never consumes a file another task in its own wave creates. Each task's
**Consumes** list names only files merged in earlier waves.

Each task runs in its own worktree on `p2a/task-<n>`, cut from `main` after its dependencies merge.
The coordinator merges in task order.

---

### Task 1: Evidence-based `holds()` (ruling R10)

**Files:** modify `core/src/main/kotlin/app/plainscreen/core/restart/RestartEvaluator.kt`; test
`core/src/test/kotlin/app/plainscreen/core/restart/RestartEvaluatorTest.kt`.

**Interfaces — Produces** (replaces the current 3-argument version):
`fun holds(loggedOff: Set<String>, fullList: ParseResult<PackageList>, disabledList:
ParseResult<PackageList>): HoldResult`.

**Rules**, where the first match wins:
1. Either read is `Partial` → `HoldResult(∅, ∅, loggedOff)`.
2. `loggedOff` non-empty and `disabledList.value.valid` empty → `HoldResult(∅, ∅, loggedOff)`.
3. Otherwise:
   - `holding = loggedOff ∩ disabled.valid`;
   - `nowEnabled = full.valid − disabled.valid`;
   - `wouldntStayOff = (loggedOff − disabled.valid) ∩ nowEnabled`;
   - `unknown = loggedOff − holding − wouldntStayOff`.

- [ ] **Step 1: Write the tests.** Each asserts the full `HoldResult`.
  - `partialFullListAllUnknown`: `holds({a}, Partial, Ok({a}))` == `(∅, ∅, {a})`.
  - `partialDisabledListAllUnknown`.
  - `emptyDisabledWithLoggedOffAllUnknown`: `holds({a, b}, Ok({a, b, c}), Ok(∅))` == `(∅, ∅, {a, b})`.
  - `appMissingFromBothListsIsUnknown`: `holds({a, b}, Ok({b, c}), Ok({b}))` == `({b}, ∅, {a})`.
  - `appSeenEnabledWouldntStayOff`: `holds({a, b}, Ok({a, b, c}), Ok({b}))` == `({b}, {a}, ∅)`.
  - Rewrite the old `holds` tests for the new signature.
- [ ] **Step 2:** `./gradlew :core:test --tests 'app.plainscreen.core.restart.*'`. Expect FAIL
  (compile).
- [ ] **Step 3:** Implement. Replace the KDoc, and delete the old "pass both sets empty" convention.
- [ ] **Step 4:** Run the same focused command, then `./gradlew :core:test`. Expect PASS.
- [ ] **Step 5:** Commit: `fix(core): holds() needs evidence an app is back on (R10)`.

### Task 2: Setting reads that feed locks fail closed; on-TV log path; probe command

**Files:**
- Modify: `core/src/main/kotlin/app/plainscreen/core/parse/Parsers.kt`,
  `core/src/main/kotlin/app/plainscreen/core/shell/Cmds.kt`,
  `core/src/main/kotlin/app/plainscreen/core/undo/UndoPlanner.kt`.
- Tests: `…/parse/ParsersTest.kt`, `…/shell/CmdsTest.kt`, `…/undo/UndoPlannerTest.kt`.

**Interfaces — Produces:**
- `Parsers.imePackages(defaultIme: ParseResult<String?>, enabledImes: ParseResult<String?>):
  ParseResult<Set<String>>`.
- `Parsers.a11yPackages(value: ParseResult<String?>): ParseResult<Set<String>>`.
- Rule, for each input:
  - `Partial` → `Partial`.
  - `Ok(null)` or `Ok("")` → no elements.
  - Otherwise split on `:`, drop blank elements. **Every** remaining element must yield
    `Names.packageOf(e) != null` **and** contain `/`; else `Partial("unreadable setting")`.
    - The `/` rule rejects `java.lang.SecurityException: …`, because a real component always has `/`.
    - For the default IME the value is a single component, with the same rule.
- `object TvLog { const val PATH = "/data/local/tmp/plainscreen.json" }`, declared in `Cmds.kt`
  (package `app.plainscreen.core.shell`).
- `Cmds.readTvLog()`: `cat /data/local/tmp/plainscreen.json`.
- `Cmds.probe()`: `echo plainscreen-ok`.
- `UndoPlanner.rescueBatch`'s guard uses `TvLog.PATH`, so its text is unchanged.

- [ ] **Step 1: Write the tests.**
  - `imePartialPropagates`.
  - `imeErrorTextIsPartial`: `Ok("Error: unknown setting")` → Partial.
  - `imeSecurityExceptionIsPartial`: `Ok("java.lang.SecurityException: Permission denial")` → Partial.
  - `imeRealTclSampleStillParses`: the existing sample through `Ok`, which gives the same set as
    before.
  - `a11yNullAndEmptyAreEmpty`.
  - `a11yErrorTextIsPartial`.
  - `readTvLogText` and `probeText`: exact strings.
  - `rescueGuardUsesTvLogPath`: the guard contains `"f=" + TvLog.PATH`.
  - Update the existing callers in the tests.
- [ ] **Step 2:** `./gradlew :core:test`. Expect FAIL.
- [ ] **Step 3:** Implement. `a11yComponents(String?)` stays as it is (used by `A11yList`).
- [ ] **Step 4:** `./gradlew :core:test`. Expect PASS.
- [ ] **Step 5:** Commit: `fix(core): IME and accessibility reads fail closed; on-TV log path; probe`.

### Task 3: The `device` module, dependencies, verification, CI

**Files:**
- Modify: `settings.gradle.kts` (add `include(":device")`), `gradle/libs.versions.toml`,
  `.github/workflows/ci.yml` (the run step becomes `./gradlew :core:test :device:test --no-daemon`).
- Create: `device/build.gradle.kts`, `device/src/test/kotlin/app/plainscreen/device/SmokeTest.kt`.
- Create: `device/src/main/kotlin/app/plainscreen/device/FailReason.kt`. It holds `enum class
  FailReason`, exactly as listed in Task 4's Interfaces, with the meanings table as KDoc. It lives
  here so Tasks 4 and 6 can both use it in wave 2.
- Regenerate: `gradle/verification-metadata.xml`.

**Catalogue additions** (`[versions]` / `[libraries]`):
- `kadb = "2.1.5"`, `kadbMdns = "2.1.4"`, `conscrypt = "2.10.0"`, `slf4j = "2.0.20"`.
- `kadb = { module = "com.flyfishxu:kadb", version.ref = "kadb" }`.
- `kadb-mdns = { module = "com.flyfishxu:kadb-mdns", version.ref = "kadbMdns" }`.
- `conscrypt-uber = { module = "org.conscrypt:conscrypt-openjdk-uber", version.ref = "conscrypt" }`.
- `slf4j-nop = { module = "org.slf4j:slf4j-nop", version.ref = "slf4j" }`.

`device/build.gradle.kts`:
```kotlin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { alias(libs.plugins.kotlin.jvm); `java-test-fixtures` }
java { sourceCompatibility = JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_21) } }
dependencies {
    implementation(project(":core"))
    implementation(libs.kadb); implementation(libs.kadb.mdns); implementation(libs.conscrypt.uber)
    runtimeOnly(libs.slf4j.nop)
    testFixturesImplementation(project(":core"))
    testImplementation(kotlin("test")); testImplementation(platform(libs.junit.bom)); testRuntimeOnly(libs.junit.launcher)
}
tasks.test {
    useJUnitPlatform { if (!project.hasProperty("hardware")) excludeTags("hardware") }
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    systemProperty("plainscreen.tv", (project.findProperty("plainscreen.tv") ?: "").toString())
}
```

- [ ] **Step 1:** Write `SmokeTest.conscryptLoadsOnThisOs`:
  `assertTrue(org.conscrypt.Conscrypt.isAvailable())`. CI runs it on all three OSes.
- [ ] **Step 2:** `GRADLE_USER_HOME=$(mktemp -d) ./gradlew --write-verification-metadata sha256
  --refresh-dependencies help :core:test :device:test`.
- [ ] **Step 3:** `GRADLE_USER_HOME=$(mktemp -d) ./gradlew :core:test :device:test`. Expect PASS.
  Also `grep -c 'spake2-java' gradle/verification-metadata.xml` must be ≥ 1.
- [ ] **Step 4:** Commit: `build: add device module with Kadb, mDNS, Conscrypt and verification`. If
  `conscryptLoadsOnThisOs` fails on any OS in CI after the wave merges, the coordinator stops and
  reports it. That's the design's Wireless-debugging release gate.

### Task 4: `TvConnection` API, `TvConnector`, and the fakes

**Files:**
- Create: `device/src/main/kotlin/app/plainscreen/device/TvConnection.kt`.
- Create: `device/src/testFixtures/kotlin/app/plainscreen/device/FakeTvConnection.kt` (also holds
  `FakeTvConnector`).
- Create: `device/src/main/kotlin/app/plainscreen/device/run/CallRunner.kt`.
- Test: `device/src/test/kotlin/app/plainscreen/device/FakeTvConnectionTest.kt`, `EndpointTest.kt`,
  `run/ThreadCallRunnerTest.kt`.

**`CallRunner`** is used by Tasks 5 and 9, which is why it lives here:
```kotlin
internal interface CallRunner { fun <T> run(timeoutMs: Long, block: () -> T): RunOutcome<T> }
internal sealed interface RunOutcome<out T> { data class Done<T>(val value: T) : RunOutcome<T>; data class Threw(val e: Throwable) : RunOutcome<Nothing>; data object TimedOut : RunOutcome<Nothing> }
internal object ThreadCallRunner : CallRunner   // fresh daemon Thread "plainscreen-call" + CompletableFuture; on timeout the thread is abandoned, never interrupted-and-awaited
```
Its tests:
- `runnerReturnsDone`.
- `runnerCapturesThrow`.
- `runnerTimesOutAndReturnsPromptly`: the block sleeps 10 s; `timeoutMs = 300` gives `TimedOut` in
  under 1 s.
- `runnerThreadIsDaemon`.

`FailReason` already exists, from Task 3. Task 4 doesn't redeclare it.

**Interfaces — Produces:**
```kotlin
data class Endpoint(val host: String, val port: Int) { fun address(): java.net.Inet4Address }   // validation per Global Constraints
data class ShellOutput(val exitCode: Int, val stdout: String, val stderr: String)
enum class FailReason { TIMEOUT, DISCONNECTED, CLOSED, REFUSED, NO_ROUTE, LOCAL_NETWORK_BLOCKED, AUTH_REJECTED,
                        PAIRING_FAILED, INSTALL_REFUSED, KEY_CORRUPT, KEY_UNREADABLE, OTHER }   // file from Task 3
sealed interface CallResult<out T> {
    data class Ok<T>(val value: T) : CallResult<T>
    data class Failed(val reason: FailReason, val detail: String) : CallResult<Nothing>
}
interface TvConnection : AutoCloseable {
    val endpoint: Endpoint
    val isOpen: Boolean
    fun shell(cmd: Cmd, timeoutS: Int = Timing.CALL_TIMEOUT_S): CallResult<ShellOutput>
    fun install(apk: java.nio.file.Path, timeoutS: Int = DeviceTiming.INSTALL_TIMEOUT_S): CallResult<Unit>
    fun uninstall(pkg: String, timeoutS: Int = Timing.CALL_TIMEOUT_S): CallResult<Unit>   // !Names.isPackage(pkg) → IllegalArgumentException
    fun writeTvLog(json: String, timeoutS: Int = Timing.CALL_TIMEOUT_S): CallResult<Unit> // remote path is always TvLog.PATH
    fun reboot(): CallResult<Unit>
}
fun interface TvConnector { fun connect(endpoint: Endpoint): CallResult<TvConnection> }
object DeviceTiming { const val INSTALL_TIMEOUT_S = 180 }
```

**FailReason meanings**, so Plan 2b maps them to user messages:

| Reason | Meaning |
|---|---|
| TIMEOUT | the TV didn't answer in time. On first connect over 5555, it's usually the "Allow debugging?" prompt waiting on the TV |
| DISCONNECTED | the session dropped |
| CLOSED | the connection was already closed |
| REFUSED | nothing is listening (debugging off) |
| NO_ROUTE | the address is unreachable |
| LOCAL_NETWORK_BLOCKED | macOS permission |
| AUTH_REJECTED | the TV doesn't trust this computer's key (TLS) |
| PAIRING_FAILED | wrong or expired code, or the pairing exchange failed |
| INSTALL_REFUSED | Android refused the APK; `detail` is the `INSTALL_FAILED_…` token |
| KEY_CORRUPT / KEY_UNREADABLE | a problem with the local key file |

**`FakeTvConnection(endpoint = Endpoint("192.168.0.117", 5555))`:**
- **Scripting:**
  - `on(text, result)` sets a fixed answer for an exact command text.
  - `onSequence(text, vararg results)` gives successive answers. The last one repeats.
  - `onPrefix(prefix, result)`. Precedence: exact `on` or `onSequence` first, then the longest
    matching prefix.
  - `hangOn(text)` makes that call return `Failed(TIMEOUT, "")` and closes the fake.
  - `dropAfter(n)`: after `n` calls every call returns `Failed(DISCONNECTED, "")`, and `isOpen` is
    false.
- **Recording:** `calls: List<String>`, with entries such as `shell:<text>`, `install:<fileName>`,
  `uninstall:<pkg>`, `writeTvLog:<json>`, `reboot`.
- **Defaults:**
  - Unscripted shell text → `Failed(OTHER, "unscripted: <text>")`.
  - `install` and `uninstall` → `Ok`, unless scripted with `onInstall(result)` / `onUninstall(result)`.
  - `reboot` → `Ok`, and closes the fake.
  - `close()` makes `isOpen` false; every later call → `Failed(CLOSED, "")`.
  - `readTvLog()` before any write → `Ok(ShellOutput(1, "", "No such file or directory"))`.
  - After `writeTvLog(j)`, `readTvLog()` → `Ok(ShellOutput(0, j, ""))`.
- **`FakeTvConnector(vararg results: CallResult<TvConnection>)`** returns them in order (the last
  repeats) and records `attempts: List<Endpoint>`.

- [ ] **Step 1: Write the tests.**
  - `scriptedShellReturnsOutput`.
  - `sequenceThenRepeatLast` (three calls → r1, r2, r2).
  - `exactBeatsPrefix` and `longestPrefixWins`.
  - `unscriptedCommandFailsLoudly` (the reason is `OTHER` and `detail` starts `unscripted:`).
  - `hangReturnsTimeoutAndCloses` and `dropAfterDisconnects`.
  - `closedCallsFailClosed`.
  - `rebootClosesFake`.
  - `callsRecordedInOrder`.
  - `uninstallRejectsBadPackage`.
  - `readTvLogBeforeWriteIsMissing` and `writeTvLogThenReadBack`.
  - `connectorReturnsInOrderAndRecords`.
  - Endpoint tests: `endpointRejectsBadPort` (0, 70000), `endpointRejectsHostname`
    (`evil.example`, `::1`, `256.1.1.1`, `1.2.3`), `addressDoesNoDnsLookup` (`192.168.0.117` gives
    those bytes).
- [ ] **Step 2:** `./gradlew :device:test`. Expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** `./gradlew :device:test`. Expect PASS.
- [ ] **Step 5:** Commit: `feat(device): TvConnection API, connector and fakes`.

### Task 6: Host OS and network error classifier (pure)

**Files:** create `device/src/main/kotlin/app/plainscreen/device/net/NetErrors.kt`; test
`…/net/NetErrorsTest.kt`.

**Interfaces — Produces:**
```kotlin
data class HostOs(val name: String, val majorVersion: Int?) { val isMac: Boolean; val isWindows: Boolean }  // name startsWith "Mac"/"Windows", ignoreCase
data class LocalSubnet(val address: java.net.Inet4Address, val prefixLength: Int)
object NetErrors {
    fun classify(t: Throwable, target: java.net.Inet4Address?, os: HostOs, subnets: List<LocalSubnet>): FailReason
    fun currentOs(): HostOs                       // os.name; os.version's leading integer, else null
    fun localSubnets(): List<LocalSubnet>         // NetworkInterface: up, non-loopback, IPv4 InterfaceAddresses
    fun inSubnet(addr: java.net.Inet4Address, s: LocalSubnet): Boolean
}
```

**Classification:** walk `t` and its causes, outermost first. The first throwable matching any rule
decides; the rules apply in this order to each throwable:
1. `InterruptedByTimeoutException` or `SocketTimeoutException` → `TIMEOUT`.
2. `AdbPairAuthException` → `AUTH_REJECTED`.
3. No-route (the Global Constraints definition):
   - `LOCAL_NETWORK_BLOCKED` if `os.isMac`, `majorVersion != null`, `majorVersion ≥ 15`, `target !=
     null` and `target` is in some subnet;
   - else `NO_ROUTE`.
4. `ConnectException`: message contains `refused` (ignoring case) → `REFUSED`; `timed out` →
   `TIMEOUT`; else `NO_ROUTE`.
5. `EOFException`, `ClosedChannelException`, `AsynchronousCloseException`, or an `IOException` whose
   message contains `reset`, `broken pipe` or `closed` (ignoring case) → `DISCONNECTED`.

If no throwable in the chain matches → `OTHER`.

- [ ] **Step 1: Write the tests.**
  - `macos15SubnetNoRouteIsLocalNetworkBlocked`: `NoRouteToHostException`, target `192.168.0.117`,
    subnet `192.168.0.144/24`, `HostOs("Mac OS X", 26)` → `LOCAL_NETWORK_BLOCKED`.
  - `macos14IsPlainNoRoute`, `offSubnetIsPlainNoRoute`, `linuxIsPlainNoRoute`, `nullTargetIsPlainNoRoute`.
  - `ehostunreachMessageRecognised`: `SocketException("connect failed: EHOSTUNREACH")`.
  - `connectExceptionRefusedVsTimedOut`: "Connection refused" → `REFUSED`; "Operation timed out" →
    `TIMEOUT`; "x" → `NO_ROUTE`.
  - `dropExceptionsAreDisconnected`, one assertion each: `EOFException`, `ClosedChannelException`,
    `AsynchronousCloseException`, `IOException("Connection reset by peer")`,
    `IOException("Broken pipe")`.
  - `nioTimeoutIsTimeout`: `InterruptedByTimeoutException`.
  - `pairAuthIsAuthRejected`.
  - `causeChainWalked`: `RuntimeException(NoRouteToHostException())` on the macOS 15 subnet →
    `LOCAL_NETWORK_BLOCKED`.
  - `unknownIsOther`.
  - `inSubnetBoundaries`: in `/24`, `.0` and `.255` are true and the next /24 is false; `/32` matches
    only itself.
  - `currentOsVersionParsing`, through an internal `parseMajor`: `"26.5.2"` → 26, `"10.0"` → 10,
    `"abc"` → null.
- [ ] **Step 2:** `./gradlew :device:test --tests 'app.plainscreen.device.net.*'`. Expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same command. Expect PASS.
- [ ] **Step 5:** Commit: `feat(device): network error classification incl. macOS Local Network block`.

### Task 7: ADB key store

**Files:** create `device/src/main/kotlin/app/plainscreen/device/key/KeyStore.kt`; test
`…/key/KeyStoreTest.kt` (temp directories only).

**Interfaces:**
- Consumes: `HostOs`, `NetErrors.currentOs()` (Task 6).
- Produces:
  ```kotlin
  object AppDirs { fun dataDir(os: HostOs, env: Map<String, String>, home: String): java.nio.file.Path; fun default(): java.nio.file.Path }
  sealed interface KeyState { data object Ready : KeyState; data object Created : KeyState
      data class Corrupt(val path: java.nio.file.Path) : KeyState; data class Unreadable(val path: java.nio.file.Path, val detail: String) : KeyState }
  class KeyStore(val dir: java.nio.file.Path) { val keyPath: java.nio.file.Path /* dir/adbkey.pem */; fun ensure(): KeyState }
  ```

**`AppDirs.dataDir`:**
- macOS → `home/Library/Application Support/Plainscreen`.
- Windows → `env["APPDATA"]/Plainscreen` if APPDATA is set and absolute, else `home/AppData/Roaming/Plainscreen`.
- Other → `env["XDG_DATA_HOME"]/plainscreen` if set and absolute, else `home/.local/share/plainscreen`.

**`ensure()` sequence:** guarded by one process-wide lock, because `KadbCert` is a global singleton.
1. Create `dir` if it's missing. On POSIX, set it to `700` **before** any key is generated.
2. If `keyPath` exists with size 0 → return `Corrupt` **without touching Kadb**. Kadb would silently
   regenerate an empty key.
3. If `keyPath` exists and is unreadable → `Unreadable(path, "read")`.
4. Call `KadbCert.configure(OkioFilePrivateKeyStore(keyPath.toString().toPath(), FileSystem.SYSTEM),
   KadbCertPolicy(autoHealInvalidPrivateKey = false))`, then `KadbCert.ensureReady()`.
5. Map exceptions:
   - `KadbCertException.PrivateKeyParseFailed` → `Corrupt`;
   - `StoreReadFailed` / `StoreWriteFailed` → `Unreadable(path, simpleClassName)`;
   - other → `Unreadable(path, "other")`.
6. On POSIX, set `keyPath` to `600`. If chmod throws → `Unreadable(path, "permissions")`.
7. Return `Created` if the file didn't exist before step 4, else `Ready`.

On Windows, POSIX modes are skipped; KDoc notes that `%APPDATA%` is per-user by ACL.

- [ ] **Step 1: Write the tests.**
  - `dataDirMac`, `dataDirWindowsAppdata`, `dataDirWindowsNoAppdata`, `dataDirLinuxXdg`,
    `dataDirLinuxRelativeXdgIgnored`, `dataDirLinuxNoXdg`. These must pass on **every** CI OS, so build
    all inputs from the host's own paths:
    - `home = tempDir.toAbsolutePath().toString()`.
    - The absolute env values (`APPDATA`, `XDG_DATA_HOME`) are `tempDir.resolve("env").toAbsolutePath().toString()`.
    - The relative value is `"rel/data"`.
    - Compare with `Path` equality, e.g. `assertEquals(Path.of(appdata, "Plainscreen"), dataDir(HostOs("Windows 11", 10), mapOf("APPDATA" to appdata), home))`.
    - Never hard-code `/` or `C:\` strings.
  - `createsKeyWithOwnerOnlyPermissions`: POSIX, via `assumeTrue`. File `rw-------`, dir `rwx------`,
    state `Created`.
  - `secondEnsureIsReadyAndKeyUnchanged`: same bytes.
  - `corruptKeyIsReportedNotReplaced`: write `"not a key"`; `Corrupt`; bytes unchanged.
  - `emptyKeyFileIsCorruptNotRegenerated`: a zero-byte file gives `Corrupt`, and the size is still 0.
  - `permissionsTightenedOnLoad`: a `644` key becomes `600`; state `Ready`.
  - `keyNeverLogged`: redirect `System.out` and `System.err` during `ensure`; neither contains
    `PRIVATE KEY`.
- [ ] **Step 2:** `./gradlew :device:test --tests 'app.plainscreen.device.key.*'`. Expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same command. Expect PASS.
- [ ] **Step 5:** Commit: `feat(device): private ADB key store`.

### Task 8: Discovery

**Files:** create `device/src/main/kotlin/app/plainscreen/device/discovery/Discovery.kt`; test
`…/discovery/DiscoveryTest.kt`.

**Interfaces:**
- Consumes: `Endpoint` (Task 4).
- Produces:
  ```kotlin
  enum class ServiceKind { LEGACY_CONNECT, TLS_CONNECT, PAIRING }        // MdnsServiceType ADB, TLS_CONNECT, TLS_PAIRING
  enum class DiscoveryStatus { STARTING, RUNNING, FAILED, STOPPED }      // MdnsStatus STARTING, STARTED, FAILED, STOPPED
  data class DiscoveredTv(val name: String, val endpoint: Endpoint, val kind: ServiceKind)
  interface DiscoveryHandle : AutoCloseable {
      val found: kotlinx.coroutines.flow.StateFlow<List<DiscoveredTv>>
      val status: kotlinx.coroutines.flow.StateFlow<DiscoveryStatus>
  }
  internal interface MdnsBackend : AutoCloseable { val state: kotlinx.coroutines.flow.StateFlow<com.flyfishxu.kadb.mdns.MdnsDiscoveryState>; fun start() }
  object Discovery {
      fun start(): DiscoveryHandle                                        // KadbMdnsJvm()-backed
      internal fun start(backend: MdnsBackend): DiscoveryHandle
      internal fun map(name: String?, host: String?, port: Int, type: com.flyfishxu.kadb.mdns.MdnsServiceType): DiscoveredTv?
      fun matchingName(tvs: List<DiscoveredTv>, nameOrSerial: String): List<DiscoveredTv>
  }
  ```

**`map` drops (returns null)** when:
- the name is null or blank, or longer than 255;
- the host fails the `Endpoint` IPv4 regex. It's checked with the regex **before** constructing
  `Endpoint`; never resolve;
- the port isn't in `1..65535`.

**The handle:**
- It owns `CoroutineScope(SupervisorJob() + Dispatchers.Default)`, collecting `backend.state`.
- `found` is `allDevices` mapped through `map`, nulls dropped, de-duplicated by `(endpoint, kind)`,
  sorted by name.
- `status` maps `MdnsStatus`.
- `close()` cancels the scope, sets `STOPPED`, and calls `backend.close()` on a daemon thread. It
  returns immediately.

**`matchingName(tvs, x)`:**
- Trim `x`. Blank → empty list.
- A TV matches if any of these hold, ignoring case:
  - `name` equals `x`;
  - `name` equals `"adb-" + x` (the classic `_adb._tcp` form);
  - `name` starts with `"adb-" + x + "-"` (the TLS form `adb-<serial>-<suffix>`).
- No other partial matches.

- [ ] **Step 1: Write the tests.**
  - `mapsThreeServiceTypes`: ADB → `LEGACY_CONNECT`, TLS_CONNECT → `TLS_CONNECT`, TLS_PAIRING →
    `PAIRING`.
  - `invalidRecordsDropped`: name `""`, name of length 256, port 0, port 70000, host `evil.example`,
    host `::1`, host `999.1.1.1` → all null.
  - `foundDedupedAndSorted`: a stub backend emits a duplicate; the list is unique and sorted. Wait
    with `runBlocking { withTimeout(2_000) { handle.found.first { it.isNotEmpty() } } }`; never sleep.
  - `failedStatusExposed`.
  - `matchingNameExactAndSerialForm`: `"Living Room TV"` matches itself ignoring case;
    `"adb-ABC123-xyz"` and `"adb-ABC123"` both match `"abc123"`.
  - `matchingNameNoPartials`: `"abc12"` and `"Living"` → empty.
  - `blankMatchesNothing`.
  - `closeReturnsImmediately`: the stub backend's `close` sleeps 10 s; `close()` returns in under
    200 ms and the status is `STOPPED`.
- [ ] **Step 2:** `./gradlew :device:test --tests 'app.plainscreen.device.discovery.*'`. Expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same command. Expect PASS.
- [ ] **Step 5:** Commit: `feat(device): mDNS discovery that never blocks shutdown`.

### Task 5: `KadbTvConnection`: locking, timeouts, failure handling

**Files:**
- Create: `device/src/main/kotlin/app/plainscreen/device/kadb/AdbSession.kt`,
  `…/kadb/KadbTvConnection.kt`.
- Test: `…/kadb/KadbTvConnectionTest.kt`, `…/kadb/NoProcessSpawningTest.kt`.

**Interfaces:**
- Consumes: Task 4 types, including `CallRunner` and `ThreadCallRunner`; `NetErrors` and `HostOs`
  (Task 6); `KeyStore`, `KeyState` and `AppDirs` (Task 7); `Cmds.probe()` and `Cmds.reboot()`.
- Produces:
  ```kotlin
  internal interface AdbSession : AutoCloseable { fun shell(text: String): ShellOutput; fun install(apk: java.io.File); fun uninstall(pkg: String); fun push(src: java.io.File, remotePath: String) }
  internal fun interface SessionFactory { fun open(endpoint: Endpoint): AdbSession }   // real: Kadb.create(host, port)
  // CallRunner, RunOutcome and ThreadCallRunner come from Task 4 (run/CallRunner.kt)
  class KadbTvConnection internal constructor(override val endpoint: Endpoint, private val session: AdbSession, private val runner: CallRunner, private val os: HostOs, private val subnets: List<LocalSubnet>) : TvConnection {
      companion object {
          val connector: TvConnector                                  // = TvConnector { connect(it) }
          fun connect(endpoint: Endpoint): CallResult<TvConnection>   // real factory, real runner, KeyStore(AppDirs.default())::ensure
          internal fun connect(endpoint: Endpoint, factory: SessionFactory, runner: CallRunner, ensureKey: () -> KeyState, os: HostOs, subnets: List<LocalSubnet>): CallResult<TvConnection>
      }
  }
  ```

**`connect` order:**
1. `ensureKey()`. `Corrupt` → `Failed(KEY_CORRUPT, "")`; `Unreadable` → `Failed(KEY_UNREADABLE, d)`.
   The factory isn't called.
2. Open the session through `runner.run(CALL_TIMEOUT_S * 1000L) { factory.open(endpoint) }`:
   - `TimedOut` → `Failed(TIMEOUT)`;
   - `Threw` → `Failed(NetErrors.classify(…))`;
   - `Done` → continue.
3. Probe: `shell(Cmds.probe())` must be `Ok` with exit 0 and `stdout.trim() == "plainscreen-ok"`.
   Otherwise close and return `Failed(OTHER, "probe")`, or the call's own failure.
   - On first connect over 5555 an unanswered "Allow debugging?" prompt shows up as
     `Failed(TIMEOUT)`. Plan 2b tells the user to press Allow.

**Per-call behaviour** is exactly the Global Constraints "Calls" rules.
- `install` maps an exception whose message contains an `INSTALL_FAILED_…` or `INSTALL_PARSE_FAILED_…`
  token to `Failed(INSTALL_REFUSED, token)` and **doesn't** close the connection. Other exceptions
  follow the rules.
- `writeTvLog` writes to `Files.createTempFile("plainscreen", ".json")`, deleted in `finally`, then
  `session.push(tmp, TvLog.PATH)`.

**`reboot()`:**
- Already closed → `Failed(CLOSED)`.
- `tryLock(REBOOT_FIRE_TIMEOUT_S)` fails → `Failed(TIMEOUT, "busy")`, and the connection is **not**
  closed. This is the only case where the "always mark closed" rule below doesn't apply.
- Otherwise run `session.shell(Cmds.reboot().text)` on the runner with the remaining part of
  `REBOOT_FIRE_TIMEOUT_S`:
  - `Done` with exit 0 → `Ok`;
  - `Done` with a non-zero exit → `Failed(OTHER, "exit <n>")`;
  - `TimedOut` → `Ok`;
  - `Threw` with a reason of `DISCONNECTED` or `TIMEOUT` (adbd went down with the TV) → `Ok`;
  - `Threw` with any other reason → `Failed(reason)`.
- **Always** mark the connection closed afterwards.

- [ ] **Step 1: Write the tests.** Use stub sessions and a real `CallRunner` with 1 s timeouts, except
  where a stub runner is noted.
  - `hangingShellTimesOutAndClosesSession`: the stub blocks on a latch. Returns `Failed(TIMEOUT)` in
    < 2 s; `isOpen` is false; the stub's `close()` is called within 1 s.
  - `callAfterTimeoutFailsFastAsClosed`: < 100 ms, `Failed(CLOSED)`, and the stub records no new call.
  - `eachDropExceptionClosesConnection`: a plain loop over the five drop exceptions from Task 6,
    each with a fresh connection → `DISCONNECTED` and `isOpen` false. Don't use
    `junit-jupiter-params`; it isn't a dependency.
  - `nonZeroExitIsOkNotFailure`.
  - `concurrentCallsAreSerialised`: two threads; the stub records an overlap counter whose max must
    be 1.
  - `busyConnectionTimesOutWithoutClosing`: call A uses `timeoutS = 10` and its stub blocks for 3 s;
    call B with `timeoutS = 1` →
    `Failed(TIMEOUT, "busy")` in < 1.5 s, and `isOpen` is still true until A completes.
  - `closeDoesNotWaitForRunningCall`: `close()` returns in < 200 ms while a call is blocked.
  - `installRefusalKeepsConnectionOpen`: the stub throws `IOException("Failure
    [INSTALL_FAILED_UPDATE_INCOMPATIBLE: …]")` → `Failed(INSTALL_REFUSED,
    "INSTALL_FAILED_UPDATE_INCOMPATIBLE")`, `isOpen` true.
  - `installDefaultTimeoutIs180`: with no lock contention, a stub `CallRunner` records `timeoutMs`,
    which must be `in 179_000..180_000`.
  - `rebootBusyDoesNotClose`: call A (`timeoutS = 10`) blocks; `reboot()` gives
    `Failed(TIMEOUT, "busy")` within about 5 s, and `isOpen` stays true.
  - `writeTvLogPushesOnlyToTvLogPathAndDeletesTemp`.
  - `rebootOkWhenCallHangs`, `rebootOkWhenSocketDropsImmediately`, `rebootFailsOnNonZeroExit`,
    `rebootOnClosedIsClosed`: each asserts the result **and** that `isOpen` is false afterwards.
  - `corruptKeyFailsConnectWithoutOpeningSession`: `ensureKey` returns `Corrupt` →
    `Failed(KEY_CORRUPT)`, and the factory is never called.
  - `probeMismatchFailsConnectAndCloses`.
  - `detailNeverContainsMessages`: a stub throws `IOException("secret-123")`; `detail` doesn't contain
    `secret-123`.
  - `NoProcessSpawningTest.noProcessSpawning`: walk `File("src/main")` (the test working directory
    is the `device` project dir). Assert ≥ 1 `.kt` file was scanned, and that none contains
    `ProcessBuilder` or `Runtime.getRuntime().exec`.
- [ ] **Step 2:** `./gradlew :device:test --tests 'app.plainscreen.device.kadb.*'`. Expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same command, then `./gradlew :core:test :device:test`. Expect PASS, with
  no single test over 10 s.
- [ ] **Step 5:** Commit: `feat(device): Kadb connection with locking, timeouts and fail-closed errors`.

### Task 9: Pairing

**Files:** create `device/src/main/kotlin/app/plainscreen/device/pairing/Pairing.kt`; test
`…/pairing/PairingTest.kt`.

**Interfaces:**
- Consumes: `Endpoint`, `CallResult`, `FailReason` (Task 4); `KeyStore`, `KeyState`, `AppDirs`
  (Task 7); `NetErrors` (Task 6); `CallRunner` and `ThreadCallRunner` (Task 4).
- Produces:
  ```kotlin
  object Pairing {
      fun validCode(code: String): Boolean                     // ^[0-9]{6}$ on ASCII digits only
      fun pair(endpoint: Endpoint, code: String, timeoutS: Int = Timing.CALL_TIMEOUT_S): CallResult<Unit>
      internal fun pair(endpoint: Endpoint, code: String, timeoutS: Int, ensureKey: () -> KeyState, runner: CallRunner,
                        pairFn: (host: String, port: Int, code: String) -> Unit): CallResult<Unit>
  }
  ```
  The public overload uses `KeyStore(AppDirs.default())::ensure`, `ThreadCallRunner`, and `{ h, p, c ->
  runBlocking { Kadb.pair(h, p, c) } }`.

**Order** (each step stops on failure):
1. `validCode` false → `Failed(PAIRING_FAILED, "code")`. No key, no network.
2. `ensureKey()`. `Corrupt` / `Unreadable` → `KEY_CORRUPT` / `KEY_UNREADABLE`.
3. `runner.run(timeoutS * 1000L) { pairFn(...) }`:
   - `TimedOut` → `TIMEOUT`;
   - `Threw` → `NetErrors.classify`, where `TIMEOUT`, `NO_ROUTE`, `LOCAL_NETWORK_BLOCKED`, `REFUSED`
     and `AUTH_REJECTED` are kept and **anything else → `PAIRING_FAILED`**. The wrong-code message is
     unverified, so we don't depend on it.
   - `Done` → `Ok`.

- [ ] **Step 1: Write the tests.**
  - `validCodeRules`: `"123456"` true; `"12345"`, `"1234567"`, `"12a456"`, `"１２３４５６"` and
    `" 123456"` false.
  - `invalidCodeTouchesNothing`: `ensureKey` and `pairFn` are both never called.
  - `keyProblemStopsBeforeNetwork`.
  - `pairTimesOut`: `pairFn` blocks; 1 s → `TIMEOUT`.
  - `pairPassesTimeoutInMillis`: a stub runner records `timeoutMs`; with `timeoutS = 1` it must be `1_000`. Also `pairSucceedsWithinTimeout`: `pairFn` sleeps 200 ms, real runner, `timeoutS = 1` → `Ok`.
  - `ioFailureIsPairingFailed`: `pairFn` throws `IOException("Exchanging message wasn't
    successful.")` → `PAIRING_FAILED`.
  - `refusedStaysRefused`: `ConnectException("Connection refused")`.
  - `codeNeverInDetail`: `pairFn` throws `IOException("bad 123456")`; `detail` doesn't contain
    `123456`.
  - No test touches the real app-data folder; all use stubs.
- [ ] **Step 2:** `./gradlew :device:test --tests 'app.plainscreen.device.pairing.*'`. Expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run the same command. Expect PASS.
- [ ] **Step 5:** Commit: `feat(device): wireless-debugging pairing`.

### Task 10: Hardware check (owner-gated, read-only)

**Files:** create `device/src/test/kotlin/app/plainscreen/device/HardwareTest.kt`, annotated
`@Tag("hardware")`. Task 3 already set up the build: it's excluded unless `-Phardware`, and
`plainscreen.tv` is passed through.

- [ ] **Step 1: Ask the owner.** Ask for a yes, the TV's address, and USB debugging on. Tell them:
  - The app uses **its own new key**, in `~/Library/Application Support/Plainscreen/adbkey.pem`, so
    the TV will show **"Allow debugging?"**. Tick "Always allow" and press OK within 30 s.
  - The test is **read-only**: no disable, enable, install, uninstall, reboot or log writes.

  If declined, record "skipped" in Task 12's hand-off.
- [ ] **Step 2: Write the tests.** Read `System.getProperty("plainscreen.tv")`; if it's blank, skip
  with `assumeTrue`. Parse it as `host:port`.
  - `connectsAndProbes`: `KadbTvConnection.connect` is `Ok`.
  - `currentUserParses`: `shell(Cmds.currentUser())` is `Ok` with exit 0, and
    `Parsers.currentUser(stdout)` isn't null. Don't assert 0; TVs can run as user 10.
  - `sdkIsInteger`: `getprop(Prop.SDK)` gives exit 0 and an `intProp` ≥ 24.
  - `packageListAndFlagsRead`: `packageList(requireMarker = true)` is `Ok` and `packageFlags` is
    `Ok`.
  - `discoveryStartsAndCloses`: `close()` returns in < 1 s.
- [ ] **Step 3:** Run `./gradlew :device:test -Phardware -Pplainscreen.tv=<host:port> --tests
  'app.plainscreen.device.HardwareTest'`. Expect PASS. Paste the output into the report.
- [ ] **Step 4:** Commit: `test(device): owner-gated read-only hardware check`.

### Task 12: Plan 2b hand-off

**Files:** create `docs/superpowers/plans/2026-12-23-plan-2b-handoff.md`.

- [ ] **Step 1: Write it.** It covers:
  - the `TvConnection` / `TvConnector` contracts and the `FailReason` meanings table, including that
    TIMEOUT on first connect usually means the Allow prompt;
  - the `FakeTvConnection` / `FakeTvConnector` scripting API;
  - `KeyState`-to-user-message needs;
  - `Discovery.matchingName` as Rescue's guard against prompting other TVs;
  - `Pairing` failure semantics (the wrong-code path is unverified);
  - `holds()` and setting-read `Partial` rules;
  - Task 10's result (passed, or skipped);
  - that Kadb's `uninstall` throws on any non-zero exit, so a TV-side refusal (including "not
    installed") comes back as `Failed(OTHER)` **and closes the connection**. Plan 2b must reconnect
    afterwards;
  - every item still open from `2026-12-22-plan-2-handoff.md`.
- [ ] **Step 2:** Commit: `docs: Plan 2b hand-off from Plan 2a`.

---

## Done criteria

- `./gradlew :core:test :device:test` passes, and CI is green on all three OSes, including
  `conscryptLoadsOnThisOs`.
- Every Review Focus test exists and passes.
- Task 10 has passed, or is recorded as skipped.
- Task 12 is committed.
- Every commit is by the VibratingKoala noreply identity, with no AI attribution.
