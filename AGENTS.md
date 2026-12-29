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

## Notifications (Termux:API)

- **After every agent reply**, send a notification via Termux:API (not ntfy.sh) summarizing the outcome (success / error / failure) and key details. Do this even on errors/failures.
  Example: `bash scripts/notify.sh "OpenCode" "<status>: <short summary>" [url]`
- `.github/workflows/build.yml` still posts to the ntfy topic stored in the repo secret `NTFY_TOPIC` after a successful push build (and a failure message with priority 5 when the build fails), unless changed.
- Local on-device notifications use `scripts/notify.sh` (Termux:API, requires Termux:API app).

## Hard rules

- **No build without a change request.** Never rebuild "just to check".
- **Never download the APK to the phone and never install it.** The notification link is for the user to download/install themselves.
- **Agent reply notifications**: always send ntfy.sh/termux-openkey after every reply (success/error/failure). CI build notifications use NTFY_TOPIC as configured above; local on-device fallback is `scripts/notify.sh` (Termux:API).
- Don't touch the database, pipeline scripts, or unrelated files: this repo is the Android app only.
- **Never create `.bak`/backup copies of the DB or large files.** Work on the single target DB/file only; never create `*.bak_*` or duplicate copies.
- Keep `AGENTS.md` and `.github/workflows/build.yml` in sync with any workflow change.
- **Colab:** يمكن استخدام `colab` CLI (بما فيه `exec`) عند الحاجة، مع مراعاة أن تشغيل Colab قد يستهلك موارد/وقت.
- **لا تستخدم البروكسي على الهاتف أبدًا (ولا تشغّل `duckapi` محليًا مع `--proxy`).** استخدم البروكسي فقط داخل `duckapi` على Codespace/بيئة بعيدة عند الحاجة. لا تحفظ بيانات اعتماد البروكسي في git ولا تطبعها/تسجّلها؛ إن لزم ملف مؤقت فاجعله خارج المستودع وبصلاحية مقيدة واحذفه بعد الاستخدام.

## DuckAI on Colab (tunnel for app)

- ملفات جاهزة محليًا: `/storage/emulated/0/Download/duckai_colab_tunnel.py` و `/storage/emulated/0/Download/duckai_colab_tunnel.ipynb` (لا تحفظ أسرار البروكسي داخل git).
- يمكن التشغيل من Colab UI أو عبر `colab` CLI (بما فيه `exec` عند الحاجة).
- رابط التطبيق يكون `https://<trycloudflare>.trycloudflare.com/v1` (يتغير عند إعادة التشغيل).
- أوامر متابعة مفيدة داخل Termux:
  - `colab status --session duckai`
  - `colab log --session duckai --lines 40`
  - `colab url --session duckai`
  - `colab ls --session duckai /content/duck_logs`
  - `colab download --session duckai /content/cf.log $TMPDIR/cf_colab.log && tail -n 30 $TMPDIR/cf_colab.log`
  - `colab download --session duckai /content/duck_logs/duck_8081.log $TMPDIR/duck_8081.log && tail -n 30 $TMPDIR/duck_8081.log`
- إذا انقطع اتصال CLI قد يبقى tunnel شغال داخل VM؛ تحقق بـ curl على رابط `/v1/models`.

## DuckAI on GitHub Codespace (tunnel)

- Codespace يستخدم لتشغيل `duckapi` + `cloudflared` وإعطاء رابط `/v1` مؤقت.
- الرابط يتغير عند إعادة تشغيل tunnel. تحقق بالحالة: `curl -s -m 15 "<URL>/__status"`.
- **مهلة الخمول (idle timeout):** الافتراضي غالبًا 30 دقيقة. عند توقف الـCodespace تُفقد العمليات ويجب إعادة التشغيل من الصفر.
- **تغيير المهلة (الطريقة الصحيحة):**
  - من إعدادات GitHub (للمستقبل): https://github.com/settings/codespaces -> غيّر **Default idle timeout** (5 إلى 240 دقيقة).
  - عند إنشاء Codespace جديد (مضمون): `gh codespace create --repo OWNER/REPO --idle-timeout 180m`
  - ملاحظة: `PATCH /user/codespaces/{name}` لا يغيّر `idle_timeout_minutes` (الحقل قراءة فقط فعليًا هناك)، و`gh codespace edit` لا يدعم المهلة. لذلك لا يمكن تعديل مهلة Codespace قائم بهذه الطريقة.
- **إبقاء Codespace نشطًا مؤقتًا (بدون cron):** شغّل ping دوري أثناء الجلسة فقط:
  ```bash
  while true; do gh codespace ssh -c <codespace_name> -- echo ping >/dev/null 2>&1; sleep 300; done
  ```
  أوقفه عند الانتهاء؛ إبقاءه يعمل يستهلك ساعات Codespaces.
- **إعادة تشغيل سريعة للرابط:** إذا كان Codespace شغالًا والـbackends سليمة، أعد تشغيل `cloudflared` فقط للحصول على رابط جديد بسرعة. إذا توقف Codespace/الـproxy، أعد التشغيل الكامل (أبطأ لأنه يعيد فحص backends/proxies).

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

## Tools (Kagi)

