# boox-neoreader-sync

One-directional reading-progress sync from the stock Onyx NeoReader on a
Boox Note Air4C (Android 12, no root) to:

- **Calibre-Web Automated (CWA)** via its built-in `/kosync` endpoint
- **A native KOReader sync server** (koreader-sync-server or any
  kosync-compatible implementation)

NeoReader stays the source of truth; there is no write-back.

## Status

M1 (core library) implemented. M0 (on-device validation of the Onyx
metadata provider from an app UID, plus end-to-end digest/push checks)
is a **blocking gate that must be run on the device before M1 is
sideloaded** — see the implementation plan, section 5.

## Layout

```
app/src/main/java/com/icaruseffect/booxsync/
  MetadataSource.kt   ContentResolver query of com.onyx.content.database +
                      `content query` shell fallback; format filter; dedupe
  PartialMd5.kt       KOReader partial MD5 (1024-byte chunks at
                      1024<<2i, i=-1..10, stop at first empty read)
  ProgressDecoder.kt  "cur/total" decoding (10000=basis points, 100=percent,
                      else pages), clamping, kosync progress-string builder
  RowParser.kt        `Row: N key=value, ...` parser (splits on ", " only
                      before [A-Za-z_]+=)
  BookDeduper.kt      duplicate library rows: prefer progress, then lastAccess
  CwaTarget.kt        Basic auth, GET /users/auth, PUT /syncs/progress
  KosyncTarget.kt     x-auth-user / x-auth-key (MD5 of password),
                      /api/users/auth, POST /api/users, PUT /syncs/progress
  HttpClient.kt       HttpURLConnection wrapper, timeouts, per-target
                      opt-in trust-all TLS
  SyncState.kt        per-target last-pushed percentage + push policy
                      (re-push when delta > 0.01 or percentage == 1.0)
  PrefsSyncState.kt   SharedPreferences-backed SyncState
```

No third-party dependencies; no appcompat/compose — plain JDK HTTP and
programmatic views later (M3) to keep the APK small and e-ink friendly.

## Build and test

Requires JDK 17 and Android SDK (compileSdk 34). The Gradle wrapper jar
is not checked in; generate it once with a networked machine:

```
gradle wrapper --gradle-version 8.5
./gradlew :app:testDebugUnitTest     # unit tests
./gradlew :app:assembleRelease        # sideloadable APK (M4)
```

Unit tests cover progress decoding (all three encodings, NULL, malformed,
clamping), partial-MD5 goldens (empty, boundary-at-offset, >1 GiB sparse)
plus an independent oracle, the row parser, dedupe rules, MD5 auth-key
derivation, the push policy, and both sync targets against a loopback
HTTP server (200/202, 401, timeout, JSON body shape, Basic-auth and
x-auth headers).

## Known limitation (documented, not worked around)

NeoReader persists progress on lifecycle events, not per page turn, so a
sync during an open reading session can read a stale position.
