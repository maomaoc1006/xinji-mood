# 心迹 Android（0.1.0）

单人自用的情绪与焦虑自助记录应用，对应 `docs/心迹-MVP-PRD.md` v0.4。仅 Android 9+（minSdk 28），无账号、无服务端、不申请 `INTERNET`。

## 本机构建环境

| 组件 | 路径 |
|---|---|
| JDK 17 | `C:\Users\Lenovo\devtools\jdk17` |
| Gradle 8.11.1 | `C:\Users\Lenovo\devtools\gradle-8.11.1` |
| Android SDK | `C:\Users\Lenovo\Android\Sdk`（platforms;android-35、build-tools;35.0.0、platform-tools） |

依赖仓库优先走阿里云镜像（见 `settings.gradle.kts`）。工程路径含中文，已在 `gradle.properties` 中设置 `android.overridePathCheck=true`。

## 构建

在 `android/Xinji` 目录下：

```bat
set JAVA_HOME=C:\Users\Lenovo\devtools\jdk17
C:\Users\Lenovo\devtools\gradle-8.11.1\bin\gradle.bat --no-daemon assembleRelease
```

产物：`app\build\outputs\apk\release\app-release.apk`（约 20 MB）。

已有英文路径副本：`C:\Users\Lenovo\devtools\xinji-0.1.0.apk`。

## 签名（重要）

- 密钥：`keystore\xinji-release.jks`，alias `xinji`，store/key 密码均为 `xinji2026`（写在 `app/build.gradle.kts` 的 `signingConfigs` 中，属自用便利，请勿公开仓库）。
- 证书 SHA-256：`2fe7c8d6…7230ea`。
- **务必备份 keystore 文件与密码**：丢失后无法对已装应用做覆盖升级，只能卸载重装（会清空本机数据）。

## 安装到手机

USB 调试连接后：

```bat
C:\Users\Lenovo\Android\Sdk\platform-tools\adb.exe devices
C:\Users\Lenovo\Android\Sdk\platform-tools\adb.exe install -r C:\Users\Lenovo\devtools\xinji-0.1.0.apk
```

或把 APK 传到手机，用文件管理器点击安装（允许该来源安装未知应用）。

## 代码结构（包 `com.xinji.mood`）

| 路径 | 内容 |
|---|---|
| `data/Entities.kt`、`XinjiDao.kt`、`AppDatabase.kt` | Room，15 张表（对应 PRD 第 7 章），数据库 `xinji.db`，明文不加密，`allowBackup=false` |
| `data/Repo.kt` | 记录、测评、报告生成（半月报自动 / 30 天手动）、服药计划与日志（含漏服结算、方案版本） |
| `data/DataTransfer.kt` | 整库导出 / 导入：`.xinji` 即 SQLite 库文件副本；导入前校验表完整性、`user_version`，失败自动回滚 |
| `domain/Content.kt`、`Rules.kt`、`Summary.kt`、`SummaryPdf.kt` | 固定文案、量表条目与分级、风险信号与五档等级、统计口径、建议规则、摘要组装与原生 PDF（`PdfDocument`） |
| `notify/Reminders.kt` 等 | `AlarmManager` 精确闹钟 + 开机重建；通知渠道「服药提醒」「记录与报告」 |
| `ui/App.kt`、`ui/AppViewModel.kt`、`ui/screens/*` | 单 Activity + Compose + Navigation；底部 5 Tab（今天 / 记录 / 自助 / 报告 / 我的）与 20 个页面 |

## 已知简化（相对 PRD v0.4）

- 记录提醒只支持每日 1 个时间（PRD 为 1–3 个）；已实现「连续 3 天未记录改为隔两天一次、连续 7 天暂停并在提醒设置页询问是否保留」（锚点为最近记录日或上次确认保留日，存于 settings.mood_reminder_ack）。
- 通知「显示药名」开关已做进提醒设置页，默认关闭；默认通知只显示「该服药啦」，不含药名与情绪内容（开启后需自行承担锁屏可见风险）。
- 担心事件仅列表展示，暂不能编辑或删除；历史报告暂不能删除。
- 摘要导出、整库导入导出、提醒到达尚未在真机上验证（需连接 Android 手机后实测）。
