# Wristhyme Android Development

This is the shared development source for the phone and watch changes requested
on 2026-09-30. Historical folders remain unchanged.

## Baselines

- Phone: `desktop-baseline221/android`, phone 2.2.1 including hot charts.
- Watch: `watch220-light/candidate/app/src/watch`, with the published watch 2.2.1
  hot-chart changes reconciled from its official source archive before release.
- Shared AppModel: the watch 2.2.0 generation/cancellation and IO-save baseline.
- Application IDs and schema-1 playlists remain unchanged.
- Current release candidate: both variants 2.2.2 / versionCode 222. Publication
  requires the original production certificate and an explicit verified receipt.

## Changes

- Ordered, list loop, single repeat, and shuffle playback use Media3 settings.
  The service restores the saved mode. Search, playlists, recent tracks and local
  tracks start a complete visible-list queue, with the selected starting song.
- Queue actions include move, remove, and confirmed clear without deleting music.
- Playlists support create, rename, duplicate, move songs, sort, reverse, clear,
  delete, import/export, and saving loaded public playlist tracks. Saving does not
  fetch unloaded pages. Favorites can be toggled off as well as on.
- Playlist writes share a process-wide lock and use AtomicFile. Invalid files or
  unsupported schemas are not replaced. Existing schema-1 data remains readable.
- Client plugin selectors, probes, quality customization and confirmation dialogs
  are removed. Old plugin preferences are removed without changing music data.
- Online resolution reads `/api/sources` at resolution time. When its
  `default_plugin` is present, supported platforms use the existing stable backend
  alias `0000000000000000`. The backend chooses the actual plugin for each request.
  No configured plugin means original platform resolution. Configuration or
  resolution errors are reported, not silently replaced with another source.
- Downloads and queued tracks use the same managed resolver. Local files never
  enter this online resolution path. Source selection for searching remains.
- Lyrics retain ordinary LRC, enhanced LRC and decoded YRC/QRC support. New private
  cache, refresh/retry, bounded file import, per-song calibration and translated
  word highlights are shared by both variants. Lyrics are not invented when timing
  data is absent. Watch manual scrolling resumes following after four seconds.

## Build

Use JDK 17, Gradle 8.13 and Android SDK 35. Existing Gradle plugin and library
versions are retained. Windows paths containing `#` need an ASCII drive mapping
for Gradle test class loading; `build.ps1` maps and removes a temporary drive.

```powershell
$env:JAVA_HOME = 'D:\java\java17\jdk-17.0.12'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\build.ps1
```

On a normal path, the equivalent tasks are:

```sh
gradle testPhoneDebugUnitTest testWatchDebugUnitTest assemblePhoneDebug assembleWatchDebug
```

Debug outputs are `app/build/outputs/apk/{phone,watch}/debug/`. They have the local
Android debug certificate, NOT the existing production certificate. Never
uninstall the existing production app just to try these binaries. They are not
safe production upgrades. No signing secrets are present in this project.

## Backend And Verification Boundary

This source uses the default alias contract implemented by `restore-default225`.
It does not redeploy the backend, change its selected default, or change feeds.
An administrator must set the desired enabled plugin in the existing backend.
Client source/disabled-plugin checks and backend SSRF/resource restrictions remain.
The API's consent flag is sent automatically for this managed-resolution product
policy; both apps retain an informational privacy note, not a confirmation gate.

Tests include pure queue/mode/playlist/lyrics tests and Robolectric storage/API
tests. API fixtures intercept every request and do not contact production.
No physical watch/phone, full-track audio, upgrade installation, or emulator
visual verification is claimed. Debug builds are not formal signed releases.
