# 0.6.2 验证记录

日期 2026-11-29，版本 0.6.2 / 28，基于 `a5df97f`。覆盖默认关闭的基础算式计算候选。微信表情退格另作源码排查。[设计](../DESIGN.md)、[实现方案](../technical/proposals/2026-11-29-calculation-candidates.md)

## 电脑端构建和 JVM

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/build_debug.ps1 -Offline
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug --offline --console=plain
.\gradlew.bat :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain
.\gradlew.bat :app:assembleRelease :app:lintRelease --offline --console=plain
```

- JDK 17，资源检查通过。Debug、测试 APK、未签名 Release/R8 构建及两种 Lint 任务通过。
- JVM **183 项通过**，0 失败、0 错误。新增检查覆盖字段策略、乘除优先级、正负号、括号、小数、精确分数、舍入、除零、日期和电话、科学语法、截断与深度上限。
- Debug Lint 0 问题，Release Lint 0 错误、1 条既有 `ic_launcher.xml` 未使用警告。合成编辑器宿主的 `SHOW_FORCED` 使用有平台弃用提示。
- `aapt dump badging` 和 `aapt dump permissions` 核对未签名 Release 为 `com.fanson.ime` 0.6.2 / 28，权限为 `android.permission.VIBRATE`。Debug APK SHA-256 为 `9d5c5d4075031fdf7e38b02693e347f9a473c3c8f0bcce88b56f997e6f9e92f`，未签名 Release 为 `8bc262723a9f59e0b9bd95775c0bbaaa9040164c13cf12bfb59719cb53aad927`。

## 隔离模拟器

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Port 5580
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus calculator
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580
```

- 计算专项 **8 组通过**（`INSTRUMENTATION_CODE: -1`）。默认关闭、连续输入英文、数字/电话/密码字段为零计算读取。数字键盘一次快打 `1+1` 只请求一次 `(65, 1, 0)` 窗口，点击时再请求一次并追加 `=2`。这些是合成 EditText 请求计数。
- 通过真实 IME 层级验证数字行和符号页混合输入，计算候选显示时可继续进入符号页。覆盖 `1+1aaa` 删除至 `1+1`、移动到中间后改式再回末尾、非空选区、同长度改写后拒绝旧候选、长正文末尾外部插入、循环小数追加与未知绝对位置降级。
- 最初的专项轮需要复用现有测试的输入法重新绑定流程，随后把同位置改写用例改为通过键盘建立原式，再用合成宿主静默替换字符。上述均为测试环境与 fixture 的修正，随后专项完整通过。
- 默认全套 **249 组通过**（`INSTRUMENTATION_CODE: -1`，脚本退出码 0），包括计算、四种语言和排队提交、候选、英韩预编辑、长按退格、Unicode 复杂 emoji、符号、剪贴板与备份。只使用 `emulator-5580`。

## 微信退格源码排查及真机覆盖范围

- 当前退格以 `getTextBeforeCursor(512, 0)` 获取纯文本，取 ICU 单字符簇和内置 emoji 最长后缀的较大值，调用一次 `deleteSurroundingText`。如果宿主将单个应用内表情暴露为六个普通单元，这条路径会逐个删。当前还未取得用户所遇表情在微信连接中的实际表示。
- `git diff 7774daf a5df97f -- app/src/main/java/com/fanson/ime/ime/FansonInputMethodService.kt` 核对 0.5.3 到 0.6.1 的宿主退格实现无改动。
- 用户在真机试用计算器，反馈暂未发现问题。不同真实宿主、读取延迟和缓慢逐键输入手感仍缺少系统量化。模拟器的读取次数用于核对调度。宿主未通知的同位置正文修改可能让预览短暂滞后，点选实时重核对。

日志位于本地 `.local/build-0.6.2.log`、`.local/build-0.6.2-final.log`、`.local/build-0.6.2-test.log`、`.local/build-release-0.6.2.log`、`.local/emulator-calculator-0.6.2-final.log` 和 `.local/emulator-full-0.6.2.log`。

## 真机覆盖安装

用户要求覆盖安装并自行验收计算候选。先核对已验证的未签名 APK 哈希，再核对本机正式证书与此前正式版证书一致，使用 `apksigner sign` 生成 `dist/FansonIME-0.6.2-release.apk`。`apksigner verify --print-certs` 通过，`aapt dump badging` 与 `aapt dump permissions` 确认包名 `com.fanson.ime`、版本 0.6.2 / 28 和 `android.permission.VIBRATE`。签名包为 60,961,840 字节，SHA-256 为 `7d8310e0394b6f03db5966fe17be2e97abe9cf5b25422b0fbdd6315a1579840a`，附本地校验文件。签名口令只经子进程环境传递。

首次连接时 `adb devices -l` 显示 `unauthorized`。用户再次要求安装时，ADB 已获手机授权。通过 `adb -s <指定真机> install -r dist/FansonIME-0.6.2-release.apk` 在 HUAWEI NOH-AN00（API 31）同签名覆盖安装，返回 `Success`。

核对 0.6.1 / 27 更新到 0.6.2 / 28，更新时间为 2026-11-29 22:30:38。安装前后证书、应用 UID、首次安装时间和默认输入法一致，安装后的公开 APK SHA-256 与签名归档完全一致。用户试用计算器后反馈暂未发现问题，并授权本地 Git 提交。

提交前再次运行 `python tools/verify_assets.py`，资源哈希、许可、Manifest 隐私和备份排除检查通过。0.6.2 文档的相对链接检查通过。
