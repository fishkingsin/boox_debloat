# BOOX Leaf 5 lock screen implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a sideloaded Android app and a KOReader user patch that keep `/storage/emulated/0/Pictures/custom_lock.png` current with the date, weather, reading progress, and battery for a BOOX Leaf 5, with zero standby wakeups.

**Architecture:** A render is always local and synchronous: read KOReader's `history.lua` and sidecar, read cached weather and battery, draw a 1264x1680 bitmap, write the PNG through a temp file and rename. Triggers are a button, a Quick Settings tile, an explicit broadcast sent by a KOReader Lua patch, and an optional six-hour WorkManager job that is off by default. Weather is fetched only when Wi-Fi is active and the cache is over two hours old, and only from the manual trigger or a one-time WorkManager job.

**Tech Stack:** Kotlin 2.2.10, AGP 8.13.2, Gradle 8.13, JDK 21, Android SDK 35, WorkManager 2.10.5, kotlinx-coroutines-android 1.10.2, JUnit 4.13.2, `org.json` for JVM tests only, a LuaJIT patch inside KOReader v2026.07.1.

**Spec:** `docs/superpowers/specs/2026-12-06-boox-leaf5-lockscreen-design.md`

## Global Constraints

- Application id and namespace: `com.example.booxlockscreen`. App label: `BOOX Lock Dashboard`.
- `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, JVM target 17.
- Output: `/storage/emulated/0/Pictures/custom_lock.png`, 1264x1680, opaque. Write `.custom_lock.png.tmp` in the same directory, fsync, then rename over the target. Never leave a zero-byte target.
- Canvas: `#FFFFFF` background, `#000000` primary text and rules, `#444444` secondary text. Shapes use a `Paint` without `ANTI_ALIAS_FLAG` on integer coordinates. Text uses `ANTI_ALIAS_FLAG`.
- No foreground service, no `AlarmManager`, no battery whitelist request, no `READ_CALENDAR`, no location permission.
- Weather cache goes stale after 7,200,000 ms. HTTP connect and read timeouts are 8,000 ms each. Default coordinates: latitude `22.4445`, longitude `114.0222`.
- Lua patch debounce: `ReaderUI.onFlushSettings` sends when the last send was 60 or more seconds ago. Closing a book, suspending, and the flush gesture all run it, so closing gets no separate hook. Page turns send when 300 or more seconds passed and `percent_finished` moved at least 0.05.
- Optional periodic job: 6 hours, `NetworkType.CONNECTED`, off by default.
- The Leaf 5 (`ea9d290`) is the only device that can verify screens, BOOX firmware behavior, and the KOReader patch. It was disconnected while this plan was written. Every step marked **On device** waits for it and is reported as not run until then.
- Build and test with `export JAVA_HOME="$(/usr/libexec/java_home -v 21)"`, which resolves to JBR 21.0.7 on this Mac. Gradle 8.13 does not run on the default JDK 25.
- Commit after each task. Never commit `local.properties`, `.gradle/`, or `build/`.
- Commit messages use the existing repo style, for example `feat(lockscreen): scaffold Android project`.

## Review Focus

Five inputs or conditions the spec implies but no task above would otherwise exercise. Each has its test in the owning task.

1. `history.lua` entry 1 names a book whose `.sdr` folder no longer exists. Expected: fall through to entry 2 instead of showing no book. Tested in Task 3.
2. `percent_finished` is exactly `0` or `1.0`. Expected: 0% and 100% render, not an unknown progress. Tested in Tasks 2 and 3.
3. Both `title` fields are missing or blank. Expected: show the book file name without extension. Tested in Task 3.
4. Open-Meteo returns `"apparent_temperature": null`. Expected: the card omits "Feels" and still shows the temperature. Tested in Task 4.
5. A render fails halfway while a good `custom_lock.png` exists. Expected: the old file stays intact and BOOX never sees a partial image. Tested in Task 6.

## File map

All paths are relative to `boox-lockscreen/`. Sources sit under `app/src/main/java/com/example/booxlockscreen/` and tests mirror the package under `app/src/test/java/`.

| File | Responsibility |
| --- | --- |
| `data/LuaValue.kt`, `data/LuaParser.kt` | Parse the Lua table subset KOReader writes. No Android imports. |
| `data/KoreaderLua.kt` | Read history entries and book metadata from parsed tables. |
| `data/KoreaderProgress.kt` | Find the current book on disk: `history.lua` first, then a bounded scan. |
| `data/Weather.kt` | Open-Meteo URL, JSON parsing, staleness policy, HTTP client, cache. |
| `data/BatteryState.kt` | Battery percent and charging flag. |
| `render/CardText.kt` | Every string on the card and in the status line. No Android imports. |
| `render/DashboardRenderer.kt` | Draw the E-Ink bitmap. |
| `render/ScreensaverFile.kt` | Atomic PNG write. |
| `screensaver/BooxScreensaver.kt` | Send BOOX's fixed screensaver registration broadcast. |
| `refresh/DashboardGenerator.kt` | Orchestrate a render and enqueue the weather follow-up. |
| `refresh/RefreshReceiver.kt` | Entry point for the KOReader patch and `adb`. |
| `refresh/RenderWorker.kt` | WorkManager job for weather and the optional periodic refresh. |
| `refresh/RefreshTile.kt` | Quick Settings tile. |
| `MainActivity.kt` | Permission, location, buttons, toggle, status, preview. |
| `koreader/2-boox-lockscreen.lua` | KOReader user patch that sends the broadcast. |
| `scripts/deploy.sh`, `scripts/undeploy.sh` | Install and remove everything on the device. |
| `README.md` | Setup and verification steps for the user. |

---

### Task 1: Project scaffold that builds and launches

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `.gitignore`, `app/build.gradle.kts`
- Create: `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` (generated)
- Create: `app/src/main/AndroidManifest.xml`, `app/src/main/res/drawable/ic_lock.xml`
- Create: `app/src/main/java/com/example/booxlockscreen/MainActivity.kt` (placeholder, replaced in Task 9)

**Interfaces:**
- Produces: the Gradle project every later task compiles and tests in.

- [ ] **Step 1: Create the root Gradle files**

`settings.gradle.kts`:

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "boox-lockscreen"
include(":app")
```

`build.gradle.kts`:

```kotlin
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.10" apply false
}
```

`gradle.properties`:

```properties
org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
```

`.gitignore`:

```gitignore
.gradle/
.kotlin/
.idea/
build/
local.properties
*.iml
```

- [ ] **Step 2: Create `app/build.gradle.kts`**

```kotlin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.booxlockscreen"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.booxlockscreen"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
```

- [ ] **Step 3: Generate the Gradle 8.13 wrapper in an empty directory, then move it in**

The system Gradle 9.1 cannot configure this project, because AGP 8.13.2 needs Gradle 8.13, so generate the wrapper where there is no build script.

```sh
W=$(mktemp -d) && (cd "$W" && gradle wrapper --gradle-version 8.13 --distribution-type bin --no-daemon) \
  && mkdir -p boox-lockscreen/gradle \
  && mv "$W/gradlew" "$W/gradlew.bat" boox-lockscreen/ \
  && mv "$W/gradle/wrapper" boox-lockscreen/gradle/
```

Expected: `boox-lockscreen/gradlew` exists and `gradle/wrapper/gradle-wrapper.properties` ends with `gradle-8.13-bin.zip`.

- [ ] **Step 4: Create the manifest, the icon, and the placeholder activity**

`app/src/main/AndroidManifest.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <application
        android:allowBackup="false"
        android:icon="@drawable/ic_lock"
        android:label="BOOX Lock Dashboard"
        android:supportsRtl="true"
        android:theme="@android:style/Theme.Material.Light.NoActionBar">

        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

`app/src/main/res/drawable/ic_lock.xml`:

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="48dp"
    android:height="48dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#000000"
        android:pathData="M12,2a5,5 0 0 0 -5,5v3H6a2,2 0 0 0 -2,2v8a2,2 0 0 0 2,2h12a2,2 0 0 0 2,-2v-8a2,2 0 0 0 -2,-2h-1V7a5,5 0 0 0 -5,-5zM12,4a3,3 0 0 1 3,3v3H9V7a3,3 0 0 1 3,-3z" />