Kagi is a subscription-based search engine with AI-enhanced results and built-in privacy. From Termux, you can use the `kagi` CLI tool to:

- **Search the web**: `kagi "<query>"` — returns summarized, ad-free results
- **AI reasoning**: `kagi-ai "<prompt>"` — for complex reasoning, coding, analysis
- **Quick answers**: `kagi-quick "<query>"` — fast answers without full web search
- **Monitoring**: `kagi-monitoring` — for watching changes over time
- **Account config**: `kagi-account-config` — manage preferences, lenses, redirects

### Common CLI commands (from /data/data/com.termux/files/home/.local/bin or PATH):

| Command | Purpose |
|---|---|
| `kagi "<query>"` | Search web with AI summarization |
| `kagi-quick "<query>"` | Fast answer (limited depth) |
| `kagi-ai "<prompt>"` | AI reasoning (uses allowance) |
| `kagi skills list` | List available skills |
| `kagi skills get kagi-usage` | Show usage guide |
| `kagi keys list` | List stored API keys (if configured) |

### Files storing keys (if configured):

- `~/api_keys/youtube_keys.txt` — YouTube Data API keys
- `~/api_keys/gemini_keys.txt` — Gemini API keys
- `~/api_keys/all_api_keys_organized.txt` — Combined keys

**Note**: Kagi requires an account and subscription. Results are ad-free and prioritize quality sources. In this project, Kagi was used to research YouTube Data API v3 endpoints for channel identification and subtitle organization (see Kagi search results in conversation history).

## Background reference (DB / pipeline — not part of this repo)

The original repo also carries the captions database (`database/youtube_captions.db`, SQLite + FTS5) and the scraping pipeline. It is not present here; don't fetch or rebuild it. The app imports a `captions.db` on-device (see `CaptionRepository.kt`, `DB_NAME`).

**Mounted copy on this phone** (for reference only — do not modify or commit):
- `/storage/emulated/0/Download/database/captions.db`  (2.3 GB, seen at `~/storage/downloads/database/captions.db`)
- `/storage/emulated/0/Download/database/youtube_captions.db` (1.8 GB)

**Mounted srt/vtt folder on this phone** (for reference only — do not modify or commit):
- `/storage/emulated/0/Download/srt` — contains `.srt`/`.vtt` files (unpacked from `srt.tar`).
- Channel folders under `/storage/emulated/0/Download/srt/srt/` (renamed by channel):
  - `محمد بن شمس الدين` (`UCNQR1yu8BLrSihTabql3rVQ`, القناة الأولى)
    - `live` — `/storage/emulated/0/Download/srt/srt/محمد بن شمس الدين/live`
    - `shorts` — `/storage/emulated/0/Download/srt/srt/محمد بن شمس الدين/shorts`
    - `long` — `/storage/emulated/0/Download/srt/srt/محمد بن شمس الدين/long`
  - `الردود العلمية لمحمد بن شمس الدين` (`UCiu_Wwm_NCows_g4TEPA8Dg`, القناة الثانية)
  - `كشف التلبيس - محمد بن شمس الدين` (`UCkhd6kml-kPqu-chWubSsBA`, القناة الثالثة)
  - `بثوث محمد بن شمس الدين` (`UCn1khdngXHHFuZWcLY9pzCQ`, القناة الرابعة)

## Gemini keys status (checked 2026-12-03)

- **Total:** 221 | **✅ OK:** 158 | **❌ DEAD:** 63 | **⚠️ QUOTA:** 0
- **Working keys file:** `/data/data/com.termux/files/home/api_keys/gemini_keys_working.txt` (158 keys)
- **Full masked check:** `/data/data/com.termux/files/usr/tmp/gemini_key_check.txt`
- Scripts should prefer `gemini_keys_working.txt` and avoid dead keys.

