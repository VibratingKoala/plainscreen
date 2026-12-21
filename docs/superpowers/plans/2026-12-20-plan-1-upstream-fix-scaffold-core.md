# Plan 1: Upstream Fix, Project Scaffold and `core` Implementation Plan (rev 4)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended)
> or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`)
> syntax for tracking.

**Goal:** Ship the tv-detox launcher security fix upstream. Then create Plainscreen's Gradle project with
supply-chain controls and CI, and build the pure `core` module: every safety rule of the design as
tested, UI-free, device-free Kotlin.

**Architecture:** `core` is a pure Kotlin/JVM library (no I/O, no Android, no Kadb). It parses TV command
output, classifies packages, builds every shell command from validated tokens, models the change log and
its on-TV file, and decides undo order, Home-swap eligibility and restart verdicts. Later plans (`device`,
`flows`, `launcher`, `desktop`) consume these interfaces. This plan creates only `core` and the build.

**Tech Stack:**
- Kotlin 2.4.21 (proven in the spike; JVM bytecode 21)
- Gradle 9.9.3 wrapper
- kotlinx-serialization-json 1.13.0
- kotlin-test on the JUnit Platform (JUnit BOM 6.1.3)
- GitHub Actions on macOS, Windows and Linux

**Spec:** `docs/superpowers/specs/2026-12-06-plainscreen-v1-design.md` (the "design"). Spike evidence is in
`docs/research/2026-12-20-spike-findings.md`. Section names refer to the design's headings.

## Roadmap (this plan is 1 of 5)

| Plan | Scope | Owner decisions it waits on |
|---|---|---|
| **1 (this)** | tv-detox upstream PR · scaffold · `core` | none |
| 2 | `device` (Kadb `TvConnection`, timeouts on every call, discovery, pairing) · `flows` · the computer-copy model (`ComputerCopy`: serial, model, first snapshot, survives-restart mark) · extra `Cmds` for flows | none |
| 3 | `launcher` (patched tv-detox launcher, package `app.plainscreen.home`, no `ConfigReceiver`, label "Plainscreen") | release signing key before release CI |
| 4 | `desktop` UI | approve mockups first |
| 5 | Packaging, notices, release gates, hardware gate runs | code-signing choice |

## Global Constraints

- **Identity:** every commit in both repos uses the repo-local identity `Vibrating Koala
  <60092964+VibratingKoala@users.noreply.github.com>`.
  - Before every commit, run `git config user.name` and `git config user.email`. They must print exactly
    those two values; if they don't, stop and set them.
  - Never fall back to the machine's name. No AI attribution in commits, PRs or comments.
- **Outward actions:** each needs the owner's explicit yes, right before it happens. That covers forking,
  pushing and opening a PR.
- **Packages:** source package `app.plainscreen.core.<area>`. The files' directory mirrors the package.
- **Our launcher packages** are passed in as data (`ourPackages: Set<String>`), never hard-coded. Release
  is `app.plainscreen.home`; dev builds are `app.plainscreen.home.dev`; legacy is `com.ansub.tvhome`.
- **Bytecode:** JVM target 21 for Kotlin and Java.
- **Repositories:**
  - Maven Central only. That includes `pluginManagement`: the Kotlin plugin markers are on Central.
  - JitPack is allowed **only** for group `com.github.Flyfish233`, via `exclusiveContent`. It's unused in
    Plan 1 and set up for Plan 2.
  - Dependency verification (SHA-256) is on.
- **Name rules:**
  - package: full match of `[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+`, length ≤ 255;
  - component: full match of `<package>/[A-Za-z0-9_.]+`, with the same length cap. No `$`.
  - Always use `Regex.matches` (whole-string). Never `find` or `containsMatchIn`.
- **Shell safety:** commands are built only by `Cmds` from validated tokens.
  - A package or component token is single-quoted.
  - A user ID is a non-negative `Int`.
  - A setting value is either a validated component list or one of the fixed literals `0` and `1`.
  - No other TV- or file-derived text ever enters a command.
- **Classification precedence** (design, Classification). The first match wins:
  1. computed locks (HOME, IME, accessibility, TV input, ours);
  2. flags unreadable;
  3. PERSISTENT;
  4. Wi-Fi saver, or **Wi-Fi unreadable, which locks everything at this step**;
  5. NEVER;
  6. KEEP;
  7. SAFE;
  8. user-installed;
  9. unknown system.
  - Invalid names are `Keep(INVALID_NAME)` before anything else.
  - `AlreadyOff`, meaning off in the baseline, comes next, ahead of the precedence steps.
  - **No Wi-Fi hardware** skips step 4.
- **Fail closed:**
  - An unreadable or empty read of anything feeding a lock is `Partial` or `Unreadable`, never "nothing
    to lock".
  - An empty list of *disabled* or *user-installed* packages is legitimate.
- **Timing constants** live in `app.plainscreen.core.Timing`:
  - `BATCH_MAX = 5`
  - `BATCH_SETTLE_S = 15`
  - `HOME_SETTLE_S = 30`
  - `STABILITY_WINDOW_S = 60`
  - `RECONNECT_TIMEOUT_S = 240`
  - `REBOOT_FIRE_TIMEOUT_S = 5`
  - `CALL_TIMEOUT_S = 30`
- **Android floor:** `MIN_SDK = 24`, also in `Timing`, named `Limits` inside the same file.
- **On-TV file:** `formatVersion = 1`.
- **User-facing wording:** the `text` and `reason` strings in `core` never contain "adb", "package" or
  "apk" (case-insensitive).
- **Parallel work:** each task runs in its own git worktree on branch `p1/task-<n>`, created from `main`
  after its dependencies are merged (see Execution waves). The coordinator merges branches into `main` in
  task order. A worker never commits to `main`.

## Review Focus

These are inputs no happy-path test covers but a real TV produces. Each has a pinned test.

1. **Garbage, empty or CRLF command output.** Lock-feeding parsers fail closed. A dump truncated
   mid-way leaves the unreached packages with no flags, so they're locked.
   → Task 6 `crlfOutputParsesSameAsLf`, `emptyFeaturesIsUnreadable`, `emptyHomeQueryIsUnreadable`;
   Task 8 `truncatedDumpLeavesMissingPackagesLocked`.
2. **Odd package names on the TV:** `android`, `$`, unicode, a 300-character name. Each is locked and
   never enters a command. → Task 8 `oddNamesAreLockedNeverSelectable`.
3. **A package in two lists** (`com.tcl.micmanager` is in KEEP and SAFE). Precedence decides it.
   → Task 8 `micmanagerIsYourCall`.
4. **A corrupt or hostile on-TV log:** malformed JSON, a newer format, an injected `'; reboot`, a bad
   role holder, `enabled = "2"`. Decode rejects every one. → Task 9 `injectedPackageInLogIsRejected`,
   `badRoleHolderRejected`, `badEnabledValueRejected`.
5. **A stale second computer.** A different log generation never resurrects records.
   → Task 10 `differentGenerationComputerRecordsDiscarded`.

## Execution waves (for parallel workers)

| Wave | Tasks (parallel within a wave) | Needs merged first |
|---|---|---|
| 0 | Task 1 → Task 2 (tv-detox repo) **in parallel with** Task 3 (plainscreen repo) | — |
| 1 | Task 4 · Task 12d (RestartEvaluator) · Task 13 (Timing) | Task 3 |
| 2 | Task 5 · Task 6 · Task 7 · Task 9 · Task 12c (SwapEligibility) | Tasks 4 and 13 (`DeviceType` lives in Task 13) |
| 3 | Task 8 · Task 10 · Task 11 · Task 12a (A11yList) · Task 12b (DeviceCheck) | per task "Consumes" |
| 4 | Task 14 (real fixtures; owner- and TV-gated, single worker) | Tasks 6, 8, 12b |

All dependencies are declared in Task 3, so later tasks never change `verification-metadata.xml`. If a
task needs a new dependency anyway, it stops and asks the coordinator.

---

## Phase 0: tv-detox upstream security fix (repo `/Users/koalamac/Documents/0tv/tv-detox`)

### Task 1: Build the upstream commit

**Files.** Exactly these four go upstream:
- `AndroidManifest.xml`
- `src/com/ansub/tvhome/MainActivity.java`
- `src/com/ansub/tvhome/ConfigReceiver.java` (untracked, new)
- **one** `install.sh` hunk, `@@ -64,13 +65,21 @@` (the broadcast and its check).

These stay **local and uncommitted** on the branch:
- the other two `install.sh` hunks (the comment, and the refusal to download the release);
- all of `build.sh`;
- all of `README.md`.

- [ ] **Step 1: Re-point `origin` and confirm the base.**
  ```bash
  cd /Users/koalamac/Documents/0tv/tv-detox
  git remote set-url origin https://github.com/Ansub/tv-detox.git
  GIT_TERMINAL_PROMPT=0 git fetch origin
  git merge-base --is-ancestor origin/main HEAD && echo BASE-OK
  ```
  Expected: `BASE-OK`. If upstream moved, rebase the working changes onto `origin/main` first.

- [ ] **Step 2: Make install delivery provable.**

  Upstream's `install.sh` downloads `releases/latest/tvhome.apk`, which has no receiver until a new
  release ships, and `am broadcast` to a missing component still prints "Broadcast completed". So:
  - In `ConfigReceiver.onReceive`, after `e.commit()`, call `setResultCode(1)`.
  - In `install.sh`, replace the `*"Broadcast completed"*` match with `*"result=1"*`. The error line
    becomes `echo "This home screen build can't take setup yet (older version?). Update it, then run
    install.sh again: $sent" >&2`. It keeps the trailing `: $sent`, so the raw `am` output is still
    shown.
  - Run `grep -n 'result=1' install.sh` and `grep -n 'setResultCode(1)'
    src/com/ansub/tvhome/ConfigReceiver.java`. Expected: one line each.

- [ ] **Step 3: Stage exactly the upstream set, non-interactively.**
  ```bash
  git checkout -b fix/home-config-receiver
  git add AndroidManifest.xml src/com/ansub/tvhome/MainActivity.java src/com/ansub/tvhome/ConfigReceiver.java
  git diff install.sh > /tmp/install-all.patch
  awk '/^@@/{n++} n==0{hdr=hdr $0 "\n"; next} {buf[n]=buf[n] $0 "\n"}
       END{printf "%s", hdr; for(i=1;i<=n;i++) if (buf[i] ~ /am broadcast/) printf "%s", buf[i]}' \
       /tmp/install-all.patch > /tmp/install-broadcast.patch
  git apply --cached /tmp/install-broadcast.patch
  ```
  The awk uses default context, so the stamp removal, the comment and the broadcast form one hunk. It
  keeps the diff header plus only the hunk containing `am broadcast`.

  Verify:
  - `git diff --cached --stat`: exactly 4 files.
  - `git diff --cached install.sh | grep -c 'releases/latest'`: `0` (the download refusal stays local).
  - `git diff --cached install.sh | grep -c 'es stamp'`: `1` (only the removed stamp line).
  - `git diff --cached install.sh | grep -c 'result=1'`: `1`.

- [ ] **Step 4: Verify the staged tree builds.**
  ```bash
  sh build.sh
  ```
  - The three source files are staged whole, so the working tree has the same APK inputs as the commit.
    The **local** `build.sh` (JDK 27 plus the newest build-tools) builds them. Upstream's `build.sh`
    can't build on this Mac: it needs `openjdk@17`, and its build-tools 34 `d8` fails on JDK 21+ output.
    The PR body says it wasn't built with upstream's toolchain.
  - Then run:
    ```bash
    BT=/opt/homebrew/share/android-commandlinetools/build-tools/37.0.0
    $BT/aapt2 dump xmltree --file AndroidManifest.xml out/tvhome.apk | grep -A3 'E: receiver'
    ```
    Expected lines include `:name(0x01010003)=".ConfigReceiver"`,
    `:permission(0x01010006)="android.permission.DUMP"` and `:exported(0x01010010)=true`.
  - `git show :install.sh | sh -n /dev/stdin` prints nothing. This syntax-checks the staged script, not
    the working copy.
  - **Not verified here:** an emulator smoke run and shellcheck. Shellcheck isn't installed, and
    upstream CI runs it. Say so in the PR.

- [ ] **Step 5: Commit**, after the identity check:
  ```bash
  git commit -F - <<'MSG'
  Only accept home-screen setup from the adb shell

  MainActivity is the exported HOME activity and saved apps/quick/clock/fakeinputs
  from any caller's intent extras, so any installed app could rewrite the home
  screen. Setup now goes to ConfigReceiver, guarded by android.permission.DUMP
  (held by the adb shell, not ordinary apps). The receiver returns result 1, and
  install.sh checks for it, so an older home screen without the receiver is
  reported instead of silently ignored.
  MSG
  ```

### Task 2: Open the upstream PR (outward action)

- [ ] **Step 1: Write the PR body to `/Users/koalamac/Documents/0tv/tv-detox-pr-body.md`.**
  ```markdown
  ## Problem
  `MainActivity` is the exported HOME activity and its `onCreate`/`onNewIntent` saved the `apps`,
  `quick`, `clock` and `fakeinputs` extras from any caller. Any installed app (no permissions) could
  `startActivity` it with extras and persistently replace the apps row or turn on the emulator-only
  fake-input mode.

  ## Fix
  - New `ConfigReceiver`, exported but guarded by `android.permission.DUMP`, which the adb shell
    holds and ordinary apps can't get. It saves the setup and returns result code 1.
  - `MainActivity` no longer reads launch extras; it redraws when the receiver saves.
  - `install.sh` sends setup with `am broadcast -f 0x20 -n …/.ConfigReceiver` and checks for
    `result=1`.

  ## Needs a release
  `install.sh` downloads `releases/latest/tvhome.apk`. Until a release includes this receiver,
  `install.sh` reports that the home screen can't take setup, rather than silently ignoring it.

  ## Tested
  Built locally; the manifest dump shows the DUMP-guarded receiver. Not run on an emulator, and not
  shellchecked locally.

  ## Optional suggestions (not in this PR)
  Pin and verify the release APK download in `install.sh`; build-tools 35+ for JDK 21+.
  ```
- [ ] **Step 2: Show the owner the full `git show HEAD` and the body. Continue only on an explicit
  yes.**
- [ ] **Step 3: Fork, push and open the PR as VibratingKoala.**
  ```bash
  gh repo fork --remote --remote-name fork
  git push fork fix/home-config-receiver
  gh pr create --repo Ansub/tv-detox --head VibratingKoala:fix/home-config-receiver \
    --title "Only accept home-screen setup from the adb shell (HOME activity trusted any app)" \
    --body-file /Users/koalamac/Documents/0tv/tv-detox-pr-body.md
  ```
  Expected: a PR URL.
- [ ] **Step 4: Record the URL, after Task 3 is on `main`,** in
  `plainscreen/docs/research/2026-12-20-spike-findings.md`, in a new "Upstream" section, as its own commit on branch `p1/upstream-note`. If the owner declined, write "not
  submitted (owner declined)".

---

## Phase 1: Scaffold (repo `/Users/koalamac/Documents/0tv/plainscreen`)

### Task 3: Gradle build, `core` module, verification, CI

**Files:**
- Create:
  - `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`;
  - `core/build.gradle.kts`;
  - `core/src/test/kotlin/app/plainscreen/core/SmokeTest.kt`;
  - `.gitignore`, `.gitattributes`;
  - `.github/workflows/ci.yml`;
  - the wrapper files;
  - `gradle/verification-metadata.xml` (generated).
- Commit as well: the design, the findings and this plan (already in `docs/`).

**Interfaces — Produces:** `./gradlew :core:test` green on three OSes.

- [ ] **Step 1: Write the file contents.**

  `gradle/libs.versions.toml`:
  ```toml
  [versions]
  kotlin = "2.4.21"
  serialization = "1.13.0"
  junit = "6.1.3"
  [libraries]
  serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
  junit-bom = { module = "org.junit:junit-bom", version.ref = "junit" }
  junit-launcher = { module = "org.junit.platform:junit-platform-launcher" }
  [plugins]
  kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
  kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
  ```

  `settings.gradle.kts`:
  ```kotlin
  pluginManagement { repositories { mavenCentral() } }
  dependencyResolutionManagement {
      repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
      repositories {
          mavenCentral()
          exclusiveContent {
              forRepository { maven("https://jitpack.io") }
              filter { includeGroup("com.github.Flyfish233") }
          }
      }
  }
  rootProject.name = "plainscreen"
  include(":core")
  ```

  - Root `build.gradle.kts` declares both plugins with `apply false`.
  - `core/build.gradle.kts`:
    - applies both plugins;
    - `java { toolchain {} }` is **not** used. Instead set `java { sourceCompatibility =
      JavaVersion.VERSION_21; targetCompatibility = JavaVersion.VERSION_21 }` and `kotlin {
      compilerOptions { jvmTarget.set(JvmTarget.JVM_21) } }`;
    - dependencies: `implementation(libs.serialization.json)`, `testImplementation(kotlin("test"))`,
      `testImplementation(platform(libs.junit.bom))`, `testRuntimeOnly(libs.junit.launcher)`;
    - `tasks.test { useJUnitPlatform() }`.
  - `gradle.properties`: `org.gradle.jvmargs=-Xmx2g`, `kotlin.code.style=official`.
  - `.gitignore`: `.gradle/`, `build/`, `.idea/`, `*.iml`, `local.properties`, `.DS_Store`, `.kotlin/`,
    `.playwright-mcp/`.
  - `.gitattributes`:
    ```
    * text=auto eol=lf
    *.bat text eol=crlf
    gradlew text eol=lf
    *.jar binary
    core/src/test/resources/fixtures/** -text
    ```

  `SmokeTest.kt`: `@Test fun coreModuleRuns() = assertEquals(4, 2 + 2)`.

- [ ] **Step 2: Generate the wrapper, pin its checksum, and run.**
  ```bash
  gradle wrapper --gradle-version 9.9.3 --gradle-distribution-sha256-sum 4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b
  ./gradlew :core:test
  ```
  Expected: `BUILD SUCCESSFUL`, 1 test.

  If kotlin-test's JUnit 5 adapter conflicts with JUnit BOM 6.1.3, read the requested Jupiter version
  from `./gradlew :core:dependencies --configuration testRuntimeClasspath` and set `junit` to that
  version. Record which it was in the commit message.

- [ ] **Step 3: Turn on verification.**
  ```bash
  ./gradlew --write-verification-metadata sha256 :core:test
  ./gradlew :core:test
  ```
  Expected: `gradle/verification-metadata.xml` exists and the second run passes.

- [ ] **Step 4: Add CI, `.github/workflows/ci.yml`.**
  ```yaml
  name: ci
  on: { push: { branches: [main] }, pull_request: {} }
  permissions: { contents: read }
  jobs:
    test:
      strategy: { matrix: { os: [ubuntu-latest, macos-latest, windows-latest] } }
      runs-on: ${{ matrix.os }}
      steps:
        - uses: actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1
        - uses: gradle/actions/wrapper-validation@e8fca55a592a1b6a1217db26eec54c8faaf5aceb # v6.5.0
        - uses: actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0
          with: { distribution: temurin, java-version: '21' }
        - run: ./gradlew :core:test --no-daemon
          shell: bash
  ```
  Check: `ruby -ryaml -e 'YAML.load_file(ARGV[0]); puts :ok' .github/workflows/ci.yml` prints `ok`.

- [ ] **Step 5: Commit on `main`** (this is the only task that does), after the identity check:
  `git add -A && git commit -m "Add Gradle build, core module, dependency verification and CI; add design,
  spike findings and plan"`.

  Pushing needs the owner's yes. CI must be green on all three OSes before wave 1 starts.

---

## Phase 2: `core`

For every task: write the tests, run them and see the failure, implement, run them and see them pass,
then commit on the task branch after the identity check. Test command: `./gradlew :core:test --tests
'app.plainscreen.core.<area>.*'`.

### Task 4: Names (validation and quoting)

**Files:** `core/src/main/kotlin/app/plainscreen/core/names/Names.kt`; test `…/names/NamesTest.kt`.

**Interfaces:**
- Consumes: none.
- Produces:
  ```kotlin
  object Names {
      const val MAX_LEN = 255
      fun isPackage(s: String): Boolean          // Regex.matches + length ≤ MAX_LEN
      fun isComponent(s: String): Boolean        // package + "/" + [A-Za-z0-9_.]+, ≤ MAX_LEN
      fun expandComponent(s: String): String     // "p/.C" → "p/p.C"; requires isComponent
      fun packageOf(s: String): String?          // text before the first '/' (whole s if none), after
                                                 // dropping any ';…' suffix; returned only if isPackage.
                                                 // The class part is NOT validated, so locks still catch
                                                 // components with '$' or odd classes.
      fun quote(token: String): String           // requires isPackage||isComponent, else IAE; "'$token'"
  }
  ```

- [ ] **Step 1: Write the tests:**
  - `acceptsRealPackages`
  - `rejectsSingleSegment` (`android`)
  - `rejectsEmpty`
  - `rejectsLeadingDigit` (`1a.b`)
  - `rejectsTrailingDot` (`a.b.`)
  - `rejectsTrailingNewline` (`"a.b\n"`)
  - `rejectsShellMetacharacters` (`;`, `'`, space, `$`, `` ` ``)
  - `rejectsOverLength` (a valid-charset name of 256 characters)
  - `componentAcceptsShortAndFull`
  - `componentRejectsDollar`
  - `expandShortForm` (`com.a/.B` → `com.a/com.a.B`)
  - `packageOfIgnoresClassPart` (`a.b/.C$D` → `a.b`; `a.b/.X;sub` → `a.b`; `a.b` → `a.b`; `x/.Y` →
    `null`)
  - `quoteWrapsValidated`
  - `quoteThrowsOnInvalidAndEmpty`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): names`).

### Task 13: Timing and limits

**Files:**
- `core/src/main/kotlin/app/plainscreen/core/Timing.kt`
- `core/src/main/kotlin/app/plainscreen/core/device/DeviceType.kt`
- test `…/TimingTest.kt`

**Interfaces — Produces:**
- `object Timing` and `object Limits`, holding the constants from Global Constraints.
- `enum class DeviceType { GOOGLE_TV, ANDROID_TV }` in package `app.plainscreen.core.device`. It lives
  here, in wave 1, so Tasks 9, 12b and 12c all consume a merged type.

- [ ] **Step 1: Write the test `valuesMatchDesign`.** It asserts each value: 5, 15, 30, 60, 240, 5, 30,
  and `MIN_SDK == 24`.
- [ ] **Step 2:** run the test, implement, run it again, then commit (`feat(core): timing constants`).

### Task 5: Commands (`Cmds`)

**Files:** `core/src/main/kotlin/app/plainscreen/core/shell/Cmds.kt`; test `…/shell/CmdsTest.kt`.

**Interfaces:**
- Consumes: `Names` (Task 4).
- Produces:
  ```kotlin
  @JvmInline value class UserId(val id: Int) { init { require(id >= 0) } }
  class Cmd internal constructor(val text: String)   // Plan 2 adds new builders inside core only
  enum class SecureKey(val key: String) {
      ENABLED_A11Y_SERVICES("enabled_accessibility_services"), A11Y_ENABLED("accessibility_enabled"),
      DEFAULT_IME("default_input_method"), ENABLED_IMES("enabled_input_methods") }
  sealed interface SettingValue {
      data object Delete : SettingValue
      data class Flag(val on: Boolean) : SettingValue                        // emits 1 / 0
      data class Components(val list: List<String>) : SettingValue           // each isComponent; non-empty
  }
  object Cmds { /* functions below; each returns Cmd */ }
  ```

**Exact command texts.** `<u>` is `UserId.id`, `'<x>'` is `Names.quote(x)`, and `<list>` is the components
joined with `:` and quoted as a whole after each element is validated:

| Function | Text |
|---|---|
| `listPackages(u)` | `pm list packages --user <u>` |
| `listDisabled(u)` | `pm list packages -d --user <u>` |
| `listUserInstalled(u)` | `pm list packages -3 --user <u>` |
| `dumpPackages()` | `dumpsys package` |
| `features()` | `pm list features` |
| `dumpWifi()` | `dumpsys wifi` |
| `homeAnswerers(u)` | `cmd package query-activities --brief --user <u> -a android.intent.action.MAIN -c android.intent.category.HOME` |
| `leanbackApps(u)` | `cmd package query-activities --brief --user <u> -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER` |
| `resolveHome(u)` | `cmd package resolve-activity --brief --user <u> -a android.intent.action.MAIN -c android.intent.category.HOME` |
| `dumpTvInputs()` | `dumpsys tv_input` |
| `dumpA11y()` | `dumpsys accessibility` |
| `currentUser()` | `am get-current-user` |
| `getprop(p: Prop)` | `getprop <p.key>`, where `enum class Prop(val key)`: `SDK("ro.build.version.sdk")`, `FIREOS("ro.build.version.fireos")`, `SERIAL("ro.serialno")`, `MODEL("ro.product.model")`, `BOOT_COMPLETED("sys.boot_completed")` |
| `bootId()` | `cat /proc/sys/kernel/random/boot_id` |
| `settingsGet(u, k)` | `settings --user <u> get secure <k.key>` |
| `settingsPut(u, k, v)` | `Delete` → `settings --user <u> delete secure <k.key>`; `Flag` → `settings --user <u> put secure <k.key> 1` or `0`; `Components` → `settings --user <u> put secure <k.key> '<list>'` |
| `disable(u, pkg)` | `pm disable-user --user <u> '<pkg>'` |
| `enable(u, pkg)` | `pm enable --user <u> '<pkg>'` |
| `pressHome()` | `input keyevent KEYCODE_HOME` |
| `foreground()` | `dumpsys activity activities` |
| `reboot()` | `reboot` |
| `startActivity(u, comp)` | `am start --user <u> -n '<comp>'` |
| `setHomeActivity(u, comp)` | `cmd package set-home-activity --user <u> '<comp>'` |
| `addHomeRole(u, pkg)` | `cmd role add-role-holder --user <u> android.app.role.HOME '<pkg>'` |
| `allowLauncherxListener(u)` | `cmd notification allow_listener com.google.android.apps.tv.launcherx/.coreservices.notificationlistener.TvNotificationListenerService <u>` |
| `a11yRetoggle(u)` | `a=$(settings --user <u> get secure enabled_accessibility_services); [ "$a" = null ] && a=; settings --user <u> put secure enabled_accessibility_services ''; settings --user <u> put secure accessibility_enabled 0; sleep 1; settings --user <u> put secure enabled_accessibility_services "$a"; settings --user <u> put secure accessibility_enabled 1` |

`readTvFile()` and `writeTvFile(json)` are **Plan 2**. They need a quoting path for JSON content, and
Plan 2 designs that via `push`, not the shell. The Rescue batch is Task 11's `rescueBatch`.

- [ ] **Step 1: Write the tests:**
  - one exact-text test per function in the table (`listPackagesText` … `allowLauncherxListenerText`);
  - `disableRejectsInjection`;
  - `userIdMustBeNonNegative`;
  - `componentsListValidatesEachAndQuotesWhole` (two components → `'a.b/.X:c.d/.Y'`);
  - `componentsListRejectsDollarElement`;
  - `componentsListRejectsEmpty`;
  - `flagEmitsOneOrZero`;
  - `retoggleHandlesLiteralNull` (the text contains `[ "$a" = null ] && a=`).
- [ ] **Step 2:** run the tests, implement (fixed text as private constants; only quoted tokens and
  `UserId.id` are interpolated), run them again, then commit (`feat(core): command builders`).

### Task 6: Parsers

**Files:** `core/src/main/kotlin/app/plainscreen/core/parse/{ParseResult,Parsers}.kt`; test
`…/parse/ParsersTest.kt`.

**Interfaces:**
- Consumes: `Names`.
- Produces:
  ```kotlin
  sealed interface ParseResult<out T> {
      data class Ok<T>(val value: T) : ParseResult<T>
      data class Partial(val reason: String) : ParseResult<Nothing> }
  data class PackageList(val valid: Set<String>, val invalid: Set<String>)
  sealed interface WifiState {
      data object NoHardware : WifiState
      data class Unreadable(val reason: String) : WifiState
      data class Readable(val savers: Set<String>) : WifiState }
  object Parsers { /* functions below */ }
  ```

Every function first replaces `\r\n` with `\n`.

| Function | Input sample | Rule | Empty / garbage |
|---|---|---|---|
| `packageList(out, requireMarker: Boolean): ParseResult<PackageList>` | `package:com.a.b` lines | Take each line starting `package:`. Names passing `isPackage` go in `valid`, the rest in `invalid`. | `requireMarker = true` with no `package:` line → `Partial`. `false` → `Ok(empty)`. Use `true` for the full list, `false` for `-d` and `-3`. |
| `packageFlags(dump): ParseResult<Map<String, Set<String>>>` | `  Package [com.a] (…):` … `    pkgFlags=[ SYSTEM HAS_CODE PERSISTENT ]` | A `Package [name]` line sets the current package. The **first** `pkgFlags=[ … ]` after it, before the next `Package [`, gives its flag set (`candidates.sh` 116–119). | No `Package [` line → `Partial`. A package with no `pkgFlags` gets no entry, so it's locked by the classifier. |
| `wifi(features, dumpWifi: String?): WifiState` | `feature:android.hardware.wifi`; `Wi-Fi is enabled`; `cname=com.x` | `features` has no `feature:` line at all → `Unreadable`. Has `feature:` lines but **no exact line** `feature:android.hardware.wifi` → `NoHardware`. Otherwise `dumpWifi` is null, has no `^Wi-Fi is ` line, or contains `DUMP TIMEOUT` → `Unreadable`. Otherwise `Readable`, with savers = the `cname=` values that are valid packages. | as stated |
| `settingValue(out): String?` | `null\n` | Trim. `null` or empty → `null`. | — |
| `resolvedHome(out): String?` | lines ending `com.x/.Home` | The last non-blank line if `isComponent`, else `null`. | `null` → the Home swap gets `TileOnly(HOME_UNKNOWN)` (Task 12c) |
| `activityPackages(out): ParseResult<Set<String>>` (HOME and LEANBACK queries) | `    com.x/.A` lines (spike output) | For each trimmed line containing `/`, take `Names.packageOf(line)` and drop nulls. A class with `$` still yields its package, so it's locked. | No package extracted (no `/` lines, or none yielding a valid package) → `Partial`. A real TV always has ≥ 1 HOME answerer. |
| `tvInputPackages(dump): ParseResult<Set<String>>` | Real capture (TCL GTV, 2026-12-20), reduced: `UserState (0):` / `  inputMap: inputId -> TvInputState` / `    com.tcl.tvinput/.TDTVInputService/HW1413742848: info: TvInputInfo{id=…, pkg=com.tcl.tvinput, service=…}; state: 0` / `  packageSet:` / `    com.tcl.channelplus` / `    com.tcl.tvinput` / `  clientStateMap: …` | The union of (a) every `pkg=<x>` value inside a `TvInputInfo{…}` and (b) every line in the `packageSet:` block (lines indented deeper than `packageSet:` until the next line at its indent or shallower), passed through `Names.packageOf`. | No `inputMap:` line **and** no `packageSet:` line → `Partial`. Both present but empty → `Ok(empty)`. |
| `imePackages(defaultIme: String?, enabledImes: String?): Set<String>` | Real: `com.google.android.tv.remote.service/.ImeBridgeService:com.tcl.MultiScreenInteraction_TV/com.tcl.multiscreeninteractiontv.stringinput.SoftKeyboard:…`; entries may carry `;subtype` suffixes | Split `enabledImes` on `:`. For each element and for `defaultIme`, take `Names.packageOf` (which drops the `;…` suffix first), and drop nulls. | Both null → empty. The default IME is included. |
| `a11yComponents(value: String?): List<String>` | `a/.X:b/.Y` | Split on `:`, drop blanks. Invalid elements are **kept**, so `allValid` can see them. | `null` → empty |
| `a11yPackages(value: String?): Set<String>` | `a/.X:b/.C$D` | `Names.packageOf` of each `a11yComponents` element, dropping nulls. `b/.C$D` → `b` is still locked. | `null` → empty |
| `boundA11y(dump): Set<String>` | the `Bound services:{Service[…label=…]}` line | Component names are not in this line. Return the set of service **labels**. Plan 2 maps them using `dumpsys accessibility` "Enabled services". | No line → empty |
| `foregroundPackage(dump): String?` | `mResumedActivity: ActivityRecord{… u0 com.x/.A t1}` | The first `topResumedActivity` or `mResumedActivity` line. The package is the `u\d+ (pkg)/` capture, if valid. | `null` |
| `currentUser(out): Int?` | `0` | Trimmed, all ASCII digits → the Int. | `null` → Check refuses |
| `intProp(out): Int?`, `stringProp(out): String` | `30` | Trim. | non-numeric → `null` |

- [ ] **Step 1: Write the tests**, one per row, for normal input and the empty/garbage case:
  - `packageListRequiresMarkerWhenAsked`, `disabledListMayBeEmpty`, `invalidNamesSeparated`
  - `crlfOutputParsesSameAsLf`
  - `flagsFirstPkgFlagsWins`, `flagsMissingForUnreachedPackage`, `partialDumpWithoutMarkersIsPartial`
  - `emptyFeaturesIsUnreadable`, `wifiDirectAloneIsNotWifi`, `wifiNoHardware`, `wifiTimeoutIsUnreadable`,
    `wifiMissingStateLineIsUnreadable`, `wifiSaversFromCname`
  - `nullSettingIsNull`
  - `resolvedHomeTakesLastLine`, `resolvedHomeGarbageIsNull`
  - `emptyHomeQueryIsUnreadable`, `homeQueryWithNoValidPackageIsPartial`,
    `homeAnswererWithDollarClassStillLocked`
  - `tvInputsFromRealTclSample`: use the reduced real sample in the table; expect `{com.tcl.tvinput,
    com.tcl.channelplus}`
  - `imeSubtypeSuffixIgnored`, `imeRealTclSampleIncludesMultiScreen` (expects
    `com.tcl.MultiScreenInteraction_TV`; the 2026-12-20 manual cleanup missed this lock)
  - `a11yDollarComponentPackageLocked`
  - `tvInputsEmptyBlocksIsEmpty`, `tvInputsNoInputMapNoPackageSetIsPartial`
  - `imeIncludesDefault`
  - `a11yKeepsInvalidElements`
  - `foregroundFromResumedLine` (use the spike's line `mResumedActivity: ActivityRecord{9916cb3 u0
    com.ansub.tvhome/.MainActivity t2202}`)
  - `currentUserParses`, `currentUserGarbageNull`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): parsers`).