</vector>
```

`MainActivity.kt` extends `android.app.Activity` and sets a `TextView` with the text `BOOX Lock Dashboard` and `textSize = 24f`.

- [ ] **Step 5: Build**

Run: `cd boox-lockscreen && JAVA_HOME="$(/usr/libexec/java_home -v 21)" ./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL` and `app/build/outputs/apk/debug/app-debug.apk` exists.

- [ ] **Step 6: Install and launch (On device)**

Run: `adb install -r app/build/outputs/apk/debug/app-debug.apk && adb shell am start -n com.example.booxlockscreen/.MainActivity && adb shell dumpsys window | grep mCurrentFocus`
Expected: `Success`, then a line that contains `com.example.booxlockscreen`.

- [ ] **Step 7: Commit**

```sh
git add boox-lockscreen
git commit -m "feat(lockscreen): scaffold Android project"
```

---

### Task 2: Lua table parser and KOReader history and metadata readers

**Files:**
- Create: `app/src/main/java/com/example/booxlockscreen/data/LuaValue.kt`
- Create: `app/src/main/java/com/example/booxlockscreen/data/LuaParser.kt`
- Create: `app/src/main/java/com/example/booxlockscreen/data/KoreaderLua.kt`
- Test: `app/src/test/java/com/example/booxlockscreen/data/LuaParserTest.kt`
- Test: `app/src/test/java/com/example/booxlockscreen/data/KoreaderLuaTest.kt`

**Interfaces:**
- Produces:

```kotlin
package com.example.booxlockscreen.data

sealed interface LuaValue {
    data class Num(val value: Double) : LuaValue
    data class Str(val value: String) : LuaValue
    data class Bool(val value: Boolean) : LuaValue
    data object Nil : LuaValue
    data class Table(val entries: List<Pair<String, LuaValue>>) : LuaValue {
        fun get(key: String): LuaValue?      // first entry with that key
        fun string(key: String): String?
        fun number(key: String): Double?
        fun int(key: String): Int?
    }
}

object LuaParser {
    /** Parses one Lua table literal. Throws IllegalArgumentException on malformed input. */
    fun parse(source: String): LuaValue.Table
}

data class HistoryEntry(val time: Long, val file: String)

data class BookMetadata(val title: String, val percentFinished: Double?, val totalPages: Int?)

object KoreaderLua {
    /** Entries in ascending numeric key order, gaps allowed, each with a file. */
    fun history(history: LuaValue.Table): List<HistoryEntry>
    /** Applies the title fallback chain and the percent normalization described below. */
    fun metadata(metadata: LuaValue.Table, fallbackTitle: String): BookMetadata
}
```

The parser accepts this subset of Lua, and nothing else:

- An optional leading `return`. Comments from `--` to the end of the line are skipped.
- A table is `{` then zero or more entries separated by `,` or `;`, then `}`. An entry is `[` key `]` `=` value, `identifier` `=` value, or a bare value that gets the next integer key.
- A key is an integer or a string. Both integer keys and bracketed string keys become strings, so `[1]` is `"1"`. A bare identifier key equals the bracketed string key of the same text.
- A value is a number (optional `-`, digits, optional fraction, optional exponent), a string, `true`, `false`, `nil`, or a table.
- A quoted string uses `"` or `'`. Its escapes are `\"`, `\'`, `\\`, `\n`, `\t`, `\r`, a backslash before a real newline, which yields one newline, and `\ddd`, which yields that byte. Decode escapes on bytes, then decode UTF-8. A long-bracket string `[[...]]` or `[=[...]=]` is raw.
- `Table.int(key)` returns null for a non-finite number.

`KoreaderLua.metadata` applies these rules in order:

- Percent: `percent_finished`, else `last_percent`. A value `<= 1.0` is multiplied by 100. Clamp to `0.0..100.0`. Null when neither key holds a number.
- Total pages: `doc_pages`, else `stats.pages`.
- Title: `doc_props.title`, else `stats.title`, else `fallbackTitle`. Take the first value whose trimmed form is non-empty, and trim it.

- [ ] **Step 1: Write the failing tests in `LuaParserTest.kt`**

```kotlin
private val history = """
    -- /storage/emulated/0/koreader/history.lua
    return {
        [1] = {
            ["time"] = 1795745590,
            ["file"] = "/storage/emulated/0/塵埃記.epub",
        },
        [3] = {
            ["time"] = 1795699439,
            ["file"] = "/storage/emulated/0/koreader/help/quickstart-en-v2026.07.1.html",
        },
    }
""".trimIndent()

@Test fun parsesNestedHistoryTableWithIntegerKeys() {
    val table = LuaParser.parse(history)
    assertEquals("/storage/emulated/0/塵埃記.epub", (table.get("1") as LuaValue.Table).string("file"))
    assertEquals(1795745590.0, (table.get("1") as LuaValue.Table).number("time")!!, 0.0)
    assertTrue((table.get("3") as LuaValue.Table).string("file")!!.endsWith(".html"))
    assertTrue(table.get("2") == null)
}

@Test fun parsesBooleansNilNegativeNumbersAndArrayItems() {
    val table = LuaParser.parse("""{ -1.5, true, false, nil, name = "x" }""")
    assertEquals(-1.5, table.number("1")!!, 0.0)
    assertEquals(true, (table.get("2") as LuaValue.Bool).value)
    assertEquals(false, (table.get("3") as LuaValue.Bool).value)
    assertTrue(table.get("4") is LuaValue.Nil)
    assertEquals("x", table.string("name"))
}

@Test fun bareIdentifierKeysEqualBracketedStringKeys() {
    val table = LuaParser.parse("""{ title = "a", ["title"] = "b" }""")
    assertEquals("a", table.string("title"))
}

@Test fun bareIdentifierMayStartWithAKeyword() {
    assertEquals(1.0, LuaParser.parse("""{ truevalue = 1 }""").number("truevalue")!!, 0.0)
}

@Test fun decodesLuaPercentQEscapes() {
    val source = """
        return {
            ["t"] = "a\"b\\c\n\226\152\133\
    d",
        }
    """.trimIndent()
    assertEquals("a\"b\\c\n★\nd", LuaParser.parse(source).string("t"))
}

@Test fun readsLongBracketStringsWithoutEscapes() {
    val table = LuaParser.parse("""return { ["text"] = [[line "one"\nline two]] }""")
    assertEquals("""line "one"\nline two""", table.string("text"))
}

@Test fun throwsOnAnUnterminatedString() {
    assertThrows(IllegalArgumentException::class.java) { LuaParser.parse("""return { ["t"] = "open }""") }
}
```

- [ ] **Step 2: Write the failing tests in `KoreaderLuaTest.kt`**

```kotlin
private val metadata = LuaParser.parse("""
    return {
        ["doc_pages"] = 318,
        ["doc_props"] = { ["title"] = " 目覚めたら最強裝備 ７ " },
        ["percent_finished"] = 0.80188679245283,
        ["stats"] = { ["pages"] = 300, ["title"] = "stats title" },
    }
""".trimIndent())

@Test fun historyReturnsEntriesInNumericOrderWithTimeAndFile() {
    val table = LuaParser.parse("""
        return {
            [5] = { ["time"] = 6, ["file"] = "/b.epub" },
            [1] = { ["time"] = 5 },
            [3] = { ["file"] = "/c.epub", ["time"] = 7 },
        }
    """.trimIndent())
    val entries = KoreaderLua.history(table)
    assertEquals(listOf("/c.epub", "/b.epub"), entries.map { it.file })
    assertEquals(listOf(7L, 6L), entries.map { it.time })
}

@Test fun metadataPrefersDocPropsThenStatsThenFallback() {
    assertEquals("目覚めたら最強裝備 ７", KoreaderLua.metadata(metadata, "fallback").title)
    assertEquals("stats title", KoreaderLua.metadata(LuaParser.parse("""{ ["stats"] = { ["title"] = "stats title" } }"""), "fallback").title)
    assertEquals("fallback", KoreaderLua.metadata(LuaParser.parse("""{ ["doc_props"] = { ["title"] = "  " } }"""), "fallback").title)
}

@Test fun metadataNormalizesFractionsAndClamps() {
    assertEquals(80.188679245283, KoreaderLua.metadata(metadata, "x").percentFinished!!, 1e-9)
    assertEquals(100.0, KoreaderLua.metadata(LuaParser.parse("""{ ["percent_finished"] = 1.0 }"""), "x").percentFinished!!, 0.0)
    assertEquals(100.0, KoreaderLua.metadata(LuaParser.parse("""{ ["percent_finished"] = 150 }"""), "x").percentFinished!!, 0.0)
    assertEquals(0.0, KoreaderLua.metadata(LuaParser.parse("""{ ["percent_finished"] = 0 }"""), "x").percentFinished!!, 0.0)
}

@Test fun metadataFallsBackToLastPercentAndStatsPages() {
    val m = KoreaderLua.metadata(LuaParser.parse("""{ ["last_percent"] = 0.25, ["stats"] = { ["pages"] = 12 } }"""), "x")
    assertEquals(25.0, m.percentFinished!!, 0.0)
    assertEquals(318, metadata.int("doc_pages"))
    assertEquals(12, m.totalPages)
}

@Test fun metadataLeavesPercentNullWhenTheFileHasNone() {
    assertNull(KoreaderLua.metadata(LuaParser.parse("""{ ["doc_pages"] = 3 }"""), "x").percentFinished)
}
```

