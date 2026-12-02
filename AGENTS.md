# searchqa (CaptionSearch) — Agent Instructions

Repo: `BlidaServices/searchqa` (public). Local copy at `~/mshmsdin`; `origin` = searchqa, `upstream` = the original `BlidaServices/mshmsdin`.

## Mandatory workflow (follow exactly)

1. **Edit only what was asked.** Make the requested change in this working copy.
2. **Push incrementally — never the whole project.**
   - `git add <changed paths>` (list them explicitly). Do NOT use `git add -A` / `git add .`.
   - Check `git status --short` before committing; never commit `build/`, `.gradle/`, `*.apk`, `*.keystore`, `.secrets/`, `local.properties`, or any large/derived file.
   - Commit with a short message and `git push origin main`. Push only adds new objects, so re-uploading unchanged files is never needed.
3. **Build on GitHub Actions** — the push triggers `.github/workflows/build.yml` (`Build debug APK`). Wait for it:
   `gh run watch <run-id> -R BlidaServices/searchqa --exit-status`
4. **If the build fails, fix it automatically** (read the failing step log with `gh run view <run-id> --log-failed`), push only the fixed files, and repeat from step 3. Don't stop at the error.
5. **After a successful build, make sure the debug APK is on the release.**
   - The workflow publishes it via `softprops/action-gh-release` to tag `latest`.
   - Verify: `gh release view latest -R BlidaServices/searchqa --json assets`.
   - If it's missing or stale, upload the artifact from that run:
     `gh run download <run-id> -R BlidaServices/searchqa -n app-debug -D /data/data/com.termux/files/usr/tmp/searchqa-apk`
     `gh release upload latest /data/data/com.termux/files/usr/tmp/searchqa-apk/app-debug.apk --clobber -R BlidaServices/searchqa`
6. **The notification is sent by CI to ntfy** (see below) once the APK is on the release; don't send a duplicate Termux notification unless the user asks. The link is always:
   `https://github.com/BlidaServices/searchqa/releases/download/latest/app-debug.apk`

## Notifications (ntfy.sh)

- `.github/workflows/build.yml` posts to the ntfy topic stored in the repo secret `NTFY_TOPIC` after a successful push build (and a failure message with priority 5 when the build fails).
- Server defaults to `https://ntfy.sh`; override with the repository variable `NTFY_SERVER` if self-hosting.
- The topic is random and private-ish (public server): subscribe to `https://ntfy.sh/<NTFY_TOPIC>` in the ntfy Android app. Store it locally in `.secrets/ntfy-topic.txt` (gitignored).
- Optional local fallback: `scripts/notify.sh` (Termux:API) for on-device alerts.

## Hard rules

- **No build without a change request.** Never rebuild "just to check".
- **Never download the APK to the phone and never install it.** The notification link is for the user to download/install themselves.
- **Notifications only** via `scripts/notify.sh` (Termux:API; high priority + sound + heads-up). Don't pollute with extra notifications.
- Don't touch the database, pipeline scripts, or unrelated files: this repo is the Android app only.
- Keep `AGENTS.md` and `.github/workflows/build.yml` in sync with any workflow change.

## Build & signing facts (this repo)

- Workflow: `.github/workflows/build.yml` — JDK 17, `./gradlew :app:assembleDebug`, uploads `app-debug.apk`, publishes release `latest` on push, then notifies ntfy.
- Stable signing: CI uses a fixed debug keystore from repo secrets (`DEBUG_KEYSTORE_B64`, `DEBUG_KEYSTORE_PASSWORD`, `DEBUG_KEY_ALIAS`, `DEBUG_KEY_PASSWORD`), decoded to `$RUNNER_TEMP/searchqa-debug.keystore` and passed as `DEBUG_KEYSTORE` env var (read in `app/build.gradle.kts`, `signingConfigs.debugFixed`). This keeps the signature stable so builds can update each other. Secret material lives in `.secrets/` locally and is gitignored — never commit or print it.
- `local.properties` holds `sdk.dir` and optional release signing keys — never commit/echo.
- `gradle/cachedVersions.json` pins dependency versions via `eachDependency`; edit it, not only `libs.versions.toml`. `repositoriesMode = FAIL_ON_PROJECT_REPOS`. `gradle.properties` disables daemon/parallel/caching.
- Release APK bundles `app/libs/sqlite-jdbc-3.41.2.2.jar` + `jniLibs/<abi>/libsqlitejdbc.so`.
- `applicationId = com.mshmsdin.captionsearch`, `minSdk 26`, `targetSdk 36`.

## Scripts

- `scripts/notify.sh "<title>" "<content>" [url]` — Android notification (sound + heads-up + download button).
- `scripts/watch_build.sh [repo]` — wait for the run of the current commit, then notify with the direct link (no download/install).
- `scripts/build_and_notify.sh [repo] [branch]` — explicitly trigger a build (only when the user asks), wait, notify.

## Background reference (DB / pipeline — not part of this repo)

The original repo also carries the captions database (`database/youtube_captions.db`, SQLite + FTS5) and the scraping pipeline. It is not present here; don't fetch or rebuild it. The app imports a `captions.db` on-device (see `CaptionRepository.kt`, `DB_NAME`).

**Mounted copy on this phone** (for reference only — do not modify or commit):
- `/storage/emulated/0/Download/database/captions.db`  (2.3 GB, seen at `~/storage/downloads/database/captions.db`)
- `/storage/emulated/0/Download/database/youtube_captions.db` (1.8 GB)