### Task 7: Rule book

**Files:**
- `core/src/main/resources/app/plainscreen/core/rules/packages.json`
- `core/src/main/kotlin/app/plainscreen/core/rules/RuleBook.kt`
- test `…/rules/RuleBookTest.kt`

**Interfaces:**
- Consumes: `Names`.
- Produces:
  ```kotlin
  enum class RuleList { NEVER, KEEP, SAFE }
  @Serializable data class RuleEntry(val pkg: String, val list: RuleList, val name: String, val reason: String, val source: String)
  class RuleBook(entries: List<RuleEntry>) {
      fun listsFor(pkg: String): Set<RuleList>
      fun entry(pkg: String, list: RuleList): RuleEntry?
      companion object { fun load(json: String): RuleBook; fun bundled(): RuleBook } }
  ```

**JSON shape:** `{"version":1,"entries":[{"pkg":"…","list":"NEVER","name":"…","reason":"…","source":"…"}]}`.
`load` throws `IllegalArgumentException` on an invalid `pkg` or an unknown `list`.

**Content:**
- **Lists:** port `NEVER`, `KEEP` and `SAFE` verbatim from tv-detox `candidates.sh` lines **46–94**.
  Expect NEVER 76, KEEP 14 and SAFE 27 tokens; a package may appear in two lists.
