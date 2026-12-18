# MCS Privacy Hook

A modern Xposed module (libxposed API 102) for ColorOS / OPPO `com.heytap.mcs`.

It blocks MCS's embedded Nearx Track / OBUS telemetry while leaving the OnePush push transport intact.

> Community privacy project. Not affiliated with OPPO, ColorOS, LSPosed, or Vector.

## What it does

Hooks installed in the `com.heytap.mcs` process:

| Class | Method | Effect |
|---|---|---|
| `com.oplus.nearx.track.TrackApi` | `X(Application, c)` | no-op: prevent Nearx Track SDK initialization |
| `com.oplus.nearx.track.TrackApi` | `e0(...)`, `a0(...)` | no-op: drop telemetry events |
| `com.heytap.mcs.biz.statistics.agent.OBusTrackApiService` | `trackInsert`, `flush`, `initStaticEngine` | no-op |
| `com.heytap.mcs.biz.statistics.agent.OBusTrackProxyApiService` | `trackInsert`, `flush` | no-op |

After **all** hooks are installed successfully, the module writes a boot-scoped marker:

```text
/data/user_de/0/com.heytap.mcs/.mcs_privacy_hook
```

Format: `OK <boot_id> <timestamp_ms>`. A companion KernelSU module can read it to enable a network-level fallback if the hook stops working.

## Requirements

- Android 8.1+ (API 26+)
- A framework supporting **libxposed API 102** (tested with Vector 2.2 + Zygisk Next)
- Scope: `com.heytap.mcs`
- Tested with ColorOS 16 / Android 16 / MCS 5.33.2

## Build

Requires JDK 17+, Android SDK Platform 36 and Build-Tools 36.0.0.

```sh
./gradlew :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

Release builds are unsigned by default; sign with your own keystore.

## Install

1. Install the APK (`adb install --no-incremental app-debug.apk`, or use a file manager).
2. Enable **MCS Privacy Hook** in Vector / LSPosed and set its scope to `com.heytap.mcs`.
3. Reboot, or force-stop `com.heytap.mcs` so it restarts with the module injected.
4. Verify:
   - Framework log: `Loaded module io.mcsprivacy.hook successfully`
   - Marker file exists and its boot_id matches `/proc/sys/kernel/random/boot_id`
   - `stat_processor.db` / `track_sqlite_*` no longer grow
   - OnePush connections remain established

## Limitations

- Targets MCS 5.33.2 class/method names; future MCS updates may change them. Failure is fail-safe: no marker is written and errors are logged.
- Only covers MCS Nearx/OBUS telemetry. Other ColorOS telemetry components (DRS, DCS, HTMS, etc.) require separate modules.
- Does not collect or transmit any data. The marker contains only boot_id and timestamp.

## License

Apache-2.0. See [LICENSE](LICENSE).

## Credits

- [libxposed/api](https://github.com/libxposed/api)
- [Vector](https://github.com/JingMatrix/Vector)
- [LSPosed](https://github.com/LSPosed/LSPosed)