- [ ] **Step 3: Run both tests and verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.data.*"`
Expected: compilation fails with unresolved references to `LuaParser` and `KoreaderLua`.

- [ ] **Step 4: Implement `LuaValue.kt`, `LuaParser.kt`, and `KoreaderLua.kt` to the interfaces above**

- [ ] **Step 5: Run the tests and verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.data.*"`
Expected: `BUILD SUCCESSFUL`, 12 tests passed.

- [ ] **Step 6: Commit**

```sh
git add boox-lockscreen/app/src
git commit -m "feat(lockscreen): parse KOReader history and sidecar Lua tables"
```

---

### Task 3: Resolve the current book from the KOReader files

**Files:**
- Create: `app/src/main/java/com/example/booxlockscreen/data/KoreaderProgress.kt`
- Test: `app/src/test/java/com/example/booxlockscreen/data/KoreaderProgressTest.kt`

**Interfaces:**
- Consumes: `LuaParser.parse(String)`, `KoreaderLua.history`, `KoreaderLua.metadata` (Task 2).
- Produces:

```kotlin
package com.example.booxlockscreen.data

/** [percent] is null when the sidecar records no progress. */
data class ReadingProgress(val title: String, val percent: Int?, val totalPages: Int?)

object KoreaderProgress {
    /** [bookPath] up to its last dot, plus ".sdr", then "[bookPath].sdr" when that differs. */
    fun sidecarDirs(bookPath: String): List<String>

    /** [root] is /storage/emulated/0. Returns null when no readable sidecar exists. */
    fun resolve(root: File): ReadingProgress?
}
```

The first directory is everything before the last `.` in the whole path, plus `.sdr`, or the whole path plus `.sdr` when there is no dot. That is KOReader's own rule, `doc_path:match("(.*)%.") or doc_path`. The legacy directory is `[bookPath].sdr`, added only when it differs from the first.

`resolve` follows this order and returns the first hit:

1. Parse `root/koreader/history.lua`. For each entry in order, try each directory from `sidecarDirs(entry.file)` that exists. Inside, open `metadata.<suffix>.lua` for the book's suffix, else the first `metadata.*.lua` by name. Parse it and return `ReadingProgress(metadata.title, metadata.percentFinished?.roundToInt(), metadata.totalPages)`. The fallback title is the sidecar directory name without `.sdr` and then without its last suffix, so `book.epub.sdr` gives `book`.
2. A malformed file, one that throws `IllegalArgumentException`, or an unreadable file, one that throws `IOException`, skips that file. It never aborts the search.
3. When `history.lua` is missing or no entry has a readable sidecar, scan. The scan lists every `metadata.*.lua` under `root/Novels` to depth 3, `root/Books` to depth 3, `root/koreader/docsettings` to depth 10, `root/koreader/hashdocsettings` to depth 10, and the direct children of every `root/*.sdr` directory. It never enters a directory whose name starts with `.`. It tries candidates from the newest `lastModified` down and returns the first that parses. Ties break by path. Its title follows the same chain as a history hit: the metadata title first, then the sidecar directory name without `.sdr` and without its last suffix.
4. Nothing readable returns null.

- [ ] **Step 1: Write the failing tests in `KoreaderProgressTest.kt`**

Use JUnit's `TemporaryFolder` rule as `root`, a helper `write(relativePath: String, text: String): File`, and these two fixtures as private class properties. The books in `HISTORY` sit in `Shelf/`, which no scan root covers, so the history tests cannot pass through the scan.

```kotlin
private val HISTORY = """
    return {
        [1] = { ["time"] = 1795745590, ["file"] = "${'$'}ROOT/Shelf/gone.epub" },
        [2] = { ["time"] = 1795745575, ["file"] = "${'$'}ROOT/Shelf/塵埃記.epub" },
    }
""".trimIndent()

private val SIDECAR = """
    return {
        ["doc_pages"] = 481,
        ["doc_props"] = { ["title"] = " 塵埃記 " },
        ["percent_finished"] = 0.0020790020790021,
    }
""".trimIndent()

private fun history() = HISTORY.replace("${'$'}ROOT", root.root.absolutePath)

@Test fun skipsHistoryEntriesWithNoSidecarAndReadsTheNextOne() {
    write("koreader/history.lua", history())
    write("Shelf/塵埃記.sdr/metadata.epub.lua", SIDECAR)
    val progress = KoreaderProgress.resolve(root.root)!!
    assertEquals("塵埃記", progress.title)
    assertEquals(0, progress.percent)
    assertEquals(481, progress.totalPages)
}

@Test fun sidecarDirsStripsFromTheLastDotLikeKoreader() {
    assertEquals(
        listOf("/a/b/book.sdr", "/a/b/book.epub.sdr"),
        KoreaderProgress.sidecarDirs("/a/b/book.epub"),
    )
    assertEquals(listOf("/a/b.sdr", "/a/b.noext.sdr"), KoreaderProgress.sidecarDirs("/a/b.noext"))
    assertEquals(listOf("/ab/book.sdr"), KoreaderProgress.sidecarDirs("/ab/book"))
}

@Test fun readsTheLegacySidecarFolderThatKeepsTheExtension() {
    write("koreader/history.lua", """return { [1] = { ["time"] = 5, ["file"] = "${'$'}ROOT/Elsewhere/book.epub" } }""".replace("${'$'}ROOT", root.root.absolutePath))
    write("Elsewhere/book.epub.sdr/metadata.epub.lua", SIDECAR)
    assertEquals("塵埃記", KoreaderProgress.resolve(root.root)!!.title)
}
```

The book sits in `Elsewhere/`, which no scan root covers, so only the history path can find it. Its legacy folder holds `metadata.epub.lua` with the `SIDECAR` body, so the sidecar title wins over the fallback.

```kotlin
@Test fun fullPercentIsAKnownValue() {
    write("koreader/history.lua", history())
    write("Shelf/塵埃記.sdr/metadata.epub.lua", """return { ["percent_finished"] = 1.0, ["doc_pages"] = 10 }""")
    val progress = KoreaderProgress.resolve(root.root)!!
    assertEquals(100, progress.percent)
    assertEquals(10, progress.totalPages)
}

@Test fun usesTheBookFileNameWhenTheTitleIsBlank() {
    write("koreader/history.lua", history())
    write("Shelf/塵埃記.sdr/metadata.epub.lua", SIDECAR.replace(" 塵埃記 ", "   "))
    assertEquals("塵埃記", KoreaderProgress.resolve(root.root)!!.title)
}

@Test fun scansBoundedFoldersWhenHistoryHasNothingReadable() {
    val newer = write("Novels/z.sdr/metadata.epub.lua", SIDECAR)
    val older = write("Books/x/y.sdr/metadata.pdf.lua", SIDECAR.replace(" 塵埃記 ", " older "))
    write("Android/data/deep.sdr/metadata.epub.lua", SIDECAR.replace(" 塵埃記 ", " ignored ")).setLastModified(9_999_999_999_999L)
    older.setLastModified(1_000_000_000_000L)
    newer.setLastModified(1_000_000_999_000L)
    val progress = KoreaderProgress.resolve(root.root)!!
    assertEquals("塵埃記", progress.title)
}

@Test fun ignoresACorruptHistoryFileAndScans() {
    write("koreader/history.lua", """return { ["file" = """)
    write("Books/book.sdr/metadata.epub.lua", """return { ["percent_finished"] = 0.5 }""")
    assertEquals("book", KoreaderProgress.resolve(root.root)!!.title)
}

@Test fun returnsNullOnAnEmptyRoot() {
    assertNull(KoreaderProgress.resolve(root.root))
}
```

- [ ] **Step 2: Run the tests and verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.data.KoreaderProgressTest"`
Expected: compilation fails with an unresolved reference to `KoreaderProgress`.

- [ ] **Step 3: Implement `KoreaderProgress.kt` to the interface and order above**

- [ ] **Step 4: Run the tests and verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.data.KoreaderProgressTest"`
Expected: `BUILD SUCCESSFUL`, 8 tests passed.

- [ ] **Step 5: Commit**

```sh
git add boox-lockscreen/app/src
git commit -m "feat(lockscreen): resolve current KOReader book from history and sidecars"
```

---

### Task 4: Weather fetch, parse, and staleness policy