- **`name`:** from `candidates.sh`'s plain-English names table, the heredoc after `cat > "$tmp/names"
  <<'EOF'`, which is tab-separated.
  - These KEEP/SAFE entries have no row there and use exactly these names:
    - `com.tcl.micmanager` → `"TCL microphone manager"`, in both lists;
    - `com.android.soundpicker` → `"Sound picker"`;
    - `com.tcl.factory.view` → `"TCL factory info"`.
  - NEVER entries without a row use the package's last segment (e.g. `org.droidtv.lkb` → `"lkb"`).
- **`reason`:** the fixed sentence for the list, plus the name:
  - NEVER: `"Your TV needs this to start or keep working."`
  - KEEP: `"Keeps a feature working: <name>. Switch off only if you don't use it."`
  - SAFE: `"Commonly preinstalled and not needed: <name>."`
- **`source`:**
  - the 8 entries added by the line-67 block: `"https://tvslim.app/packages/"`;
  - the 6 added by the line-71 block: `"https://tvdebloat.com/data/sources/philips-50pus8517.txt"`;
  - all others: `"tv-detox candidates.sh"`.

- [ ] **Step 1: Write the tests:**
  - `bundledCountsMatchCandidates` (76/14/27)
  - `micmanagerInKeepAndSafe`
  - `launcherxIsNever`
  - `philipsSourcesCredited` (`org.droidtv.xtv` cites tvdebloat; `org.droidtv.playtv` cites tvslim)
  - `everyReasonPlainLanguage` (no adb/package/apk)
  - `loadRejectsInvalidPackage`
  - `candidatesWinsOverDebloatMd`: `com.google.android.apps.mediashell` is KEEP only; `com.tcl.videoplayer`
    is absent, because it isn't in `candidates.sh`.
- [ ] **Step 2:** run the tests, write `packages.json`, implement, run them again, then commit
  (`feat(core): rule book ported from tv-detox`).

### Task 8: Classifier

**Files:** `core/src/main/kotlin/app/plainscreen/core/classify/Classifier.kt`; test
`…/classify/ClassifierTest.kt`.

**Interfaces:**
- Consumes: `PackageList`, `WifiState` (Task 6) and `RuleBook` (Task 7).
- Produces:
  ```kotlin
  data class TvSnapshot(
      val packages: PackageList,          // full list (requireMarker = true)
      val baselineOff: Set<String>,       // off before Plainscreen ever ran (first snapshot); NOT current state
      val userInstalled: Set<String>,
      val flags: Map<String, Set<String>>,
      val wifi: WifiState,
      val homeAnswerers: Set<String>,     // packages
      val imePackages: Set<String>,       // includes the default IME
      val a11yPackages: Set<String>,
      val tvInputPackages: Set<String>,
      val ourPackages: Set<String>)
  enum class KeepReason(val text: String) {
      INVALID_NAME("We can't safely handle this app's name."),
      HOME("This is a Home screen. Only the Home step changes Home screens."),
      INPUT_METHOD("This is a keyboard your TV uses."),
      ACCESSIBILITY("This is an accessibility service that's switched on."),
      TV_INPUT("This provides one of your TV's inputs."),
      OURS("This is part of Plainscreen."),
      FLAGS_UNREADABLE("We couldn't read enough about this app to be sure."),
      PERSISTENT("Android keeps this running, so switching it off wouldn't stick."),
      WIFI_SAVER("This app saved your Wi-Fi; switching it off would erase the network."),
      WIFI_UNREADABLE("We couldn't check which app saved your Wi-Fi, so everything is locked until we can."),
      NEVER_LIST("Your TV needs this to start or keep working."),
      UNKNOWN_SYSTEM("We don't know what this does on your TV.") }
  sealed interface Verdict {
      data class Keep(val reason: KeepReason) : Verdict
      data class YourCall(val text: String) : Verdict
      data class Recommended(val text: String) : Verdict
      data object AlreadyOff : Verdict }
  object Classifier { fun classify(s: TvSnapshot, rules: RuleBook): Map<String, Verdict> }
  ```
- Contract:
  - Keys are `packages.valid ∪ packages.invalid`.
  - Invalid names → `Keep(INVALID_NAME)`, even if in `baselineOff`.
  - Then `AlreadyOff` if in `baselineOff`.
  - Then precedence. `YourCall.text` and `Recommended.text` are the rule entry's `reason`. A
    user-installed app with no entry gets `"You installed this. Switch off only if you don't use it."`.

- [ ] **Step 1: Write the tests:**
  - **One per precedence step:** `homeAnswererLocked` (incl. `com.google.android.tvlauncher`, which is
    in no list), `imeLocked`, `a11yLocked`, `tvInputLocked`, `oursLocked` (passes `setOf
    ("app.plainscreen.home.dev")`), `missingFlagsLocked`, `persistentLocked`, `wifiSaverLocked`,
    `neverListLocked`, `micmanagerIsYourCall`, `safeIsRecommended`, `userInstalledUnknownIsYourCall`,
    `unknownSystemLocked`.
  - `wifiUnreadableLocksEverything`: SAFE and user apps → `Keep(WIFI_UNREADABLE)`; a HOME answerer stays
    `Keep(HOME)`.
  - `noWifiHardwareSkipsRule`.
  - `alreadyOffBeforePrecedence`.
  - `invalidBeatsAlreadyOff`.
  - `oddNamesAreLockedNeverSelectable`: `android`, `a.b$c`, `com.é.x` and a 300-character name all come
    out `Keep(INVALID_NAME)`.
  - `truncatedDumpLeavesMissingPackagesLocked`: the flags map lacks half the packages, and they come out
    `Keep(FLAGS_UNREADABLE)`.
  - `computedLockBeatsSafeList`.
  - `unlockAfterSuccessfulRead`: the same snapshot with `Unreadable` and then `Readable(emptySet())`
    gives SAFE → `Recommended` the second time.
- [ ] **Step 2:** run the tests, implement (a `when` chain in the stated order), run them again, then
  commit (`feat(core): classifier`).

### Task 9: Change log and on-TV file codec

**Files:**
- `core/src/main/kotlin/app/plainscreen/core/log/{Records,TvFileCodec}.kt`
- test `…/log/TvFileCodecTest.kt`

**Interfaces:**
- Consumes: `Names`.
- Produces:
  ```kotlin
  // uses DeviceType from Task 13 (app.plainscreen.core.device.DeviceType)
  @Serializable sealed interface Record { val user: Int }
  @Serializable @SerialName("accessibility-prior") data class AccessibilityPrior(override val user: Int, val list: String?, val enabled: String?) : Record
  @Serializable @SerialName("package-off") data class PackageOff(override val user: Int, val pkg: String) : Record
  @Serializable @SerialName("launcher-off") data class LauncherOff(override val user: Int, val pkg: String) : Record
  @Serializable @SerialName("home-set") data class HomeSet(override val user: Int, val prevActivity: String?, val prevRoleHolder: String?) : Record
  @Serializable @SerialName("accessibility-added") data class AccessibilityAdded(override val user: Int, val component: String) : Record
  @Serializable @SerialName("launcher-installed") data class LauncherInstalled(override val user: Int, val pkg: String, val versionCode: Long) : Record
  @Serializable data class TvFile(val formatVersion: Int, val tvId: String, val deviceType: DeviceType,
      val generation: String, val takeoverDoesntPersist: Boolean = false, val records: List<Record>)
  sealed interface Decoded { data class Ok(val file: TvFile) : Decoded; data class NewerFormat(val version: Int) : Decoded; data class Invalid(val reason: String) : Decoded }
  object TvFileCodec { const val FORMAT = 1; fun encode(f: TvFile): String; fun decode(s: String): Decoded }
  ```
- **JSON config:** `Json { classDiscriminator = "type"; encodeDefaults = true; ignoreUnknownKeys =
  false; explicitNulls = true }`.
- **`decode` order:**
  1. Parse to a `JsonObject` (malformed → `Invalid`).
  2. Read `formatVersion`: missing, non-integer or < 1 → `Invalid`; > 1 → `NewerFormat`, before any
     strict decode.
  3. Strict decode (unknown keys → `Invalid`).
  4. Validate:
     - `tvId` and `generation` match `^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`;
     - every `user >= 0`;
     - every `pkg` and `prevRoleHolder` (if non-null) passes `isPackage`;
     - every `component` and `prevActivity` (if non-null) passes `isComponent`;
     - every element of `AccessibilityPrior.list` (split on `:`; null allowed) passes `isComponent`;
     - `enabled ∈ {null, "0", "1"}`;
     - `versionCode >= 1`.
- **Golden JSON** for one `PackageOff`:
  `{"formatVersion":1,"tvId":"…","deviceType":"GOOGLE_TV","generation":"…","takeoverDoesntPersist":false,"records":[{"type":"package-off","user":0,"pkg":"com.tcl.dashboard"}]}`.

- [ ] **Step 1: Write the tests:**
  - `roundTripsEveryRecordType`
  - `goldenJsonExact`
  - `injectedPackageInLogIsRejected`
  - `badRoleHolderRejected`
  - `badEnabledValueRejected` (`"2"`)
  - `negativeUserRejected`
  - `priorListWithDollarRejected`
  - `shortUuidRejected` (`1-1-1-1-1`)
  - `newerFormatReported`
  - `newerFormatWithUnknownFieldsReported` (v2 plus an extra key → `NewerFormat(2)`)
  - `missingFormatVersionInvalid`
  - `malformedJsonInvalid`
  - `takeoverMarkSurvivesRoundTrip`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): change log and
  on-TV file`).

