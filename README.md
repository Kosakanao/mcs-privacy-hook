# MCS Privacy Hook

面向 ColorOS / OPPO `com.heytap.mcs`（MCS / OnePush）的现代 Xposed 模块，使用 **libxposed API 102**。

它只做一件事：**拦截 MCS 内置的 Nearx Track / OBUS 遥测事件，同时保留 OnePush 推送传输通道。**

> 本项目与 OPPO / ColorOS / LSPosed / Vector 官方无关，属于社区隐私工具。

---

## 为什么需要它

ColorOS 的 `com.heytap.mcs` 除了负责 OnePush 推送，还内嵌了 Nearx Track 统计 SDK。通过反编译可以确认它会记录并排队上报：

- `push_covered` / `push_show_reset` 等推送投递统计
- `launch` 等事件
- `device_id`、`client_id`、`app_package_name`
- 通知消息 ID、通道 ID、展示/点击状态等元数据

这些事件会进入：

- `stat_processor.db`（明文待补传队列）
- `track_sqlite_20123` / `track_sqlite_143701` 等 Nearx 事件库

随后通过 OBUS / Nearx Track 上传。

MCS 与核心系统共享 `android.uid.system`（uid 1000），无法像独立 uid 的遥测进程那样按 uid 封禁网络。本模块在 Java 层直接切断 MCS 的 Nearx 遥测入口，因此：

- 不依赖 hosts / DNS 屏蔽（不会被 HTTPDNS 绕过）
- 不影响 OnePush 推送连接与推送 HTTPDNS
- 不再产生新的本地遥测事件队列

---

## Hook 内容

模块入口：`io.mcsprivacy.hook.McsPrivacyModule`，继承 `io.github.libxposed.api.XposedModule`。

在 `com.heytap.mcs` 进程中安装以下 hook：

| 类 | 方法 | 处理 |
|---|---|---|
| `com.oplus.nearx.track.TrackApi` | `X(Application, c)` | no-op，阻止 Nearx Track SDK 初始化 |
| `com.oplus.nearx.track.TrackApi` | `e0(String, String, JSONObject, d)` | no-op，丢弃带属性事件 |
| `com.oplus.nearx.track.TrackApi` | `a0(String, String, d)` | no-op，丢弃无属性事件 |
| `com.heytap.mcs.biz.statistics.agent.OBusTrackApiService` | `trackInsert(...)` / `flush(...)` / `initStaticEngine(...)` | no-op |
| `com.heytap.mcs.biz.statistics.agent.OBusTrackProxyApiService` | `trackInsert(...)` / `flush(...)` | no-op |

### 成功标记（marker）

只有上述 hook **全部安装成功** 后，模块才会写入：

```text
/data/user_de/0/com.heytap.mcs/.mcs_privacy_hook
```

内容格式：

```text
OK <boot_id> <timestamp_ms>
```

用途：

- 证明当前开机周期内 hook 确实在 MCS 进程中生效
- 可供配套的 KernelSU 隐私模块读取：若 marker 缺失或 `boot_id` 过期，说明模块未生效，可自动启用网络层兜底规则

marker 只包含内核 boot id 和时间戳，不包含任何设备标识或用户数据。

---

## 环境要求

- Android 8.1+（API level 26+）
- 支持 **libxposed API 102** 的框架，例如：
  - Vector（JingMatrix，`zygisk_vector`）
  - 兼容 libxposed API 102 的 LSPosed 版本
- 现代模块不需要传统 Xposed 元数据，使用：
  - `META-INF/xposed/java_init.list`
  - `META-INF/xposed/module.prop`
  - `META-INF/xposed/scope.list`

测试环境：

- OPPO PMA110 / ColorOS 16 / Android 16
- MCS `5.33.2`
- Vector `2.2`（API 102）+ Zygisk Next

其他 ColorOS 版本、MCS 版本可能因类名或方法签名变化而失效；失败时模块会安全跳过并记录错误日志，不会写入 marker。

---

## 安装

1. 构建或下载已签名的 APK
2. 安装 APK：

   ```sh
   adb install --no-incremental app-debug.apk
   ```

3. 在 Vector / LSPosed 管理器中：
   - 启用模块 `MCS Privacy Hook`（包名 `io.mcsprivacy.hook`）
   - 将作用域设为 `com.heytap.mcs`
4. 重启设备，或强制停止 MCS 使其重新启动：

   ```sh
   su -c 'am force-stop com.heytap.mcs'
   ```

5. 验证：
   - Xposed 框架日志出现 `Loaded module io.mcsprivacy.hook successfully`
   - `/data/user_de/0/com.heytap.mcs/.mcs_privacy_hook` 存在，且内容里的 `boot_id` 与当前 `cat /proc/sys/kernel/random/boot_id` 一致
   - `stat_processor.db`、`track_sqlite_*` 不再增长（旧文件可在停掉 MCS 后清理）
   - OnePush 推送连接保持正常

> 注意：部分框架对“用户安装模块”的包扫描需要重新安装为普通 APK（不要使用 `adb install` 的 incremental 安装），否则框架可能找不到模块 APK。

---

## 构建

要求：

- JDK 17+
- Android SDK Platform 36
- Android Build-Tools 36.0.0

```sh
./gradlew :app:assembleDebug
```

产物：

```text
app/build/outputs/apk/debug/app-debug.apk
```

Release 未内置签名配置，自行签名即可：

```sh
./gradlew :app:assembleRelease
```

核心依赖：

```kotlin
dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
}
```

`libxposed/api` 只作为 `compileOnly` 参与编译，不会打包进 APK；运行时由 Vector / LSPosed 框架提供 API 实现。

---

## 项目结构

```text
mcs-privacy-hook/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/io/mcsprivacy/hook/McsPrivacyModule.java
│       ├── res/values/strings.xml
│       └── resources/META-INF/xposed/
│           ├── java_init.list
│           ├── module.prop
│           └── scope.list
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

---

## 已知限制

- 只处理 MCS 内的 Nearx Track / OBUS 遥测；不处理 DRS、DCS、HTMS 等其他 ColorOS 遥测组件（这些需要独立模块处理）
- MCS 更新可能修改混淆后的类名或方法签名；升级后需检查日志和 marker
- 本模块不提供网络防火墙；若 hook 失效，配套的 KernelSU 模块可通过 marker 判断并启用兜底规则（详见配套模块文档）
- 不影响 OnePush 推送传输本身，但无法保证某些依赖 MCS 统计的服务端功能
- 请在理解风险的前提下使用，作者不对系统稳定性或数据丢失负责

---

## License

Apache License 2.0，见 [LICENSE](LICENSE)。

## Credits

- [libxposed/api](https://github.com/libxposed/api) — modern Xposed module API
- [JingMatrix/Vector](https://github.com/JingMatrix/Vector) — libxposed-compatible framework
- [LSPosed](https://github.com/LSPosed/LSPosed) — Xposed ecosystem and documentation