**Files:**
- Create: `app/src/main/java/com/example/booxlockscreen/data/Weather.kt`
- Modify: `app/build.gradle.kts` (add one test dependency)
- Test: `app/src/test/java/com/example/booxlockscreen/data/WeatherTest.kt`

**Interfaces:**
- Produces:

```kotlin
package com.example.booxlockscreen.data

data class CurrentWeather(
    val temperatureC: Double,
    val feelsLikeC: Double?,
    val condition: String,
    val isDay: Boolean,
    val fetchedAt: Long,
)

enum class WeatherSource { FRESH, CACHED, NONE }

object Weather {
    const val STALE_AFTER_MS = 7_200_000L
    fun url(latitude: Double, longitude: Double): String
    /** Throws IOException when the body is not valid JSON, has no current block, or has no temperature_2m. */
    fun parse(body: String, fetchedAt: Long): CurrentWeather
    fun needsFetch(cachedAt: Long?, now: Long, wifiActive: Boolean): Boolean
    fun condition(wmoCode: Int, isDay: Boolean): String
}

/** Synchronous GET through HttpURLConnection. Throws IOException on any failure, including a non-200 response. */
class WeatherClient(private val urlFor: (Double, Double) -> String = Weather::url) {
    fun fetch(latitude: Double, longitude: Double): CurrentWeather
}

/** Stores the last fetched CurrentWeather fields in SharedPreferences "weather". */
class WeatherCache(context: Context) {
    fun get(): CurrentWeather?
    fun put(weather: CurrentWeather)
}
```

`url` returns `https://api.open-meteo.com/v1/forecast?latitude=<lat>&longitude=<lon>&current=temperature_2m,apparent_temperature,weather_code,is_day&timezone=auto`.

`condition` maps WMO codes with the table from the user's first draft: 0 is "Clear Sky" by day and "Clear Night" by night, 1 and 2 "Partly Cloudy", 3 "Overcast", 45 and 48 "Fog", 51, 53, 55 "Drizzle", 61, 63, 65 "Rain", 71, 73, 75 "Snow", 80, 81, 82 "Showers", 95, 96, 99 "Thunderstorm", anything else "WMO <code>".

- [ ] **Step 1: Add `testImplementation("org.json:json:20240303")` to `app/build.gradle.kts`**

The `android.jar` on the unit test classpath holds stub `org.json` classes. The real artifact makes `JSONObject` work in JVM tests.

- [ ] **Step 2: Write the failing tests in `WeatherTest.kt`**

```kotlin
private val body = """
    {"latitude":22.5,"longitude":114.0,"timezone":"Asia/Hong_Kong",
     "current_units":{"temperature_2m":"°C"},
     "current":{"time":"2026-12-06T00:15","interval":900,"temperature_2m":19.6,
                "apparent_temperature":19.1,"weather_code":3,"is_day":0}}
""".trimIndent()

@Test fun parseReadsTheOpenMeteoCurrentBlock() {
    val weather = Weather.parse(body, 1_000L)
    assertEquals(19.6, weather.temperatureC, 0.0)
    assertEquals(19.1, weather.feelsLikeC!!, 0.0)
    assertEquals("Overcast", weather.condition)
    assertFalse(weather.isDay)
    assertEquals(1_000L, weather.fetchedAt)
}

@Test fun parseDropsFeelsLikeWhenItIsNull() {
    val weather = Weather.parse(body.replace("\"apparent_temperature\":19.1", "\"apparent_temperature\":null"), 0L)
    assertNull(weather.feelsLikeC)
    assertEquals(19.6, weather.temperatureC, 0.0)
}

@Test fun parseThrowsWhenCurrentIsMissing() {
    assertThrows(IOException::class.java) { Weather.parse("""{"error":true}""", 0L) }
}

@Test fun needsFetchRequiresWifiAndAStaleOrAbsentCache() {
    val now = 10_000_000L
    val stale = now - 7_200_000L
    assertTrue(Weather.needsFetch(null, now, wifiActive = true))
    assertFalse(Weather.needsFetch(now - 7_199_999L, now, wifiActive = true))
    assertTrue(Weather.needsFetch(stale, now, wifiActive = true))
    assertFalse(Weather.needsFetch(stale, now, wifiActive = false))
}

@Test fun conditionMapsWmoCodesByDayAndNight() {
    assertEquals("Clear Sky", Weather.condition(0, isDay = true))
    assertEquals("Clear Night", Weather.condition(0, isDay = false))
    assertEquals("Thunderstorm", Weather.condition(95, isDay = true))
    assertEquals("WMO 123", Weather.condition(123, isDay = true))
}

@Test fun urlContainsCoordinatesAndCurrentFields() {
    val url = Weather.url(22.4445, 114.0222)
    assertTrue(url.startsWith("https://api.open-meteo.com/v1/forecast?"))
    assertTrue(url.contains("latitude=22.4445&longitude=114.0222"))
    assertTrue(url.contains("current=temperature_2m,apparent_temperature,weather_code,is_day"))
}

private class OneShotServer(statusLine: String, private val bodyFor: (String) -> String) : AutoCloseable {
    private val socket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    val port: Int get() = socket.localPort

    init {
        thread(start = true, isDaemon = true) {
            socket.accept().use { client ->
                val reader = client.getInputStream().bufferedReader()
                val requestLine = reader.readLine().orEmpty()
                while (!reader.readLine().isNullOrEmpty()) Unit
                val body = bodyFor(requestLine).toByteArray()
                client.getOutputStream().apply {
                    write("$statusLine\r\nConnection: close\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray())
                    write(body)
                    flush()
                }
            }
        }
    }

    override fun close() = socket.close()
}

@Test fun fetchSendsTheCoordinatesAndReturnsTheParsedBlock() {
    OneShotServer("HTTP/1.1 200 OK") { request ->
        if (request.contains("/v1/forecast?latitude=1.0&longitude=2.0 ")) body else "{}"
    }.use { server ->
        val weather = WeatherClient { lat, lon ->
            "http://127.0.0.1:${server.port}/v1/forecast?latitude=$lat&longitude=$lon"
        }.fetch(1.0, 2.0)
        assertEquals(19.6, weather.temperatureC, 0.0)
        assertEquals("Overcast", weather.condition)
    }
}

@Test fun fetchThrowsOnANon200Response() {
    OneShotServer("HTTP/1.1 503 Unavailable") { "" }.use { server ->
        val client = WeatherClient { lat, lon ->
            "http://127.0.0.1:${server.port}/v1/forecast?latitude=$lat&longitude=$lon"
        }
        assertThrows(IOException::class.java) { client.fetch(1.0, 2.0) }
    }
}
```

The two client tests start a one-request `ServerSocket` responder on a loopback port, so they exercise the real `HttpURLConnection`. The helper is hand-written because `android.jar` does not expose the JDK's `com.sun.net.httpserver` to unit-test compilation. `WeatherCache` has no JVM test. It is a `SharedPreferences` adapter whose only logic, a stored body that does not parse, is `Weather.parse` throwing. Device checks cover it in Task 7.

- [ ] **Step 3: Run the tests and verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.data.WeatherTest"`
Expected: compilation fails with an unresolved reference to `Weather`.

- [ ] **Step 4: Implement `Weather.kt` to the interface above**

`WeatherClient.fetch` uses `HttpURLConnection` with an 8,000 ms connect timeout and read timeout. A response code other than 200 and every `IOException` propagate to the caller as `IOException`. On 200 it calls `Weather.parse(body, System.currentTimeMillis())`. `WeatherCache` keys are `body` and `fetched_at`. `get()` returns null when the stored body does not parse.

- [ ] **Step 5: Run the tests and verify they pass**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.data.WeatherTest"`
Expected: `BUILD SUCCESSFUL`, 8 tests passed.

- [ ] **Step 6: Commit**

```sh
git add boox-lockscreen/app
git commit -m "feat(lockscreen): fetch and cache Open-Meteo weather"
```

---

### Task 5: Render the E-Ink card

**Files:**
- Create: `app/src/main/java/com/example/booxlockscreen/data/BatteryState.kt`
- Create: `app/src/main/java/com/example/booxlockscreen/render/CardText.kt`
- Create: `app/src/main/java/com/example/booxlockscreen/render/DashboardRenderer.kt`
- Test: `app/src/test/java/com/example/booxlockscreen/render/CardTextTest.kt`

**Interfaces:**
- Consumes: `ReadingProgress` (Task 3), `CurrentWeather`, `Weather.STALE_AFTER_MS` (Task 4).
- Produces:

```kotlin
package com.example.booxlockscreen.data

data class BatteryState(val percent: Int?, val charging: Boolean)

object Battery {
    /** Percent is null when the device reports no capacity. Uses the sticky ACTION_BATTERY_CHANGED intent. */
    fun read(context: Context): BatteryState
}
```