### Task 10: Merging the two copies

**Files:** `core/src/main/kotlin/app/plainscreen/core/log/Merge.kt`; test `…/log/MergeTest.kt`.

**Interfaces:**
- Consumes: `TvFile`, `Record`.
- Produces:
  ```kotlin
  data class MergeResult(val records: List<Record>, val needsUserConfirm: Boolean, val discardedFromComputer: Int)
  object Merge {
      fun forUndo(tv: TvFile?, computer: TvFile?): MergeResult
      fun forRescue(tv: TvFile?, computer: TvFile?, serialMatches: Boolean): MergeResult }
  ```
- `computer` is the computer copy's log part. The full `ComputerCopy` (serial, model, first snapshot,
  marks) is Plan 2's type, and Plan 2 passes `.log` here.
- Rules:
  - **TV and computer, same generation:** the union, de-duplicated by equality, TV order first, then any
    computer-only records in their order.
  - **Different generation:** the TV's records only. `discardedFromComputer` = the computer count.
  - **TV only:** the TV's records.
  - **Computer only:** `forUndo` returns them with `needsUserConfirm = true`. `forRescue` returns them
    with `needsUserConfirm = !serialMatches`.
  - **Neither:** empty, `false`.

- [ ] **Step 1: Write the tests:**
  - `sameGenerationUnion`
  - `differentGenerationComputerRecordsDiscarded`
  - `tvOnly`
  - `computerOnlyUndoNeedsConfirm`
  - `computerOnlyRescueSerialMatchNoConfirm`
  - `computerOnlyRescueSerialMismatchConfirm`
  - `bothMissingEmpty`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): merge log copies`).

### Task 11: Undo planner and Rescue batch

**Files:** `core/src/main/kotlin/app/plainscreen/core/undo/UndoPlanner.kt`; test
`…/undo/UndoPlannerTest.kt`.

**Interfaces:**
- Consumes: `Record`, `Cmds` and `UserId` (Task 5).
- Produces:
  ```kotlin
  data class LiveState(val installed: Set<String>, val a11yList: String?)   // a11yList = Parsers.settingValue output
  sealed interface UndoStep {
      data class RestoreA11yPrior(val user: Int, val list: String?, val enabled: String?) : UndoStep
      data class Enable(val user: Int, val pkg: String, val launcher: Boolean) : UndoStep
      data class AllowLauncherxListener(val user: Int) : UndoStep
      data class RestoreHome(val user: Int, val prevActivity: String?, val prevRoleHolder: String?) : UndoStep
      data class RemoveA11yComponent(val user: Int, val component: String) : UndoStep
      data class Uninstall(val user: Int, val pkg: String) : UndoStep }
  object UndoPlanner {
      fun plan(records: List<Record>, live: LiveState): List<UndoStep>
      fun uninstallAllowed(failedEnables: Set<String>, records: List<Record>): Boolean
      fun rescueBatch(records: List<Record>, tvId: String, generation: String, serial: String?): Cmd }
  ```
- **Order:**
  0. `RestoreA11yPrior`, only if `live.a11yList` is null or blank;
  1. `Enable(launcher = false)` for each `PackageOff`, in reverse log order, skipping packages not in
     `live.installed`;
  2. `Enable(launcher = true)` for each `LauncherOff`, in reverse log order, skipping not-installed. If
     the package is `com.google.android.apps.tv.launcherx`, follow it with `AllowLauncherxListener`;
  3. `RestoreHome` (the earliest `HomeSet`);
  4. `RemoveA11yComponent`;
  5. `Uninstall` for each `LauncherInstalled`.
- "Undo this phase": the flows pass a subset of the records. The planner never infers phases.
- `uninstallAllowed` is false if any `LauncherOff.pkg` is in `failedEnables`.
- **`rescueBatch`** returns one `Cmd`: a guard, then the `enable` texts for launchers first, then
  packages, then `set-home-activity` for the previous Home if known.
  - Guard:
    `f=/data/local/tmp/plainscreen.json; if [ -f $f ]; then grep -q '"tvId":"<tvId>"' $f && grep -q '"generation":"<gen>"' $f || exit 3; else [ "$(getprop ro.serialno)" = '<serial>' ] || exit 3; fi; `
  - `tvId` and `gen` are UUID-validated. `serial` must match `[A-Za-z0-9]{1,64}`; if it's null, the
    else-branch is `exit 3`.
  - Commands are joined with `; ` (never `&&`), so one failed `enable` doesn't stop the rest.
  - The test pins one exact expected string, for records `[LauncherOff(0,"com.google.android.tvlauncher"),
    PackageOff(0,"com.tcl.dashboard")]` with no `HomeSet`:
    `<guard>pm enable --user 0 'com.google.android.tvlauncher'; pm enable --user 0 'com.tcl.dashboard'`.

- [ ] **Step 1: Write the tests:**
  - `orderIsPriorPackagesLaunchersHomeA11yUninstall`
  - `priorSkippedWhenListPresent`
  - `notInstalledSkipped` (both kinds)
  - `launcherxGetsListenerRestore`
  - `uninstallBlockedWhenLauncherEnableFailed`
  - `alreadyOffPackagesNeverAppear`
  - `rescueBatchGuardsAndOrders` (the guard precedes any enable; launchers before packages)
  - `rescueBatchRejectsBadSerial`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): undo planner and
  rescue batch`).