```text
❌ key#001 AIzaSyCW...BYbY DEAD 400 invalid
❌ key#002 AIzaSyAQ...gqHo DEAD 400 invalid
❌ key#003 AIzaSyBg...WkX4 DEAD 400 invalid
❌ key#004 AIzaSyDX...jGrQ DEAD 400 invalid
❌ key#005 AIzaSyDg...ZdH0 DEAD 400 invalid
❌ key#006 AIzaSyB0...S6fI DEAD 400 invalid
❌ key#007 AIzaSyDF...2K9w DEAD 403 Permission d
❌ key#008 AIzaSyDM...7jlU DEAD 403 Permission d
❌ key#009 AIzaSyA_...l-LY DEAD 403 Permission d
❌ key#010 AIzaSyAb...8RAo DEAD 403 Permission d
❌ key#011 AIzaSyCZ...MIXU DEAD 403 Permission d
❌ key#012 AIzaSyAb...o69M DEAD 403 Permission d
❌ key#013 AIzaSyCz...2hNA DEAD 403 Permission d
❌ key#014 AIzaSyCl...RzJo DEAD 403 Permission d
❌ key#015 AIzaSyBk...N4BU DEAD 403 Permission d
✅ key#016 AIzaSyD-...oZt4 OK 200
✅ key#017 AIzaSyDZ...5FoQ OK 200
✅ key#018 AIzaSyDz...Lg0g OK 200
✅ key#019 AIzaSyCx...T3Jk OK 200
❌ key#020 AIzaSyCQ...LXLk DEAD 403 Permission d
❌ key#021 AIzaSyD7..._Dzk DEAD 403 Permission d
❌ key#022 AIzaSyBd...kzTI DEAD 403 Permission d
❌ key#023 AIzaSyAU...0cqg DEAD 403 Permission d
❌ key#024 AIzaSyBS...usXk DEAD 403 Permission d
✅ key#025 AIzaSyBk...kWkQ OK 200
✅ key#026 AIzaSyBX...smJU OK 200
✅ key#027 AIzaSyD_...nYdw OK 200
✅ key#028 AIzaSyBK...M2JQ OK 200
✅ key#029 AIzaSyBe...8tyo OK 200
✅ key#030 AIzaSyCd...GDmk OK 200
❌ key#031 AIzaSyBF...uYvI DEAD 403 Permission d
❌ key#032 AIzaSyD8...gp9o DEAD 403 Permission d
❌ key#033 AIzaSyBo...EEHY DEAD 403 Permission d
✅ key#034 AIzaSyAM...ZiC8 OK 200
✅ key#035 AIzaSyDz...JyXs OK 200
❌ key#036 AIzaSyA8...9qEs DEAD 403 Permission d
❌ key#037 AIzaSyDA...71ZU DEAD 403 Permission d
❌ key#038 AIzaSyAD...Ueyc DEAD 403 Permission d
✅ key#039 AIzaSyAp...j8XM OK 200
✅ key#040 AIzaSyDY...YBIU OK 200
✅ key#041 AIzaSyBY...UOys OK 200
✅ key#042 AIzaSyDW...z1T8 OK 200
❌ key#043 AIzaSyD2...Pt2c DEAD 403 Permission d
❌ key#044 AIzaSyA1...wUr4 DEAD 403 Permission d
❌ key#045 AIzaSyCU...lSMA DEAD 403 Permission d
✅ key#046 AIzaSyCk...C1VU OK 200
✅ key#047 AIzaSyBq...YzIw OK 200
❌ key#048 AIzaSyCQ...U2Wc DEAD 403 Permission d
✅ key#049 AIzaSyBx...QXTE OK 200
❌ key#050 AIzaSyCL...1OHk DEAD 403 Permission d
✅ key#051 AIzaSyBd...6qME OK 200
✅ key#052 AIzaSyBb...uW-k OK 200
✅ key#053 AIzaSyBp...CyNQ OK 200
✅ key#054 AIzaSyDd...fyE8 OK 200
✅ key#055 AIzaSyBL...fQms OK 200
✅ key#056 AIzaSyBm...qdRU OK 200
✅ key#057 AIzaSyBh...I35Q OK 200
✅ key#058 AIzaSyB-...AfdQ OK 200
✅ key#059 AIzaSyAC...ztQM OK 200
✅ key#060 AIzaSyBo...SzPA OK 200
✅ key#061 AIzaSyCY...uofM OK 200
✅ key#062 AIzaSyCx...4d3M OK 200
✅ key#063 AIzaSyBF...tzSo OK 200
✅ key#064 AIzaSyAK...I8jU OK 200
✅ key#065 AIzaSyB1...-9ZQ OK 200
✅ key#066 AIzaSyDm...X-fg OK 200
✅ key#067 AIzaSyB-...qBZs OK 200
✅ key#068 AIzaSyDq...76a0 OK 200
❌ key#069 AIzaSyAo...6j2I DEAD 403 Permission d
✅ key#070 AIzaSyBX...ZcK0 OK 200
❌ key#071 AIzaSyA4...CugY DEAD 403 Permission d
❌ key#072 AIzaSyDZ...fMdA DEAD 403 Permission d
✅ key#073 AIzaSyAo...kfqQ OK 200
✅ key#074 AIzaSyBk...oq-k OK 200
✅ key#075 AIzaSyBf...DAUo OK 200
✅ key#076 AIzaSyBC...jcns OK 200
✅ key#077 AIzaSyCF...vTfA OK 200
✅ key#078 AIzaSyBR...NoWY OK 200
✅ key#079 AIzaSyCS...pwoQ OK 200
❌ key#080 AIzaSyDM...5X0A DEAD 403 Permission d
❌ key#081 AIzaSyBJ...qJfU DEAD 403 Permission d
✅ key#082 AIzaSyCN...hE2U OK 200
❌ key#083 AIzaSyBc...GBvg DEAD 403 Permission d
✅ key#084 AIzaSyB7...wiJc OK 200
❌ key#085 AIzaSyDr...viMw DEAD 403 Permission d
❌ key#086 AIzaSyAK...wYho DEAD 403 Permission d
❌ key#087 AIzaSyBc...ynNY DEAD 403 Permission d
❌ key#088 AIzaSyBP...ux_c DEAD 403 Permission d
✅ key#089 AIzaSyB3...vXJs OK 200
✅ key#090 AIzaSyBd..._VnM OK 200
✅ key#091 AIzaSyBb...XpOk OK 200
✅ key#092 AIzaSyBX...jTQM OK 200
✅ key#093 AIzaSyB8...dYls OK 200
✅ key#094 AIzaSyBX...8tzk OK 200
✅ key#095 AIzaSyBY...H588 OK 200
✅ key#096 AIzaSyDN...Yi70 OK 200
✅ key#097 AIzaSyDg...90xE OK 200
✅ key#098 AIzaSyCT...P9bQ OK 200
✅ key#099 AIzaSyAZ...Gq_I OK 200
✅ key#100 AIzaSyA-...nfdU OK 200
✅ key#101 AIzaSyCU...UqLk OK 200
✅ key#102 AIzaSyA_...h2kQ OK 200
✅ key#103 AIzaSyDA...S7EE OK 200
✅ key#104 AIzaSyAV...v8TY OK 200
✅ key#105 AIzaSyCG...8LM4 OK 200
✅ key#106 AIzaSyCq...u8tU OK 200
✅ key#107 AIzaSyAV...PYjA OK 200
✅ key#108 AIzaSyCF...H7bU OK 200
✅ key#109 AIzaSyAh...l9ug OK 200
✅ key#110 AIzaSyA_...jDtw OK 200
✅ key#111 AIzaSyA8...BYdA OK 200
✅ key#112 AIzaSyDv...j5eI OK 200
✅ key#113 AIzaSyAK...TCl8 OK 200
✅ key#114 AIzaSyAe...SIAI OK 200
❌ key#115 AIzaSyB2...rFRk DEAD 403 Permission d
❌ key#116 AIzaSyBo...4WgI DEAD 403 Permission d
❌ key#117 AIzaSyCn...eW6A DEAD 403 Permission d
✅ key#118 AIzaSyCa..._F_U OK 200
✅ key#119 AIzaSyCp...koP8 OK 200
✅ key#120 AIzaSyBq...rxFU OK 200
✅ key#121 AIzaSyDs...pGvU OK 200
✅ key#122 AIzaSyA5...PCm0 OK 200
✅ key#123 AIzaSyCk...SgJA OK 200
✅ key#124 AIzaSyCT...Qgmc OK 200
✅ key#125 AIzaSyAh...0bcE OK 200
✅ key#126 AIzaSyA9...8hIs OK 200
✅ key#127 AIzaSyAr...awK0 OK 200
✅ key#128 AIzaSyB_...oGVc OK 200
✅ key#129 AIzaSyBs...2T5s OK 200
✅ key#130 AIzaSyDe...WSQA OK 200
✅ key#131 AIzaSyBK...hn4w OK 200
✅ key#132 AIzaSyBI...gd5k OK 200
✅ key#133 AIzaSyCF...J3pM OK 200
✅ key#134 AIzaSyCc...HbkA OK 200
✅ key#135 AIzaSyDZ...6214 OK 200
✅ key#136 AIzaSyDN...uLjI OK 200
✅ key#137 AIzaSyAx...BZjU OK 200
✅ key#138 AIzaSyAN...IHes OK 200
✅ key#139 AIzaSyDU...bRHo OK 200
✅ key#140 AIzaSyCb...9lPM OK 200
✅ key#141 AIzaSyAw...Ir7M OK 200
❌ key#142 AIzaSyDo...orAQ DEAD 403 Permission d
❌ key#143 AIzaSyAl...FPHE DEAD 403 Permission d
✅ key#144 AIzaSyDU...ELvw OK 200
❌ key#145 AIzaSyB1...v-B8 DEAD 403 Permission d
❌ key#146 AIzaSyCT...96rA DEAD 403 Permission d
❌ key#147 AIzaSyCH...Z-HQ DEAD 403 Permission d
❌ key#148 AIzaSyBw...hEO0 DEAD 403 Permission d
✅ key#149 AIzaSyAN...UI_0 OK 200
❌ key#150 AIzaSyAl...-J1Y DEAD 403 Permission d
❌ key#151 AIzaSyDO...RVf0 DEAD 403 Permission d
❌ key#152 AIzaSyDd...eHHY DEAD 403 Permission d
❌ key#153 AIzaSyBh...ByqA DEAD 403 Permission d
❌ key#154 AIzaSyAv...DewY DEAD 403 Permission d
❌ key#155 AIzaSyAQ...DYqA DEAD 403 Permission d
❌ key#156 AIzaSyAK...BMe8 DEAD 403 Permission d
❌ key#157 AIzaSyDa...4oVo DEAD 403 Permission d
❌ key#158 AIzaSyA6...n9qI DEAD 403 Permission d
✅ key#159 AIzaSyC9...C1sY OK 200
✅ key#160 AIzaSyAI...sDz4 OK 200
✅ key#161 AIzaSyD1...1gNw OK 200
✅ key#162 AIzaSyA4...UAb0 OK 200
✅ key#163 AIzaSyC0...9jMU OK 200
✅ key#164 AIzaSyAO...Sqfs OK 200
✅ key#165 AIzaSyCq...V9LU OK 200
✅ key#166 AIzaSyA-...kq7s OK 200
✅ key#167 AIzaSyAP...qAZE OK 200
✅ key#168 AIzaSyCr...5CP0 OK 200
✅ key#169 AIzaSyDx...bqXM OK 200
✅ key#170 AIzaSyCL...hCjE OK 200
✅ key#171 AIzaSyBf...qSTU OK 200
✅ key#172 AIzaSyD9...Een4 OK 200
✅ key#173 AIzaSyB0...B0rU OK 200
✅ key#174 AIzaSyCv...Ch1w OK 200
✅ key#175 AIzaSyDT...30Mo OK 200
✅ key#176 AIzaSyAg...MFc8 OK 200
✅ key#177 AIzaSyBa...DFxE OK 200
✅ key#178 AIzaSyAi...3JrE OK 200
✅ key#179 AIzaSyBu...RhaU OK 200
✅ key#180 AIzaSyCt...4VOc OK 200
✅ key#181 AIzaSyCO...psDU OK 200
✅ key#182 AIzaSyB_...ka04 OK 200
✅ key#183 AIzaSyDX...wrPE OK 200
✅ key#184 AIzaSyCx...bto8 OK 200
✅ key#185 AIzaSyB3...1hGQ OK 200
✅ key#186 AIzaSyDL...wTVQ OK 200
✅ key#187 AIzaSyAf...GKpk OK 200
✅ key#188 AIzaSyBB...z_8Y OK 200
✅ key#189 AIzaSyD_...v3nw OK 200
✅ key#190 AIzaSyBG...zpOw OK 200
✅ key#191 AIzaSyDN...kqWw OK 200
✅ key#192 AIzaSyDe...iQvk OK 200
✅ key#193 AIzaSyAQ...ZQg0 OK 200
✅ key#194 AIzaSyBh...ppVo OK 200
✅ key#195 AIzaSyDz...kmmc OK 200
✅ key#196 AIzaSyCE...UsEQ OK 200
✅ key#197 AIzaSyDD...FaAs OK 200
✅ key#198 AIzaSyCH...RdwQ OK 200
✅ key#199 AIzaSyC8...ZAiU OK 200
✅ key#200 AIzaSyD-...-eig OK 200
✅ key#201 AIzaSyAt...7CHY OK 200
✅ key#202 AIzaSyAw...HcW4 OK 200
✅ key#203 AIzaSyCX...hAdY OK 200
✅ key#204 AIzaSyBJ...Skt8 OK 200
✅ key#205 AIzaSyA3...GHMg OK 200
✅ key#206 AIzaSyCT...HQR4 OK 200
✅ key#207 AIzaSyBx...uaYs OK 200
✅ key#208 AIzaSyCB...Y8IE OK 200
✅ key#209 AIzaSyBq...XYeA OK 200
❌ key#210 AIzaSyAm...ByN8 DEAD 403 Permission d
❌ key#211 AIzaSyCC...j2Q4 DEAD 403 Permission d
❌ key#212 AIzaSyDZ...6JQY DEAD 403 Permission d
✅ key#213 AIzaSyCP...tujk OK 200
✅ key#214 AIzaSyBH...cNJw OK 200
✅ key#215 AIzaSyBg...ob70 OK 200
❌ key#216 AIzaSyDW...MR8g DEAD 403 Permission d
✅ key#217 AIzaSyBS...2JhU OK 200
✅ key#218 AIzaSyDA...-Umg OK 200
✅ key#219 AIzaSyAM...w8U8 OK 200
✅ key#220 AIzaSyBM...Hjlo OK 200
✅ key#221 AIzaSyDN...XiDs OK 200
```