```kotlin
package com.example.booxlockscreen.render

data class DashboardData(
    val renderedAt: Long,
    val weather: CurrentWeather?,
    val reading: ReadingProgress?,
    val battery: BatteryState,
)

object CardText {
    fun dateHeader(renderedAt: Long, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String  // localized full date
    fun time(renderedAt: Long, zone: ZoneId = ZoneId.systemDefault()): String                                           // "HH:mm"
    fun weatherSummary(weather: CurrentWeather): String                                                                  // "20°C  •  Overcast"
    fun weatherDetail(weather: CurrentWeather, renderedAt: Long): String?                                               // null, "Feels 19°C", "3 h old", or both
    fun progressLabel(reading: ReadingProgress): String                                                                  // "80% read" or "No progress recorded yet"
    fun pageLabel(reading: ReadingProgress): String?                                                                     // "254 / 318 pages" or null
    fun batteryLabel(battery: BatteryState): String                                                                      // "Battery 84%", "Battery 84%, charging", or "Battery unknown"
}

object DashboardRenderer {
    const val WIDTH = 1264
    const val HEIGHT = 1680
    fun render(data: DashboardData): Bitmap
}
```

`weatherDetail` builds `Feels 19°C` when `feelsLikeC` is non-null. When `renderedAt - weather.fetchedAt >= Weather.STALE_AFTER_MS`, it adds `<n> h old` with `n` the whole hours of age. It joins both parts with `  •  ` and returns null when neither part exists. The renderer skips a null detail.

`pageLabel` needs both `percent` and `totalPages`. The current page is `(percent / 100.0 * totalPages).roundToInt()`.

Initial layout values, which the builder may tune after viewing the real PNG:

| Element | Value |
| --- | --- |
| Margin | 80 px |
| Date header | `Typeface.SERIF` bold, 68 px, baseline y 150 |
| Rules | 4 px tall and `#000000` at y 190 and 1530, and 2 px tall and `#444444` at y 410 between the two sections |
| Section labels "WEATHER" and "READING" | sans bold, 36 px, `#444444` |
| Weather summary | sans, 46 px, baseline y 356 |
| Weather detail | sans, 34 px, `#444444`, right aligned on the summary baseline |
| Book title | sans bold, 52 px, `StaticLayout` with 1.2 line spacing, 3 lines, `TruncateAt.END` |
| Progress bar | 28 px tall, 4 px `#000000` outline inset 2 px inside the content width, solid `#000000` fill, no fill when percent is null or 0 |
| Bar labels | sans, 36 px, `#444444`, progress label left and page label right |
| Footer | sans, 34 px, `#444444`, baseline y 1592, battery label left and `Updated HH:mm` right |

Empty states: no weather shows the summary `Weather offline`. No book shows the text `No KOReader book found yet` in the title position and no bar.

- [ ] **Step 1: Write the failing tests in `CardTextTest.kt`**

```kotlin
private val weather = CurrentWeather(temperatureC = 19.6, feelsLikeC = 19.1, condition = "Overcast", isDay = false, fetchedAt = 0L)
private val instant = ZonedDateTime.parse("2026-12-06T09:05:00Z").toInstant().toEpochMilli()

@Test fun dateHeaderAndTimeFormatInTheGivenLocaleAndZone() {
    assertEquals("Sunday, December 6, 2026", CardText.dateHeader(instant, Locale.US, ZoneId.of("UTC")))
    assertEquals("09:05", CardText.time(instant, ZoneId.of("UTC")))
}

@Test fun weatherSummaryRoundsAndJoinsWithTheBullet() {
    assertEquals("20°C  •  Overcast", CardText.weatherSummary(weather))
}

@Test fun weatherDetailMarksCachedWeatherOlderThanTwoHours() {
    assertEquals("Feels 19°C", CardText.weatherDetail(weather, renderedAt = 7_199_999L))
    assertEquals("Feels 19°C  •  3 h old", CardText.weatherDetail(weather, renderedAt = 3L * 3_600_000L))
    val bare = weather.copy(feelsLikeC = null)
    assertEquals("3 h old", CardText.weatherDetail(bare, renderedAt = 3L * 3_600_000L))
    assertNull(CardText.weatherDetail(bare, renderedAt = 0L))
}

@Test fun progressAndPageLabelsHandleUnknownValues() {
    assertEquals("80% read", CardText.progressLabel(ReadingProgress("t", 80, 318)))
    assertEquals("No progress recorded yet", CardText.progressLabel(ReadingProgress("t", null, 318)))
    assertEquals("254 / 318 pages", CardText.pageLabel(ReadingProgress("t", 80, 318)))
    assertEquals("200 / 200 pages", CardText.pageLabel(ReadingProgress("t", 100, 200)))
    assertNull(CardText.pageLabel(ReadingProgress("t", null, 200)))
    assertNull(CardText.pageLabel(ReadingProgress("t", 50, null)))
}

@Test fun batteryLabelHandlesUnknownCapacityAndCharging() {
    assertEquals("Battery 84%", CardText.batteryLabel(BatteryState(84, charging = false)))
    assertEquals("Battery 84%, charging", CardText.batteryLabel(BatteryState(84, charging = true)))
    assertEquals("Battery unknown", CardText.batteryLabel(BatteryState(null, charging = false)))
}
```

- [ ] **Step 2: Run the tests and verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.render.CardTextTest"`
Expected: compilation fails with unresolved references to `CardText`, `BatteryState`, and `DashboardData`.

- [ ] **Step 3: Implement `BatteryState.kt`, `CardText.kt`, and `DashboardRenderer.kt`**

`Battery.read` reads `BatteryManager.BATTERY_PROPERTY_CAPACITY` and treats values outside `0..100`, including `Integer.MIN_VALUE`, as null. `DashboardRenderer.render` creates an `ARGB_8888` bitmap of `WIDTH` by `HEIGHT`, fills it white, and draws by the table above with the paint flags from Global Constraints.

- [ ] **Step 4: Run the tests and verify they pass**

Run: `./gradlew :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, 33 tests passed.

- [ ] **Step 5: Commit**

```sh
git add boox-lockscreen/app/src
git commit -m "feat(lockscreen): render the E-Ink lock card"
```

---

### Task 6: Atomic screensaver file and BOOX registration

**Files:**
- Create: `app/src/main/java/com/example/booxlockscreen/render/ScreensaverFile.kt`
- Create: `app/src/main/java/com/example/booxlockscreen/screensaver/BooxScreensaver.kt`
- Modify: `app/src/main/AndroidManifest.xml` (three permissions)
- Test: `app/src/test/java/com/example/booxlockscreen/render/ScreensaverFileTest.kt`

**Interfaces:**
- Produces:

```kotlin
package com.example.booxlockscreen.render

object ScreensaverFile {
    const val FILE_NAME = "custom_lock.png"

    /** [root]/Pictures/custom_lock.png. [root] defaults to Environment.getExternalStorageDirectory(). */
    fun target(root: File = Environment.getExternalStorageDirectory()): File

    /** Writes ".custom_lock.png.tmp" beside [target], fsyncs, then renames over [target]. Throws IOException. */
    fun writeAtomically(target: File, write: (OutputStream) -> Unit)

    /** PNG at 100 quality through writeAtomically. Returns [target]. */
    fun write(bitmap: Bitmap): File
}
```

```kotlin
package com.example.booxlockscreen.screensaver

object BooxScreensaver {
    const val ACTION = "onyx.action.SCREENSAVER"
    const val TYPE_FIXED_IMAGE = 16

    /** Sends action ACTION with type 16, file, and show_result_hint=false. False when the firmware refuses. */
    fun register(context: Context, file: File): Boolean
}
```

`writeAtomically` creates the parent directory, writes to the temp file, calls `FileOutputStream.fd.sync()`, closes it, then moves it with `Files.move(tmp, target, REPLACE_EXISTING, ATOMIC_MOVE)`. When the move is not atomic on this filesystem it falls back to `File.renameTo`. Any failure deletes the temp file and rethrows. The previous target is never opened for writing.

`register` catches `SecurityException`, which `sendBroadcast` can throw, and returns false on it.

- [ ] **Step 1: Write the failing tests in `ScreensaverFileTest.kt`**

```kotlin
@get:Rule val tmp = TemporaryFolder()

@Test fun replacesTheTargetAndLeavesNoTempFile() {
    val target = File(tmp.root, "Pictures/custom_lock.png")
    ScreensaverFile.writeAtomically(target) { it.write("old".toByteArray()) }
    ScreensaverFile.writeAtomically(target) { it.write("new".toByteArray()) }
    assertEquals("new", target.readText())
    assertEquals(listOf("custom_lock.png"), target.parentFile!!.list()!!.toList())
}