### Task 12a: Accessibility list

**Files:** `core/src/main/kotlin/app/plainscreen/core/a11y/A11yList.kt`; test `…/a11y/A11yListTest.kt`.

**Interfaces:**
- Consumes: `Names`, `SettingValue` (Task 5) and `Parsers.a11yComponents` (Task 6).
- Produces:
  ```kotlin
  object A11yList {
      fun allValid(current: String?): Boolean
      fun withComponent(current: String?, comp: String): SettingValue      // requires allValid(current); returns Components
      fun withoutComponent(current: String?, comp: String): SettingValue }  // requires allValid(current); Delete if empty
  ```
- Identity uses `Names.expandComponent` on both sides. `withComponent` keeps the existing order and
  appends. If `allValid` is false, both functions throw `IllegalStateException`. The design doesn't offer
  the takeover in that case, so removal never meets an invalid list we created.

- [ ] **Step 1: Write the tests:**
  - `nullListAppendsOnly`
  - `literalNullTreatedAsEmpty` (the string `"null"` → treated as empty)
  - `shortAndFullFormDeduped`
  - `removeLeavesOthers`
  - `removeLastDeletes`
  - `allValidFalseOnDollar`
  - `invalidListThrows`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): accessibility
  list`).

### Task 12b: Device check

**Files:** `core/src/main/kotlin/app/plainscreen/core/device/DeviceCheck.kt`; test
`…/device/DeviceCheckTest.kt`.

**Interfaces:**
- Consumes: `DeviceType` and `Limits` (Task 13).
- Produces:
  ```kotlin
  enum class RefusedReason { ANDROID_TOO_OLD, FIRE_OS, NOT_A_TV, UNREADABLE }
  sealed interface DeviceCheck { data class Supported(val type: DeviceType) : DeviceCheck; data class Refused(val reason: RefusedReason) : DeviceCheck }
  fun detectDevice(sdk: Int?, fireos: String, packages: Set<String>, leanbackPackages: Set<String>?, ourPackages: Set<String>): DeviceCheck
  ```
- Rules, in order:
  1. `sdk == null` or `leanbackPackages == null` → `UNREADABLE`;
  2. `sdk < Limits.MIN_SDK` → `ANDROID_TOO_OLD`;
  3. `fireos` non-blank, or `com.amazon.tv.launcher` in `packages` → `FIRE_OS`;
  4. `com.google.android.apps.tv.launcherx` in `packages` → `GOOGLE_TV`;
  5. `leanbackPackages - ourPackages - "com.ansub.tvhome"` non-empty → `ANDROID_TV`;
  6. otherwise `NOT_A_TV`.

- [ ] **Step 1: Write the tests:**
  - `googleTvByLauncherx`
  - `androidTvByLeanback`
  - `oursExcludedFromLeanbackCount`
  - `fireOsRefused` (both signals)
  - `sdk23Refused`
  - `unreadableRefused`
  - `phoneRefused`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): device check`).