## AGENTS.md — NotebookLM Operations (Termux / Android)

Scope: this repository uses the `notebooklm` CLI (`notebooklm-py`) to operate
Google NotebookLM. These rules are binding for any agent (opencode, Claude Code,
Codex, or a human contributor) acting in this repo.

Environment assumptions:
- Android + Termux, Python 3.10+, no display, no Playwright/Chromium available.
- Active profile: `default` at `~/.notebooklm/profiles/default/`.
- Auth model: durable **master token** (`master_token.json`) + minted web cookies
  (`storage_state.json`). Never browser cookie exports.
- **Default/only notebook:** `1fb9e03d-5ba2-4337-94fb-3761ddbba1d7` (title "mshmsdin"). Use this notebook only unless the user explicitly asks otherwise.
- **Notebook capacity/workflow:** use this single notebook only. It supports up to **10 files/sources at a time**. Upload at most 10 files per batch; when you need to use new files, delete the old sources from that same notebook first, then upload the newer files. Never create new notebooks.

---

### 0. Absolute rules (read before anything else)

1. **Never print, log, cat, echo, grep, git-add, or commit** the contents of
   `master_token.json`, `storage_state.json`, `*.cookies.json`, or any file
   containing `SID`, `SAPISID`, `oauth_token`, or `__Secure-1PSID`. These are
   bearer credentials; a master token is a durable full-account credential that
   survives password changes.