@Test fun aFailedWriteKeepsThePreviousFileIntact() {
    val target = File(tmp.root, "Pictures/custom_lock.png")
    ScreensaverFile.writeAtomically(target) { it.write("old".toByteArray()) }
    assertThrows(IOException::class.java) {
        ScreensaverFile.writeAtomically(target) { out ->
            out.write("partial".toByteArray())
            throw IOException("disk full")
        }
    }
    assertEquals("old", target.readText())
    assertEquals(listOf("custom_lock.png"), target.parentFile!!.list()!!.toList())
}

@Test fun createsTheTargetOnFirstUse() {
    val target = File(tmp.root, "a/b/custom_lock.png")
    ScreensaverFile.writeAtomically(target) { it.write(ByteArray(16)) }
    assertEquals(16L, target.length())
}
```

- [ ] **Step 2: Run the tests and verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.render.ScreensaverFileTest"`
Expected: compilation fails with an unresolved reference to `ScreensaverFile`.

- [ ] **Step 3: Implement `ScreensaverFile.kt` and `BooxScreensaver.kt`**

- [ ] **Step 4: Add the storage permissions inside `<manifest>` before `<application>`**

```xml
    <uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" />
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
    <uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
```

- [ ] **Step 5: Run the tests and verify they pass**

Run: `./gradlew :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, 36 tests passed.

- [ ] **Step 6: Commit**

```sh
git add boox-lockscreen/app/src
git commit -m "feat(lockscreen): write the screensaver atomically and register it with BOOX"
```

---

### Task 7: Generator, broadcast receiver, and weather worker

**Files:**
- Create: `app/src/main/java/com/example/booxlockscreen/refresh/DashboardGenerator.kt`
- Create: `app/src/main/java/com/example/booxlockscreen/refresh/RefreshReceiver.kt`
- Create: `app/src/main/java/com/example/booxlockscreen/refresh/RenderWorker.kt`
- Modify: `app/src/main/java/com/example/booxlockscreen/data/Weather.kt` (simplify `WeatherCache.put` to take `CurrentWeather` directly)
- Modify: `app/build.gradle.kts` (two runtime dependencies)
- Modify: `app/src/main/AndroidManifest.xml` (two permissions, one receiver)

**Interfaces:**
- Consumes: `KoreaderProgress.resolve` (Task 3), `WeatherCache`, `WeatherClient`, `Weather.needsFetch` (Task 4), `DashboardData`, `Battery.read`, `DashboardRenderer.render` (Task 5), `ScreensaverFile` (Task 6).
- Produces:

```kotlin
package com.example.booxlockscreen.refresh

enum class Trigger { MANUAL, BROADCAST, TILE, WORKER }

data class GenerateResult(
    val renderedAt: Long,
    val weatherSource: WeatherSource,
    val bookTitle: String?,
    val file: File,
    val durationMs: Long,
)

class DashboardGenerator(private val context: Context) {
    /** Phase 1 only, or phase 1 plus a synchronous weather fetch when [fetchWeather] is true and Wi-Fi is active. */
    fun generate(trigger: Trigger, fetchWeather: Boolean = false): GenerateResult

    /** Phase 2. Enqueues unique work UNIQUE_WEATHER when Weather.needsFetch says so. */
    fun enqueueWeatherIfStale()

    companion object {
        const val UNIQUE_WEATHER = "boox-lockscreen-weather"
        const val UNIQUE_PERIODIC = "boox-lockscreen-periodic"
        const val TAG = "BooxLock"
    }
}
```

`generate` runs these steps in order:

1. Throw `IllegalStateException` when `Environment.isExternalStorageManager()` is false.
2. Resolve `KoreaderProgress.resolve(Environment.getExternalStorageDirectory())`.
3. Load `WeatherCache(context).get()`. The source is `CACHED` with a value and `NONE` without.
4. When `fetchWeather` is true and the active network has `TRANSPORT_WIFI`, call `WeatherClient.fetch` with the stored latitude and longitude, then `WeatherCache.put` and set the source to `FRESH`. An `IOException` keeps the cached value.
5. Build `DashboardData(System.currentTimeMillis(), weather, reading, Battery.read(context))`, render, call `ScreensaverFile.write`, and recycle the bitmap.
6. Log at info: `rendered via <trigger> weather=<source> book=<title or none> in <ms> ms`.

Settings live in `SharedPreferences("settings")` with string keys `latitude` and `longitude` (parsed with `toDoubleOrNull()?.takeIf { it.isFinite() }`). A missing or non-finite value falls back to the Global Constraints defaults.

`enqueueWeatherIfStale` enqueues `OneTimeWorkRequestBuilder<RenderWorker>()` constrained to `NetworkType.CONNECTED` with `ExistingWorkPolicy.KEEP` under `UNIQUE_WEATHER` when `Weather.needsFetch(cache.get()?.fetchedAt, now, wifiActive)` is true.

`RefreshReceiver` is exported, drops any intent whose action differs from `com.example.booxlockscreen.action.REFRESH`, and otherwise runs `generate(Trigger.BROADCAST)` and `enqueueWeatherIfStale()` inside `goAsync()`, logging any exception at warning level and always calling `finish()`.

`RenderWorker` is a `CoroutineWorker` that runs `generate(Trigger.WORKER, fetchWeather = true)` on `Dispatchers.IO` and returns `Result.success()` in every case, because a failed render is not worth a retry.

- [ ] **Step 1: Add the runtime dependencies to `app/build.gradle.kts`**

```kotlin
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
```

- [ ] **Step 2: Add permissions and the receiver to the manifest**

Inside `<manifest>` before `<application>`:

```xml
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
```

Inside `<application>` after the activity:

```xml
        <receiver
            android:name=".refresh.RefreshReceiver"
            android:exported="true" />
```

- [ ] **Step 3: Implement the three Kotlin files to the interface and steps above**

- [ ] **Step 4: Build and run all tests**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, 36 tests passed. This task adds no pure logic, because its decisions are `Weather.needsFetch` (Task 4) and `ScreensaverFile.writeAtomically` (Task 6), both tested. Its behavior is verified on device in Task 11.

- [ ] **Step 5: Commit**

```sh
git add boox-lockscreen/app
git commit -m "feat(lockscreen): generate the card from a broadcast or a worker"
```

---

### Task 8: Quick Settings tile

**Files:**
- Create: `app/src/main/java/com/example/booxlockscreen/refresh/RefreshTile.kt`
- Create: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/AndroidManifest.xml` (one service)

**Interfaces:**
- Consumes: `DashboardGenerator` (Task 7).
- Produces: `class RefreshTile : TileService`.

`RefreshTile.onClick` runs `generate(Trigger.TILE)` and `enqueueWeatherIfStale()`, logs a warning on failure, and then pushes `Tile.STATE_INACTIVE` through `getQsTile()?.updateTile()`. `onStartListening` sets the tile label to `R.string.tile_label` and the same state.

- [ ] **Step 1: Create `res/values/strings.xml` with one string**

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="tile_label">Lock card refresh</string>
</resources>
```

- [ ] **Step 2: Add the service inside `<application>` after the receiver**

```xml
        <service
            android:name=".refresh.RefreshTile"
            android:exported="true"
            android:icon="@drawable/ic_lock"
            android:label="@string/tile_label"
            android:permission="android.permission.BIND_QUICK_SETTINGS_TILE">
            <intent-filter>
                <action android:name="android.service.quicksettings.action.QS_TILE" />
            </intent-filter>
            <meta-data
                android:name="android.service.quicksettings.TOGGLEABLE_MODE"
                android:value="false" />
        </service>
```

- [ ] **Step 3: Implement `RefreshTile.kt`**

- [ ] **Step 4: Build**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`. The tile is verified on device in Task 11.

- [ ] **Step 5: Commit**

```sh
git add boox-lockscreen/app/src
git commit -m "feat(lockscreen): add a Quick Settings refresh tile"
```

---

### Task 9: Main activity

