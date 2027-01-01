# Lyriamp

Lyriamp is a native Android remote controller for [Lyrion Music Server (LMS)](https://lyrion.org/). The app sends LMS JSON-RPC commands to a server and controls its connected players; audio playback remains on those players.

> **Project status:** Lyriamp connects to LMS, browses its media library, controls selected players, and manages the active player's upcoming queue. Connected players can be grouped for synchronized playback, with named group and room-route presets stored locally per server. Journey runs preserve their route snapshot and stop across restarts. The current track stays fixed while upcoming items can be added, moved, or removed.

## Features

- Connect manually to an LMS server over HTTP or HTTPS, with optional username and password.
- Automatically save a server profile after a successful connection and reconnect to saved profiles from the Connections screen.
- List server players with their current track, select an individual player, build temporary groups by dragging rooms, and control player power.
- Save named multi-player groups per LMS server, select them for synchronized playback, and delete presets without changing live sync.
- Browse Home, artists, albums, genres, and songs in tabs with bounded infinite scrolling. Playlist browsing is temporarily hidden.
- Choose artwork-grid, compact, or comfortable layouts for artists, albums, and genres; songs and search offer compact and comfortable lists. Layout choices are remembered separately by type.
- Sort artists, albums, and songs with LMS-supported options and ascending or descending order. Sort choices are remembered separately by item type.
- Search artists, albums, and tracks across the library, and view LMS artwork when available.
- Pin tracks, albums, artists, or LMS-native random mixes on the Home screen. Random mixes are built and continued by LMS from the full server library.
- Customize appearance under Settings → Look and Feel: follow system, light, dark, or AMOLED with pure-black surfaces, and use Android's active wallpaper colors or a custom seed for contrast-aware Material palettes.
- Play a track or album now on the selected LMS player group; playback remains on the LMS players.
- Long-press a library item's Play action to add it to the queue end or play it next without replacing the current playlist.
- Add playable tracks, albums, artists, and genres from the full-screen player's Library picker.
- Review upcoming tracks, remove them, and move them up or down in the full queue. The current track cannot be edited.
- View current track title, artist, album, playback position, and duration.
- Open a full-screen Now Playing view with artwork, seek, transport, volume, shuffle, repeat, and an Up next preview. Swipe the player strip up or tap the track artwork to open it.
- Move playback from Now Playing to an individual player or saved group, or use Multiroom to add connected rooms and remove rooms from the current group (removed rooms stop playing).
- Configure a networked receiver separately and assign it to an LMS player; player, group, and journey changes select the assigned input and wake it from standby when possible. If Lyriamp switches an already-on receiver to its assigned input, it restores the prior input when leaving that assignment.
- Create per-server Journeys through individual players and saved groups, start only from an exact route destination, jump to a future stop, and toggle journey mode without losing progress. Now Playing offers named stop controls; Media3 exposes separate named journey actions where the system surface supports them.
- Remove rooms from the Players screen to separate them from group control without stopping playback or changing their queues.
- Open the current artist's albums or album's tracks from the player; unmatched or ambiguous metadata opens global Library search.
- Play, pause, stop, skip tracks, and seek when supported by the player.
- Set volume, mute, shuffle mode, and repeat mode.
- Save server profiles locally. Credentials are encrypted with Android Keystore AES-GCM.
- Restore the last server, selected player group, active tab, search, and per-tab browse locations and positions on launch when available. If a saved group is unavailable, choose connected players again.
- Switch players without leaving the current library location.
- Expose the selected LMS player through an Android Media3 media session. Media-session transport commands are forwarded to LMS; the app does not decode or render audio.

## Not Yet Implemented

- Saved queues.
- Automatic server discovery or remote/cloud access.

## Requirements

- An Android device running API 36 or later. The project compiles and targets API 37.
- An LMS server reachable from the device at its JSON-RPC endpoint, normally `http(s)://<host>:9000/jsonrpc.js`.
- For development: Android SDK platform 37, Android Build Tools 37.0.0, and JDK 25 for the Gradle daemon. Kotlin and Java source/target compatibility is Java 17.

No LMS version compatibility matrix has been published yet. A reachable LMS server must expose the JSON-RPC methods used by the app.

## Connect to LMS

1. From Connections, choose **Add server** and enter a hostname or IP address without a scheme or path. The default port is `9000`; change it if your LMS server uses another port.
2. Choose HTTP or HTTPS, enter LMS credentials if authentication is enabled, and connect. On API 37, grant local-network access when Android prompts for it. Successful connections are saved as profiles.
3. On the Players screen, select a connected room or saved group, or build a temporary group by dragging rooms into the current selection. Choose **Control** to open the library. Select a track or use an album's **Play** action to replace the current playlist and start playback. Long-press **Play** to add the item to the queue end or play it next.
4. Use the player strip for transport and seek controls. Swipe it upward or tap its track artwork to open full-screen Now Playing, including volume, shuffle, repeat, the upcoming queue, and the minimized Journey card. Expand the Journey card to activate a matching route, toggle journey mode, or move to a later stop. Use the destination control to move playback to a player or saved group, or add connected rooms to the current group. Use **+ Add** to pick more library items, **Full queue** to reorder or remove upcoming tracks, and the artist or album details to browse the library. Edit route presets under **Settings → Journeys**. Change players without losing the current library location; use **Settings → Connections** to switch servers and **Settings → Look and Feel → Display/Colors** to customize appearance.
5. Select a saved server profile to reconnect immediately. On later launches, Lyriamp restores the last session automatically when its server and player are available. The saved-session snapshot contains no credentials.

The app does not scan for servers. IPv4, hostnames, and IPv6 addresses can be entered manually.

## Onkyo Receiver Control

Open **Receivers** from Players or Settings to add a receiver by its manually entered IP address, choose its type, probe reachability, and assign it to an LMS player. Receiver types come from the registered controller drivers; Onkyo is the only available type in v1. The receiver is prepared when that player (or a group/journey containing it) is selected. A small receiver-shaped button beside the destination name in Now Playing can retry activation, including after last-session restore. Its color highlights when the receiver is on, is muted in standby, and is neutral if its power state is unknown. Lyriamp checks power state on Now Playing/destination entry and after receiver actions; it does not poll continuously.

V1 supports Onkyo eISCP on the Main zone and default TCP port `60128`; it does not discover receivers or retrieve a model-specific input list. The assignment screen offers common Onkyo input-code suggestions and still permits a custom two-character code and display name. Suggestions may not exist on a particular receiver, and labels can vary by model, so confirm the code against the receiver documentation. Enable **Network Standby** on the receiver if Lyriamp should wake it from standby.

Lyriamp never powers down a receiver that it found already on. It records receivers it successfully woke and only attempts standby for those receivers when leaving their destination, removing their assignment, clearing the active selection, or disconnecting. For a receiver already on, Lyriamp saves its selected input before switching; it restores that input when the player leaves or is unassigned. If the receiver does not report its current input, Lyriamp proceeds with the assigned input and records a sanitized diagnostic, but cannot restore an unreadable input later. Receiver-control failures are reported separately and do not undo a successful LMS player selection. Lyriamp sends remote commands only; audio continues to be rendered by LMS players.

## Network and Credential Security

- HTTPS is preferred when the LMS server supports it.
- HTTP is unencrypted. Basic authentication over HTTP does not protect the username or password in transit; only use it on a trusted network.
- The Android network security configuration currently permits cleartext traffic to support manually selected HTTP connections. The connection screen warns when HTTP is selected.
- Saved usernames and passwords are encrypted at rest using an Android Keystore AES-GCM key. Saved-server and receiver preferences are excluded from cloud backup and device transfer. The app does not automatically discover or contact LMS servers or receivers; it uses only addresses entered by the user.
- Onkyo eISCP control uses a local TCP connection to the manually configured receiver address. Use it on a trusted local network.
- Artwork is requested from the selected LMS server using its HTTP authentication header when the image is served by that same origin. Credentials are not added to artwork URLs or sent to external artwork hosts.
- On API 37, Android's local-network permission is requested before connecting. Denying it prevents local LMS connections.

## Build

The repository includes a Gradle wrapper. Android Studio can open the project and sync the Gradle build. On Windows, use the batch wrapper; on Linux/macOS, invoke the non-executable wrapper script through Bash.

```powershell
.\gradlew.bat :app:assembleDebug
```

```bash
bash ./gradlew :app:assembleDebug
```

The debug APK is written under `app/build/outputs/apk/debug/`. Release assembly is included in CI as a packaging check; release signing is not configured in this repository.
Tag-triggered releases accept stable `vMAJOR.MINOR.PATCH` tags. The tag supplies `versionName`, and a deterministic bounded mapping supplies Android's `versionCode`.

## Tests and Coverage

Local JVM tests cover LMS JSON-RPC and library paging/search/play-now mapping, browse/session restoration state, connection behavior, receiver protocol and handoff behavior, and saved-server/receiver persistence. They do not require a device or emulator.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:testReleaseUnitTest
.\gradlew.bat :app:lintDebug
.\gradlew.bat :app:koverHtmlReportDebug
.\gradlew.bat :app:koverVerifyCore :app:koverHtmlReportCore
```

```bash
bash ./gradlew :app:testDebugUnitTest :app:testReleaseUnitTest
bash ./gradlew :app:lintDebug
bash ./gradlew :app:koverHtmlReportDebug
bash ./gradlew :app:koverVerifyCore :app:koverHtmlReportCore
```

The unfiltered app report is at `app/build/reports/kover/htmlDebug/index.html`; its XML report is at `app/build/reports/kover/reportDebug.xml`. It includes Compose and platform code and remains informational. The separate core report is at `app/build/reports/kover/htmlCore/index.html`, and `:app:koverVerifyCore` enforces a 90% minimum line-coverage floor.

The core gate includes LMS data logic, persistence repositories (excluding the Android Keystore adapter), connection and library ViewModels, and library paging. Compose screens, app/navigation wiring, and platform adapters are outside this JVM coverage gate; they remain visible in the full report and need appropriate UI or platform-level checks. Aim as close to 100% as practical for behavior-bearing core code, using tests that verify outcomes and meaningful edge cases rather than merely executing lines.

The instrumented tests include an app-context smoke test, receiver creation/probe/edit and assignment-conflict flows, the Now Playing receiver action, and library layout, display-settings, and large-library paging checks. The full suite runs in GitHub Actions on an API 36 managed device. Run it locally with Gradle's managed emulator or use a connected API 36+ device:

```powershell
.\gradlew.bat :app:ciDeviceDebugAndroidTest
.\gradlew.bat :app:connectedDebugAndroidTest
```

```bash
bash ./gradlew :app:ciDeviceDebugAndroidTest
bash ./gradlew :app:connectedDebugAndroidTest
```

## Continuous Integration

`.github/workflows/android-ci.yml` runs for pull requests targeting `main`, pushes to `main`, and manual dispatch. The `Android CI / Build and test` job runs both JVM test variants, debug lint, debug and release assembly, verifies the 90% core line-coverage floor, and generates both full-app and core Kover reports. The separate `Android CI / Instrumented tests` job runs all instrumented tests on an API 36 Gradle Managed Device; JVM, coverage, and managed-device test reports are uploaded as workflow artifacts.

To make both jobs required PR gates, add `Android CI / Build and test` and `Android CI / Instrumented tests` as required status checks in the `main` branch ruleset or branch-protection settings. Repository branch protection cannot be configured from this workflow file.

## Project Layout

- `app/src/main/java/.../data/lms/` - LMS JSON-RPC, player models, and command mapping.
- `app/src/main/java/.../data/persistence/` - saved server profiles, encrypted credentials, and endpoint-scoped player-group and journey data.
- `app/src/main/java/.../data/receiver/` - brand-neutral receiver contracts, handoff coordination, and the Onkyo eISCP adapter.
- `app/src/main/java/.../feature/connection/` - connection and player-control UI/ViewModel.
- `app/src/main/java/.../feature/library/` - LMS library navigation, paged search/browsing, and connected player controls.
- `app/src/main/java/.../feature/player/` - full-screen Now Playing and queue management.
- `app/src/main/java/.../feature/journey/` - journey preset editing and Now Playing journey controls.
- `app/src/main/java/.../media/` - Media3 remote player and playback service.
- `app/src/test/` - local JVM tests.
- `app/src/androidTest/` - Android instrumented tests.

## License

See [LICENSE](LICENSE).