2. **Never ask the user to paste cookies or tokens into chat.** If new
   credentials are required, ask them to write the file to a path and give you
   only the path. Read it programmatically; never display it.
3. Only use the current profile. Do not create parallel profiles unless the user
   explicitly asks for concurrency isolation.
4. Do not install with `--break-system-packages`. Do not create a venv unless
   the user asks.
5. If auth is broken, **diagnose read-only first**, then follow the recovery
   ladder in §5. Do not improvise cookie-splicing scripts.
6. **No `crontab`, no `crond`, no `termux-wake-lock`, no background daemons.**
   The user has explicitly rejected battery-consuming schedulers. Rotation
   happens per-call and on demand (see §6).
7. Never run destructive commands (delete notebook/source/artifact, `logout`,
   `clear`, `share remove`, `ask --new`) without explicit user confirmation.

---

### 1. Installation

```bash
pip install -U "notebooklm-py[headless]"
```

- `[headless]` provides `gpsoauth`, required for master-token minting and
  layer-4 recovery. Without it, token recovery fails with
  `MissingDependencyError: ... needs gpsoauth` — which looks like rejected
  credentials but is a missing package.
- Optional, only for browser-assisted login on a machine with a browser:
  `pip install "notebooklm-py[browser,cookies]"`.
- Verify: `notebooklm --version` (record this in bug reports).