**Files:**
- Modify: `app/src/main/java/com/example/booxlockscreen/MainActivity.kt` (full rewrite)
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/com/example/booxlockscreen/render/CardText.kt` (one function)
- Test: `app/src/test/java/com/example/booxlockscreen/render/CardTextTest.kt` (one test)

**Interfaces:**
- Consumes: `DashboardGenerator`, `GenerateResult` (Task 7), `BooxScreensaver.register` (Task 6), `ScreensaverFile.target` (Task 6), `RenderWorker`, `DashboardGenerator.UNIQUE_PERIODIC` (Task 7).
- Produces: `fun CardText.statusText(renderedAt: Long, weatherSource: WeatherSource, bookTitle: String?, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String` in `CardText.kt`.

`MainActivity` extends `android.app.Activity`. It builds its views in code inside a vertical `LinearLayout` in a `ScrollView`, with 32dp padding, a white background, and black text. Controls in order, with these exact strings:

| View | String |
| --- | --- |
| Title `TextView` | `BOOX Lock Dashboard` |
| Storage banner `TextView` and `Button`, both `GONE` once storage is granted | `Storage access is required to read KOReader progress and write the screensaver.` and `Grant storage access` |
| `EditText` latitude, `EditText` longitude, `Button` | hints `Latitude`, `Longitude`, and `Save location` |
| `Button` | `Refresh now` |
| `Button` | `Set as BOOX screensaver` |
| `Switch` | `Refresh every 6 hours on Wi-Fi` |
| Status `TextView` | filled by `statusText` |
| Preview `ImageView` | the current PNG, downsampled to 632x840 |

Behavior:

- `onResume` refreshes the storage banner, the switch, the status, and the preview. It detaches the switch listener before restoring the checked state and re-attaches it after, so restoring never enqueues or cancels work.
- **Grant storage access** starts `Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` with data `package:<applicationId>`.
- **Save location** parses both fields as finite doubles and stores them as strings under `SharedPreferences("settings")` keys `latitude` and `longitude`. A value that is not a finite number shows the toast `Enter numbers for latitude and longitude` and stores nothing.
- **Refresh now** runs `generate(Trigger.MANUAL, fetchWeather = wifiActive)` on a background thread, disables itself meanwhile, and updates the status and preview on the main thread.
- **Set as BOOX screensaver** renders first when the PNG is missing, then calls `BooxScreensaver.register`. On true it shows `BOOX screensaver set to custom_lock.png`. On false it shows that toast and sets the status to `BOOX refused the broadcast. Select Pictures/custom_lock.png in BOOX Screensaver settings.`
- The switch restores from `SharedPreferences("settings")` key `periodic_enabled`. A user tap stores the boolean, then enqueues `PeriodicWorkRequestBuilder<RenderWorker>(6, TimeUnit.HOURS)` constrained to `NetworkType.CONNECTED` under `UNIQUE_PERIODIC` with `ExistingPeriodicWorkPolicy.UPDATE`, or calls `cancelUniqueWork(UNIQUE_PERIODIC)`.
- Refresh and register buttons show the toast `Grant storage access first` when storage is not granted.
- The preview reads the PNG with `BitmapFactory.Options.inSampleSize = 2`.

`statusText` joins the non-empty parts with `  •  `: `Updated HH:mm`, then `Weather fresh`, `Weather cached`, or `Weather offline` for `FRESH`, `CACHED`, or `NONE`, then `Reading <title>` or `No book found`.

- [ ] **Step 1: Write the failing test in `CardTextTest.kt`**

```kotlin
@Test fun statusTextNamesWeatherSourceAndBook() {
    assertEquals(
        "Updated 09:05  •  Weather fresh  •  Reading 塵埃記",
        CardText.statusText(instant, WeatherSource.FRESH, "塵埃記", Locale.US, ZoneId.of("UTC")),
    )
    assertEquals(
        "Updated 09:05  •  Weather offline  •  No book found",
        CardText.statusText(instant, WeatherSource.NONE, null, Locale.US, ZoneId.of("UTC")),
    )
}
```

`statusText` takes the same trailing `locale` and `zone` defaults as `dateHeader`.

- [ ] **Step 2: Run the test and verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests "com.example.booxlockscreen.render.CardTextTest"`
Expected: compilation fails with an unresolved reference to `statusText`.

- [ ] **Step 3: Add `statusText` to `CardText.kt` and move every string in the table into `strings.xml`**

The weather and book words inside `statusText` stay as constants in `CardText`, because a pure function cannot read resources. The card is drawn on a bitmap and has no resources either.

- [ ] **Step 4: Rewrite `MainActivity.kt` to the behavior above**

- [ ] **Step 5: Build and run all tests**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: `BUILD SUCCESSFUL`, 37 tests passed. The screen is verified on device in Task 11.

- [ ] **Step 6: Commit**

```sh
git add boox-lockscreen/app/src
git commit -m "feat(lockscreen): add the setup and refresh activity"
```

---

### Task 10: KOReader user patch and deploy scripts

**Files:**
- Create: `boox-lockscreen/koreader/2-boox-lockscreen.lua`
- Create: `boox-lockscreen/scripts/deploy.sh`
- Create: `boox-lockscreen/scripts/undeploy.sh`

**Interfaces:**
- Consumes: `RefreshReceiver` with action `com.example.booxlockscreen.action.REFRESH` (Task 7).
- Produces: `/sdcard/koreader/patches/2-boox-lockscreen.lua` on the device.

There is no Lua interpreter on this Mac and no JVM test can run the patch, so the body is fixed here and the device verifies it in Task 11.

- [ ] **Step 1: Create `koreader/2-boox-lockscreen.lua`**

```lua
--[[--
2-boox-lockscreen.lua tells BOOX Lock Dashboard (com.example.booxlockscreen) when reading
progress changes, by sending an explicit broadcast to its RefreshReceiver.

  ReaderUI.onFlushSettings  unless a send happened less than 60 s ago. Closing a book, suspending,
                            and the flush gesture all call it.
  ReaderFooter page turns   only after 300 s and a 0.05 progress change
--]]

local android = require("android")
local ffi = require("ffi")
local logger = require("logger")
local ReaderFooter = require("apps/reader/modules/readerfooter")
local ReaderUI = require("apps/reader/readerui")

local PKG = "com.example.booxlockscreen"
local CLS = PKG .. ".refresh.RefreshReceiver"
local ACTION = PKG .. ".action.REFRESH"
local FLAG_INCLUDE_STOPPED_PACKAGES = 0x20
local FLUSH_GAP_S = 60
local TURN_GAP_S = 300
local TURN_DELTA = 0.05

local last_sent_at = 0
local last_percent = nil

local function has_java_exception(env)
    return env[0].ExceptionCheck(env) ~= 0
end

local function send_broadcast()
    android.jni:context(android.app.activity.vm, function(jni)
        local env = jni.env
        local intent_class = env[0].FindClass(env, "android/content/Intent")
        local action = env[0].NewStringUTF(env, ACTION)
        local pkg = env[0].NewStringUTF(env, PKG)
        local cls = env[0].NewStringUTF(env, CLS)
        local ctor = env[0].GetMethodID(env, intent_class, "<init>", "(Ljava/lang/String;)V")
        if ctor == nil then
            env[0].ExceptionClear(env)
            error("Intent(String) constructor not found")
        end
        local intent = env[0].NewObject(env, intent_class, ctor, action)
        jni:callObjectMethod(intent, "setClassName",
            "(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;", pkg, cls)
        jni:callObjectMethod(intent, "addFlags",
            "(I)Landroid/content/Intent;", ffi.new("int32_t", FLAG_INCLUDE_STOPPED_PACKAGES))
        jni:callVoidMethod(android.app.activity.clazz, "sendBroadcast",
            "(Landroid/content/Intent;)V", intent)
        if has_java_exception(env) then
            env[0].ExceptionClear(env)
            logger.warn("boox-lockscreen: sendBroadcast raised a Java exception")
        end
    end)
end

local function progress_of(widget)
    if widget.percent_finished ~= nil then
        return widget.percent_finished
    end
    local footer = widget.footer or (widget.view and widget.view.footer)
    return footer and footer.percent_finished or nil
end

local function notify(widget)
    local ok, err = pcall(send_broadcast)
    last_sent_at = os.time()
    last_percent = progress_of(widget)
    if ok then
        logger.info("boox-lockscreen: sent refresh broadcast, percent", last_percent)
    else
        logger.err("boox-lockscreen: broadcast failed:", err)
    end
end

-- Runs the original method, then calls notify when should_send(widget) is true.
local function wrap(class, method_name, should_send)
    local original = class[method_name]
    class[method_name] = function(self, ...)
        local a, b, c = original(self, ...)
        if should_send(self) then
            notify(self)
        end
        return a, b, c
    end
end

wrap(ReaderUI, "onFlushSettings", function()
    return os.time() - last_sent_at >= FLUSH_GAP_S
end)

for _, name in ipairs({ "onPageUpdate", "onPosUpdate" }) do
    wrap(ReaderFooter, name, function(footer)
        if os.time() - last_sent_at < TURN_GAP_S then
            return false
        end
        local percent = footer.percent_finished
        if percent == nil then
            return false
        end
        if last_percent == nil then
            last_percent = percent
            return false
        end
        return math.abs(percent - last_percent) >= TURN_DELTA
    end)
end

logger.info("boox-lockscreen: patch loaded")
```

- [ ] **Step 2: Create `scripts/deploy.sh` and `scripts/undeploy.sh`, both `chmod +x`**

`deploy.sh`:

```sh
#!/bin/sh
# Builds the debug APK, installs it, grants All Files Access, and pushes the KOReader patch.
set -eu
cd "$(dirname "$0")/.."
: "${JAVA_HOME:=$(/usr/libexec/java_home -v 21)}"
export JAVA_HOME
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell appops set com.example.booxlockscreen MANAGE_EXTERNAL_STORAGE allow
adb shell mkdir -p /sdcard/koreader/patches
adb push koreader/2-boox-lockscreen.lua /sdcard/koreader/patches/
adb shell ls -l /sdcard/Pictures/custom_lock.png /sdcard/koreader/patches/2-boox-lockscreen.lua 2>&1 || true
```

`undeploy.sh`:

```sh
#!/bin/sh
# Removes the app, the KOReader patch, and the generated screensaver.
set -eu
adb uninstall com.example.booxlockscreen || true
adb shell rm -f /sdcard/koreader/patches/2-boox-lockscreen.lua /sdcard/Pictures/custom_lock.png
adb shell ls /sdcard/koreader/patches /sdcard/Pictures
```

- [ ] **Step 3: Check the shell syntax**

Run: `sh -n scripts/deploy.sh && sh -n scripts/undeploy.sh`
Expected: no output, exit code 0.

- [ ] **Step 4: Commit**

```sh
git add boox-lockscreen/koreader boox-lockscreen/scripts
git commit -m "feat(lockscreen): add the KOReader progress patch and deploy scripts"
```

---

### Task 11: Verify on the Leaf 5 and write the README

**Files:**
- Create: `boox-lockscreen/README.md`
- Modify: `README.md` (one section that points to `boox-lockscreen/README.md`)
- Modify: `docs/superpowers/specs/2026-12-06-boox-leaf5-lockscreen-design.md` only when a step below disproves a claim.

Every step here is **On device**. Run them in order. A failed step stops the task and is reported with the log lines that show the failure.

- [ ] **Step 1: Connect, deploy, and unfreeze**

Run `adb devices`, then `boox-lockscreen/scripts/deploy.sh`. On the device, open BOOX App Optimization and mark `BOOX Lock Dashboard` unfrozen. Then run `adb shell dumpsys package com.example.booxlockscreen | grep -m1 "enabled="`.
Expected: `ea9d290	device`, `Success`, an `ls` line for the patch, and `enabled=1`.

- [ ] **Step 2: Check the activity screen**

Run: `adb shell am start -n com.example.booxlockscreen/.MainActivity`, wait 2 s, `adb exec-out screencap -p > /tmp/lockscreen-main.png`, then view the file.
Expected: a white screen with the title, both coordinate fields filled with the defaults, five controls, no storage banner, and no preview yet.

- [ ] **Step 3: Run a manual refresh and view the card**

Dump the view hierarchy with `adb shell uiautomator dump /sdcard/ui.xml`, read the bounds of the node whose text is `Refresh now`, tap its center with `adb shell input tap`, wait 10 s, then `adb shell ls -l /sdcard/Pictures/` and `adb pull /sdcard/Pictures/custom_lock.png /tmp/custom_lock.png`.
Expected: one `custom_lock.png` over 0 bytes, no `.custom_lock.png.tmp`, and `adb logcat -d -s BooxLock` shows `rendered via MANUAL`. The PNG shows a white card with a black date header, a weather line, a wrapped book title of at most 3 lines, a progress bar, and a footer with battery and `Updated HH:mm`. If text is clipped, sizes collide, or a rule looks gray, adjust the Task 5 layout values, redeploy, and repeat this step.

- [ ] **Step 4: Register the screensaver with BOOX**

Tap the node whose text is `Set as BOOX screensaver` the same way.
Expected: the toast `BOOX screensaver set to custom_lock.png`. If the toast says BOOX refused the broadcast, keep the manual fallback in the UI and note in the spec that `onyx.action.SCREENSAVER` is protected on firmware 4.3.1.

- [ ] **Step 5: Prove the cold-start broadcast path**

Run: `adb shell am force-stop com.example.booxlockscreen && adb logcat -c && adb shell am broadcast -n com.example.booxlockscreen/.refresh.RefreshReceiver -a com.example.booxlockscreen.action.REFRESH -f 32`, then `adb logcat -d -s BooxLock`.
Expected: `rendered via BROADCAST`, and `adb shell ls -l /sdcard/Pictures/custom_lock.png` shows a newer time than in Step 3.

- [ ] **Step 6: Prove BOOX decodes the overwritten file on sleep**

Run Step 5 again and note the time, then `adb shell input keyevent 223`, wait 6 s, and `adb exec-out screencap -p > /tmp/sleep.png`. Wake with `adb shell input keyevent 224`.
Expected: `/tmp/sleep.png` shows the card with the Step 5 `Updated HH:mm` time. If the capture is black or fails because the display is asleep, run `adb logcat -d | grep -E "decodeFile src|ScreensaverUtils"` and expect a `decodeFile src=` line stamped after the render. If both are inconclusive, ask the user to read the time on the sleep screen. If the screen shows the Step 3 image, stop. BOOX caches the screensaver, and the spec's output path needs a redesign before any more code.

- [ ] **Step 7: Prove the tile**

Run: `adb shell cmd statusbar add-tile com.example.booxlockscreen/.refresh.RefreshTile`, then `adb shell cmd statusbar click-tile com.example.booxlockscreen/.refresh.RefreshTile`, then `adb logcat -d -s BooxLock`.
Expected: `rendered via TILE`. When BOOX's SystemUI rejects the tile or ignores the click, delete `RefreshTile.kt`, its manifest block, and `tile_label`, and record in the spec that the firmware panel does not take third-party tiles.

- [ ] **Step 8: Prove the KOReader patch**

On the device, unfreeze both `BOOX Lock Dashboard` and KOReader in BOOX App Optimization if either is frozen. Run `adb logcat -c`, open KOReader, open a book, turn about ten pages, then close the book. Run `adb logcat -d -s luajit-launcher BooxLock | grep -E "boox-lockscreen|BooxLock|JNI DETECTED"`.
Expected: `boox-lockscreen: patch loaded`, then `boox-lockscreen: sent refresh broadcast`, then `rendered via BROADCAST`, and no `JNI DETECTED ERROR` and no `Error applying patch`. `adb shell dumpsys package org.koreader.launcher | grep -m1 "enabled="` shows `enabled=1`.

- [ ] **Step 9: Prove standby hygiene**

Run: `adb shell dumpsys deviceidle whitelist | grep -c booxlockscreen`, `adb shell dumpsys jobscheduler | grep booxlockscreen`, and `adb shell dumpsys activity services com.example.booxlockscreen`.
Expected: the first prints `0`, the jobs list holds at most the one-time weather job and no periodic job, and the last prints no running service. With the six-hour switch on, the jobs list shows the periodic job, and with it off, none.

- [ ] **Step 10: Write `boox-lockscreen/README.md`**

A how-to with these sections: what the card shows, the four triggers and when each fires, setup steps for the user (unfreeze in BOOX App Optimization, set the screensaver, add the tile), the deploy and undeploy commands, how to change the location, and the open decision about BOOX's screensaver decode if Step 6 failed.

- [ ] **Step 11: Link it from the root `README.md`**

Add one section before the last heading, titled `Lock screen dashboard`, with two sentences on what it does and a link to `boox-lockscreen/README.md`.

- [ ] **Step 12: Commit**

```sh
git add boox-lockscreen/README.md README.md docs/superpowers/specs
git commit -m "docs(lockscreen): add setup guide and on-device verification notes"
```

## Self-review notes

- Spec coverage: atomic write (Task 6), BOOX registration (Task 6, verified in Task 11), history then bounded scan (Task 3), weather policy and one-time worker (Tasks 4 and 7), tile (Task 8), manual activity with location, toggle, status, and preview (Task 9), Lua patch with the three hooks (Task 10), on-device proofs including Doze whitelist and freeze (Task 11).
- Counted tests: Task 2 adds 12, Task 3 adds 8, Task 4 adds 8, Task 5 adds 5, Task 6 adds 3, Task 9 adds 1, for 37 in total, which equals the 37 `@Test` functions in this document.
- The device was disconnected while this plan was written. Tasks 1 and 11 carry the only on-device steps, and Task 11 is the gate for everything Tasks 5 through 10 can only compile.
