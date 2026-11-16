# 0.5.3 / versionCode 25 验证记录

本版随后补充了常见英文专名候选大小写。以下至历史产物一节为补充前的修复验证；本次增量的实际检查、跳过项与**最新 APK 哈希**见文末[同版本补记](#同版本补充常见英文专名大小写)，不将历史通过结果冒充增量重测。

日期：2026-11-16。用户授权同时修复持续删除和英文首字母补全缺陷。实现已完成，166 项 JVM、13 组输入专项及后段 120 项仪器检查通过，Lint 零问题；完整回归两次中断，详见下方，不宣称一次完整通过。用户已反馈“问题确实修复了”，并授权提交本轮改动；未授权推送，代理未安装或调试真机。此前用户已在真机稳定复现 0.5.2 删除问题，该反馈属于故障证据，不是本版修复验收。

## 变更与边界

- `deleteButton()` 的连删 Runnable 在执行前、执行 `deleteKey()` 后都核对任务身份。重绘或会话清理在回调内部取消时，不再在回调尾部重新入队。原 420ms 启动、85ms 间隔、Button 点击路径和字符簇删除保持。
- 英文未知位置预测在实时位置过期检查之后，仅接受完整匹配当前词长的有效 composing 范围和末尾折叠选区，并保存 composing 起点以保持后续整词替换。已知预测、真实移动光标与选区变化仍走原逻辑。
- 不改英语/韩语主线程、中文 worker/FIFO、提交协议、词表、个人数据库和备份边界，无新增权限、依赖或第三方内容。
- 英文实际偶发故障宿主尚未确认；本次修复的是受控编辑器已证实的缺陷路径。宿主同时缺少周边位置和有效 composing 范围时，仍不能可靠恢复未知锚点；不保证已覆盖所有编辑器行为。

## 本次实际执行

1. 阅读技术入口、已知缺口、输入链路、英语维护、界面、开发验证及产品设计，并核对源码与既有测试。原始触发及对照详见 [0.5.2 排查](VALIDATION-0.5.2.md#2026-11-16-连续删除与英文首字母补全排查)。
2. `powershell -NoProfile -ExecutionPolicy Bypass -File tools/build_debug.ps1 -Offline`：首次新增仪器测试使用了 Kotlin 不支持的局部 lateinit 引用检查，编译失败（`.local/build-0.5.3.log`）；改为显式记录是否定位到服务后重跑，通过（`.local/build-0.5.3-r2.log`）。资源验证 PASS，assembleDebug、testDebugUnitTest、lintDebug、assembleDebugAndroidTest 均成功。最终 XML 汇总 **166 项 JVM，0 failures、0 errors**；Lint 文本为 `No issues found.`。有原有平台 API 弃用警告及测试显示键盘的 SHOW_FORCED 警告，无 Lint 问题。
3. `powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Sdk E:/Android/SDK`：启动原项目专用 API31 AVD、端口 5580；`adb -s emulator-5580 shell getprop sys.boot_completed` 返回 1，未删除/重建 AVD。唤醒并解除模拟器锁屏、开启硬件键盘时显示软键盘。
4. 反证：在该隔离模拟器安装旧 `dist/FansonIME-0.5.2-debug.apk` 和本轮新测试 APK，执行 `adb -s emulator-5580 shell am instrument -w -e focus input_regressions com.fanson.ime.test/com.fanson.ime.SmokeInstrumentation`。如预期在首次长按后失败：`Deletion callback survived release/cancellation`，`INSTRUMENTATION_CODE: 0`（`.local/test-0.5.3-baseline.log`）。这证明新增回归可捕获旧问题，不算修复版测试失败。
5. `powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus input_regressions`：安装本轮 0.5.3 及测试 APK，**13 组通过**，`INSTRUMENTATION_CODE: -1`（`.local/test-0.5.3-focused.log`）。
6. `powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580`：首次完整回归中断（`.local/test-0.5.3-full.log`，`INSTRUMENTATION_CODE: 0`）。新增 13 组、候选、备份完成，并执行完拼音、词频、英语新特性和标点长按检查后，原语言菜单内容用例在主线程直接 first 查找尚不可见的列表，抛出 `NoSuchElementException`。通过 javap 的 onStart lambda 映射定位；该内容用例改为 performLongClick 并等待菜单可见，独立真实 DOWN/UP 地球测试仍保留。没有因此修改应用逻辑。
7. 测试调整后再次 `tools/build_debug.ps1 -Offline` 通过（`.local/build-0.5.3-final.log`），再次完整回归中断（`.local/test-0.5.3-full-final.log`，`INSTRUMENTATION_CODE: 0`）：新增 13 组和候选检查再次完成，但 `PersonalBackupChecks.kt:184` 的系统文件选择器返回应用包名断言失败。该断言依赖系统窗口/返回时序，未改动备份实现或断言来绕过；本轮不宣称完整回归一次通过，也不宣称第二次已验证语言菜单调整。

   失败截图已用 `adb pull` 保存到 `.local/failure-0.5.3-full-backup.png` 并查看，实际显示系统桌面。结合该旧测试每 300ms 检查 documentsui 并追加全局 BACK 的实现，支持返回时序偏差的判断；未据此宣称已排除所有原因或备份回归已通过。
8. 增加可复用的 `-Focus input_tail`，显式设置原前段会留下的关闭词频/自动大写状态，保留公共准备，直接补跑第一轮语言菜单中断处及其后原有输入、面板和生命周期检查。`tools/build_debug.ps1 -Offline` 再次通过（`.local/build-0.5.3-final-r2.log`）；`tools/test_emulator.ps1 -Serial emulator-5580 -Focus input_tail` 返回仪器报告 **count=120、INSTRUMENTATION_CODE: -1**，无 failure 字段（`.local/test-0.5.3-input-tail.log`），包含菜单内容及真实地球长按、韩语、五笔/英文、复杂字符簇删除、emoji、符号、剪贴板、服务重新绑定/隐藏等检查。该次外层 PowerShell 命令退出码为 1，同时输出模拟器软件 GPU 的 `s_glBindAttribLocation` NativeCommandError 诊断；因此只记录仪器检查通过，不把外层命令写成干净成功。分组结果与完整回归结果分开记录，不相加冒充一次完整通过。
9. 最终应用 APK 哈希与首次归档相同，后续修改仅涉及测试及记录。`git diff --check` 通过（仅 Git 的 CRLF 提示）；`adb -s emulator-5580 emu kill` 正常关闭本轮启动的项目模拟器，保留原 AVD。

新增专项使用合成 EditText，字母走实际按钮 performClick，退格走系统真实 DOWN/UP/CANCEL，不依赖输入原文日志。句首大写开/关各重复 5 次长按删空后输入并等待；另查短按只删一次、非空连删和 CANCEL 停止。正常周边位置、返回 null、offset=-1 三种编辑器各重复 5 次首字母→完整 apple→回车确认，并各检查真实光标移动、全选替换为 cat。新增 JVM 3 项覆盖未知 composing 锚点、后续整词/候选长度替换、导航/选区/无效或旧范围拒绝、已知预测不被覆盖。专项纳入完整回归，使用 `InputRegressionChecks`，不再依赖被忽略的临时探针。

## 专名优化前产物（历史）

- `Copy-Item -LiteralPath app/build/outputs/apk/debug/app-debug.apk -Destination dist/FansonIME-0.5.3-debug.apk`：归档本次 Debug 包。
- `Get-FileHash dist/FansonIME-0.5.3-debug.apk -Algorithm SHA256`：`BC43C6C3DB2A8B4B57A749782A5FF936A8282EF4FD72F9A84D43A706C5495976`。
- SDK34 `aapt dump badging`：应用 ID `com.fanson.ime`，versionName 0.5.3 / versionCode 25，minSdk 31 / targetSdk 35；`aapt dump permissions`：仅 `android.permission.VIBRATE`，无网络权限。
- SDK34 `apksigner verify --print-certs` 验证通过；Debug 签名证书 SHA-256 为 `ab6097e0e833022396da5aa6d697e8b065dee781ff64ac16c586105e764d4ba2`。未改签名配置、应用身份或升级数据。
- 未构建或验证 release；不把 Debug 检查等同于 release 或用户实际宿主长时间验收。日志留在被忽略的 `.local/`，APK 留在被忽略的 `dist/`，不纳入提交。

## 同版本补充：常见英文专名大小写

用户要求在当前 0.5.3 补充 English、England 等专名大小写，并跳过不必要的重复测试。版本仍为 **0.5.3 / 25**，保留此前两处修复，用户已反馈修复生效并授权提交本轮改动；未授权推送，代理未操作真机。

实现仅在 EnglishLexicon 已命中的普通候选上应用 EnglishProperNames 的 **62 项**原创规范拼写映射，再执行原有手动全大写/首字母大写处理。输入 eng 可选择 English、England；ENG 仍为 ENGLISH、ENGLAND。完整清单与歧义边界见[英语维护](../technical/ENGLISH_INPUT.md#053-常见专名候选大小写)。不新增词表词条，不更改排名、精确优先、80 项上限、composing、空格/回车/标点原词提交或关闭拼写直输。may、march、august、turkey、polish 不纳入映射；未列专名、任意人名/品牌和派生词不自动推断。没有复制第三方数据，无新增依赖、权限或存储，原词表的来源、许可证与文件保持。

本轮实际执行：

- 设置本机 JDK17，执行 `gradlew.bat :app:testDebugUnitTest --tests com.fanson.ime.engine.EnglishInputTest --tests com.fanson.ime.engine.CompletionTest --tests com.fanson.ime.ime.EnglishEditorPositionTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain`：BUILD SUCCESSFUL，相关 **41 项 JVM**（13+22+6），0 failures / 0 errors，Lint `No issues found.`；日志 `.local/build-0.5.3-proper-names.log`。其中新增 3 项测试验证规范大小写/原排序/全大写、歧义词及普通派生词、候选选择与原词提交/关闭拼写。当前源码总计 169 项测试，不代表本轮运行了全部 169 项。
- 启动已有项目 API31 AVD `emulator-5580`，保留原数据目录；`sys.boot_completed=1`。执行 `tools/test_emulator.ps1 -Serial emulator-5580 -Focus english_proper_names`：外层命令退出 0，**5 组通过**，`INSTRUMENTATION_CODE: -1`，日志 `.local/test-0.5.3-proper-names.log`。真实按钮输入/选择验证 normal、null、offset=-1 三种编辑器的 English 与 England 整词替换，以及手动全大写、原词空格和关闭拼写。复用原 InputRegressionChecks 的合成编辑器与准备流程，专项模式只跑新增 5 组；常规完整输入专项也包含这些组。
- 核对 62 个规范词均已存在于原 english.txt，没有增加词条。按本次影响范围未重跑资源全量校验、全部 JVM、此前删除连发重复组、备份/面板/其他语言完整仪器回归；此前两次全量中断和后段补跑状态仍按原记录保留。未修改宿主编辑/线程/连删逻辑，不沿用旧结果声称本次已全量通过。
- 先将优化前 APK 备份为 `.local/FansonIME-0.5.3-before-proper-names.apk`，再以本次 `app/build/outputs/apk/debug/app-debug.apk` 更新 `dist/FansonIME-0.5.3-debug.apk`。**最新 SHA-256：`2B005C860E8F75920FC897E8A6830ADED1E62A5D1509505D34870068DDB66C76`**。SDK34 aapt 核对应用 ID/版本仍为 com.fanson.ime / 0.5.3 / 25，仅 VIBRATE 权限；apksigner verify 通过，证书 SHA-256 仍为 `ab6097e0e833022396da5aa6d697e8b065dee781ff64ac16c586105e764d4ba2`。
- `git diff --check` 通过（仅 CRLF 提示）；`adb -s emulator-5580 emu kill` 正常关闭本轮模拟器，保留 AVD。未验证 release 或用户实际宿主长期使用。

## 官网发布文案改为长期表述

2026-11-16，用户要求避免每次应用发布都要更新官网的版本号文案。按现有静态官网本地修改流程实施，未部署、提交或推送，不改 Android 应用、版本或安装包。

- 首页由 `v0.5.2 已发布 · 全新离线主题图标` 改为“现已开放下载 · 纯离线输入”；下载卡片仅显示“适用于 Android 12 及以上”，说明最新版本与更新内容以 Gitee 发行页为准。
- 特色页图注与展示标签移除固定应用版本号，继续说明拍摄环境、展示内容及合成剪贴板示例；许可页明确拍摄版本保留在来源记录中。ASSET_SOURCES.json、截图、来源历史文件名、许可证原文及其版本未改，不把旧截图写成新版本截图。
- 同步官网 README、产品设计及技术维护约束：例行发版无需仅为版本号改官网；实际功能、兼容性与画面有变化时再维护。Android 最低系统要求与第三方许可版本继续表达各自真实含义。
- 实际执行 `python official_web/tools/verify_site.py`：初次检查发现修改前已有的六页共享 footer 缺一个 div 闭合；补齐后重跑 **PASS：6 页、175 个本地链接/资源/锚点、8 项截图来源哈希、30 项本机 HTTP 200**，离线资源/CSP/关键可访问性静态属性通过。核对六页 HTML 已无 `0.5.2`、`已发布` 或 `全新` 发布文字；`git diff --check` 通过（仅 CRLF 提示）。准备时一次替换因旧文案与预想不符未写入文件，核对原文后正常修改。
- 纯文案与页脚闭合修正，未新增机械重复文案的测试，未运行 Android 构建或测试，未做浏览器视觉/外链可用性验证；不将静态与本机 HTTP 检查写成真实浏览器验收。未改 CSS、JavaScript 或自动联网行为。

## 用户反馈与提交范围

用户在同版本专名优化之后反馈“问题确实修复了”，随后授权本轮改动提交 Git，并指定提交信息使用 `fix:` 开头及中文说明。该反馈作为实际体验确认，不替代或抹去本记录中的两次完整回归中断、分组结果和未验证边界。本次提交包含输入修复、专名候选优化、定向测试、官网长期发布文案及对应文档；不包含本机配置、签名材料、APK 或构建元数据。`app/release/app-release.apk` 和 `app/release/output-metadata.json` 保留在本地，不暂存；未授权推送，未部署官网。