Environment variables (never persist secrets in them):

| Variable | Use |
|---|---|
| `NOTEBOOKLM_PROFILE` | profile name (default `default`) |
| `NOTEBOOKLM_HOME` | base dir override |
| `NOTEBOOKLM_LOG_LEVEL` | `DEBUG` for diagnosis |
| `NOTEBOOKLM_DEBUG_RPC=1` | show RPC IDs from responses |
| `NOTEBOOKLM_TRANSPORT=curl_cffi` | only if region/anti-abuse gate is suspected |
| `NOTEBOOKLM_AUTH_JSON` | **do not use** — inline auth has no writable store and disables master-token recovery |

---

### 2. Auth layout (what must exist)

```
~/.notebooklm/profiles/default/
├── master_token.json    # durable, mode 0600, survives password changes
└── storage_state.json   # minted web cookies, mode 0600, regenerable
```

- `master_token.json` is the source of truth. `storage_state.json` is derived
  and disposable.
- Both must be `0600`. If permissions are wider, fix before proceeding:
  `chmod 600 ~/.notebooklm/profiles/default/*.json`
- A healthy `storage_state.json` contains, at minimum: `SID`,
  `__Secure-1PSID`, `__Secure-1PSIDTS`, `APISID`, `SAPISID`, `OSID`,
  `__Secure-OSID`. `__Secure-1PSIDTS` is the rotating freshness partner of
  `__Secure-1PSID` and the usual failure point.

---

### 3. Preflight (run before every workflow)

```bash
notebooklm auth check --test --json
```

Pass criteria: `.status == "ok"` **and** `.checks.token_fetch == true`.
Then confirm real listing:

```bash
notebooklm list --json
```

- `--test` is **not read-only**: it may refresh, rotate, and persist cookies.
  That is desirable during normal work.
- Use `--passive` instead when the check must not mutate anything (pure
  diagnosis, or the user asked "is it still valid?").
- `notebooklm doctor` checks local material only, not whether Google accepts the
  session. A `warn` on `Headless Reauth` is expected and harmless on Termux
  (no reusable browser profile) as long as `Master token: present`.
- `notebooklm status` reports the selected notebook, **not** auth.

---

### 4. Operating invariants

1. Always use `--json` for discovery and mutations. Parse JSON, never scrape the
   rich tables.
2. Retain every returned full UUID: `.notebook.id` from `create`,
   `.source.id` from `source add`, `.task_id` from async generators.
3. Pass `-n <notebook_id>` on every notebook-scoped command. Do not rely on
   stateful `notebooklm use` in automation.
4. After `source add`, run `source wait` for each source and require
   `status == "ready"` before chat or generation. The add envelope carries no
   status.
5. After an async generator, wait with `artifact wait <id> -n <nb>`, then
   download that exact ID with `-a <artifact_id>`. Never pick "the latest
   artifact".
6. For long or awkward prompts use `--prompt-file PATH`. Upload documents with
   `source add`, not `--prompt-file`.
7. Discover the installed surface with help, not memory:
   `notebooklm --help`, `notebooklm source --help`, `notebooklm generate --help`.

#### Command map

| Goal | Command |
|---|---|
| Auth preflight | `notebooklm auth check --test --json` |
| Read-only auth check | `notebooklm auth check --test --passive --json` |
| Keepalive / repair | `notebooklm auth refresh --verify` |
| List notebooks | `notebooklm list --json` |
| Create notebook | `notebooklm create "Title" --json` |
| Add source | `notebooklm source add <url\|path\|-> -n <nb> --json` |
| Wait for source | `notebooklm source wait <src> -n <nb> --timeout 600` |
| Chat | `notebooklm ask "question" -n <nb> --json` |
| Research | `notebooklm source add-research "query" -n <nb> --mode fast --json` |
| List artifacts | `notebooklm artifact list -n <nb> --json` |
| Wait artifact | `notebooklm artifact wait <id> -n <nb> --timeout 1200` |
| Generate | `notebooklm generate <type> ... -n <nb> --json` |
| Download | `notebooklm download <type> <path> -a <id> -n <nb>` |
| Usage / quota | `notebooklm usage --json` |

#### Canonical workflow

```bash
notebooklm create "Research: <topic>" --json                 # capture .notebook.id
notebooklm source add <input> -n <nb> --json                 # capture .source.id
notebooklm source wait <src> -n <nb> --timeout 600           # require ready
notebooklm ask "Summarize the key arguments" -n <nb> --json
```

Generation adds: `generate <type> --json` → `artifact wait` → `download -a <id>`.
Mind-map is the exception: it returns a finished result; do not `artifact wait`.