### Task 12c: Home-swap eligibility

**Files:** `core/src/main/kotlin/app/plainscreen/core/home/SwapEligibility.kt`; test
`…/home/SwapEligibilityTest.kt`.

**Interfaces:**
- Consumes: `DeviceType` (Task 13, wave 1).
- Produces:
  ```kotlin
  enum class TileOnlyReason { GOOGLE_TV, NOT_CLASSIC_5555, LIMITED_TIER, HOME_UNKNOWN, HOME_NOT_ALLOWLISTED, HOME_NOT_SWITCHABLE, OTHER_ANSWERER_NOT_ALLOWLISTED }
  sealed interface SwapDecision { data class Allowed(val launchersToDisable: Set<String>) : SwapDecision; data class TileOnly(val reason: TileOnlyReason) : SwapDecision }
  object SwapEligibility {
      val ALLOWLIST = setOf("com.google.android.tvlauncher", "com.google.android.leanbacklauncher", "com.mitv.tvhome")
      val REFUSE_EXACT = setOf("com.android.settings", "com.android.tv.settings", "com.android.systemui", "com.android.provision", "org.droidtv.homeintentresolver")
      val REFUSE_CONTAINS = listOf("setup", "wraith", "provision", "systemui", "tvcenter", ".tv.framework", ".tvinput")
      fun decide(type: DeviceType, onClassic5555: Boolean, strongTier: Boolean, homeResolvedComponent: String?,
                 homeAnswerers: Set<String>, flags: Map<String, Set<String>>, ourPackages: Set<String>): SwapDecision }
  ```