---

### 5. Failure recovery ladder

Google rotates `__Secure-1PSIDTS` on its own cadence; the on-disk `expires` field
is **not** a reliable predictor of server-side validity.
Recovery is layered, cheapest first:

| Layer | Mechanism | Action on Termux |
|---|---|---|
| 1 | per-call `RotateCookies` poke (default ON) | automatic, nothing to do |
| 2 | periodic background poke | only for long-lived Python clients |
| 3 | headless browser re-auth | **unavailable** (no browser) — skip |
| 4 | master-token re-mint | **primary recovery** |
| 5 | `NOTEBOOKLM_REFRESH_CMD` | external script hook |
| 6 | manual re-login | last resort, needs `oauth_token` |

#### Decision procedure

**Step 1 — read-only diagnosis (no mutation):**

```bash
notebooklm auth check --test --passive --json
notebooklm doctor
```

**Step 2 — attempt layer 4 recovery:**

```bash
notebooklm auth refresh --verify
```

This mints cookies from the sibling `master_token.json`, then verifies them with
a passive token fetch and exits non-zero if they still fail.
Note: `notebooklm auth refresh` exit 0 means "no error raised", **not** "rotation
occurred" — the POST is best-effort and may be skipped by the 60 s guard.
Require `--verify` for a trustworthy signal.

**Step 3 — if `--verify` fails, branch on the error:**

| Error signal | Meaning | Fix |
|---|---|---|
| `Missing required cookies: __Secure-1PSIDTS` | session fully expired | `notebooklm auth refresh --verify`; then Step 4 |
| redirect to `accounts.google.com` in final URL | cookies dead | same |
| `needs gpsoauth` / `MissingDependencyError` | `[headless]` extra missing | `pip install -U "notebooklm-py[headless]"` then retry Step 2 |
| `MasterTokenError: ... re-bootstrap` | master token rejected or revoked | Step 4 (user action required) |
| `CookieMismatch` page | cookie `domain` fields flattened | re-mint via Step 2; never hand-edit domains |
| `location=unsupported` / marketing redirect | region / anti-abuse gate | check network; try residential connection; `NOTEBOOKLM_TRANSPORT=curl_cffi` |
| `CSRF token not found` | transient or page drift | retry once; auto-refresh usually handles it |
| `RateLimitError` / `RPCError R7cb6c` | quota | wait 5–10 min, reduce frequency, `--retry 3` |
| exit 2 | unexpected/malformed storage | re-mint from master token |

**Step 4 — requires the user. Stop and report.**

If the master token itself is dead (revoked, or account sessions were cleared),
no agent-side fix exists. Tell the user exactly this, in their language:

1. Open Firefox → `https://accounts.google.com/EmbeddedSetup`
2. Sign in with the dedicated account.
3. **Stop before the consent/allow screen — do not press Allow.**
4. Open Cookie-Editor → find the `oauth_token` cookie for
   `accounts.google.com` → export to a JSON file in `~/storage/downloads/`.
5. Give the agent only the file path.

The `oauth_token` is **single-use and short-lived**; it must be consumed
immediately. Then the agent runs:

```bash
notebooklm login --master-token --force \
  --account <account-email> \
  --oauth-token "$(python3 -c '
import json,sys
p=sys.argv[1]; d=json.load(open(p))
for c in (d.get("cookies") or d):
    if c.get("name")=="oauth_token":
        print(c["value"]); break
' <PATH_TO_EXPORTED_JSON>)"
```

Then delete the export file and re-run §3 preflight.

If the user prefers not to handle tokens at all, the alternative is copying a
known-good `storage_state.json` from another already-working machine over SSH
into `~/.notebooklm/profiles/default/` (mode 0600), then §3.

#### What the agent must report on failure

Always include, redacted:
- installed version (`notebooklm --version`),
- the exact command that failed,
- exit code,
- the failing check row (`token_fetch`, `__Secure-1PSIDTS`, `SID cookie`),
- the final URL from the error if present,
- which ladder layer was attempted.

Never include cookie values, token values, or the account email in logs.

---

### 6. Refresh policy (no cron, no battery drain)

Rotation is already automatic: every `fetch_tokens` performs a best-effort
`RotateCookies` POST, and a fully-expired session re-mints from the sibling
master token on cold start or mid-session.

Therefore:
- **Do not** install `cronie`, `crond`, or boot scripts.
- **Do not** add a wake-lock.
- Optional, user-approved convenience only: one silent rotation when an
  interactive shell starts, backgrounded and detached:

```bash
notebooklm -q auth refresh >/dev/null 2>&1 &
```

If the user ever asks for scheduled refresh on an always-on server (not
Termux), the documented cadence is **15–20 minutes**, never daily — a 24 h
interval crosses the server-side validity window.

---

### 7. Known-good state for this repo

- 7 notebooks on the dedicated account.
- `master_token.json` present, `storage_state.json` present, both `0600`.
- `auth check --test` → `Authentication is valid`.
- `doctor` → `Headless Reauth: warn` is expected on Termux and is not a defect.

---

### 8. Escalation summary for the agent

When anything fails, respond in this shape:

1. **What broke** — one line, plain language.
2. **Evidence** — redacted diagnostic output only.
3. **Fix** — numbered commands, in order, ready to paste.
4. **If user action is required** — state exactly which path, which screen, and
   what to send back (a file path, never a token).


---

## Duck.ai عبر duckapi (واجهة OpenAI محلية)

مرجع تشغيل خادم `duckapi` المحلي (يغلف DuckDuckGo AI Chat/duck.ai المجاني، متوافق مع OpenAI).
المستودع: https://github.com/Vauth/duckapi (بايناري Go ثابت، بدون Node/Python/متصفح).

### نظرة عامة
- Base URL: `http://127.0.0.1:8080/v1`
- المنفذ الافتراضي: `8080`
- API Key: أي نص مثل `dummy` (لا يُتحقق منه إلا مع `--api-key`)
- النموذج الافتراضي: `gpt-6-luna`
- endpoints: `/v1/models`, `/v1/chat/completions`
- لا كوكيز/حساب لـ Duck.ai؛ جلسة مجهولة تُبنى تلقائيًا.

### التثبيت (Termux arm64)
```bash
pkg install curl
cd ~
curl -L -o duckapi https://github.com/Vauth/duckapi/releases/download/v1.0.0/duckapi-linux-arm64
chmod +x duckapi
./duckapi --version   # duckapi 1.0.0
```

### التشغيل
```bash
./duckapi --no-tui
```
مفيد: `--host 0.0.0.0` (جهاز آخر)، `--api-key KEY`، `--proxy socks5://...` (حجب 429/451).

### تحقق
```bash
curl -s http://127.0.0.1:8080/v1/models | jq -r '.data[].id'
curl -s -m 90 http://127.0.0.1:8080/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"model":"gpt-6-luna","messages":[{"role":"user","content":"قل مرحبا فقط"}]}'
```

### النماذج
- مجانية (ميزانية يومية): `gpt-6-luna` (افتراضي), `gpt-5.4-mini`, `claude-haiku-5-5`, `mistral-small-2603`, `tinfoil/gpt-oss-120b`, `tinfoil/gemma4-31b`.
- مدفوعة/قد تُرفض: `gpt-6.1-terra`, `gpt-6.2-sol`, `claude-opus-5-5`, `claude-sonnet-5-5` (قد تُعيد 404).

### قواعد إلزامية
1. **المعرّفات حرفية** كما في `/v1/models` (كلود بشرطات `claude-haiku-5-5`، OpenAI بنقاط `gpt-5.4-mini`).
2. **نماذج Tinfoil تحتاج** `"reasoning_effort":"low"` صراحةً (وإلا `400 ERR_BAD_REQUEST`).
3. **لا تستخدم `role:"system"`** (يرفضه duck.ai بـ 400). ضم التعليمات داخل أول رسالة `user`.
4. **مهلة دائمًا** (`curl -m 90` على الأقل؛ أول طلب قد يأخذ 10-30s).
5. **لا تخلط نماذج/طلبات متوازية بكثرة** (جلسة مشتركة، خدمة تتابعية).
6. **`usage` تقديري** (عدد أحرف، ليس tokenizer).
7. **الظهور في `/v1/models` لا يعني السماح**؛ الرفض قد يأتي عند الطلب.

### استكشاف أخطاء سريع
- `400` → غالبًا Tinfoil بلا `reasoning_effort` أو رسالة `system`.
- `404` → نموذج محجوب/مدفوع.
- `429` → الميزانية المجانية استُهلكت (أعد تشغيل الخادم/انتظر 00:00 UTC).
- `451`/timeout → IP محجوب (`--proxy ...`).
- `Connection refused` → الخادم متوقف/منفذ مختلف.

### إدارة العملية (Termux)
```bash
pkg install tmux termux-api
termux-wake-lock
tmux new -s duck
./duckapi --no-tui
# فصل: Ctrl+B ثم D | رجوع: tmux attach -t duck
```
(أوقف تحسين البطارية لـ Termux عند الحاجة؛ `termux-wake-unlock` عند الانتهاء.)

### ربط تطبيق دردشة (OpenAI-compatible)
Base URL `http://127.0.0.1:8080/v1`، API Key `dummy`، Model `gpt-6-luna`، **اترك System Prompt فارغًا**.

### سكربت مساعد (`~/ask`)
```bash
#!/data/data/com.termux/files/usr/bin/bash
API="http://127.0.0.1:8080/v1/chat/completions"
MODEL="${2:-gpt-6-luna}"
REASON=""
case "$MODEL" in
  tinfoil/*) REASON=',"reasoning_effort":"low"' ;;
esac
curl -s -m 180 "$API" -H "Content-Type: application/json" \
  -d "{\"model\":\"$MODEL\"$REASON,\"messages\":[{\"role\":\"user\",\"content\":$(printf '%s' "$1" | jq -Rs .)}]}" \
  | jq -r '.choices[0].message.content // .error.message // "فشل الطلب"'
```

قيود: المشروع غير رسمي ويعتمد reverse-engineering لواجهة duck.ai وقد ينكسر بعد تحديث؛ الاستخدام المكثف قد يسبب حظر IP/مخالفة شروط DuckDuckGo. الميزانية اليومية تُصفّر 00:00 UTC.