- Rules, in order:
  1. `GOOGLE_TV` → `TileOnly(GOOGLE_TV)`;
  2. `!onClassic5555` → `NOT_CLASSIC_5555`;
  3. `!strongTier` → `LIMITED_TIER`;
  4. `homeResolvedComponent` is null → `HOME_UNKNOWN`;
  5. its package isn't in `ALLOWLIST` → `HOME_NOT_ALLOWLISTED`. This also covers Philips, whose Home
     resolves to `homeintentresolver`;
  6. that package's flags are missing or contain `PERSISTENT` → `HOME_NOT_SWITCHABLE`;
  7. Let **others** = `homeAnswerers - ourPackages - REFUSE_EXACT`, minus any package containing a
     `REFUSE_CONTAINS` substring. Any of the others not in `ALLOWLIST` → `OTHER_ANSWERER_NOT_ALLOWLISTED`.
     Any of the others with missing or PERSISTENT flags is **excluded** from disabling. That's tv-detox
     `is_launcher` behaviour.
  8. Otherwise `Allowed(others that are switchable)`.

- [ ] **Step 1: Write the tests:**
  - `googleTvAlwaysTileOnly`
  - `wirelessOnlyTileOnly`
  - `limitedTierTileOnly`
  - `nullHomeTileOnly`
  - `philipsResolverTileOnly`
  - `persistentHomeLauncherTileOnly`
  - `settingsAnswererIgnored`
  - `unknownHomeAnswererTileOnly`
  - `persistentOtherAllowlistedExcluded`
  - `exactLaunchersToDisable` (tvlauncher + leanbacklauncher both answer → both returned)
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): home swap
  eligibility`).

### Task 12d: Restart evaluator

**Files:** `core/src/main/kotlin/app/plainscreen/core/restart/RestartEvaluator.kt`; test
`…/restart/RestartEvaluatorTest.kt`.

**Interfaces:**
- Consumes: none.
- Produces:
  ```kotlin
  data class Obs(val bootId: String?, val bootCompleted: Boolean, val homeResolved: String?, val homeEnabled: Boolean, val foregroundAfterHome: String?)
  enum class RestartFailure { NO_REBOOT, NOT_BOOTED, UNSTABLE, HOME_CHANGED, HOME_DISABLED, HOME_BROKEN }
  data class RestartVerdict(val pass: Boolean, val failures: List<RestartFailure>)
  data class HoldResult(val holding: Set<String>, val wouldntStayOff: Set<String>)
  object RestartEvaluator {
      fun evaluate(before: Obs, after: Obs, afterStable: Obs, expectedHome: String?, acceptedForeground: Set<String>): RestartVerdict
      fun holds(loggedOff: Set<String>, nowDisabled: Set<String>): HoldResult }
  ```
- Checks, mapped to the design's 1–6:
  1. `after.bootId` non-null and ≠ `before.bootId`, else `NO_REBOOT`;
  2. `after.bootCompleted`, else `NOT_BOOTED`;
  3. `afterStable.bootId == after.bootId`, else `UNSTABLE`;
  4. `afterStable.homeResolved == (expectedHome ?: before.homeResolved)`, else `HOME_CHANGED`; and
     `afterStable.homeEnabled`, else `HOME_DISABLED`;
  5. `afterStable.foregroundAfterHome ∈ acceptedForeground`, else `HOME_BROKEN`;
  6. handled by `holds`. "Wouldn't stay off" is **reported, never a failure**.
- `acceptedForeground` is supplied by `flows`: `{before.foregroundAfterHome}`, or our launcher after the
  Home step, or `{launcherx, ours}` when an `accessibility-added` record exists.

- [ ] **Step 1: Write the tests:**
  - `allGoodPasses`
  - `unchangedBootIdFails`
  - `nullBootIdFails`
  - `notBootedFails`
  - `crashInStabilityWindowFails`
  - `changedHomeFails`
  - `disabledHomeFails`
  - `philipsForwardingPassesByPackage`
  - `takeoverEitherPackagePasses`
  - `wouldntStayOffIsReportedNotFailed`
- [ ] **Step 2:** run the tests, implement, run them again, then commit (`feat(core): restart
  evaluator`).

### Task 14: Real-TV fixtures (wave 4; needs the owner and the TV)

**Files:**
- `core/src/test/resources/fixtures/tcl-gtv-android11/*.txt`
- `core/src/test/kotlin/app/plainscreen/core/RealFixtureTest.kt`

**Interfaces — Consumes:** `Parsers`, `Classifier`, `RuleBook`, `detectDevice` and `ourPackages =
setOf("app.plainscreen.home")`.

- [ ] **Step 1: Ask the owner for the TV address and permission to read it.**

  Read-only; USB debugging must be on. Ask them, don't assume an address. Capture, with `TV=<address the
  owner gives>`, into an **untracked** scratch folder `/Users/koalamac/Documents/0tv/fixture-raw/`, using
  `/Users/koalamac/Documents/0tv/spike/build/install/tv-spike/bin/tv-spike sh $TV 5555 "<cmd>"` with
  `JAVA_HOME=/opt/homebrew/opt/openjdk`. Each `<cmd>` is the `Cmds` text for `listPackages(0)`,
  `listDisabled(0)`, `listUserInstalled(0)`, `dumpPackages()`, `features()`, `homeAnswerers(0)`,
  `leanbackApps(0)`, `dumpTvInputs()`, `settingsGet(0, ENABLED_A11Y_SERVICES)`, `settingsGet(0,
  DEFAULT_IME)`, `settingsGet(0, ENABLED_IMES)`, `getprop` SDK and FIREOS, and `dumpsys wifi | grep -o -E
  'cname=[^ ]*|^Wi-Fi is [a-z]+|DUMP TIMEOUT'`.
- [ ] **Step 2: Reduce to parser-relevant lines only**, and write to the fixtures folder:
  - from `dumpPackages`, only `Package [` and `pkgFlags=` lines;
  - from `dumpTvInputs`, only the `inputMap:` line, the indented lines containing `TvInputInfo{`, and the
    `packageSet:` line with its indented block (the format in the Task 6 table row);
  - Wi-Fi: only the grep output.
  Then run
  `grep -rE '([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}|([0-9]{1,3}\.){3}[0-9]{1,3}|serial' core/src/test/resources/fixtures/`.
  Expected: no matches. **Show the owner the folder listing and get their OK before committing.** The
  repo is public.
- [ ] **Step 3: Write `RealFixtureTest`:**
  - `realTclIsGoogleTv`;
  - `classifierRunsOnRealTclFixture`: one verdict per package; `launcherx` → `Keep(HOME)`; Wi-Fi is
    `Readable`; `com.tcl.waterfall.overseas` → `Recommended` **or** `AlreadyOff`. The owner's TV now has
    it off; build `baselineOff` from the *pre-cleanup* list in
    `/Users/koalamac/Documents/0tv/tv-backup/*-already-off.txt` so the assertion is `Recommended`.
- [ ] **Step 4:** run the test, then commit (`test(core): real TCL Google TV fixtures`).
- [ ] **If the TV is unavailable:** skip Task 14 and note it in the Plan 2 hand-off. No other task
  depends on it.

---

## Done criteria

- The upstream PR is open, or recorded as declined.
- All `core` branches are merged into `main` in task order.
- `./gradlew :core:test` is green locally and in CI on all three OSes, with dependency verification on.
- Every Review Focus test exists and passes.
- Every commit is by the VibratingKoala noreply identity, with no AI attribution.
- Plan 2 hand-off notes:
  - `ComputerCopy`;
  - the TV-file read/write commands (via `push`);
  - the `boundA11y` label→component mapping;
  - `A11yList.withoutComponent` throws if the user later enabled a service with an invalid component.
    The flows' `RemoveA11yComponent` step must catch it and tell the user how to switch the Plainscreen
    helper off in TV Settings;
  - when classifying, flows must lock every enabled IME. The 2026-12-20 manual cleanup missed TCL's
    MagiConnect keyboard (`com.tcl.MultiScreenInteraction_TV`); it was harmless because Gboard is the
    default;
  - Task 14's status.
