# 0.6.0 验证记录

日期：2026-11-22。版本：0.6.0 / versionCode 26。范围为五笔常用词构建与韩语汉字转换；[技术方案](../technical/proposals/2026-11-22-lexicon-and-hanja.md)、[实现及扩展维护](../technical/LEXICON_AND_HANJA.md)。

最新状态：已按用户授权完成正式签名真机覆盖升级，旧正式版 0.5.3 / 25 → 0.6.0 / 26；签名、UID、首次安装时间和默认输入法核对一致。用户随后反馈韩文转汉字与五笔扩词使用正常，并授权提交本轮，未授权推送。安装细节见本页末节；以下安装前各轮记录保留当时范围。

## 补充完整验证（2026-11-22，已完成）

用户在首轮定向验证后要求扩大测试，真机仍由用户验收。新增 `SharedInputChecks` 和 `-Focus shared_input`。最终 **173 项 JVM、234 组完整模拟器检查、7 项构建期测试通过**；Debug/Release 构建和 Lint 任务通过，Release 的一条警告见下文。未安装或操作真机，未提交或推送；不把中断、失败或先前版本结果记为本轮完整通过。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/build_debug.ps1 -Offline
python tools/test_wubi_builder.py
# JAVA_HOME 使用 C:\Program Files\Java\jdk17
.\gradlew.bat :app:assembleRelease :app:lintRelease --offline --console=plain
.\gradlew.bat :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus shared_input
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580
```

- 完整 Debug 构建、资源校验、全部 18 个 JVM 测试文件共 **173 项**通过，失败/错误为 0；构建脚本实际执行单元测试任务，未沿用首轮的 62 项数量。
- 构建期测试扩为 **7 项**并通过，新增合成来源的原记录/权重保留、多个来源同词合并及重复性、词频上限和源哈希拒绝。
- 追加资源检查：四码精确候选最多 89 项，没有编码超过运行时 SQL 的 200 项限制，不会因本次扩词把四码记录挤到该截断边界之外。`verify_assets.py` 新增四码候选不得超过运行时上限的检查，运行通过。另从 Git 基线元数据比较英文、拼音、读音三个产物 SHA-256，均保持不变。
- Release 压缩构建及 Lint 任务通过；Debug Lint 0 issue。Release Lint 0 error、1 条 `UnusedResources` 警告，指向本轮未修改的 `drawable/ic_launcher.xml`，不隐藏或改写为零警告。未签名 Release APK 仅为构建检查，不用于真机安装；aapt 检查版本 0.6.0 / 26，仍只有 VIBRATE 权限。
- 新增共享专项 **11 组通过**：首次韩语词典加载时切五笔，拒绝旧转换结果并保留新提交；四种语言循环 5 轮；五笔/拼音各 30 次排队输入；阻塞 worker 后换编辑器不串入旧输入；转换期间空格/回车/退格/切面板/隐藏；实际密码及 NO_PERSONALIZED_LEARNING 字段；隔离 cache fixture 的坏副本哈希校验恢复、不可写目录拒绝、受控加载失败后下次请求重试。fixture 不修改 IME 正在使用的字典或个人库。
- 首次完整模拟器运行中宿主工具服务重启，结果通道中断，未保存最终协议结果；确认模拟器仍有残留 instrumentation 后，仅在 `emulator-5580` 执行 `am force-stop com.fanson.ime` 终止该轮。该轮不记通过/失败，也不当作产品故障。测试脚本改为实时 Tee 输出并保留最终协议检查，最终完整套件重新执行。
- 下一轮完整套件在 `PersonalBackupChecks.kt` 的文件选择器取消后返回检查失败：旧测试每 300ms 重发 Back，观察到最终回到桌面。修改测试为只发送一次返回，等待 MainActivity 实际恢复焦点与应用包的可访问窗口，不降低最终返回断言。随后备份专项 17 组全部通过，包含真实 SAF 保存/打开/导入；该修正只涉及测试同步，未修改备份产品逻辑。完整套件再次执行并保留失败轮日志，不把失败轮中的部分通过结果充作完整通过。
- 最终重新执行不带 Focus 的完整套件，**234 组全部通过**，`INSTRUMENTATION_CODE: -1`，脚本退出码 0，无 failure。解析协议核对 passed 列表恰为 234 项、234 个唯一名称。完整套件包含新增共享压力 11 组、词库/韩语汉字 19 组，以及原英文位置/删除回归、候选性能、备份、旧个人库 fixture 迁移、词频、拼音/临时拼音、英语大小写/缩写、四语长按和引号、韩语组字/光标/回车、语言菜单/回切、五笔候选/读音/简繁、表情/字符簇删除/搜索隔离、符号、剪贴板和 IME 服务重建。没有把专项结果重复累加进 234 的数量。
- 本地执行日志：`.local/build-full-0.6.0.log`、`build-release-0.6.0.log`、`build-shared-0.6.0.log`、`emulator-shared-0.6.0.log`、`emulator-backup-0.6.0.log`、`emulator-full-complete-0.6.0.log`。中断轮保留为 `emulator-full-0.6.0.log`，备份返回失败轮为 `emulator-full-final-0.6.0.log`。日志和临时截图不提交。测试中短暂使用 JDWP SocketAttach 查看线程栈，确认套件在键盘长按专项推进，随后恢复并移除 `tcp:8760` 转发。
- 本次新增的是测试和验证说明，运行时代码与数据未变；Debug APK SHA-256 仍为下文首轮产物值。未安装或操作真机，未提交或推送。
- 收尾重新核对完整协议的 234 个唯一结果、173 项 JVM XML、两种构建的 Lint XML、文档相对链接及 APK 内数据库/元数据/新增许可的逐字节一致性，通过；`git diff --check` 通过，仅有仓库既有 LF/CRLF 转换提示。最终执行 `adb -s emulator-5580 emu kill` 关闭本轮测试模拟器，保留原 AVD。

本轮仍未验证真实手机/实际聊天或网页编辑器、长期耗电与流畅度、厂商差异及韩语转换的横屏/大字体设备矩阵；Release 仅完成未签名压缩构建，没有正式签名安装验证。保留首轮关于新词重码/首选变化、整词读音回退、韩语不做语义消歧/整句翻译和 G01 的限制。以下保留首轮过程与当时范围，补充完成状态以本节为准。

## 首轮定向验证状态

实现、电脑端资源/JVM/构建/Lint、Android 12 隔离模拟器专项已完成。按用户指示仅验证相关功能，没有重复无关全套回归。**未安装或操作真机，待用户验收；未提交、未推送。** 本记录不复用历史版本通过结果。

## 数据与构建期验证

实际命令（仓库根目录，Python 3.11，输出使用 UTF-8）：

```powershell
python tools/prepare_data.py
python tools/prepare_hanja_data.py
python tools/test_wubi_builder.py
python tools/verify_assets.py
```

- 五笔原 136,239 条记录保留，新增 219,488 条四码词组，共 355,727 条。资源检查逐条核对原始码表的编码、文字、64 位权重和 stem；25 个一级简码首选保持。
- 万象选择 250,000 个词面，原表已有 30,509 个，取码歧义/缺字跳过 3 个；共同词汇校准比例中位数 `1364.949446316803`。报告记录 24,986 个原编码首选变化、29,823 个原四码唯一码变为重码；不能宣称所有旧首选/四码自动上屏习惯保持。完整列表见 `third_party/wubi/coverage.json`。
- 检查微信 tmwy、迪拜 mprd、支付宝 fwpg、高铁 ymqr、人工智能 watc 的真实记录；微信成为 tmwy 首选，mprd 顺序为崇拜、迪拜。未重建或修改拼音/读音资源。
- 构建期 3 项测试通过，覆盖一级 stem/完整码、歧义必须人工核对、人工修订不能杜撰编码、双字/三字/多字取码公式及末字位置。
- 韩语词典 266,569 条、187,286 个读音键，现代音节目标上限 16；한국 包含 韓國，한자 包含 漢字，가 前两项为 可、家，保持上游顺序。
- 资源校验通过：全部元数据/源文件哈希、压缩前后哈希、SQLite integrity_check、许可文件一致性、原资源及 Manifest/备份静态边界。
- 另外用 Python 在重建前后计算 `wubi86.db`、`hanja.db`、`data_info.json` SHA-256，依次再次运行两生成器，断言三个文件哈希全部一致，结果通过；没有删除锁记录或联网选择新版本。
- 初次韩语生成在 Windows 上暴露 SQLite 事务上下文退出后仍持有文件句柄，rename 失败；首次调整把 close 放在事务上下文内也失败。已改为退出事务上下文后显式 close，再替换产物，之后生成及重复性校验通过。

## JVM、构建及 Lint

实际环境：`JAVA_HOME=C:\Program Files\Java\jdk17`，项目 wrapper、离线依赖缓存。先完成一次定向 JVM/构建，再在会话检查和专项补充后执行最终命令：

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:testDebugUnitTest --tests '*HanjaConversionTest' --tests '*KoreanEngineTest' --tests '*WubiEngineTest' --tests '*WubiFrequencyTest' --offline --console=plain
```

最终 `BUILD SUCCESSFUL`。62 项 JVM 测试通过：HanjaConversionTest 4、KoreanEngineTest 14、WubiEngineTest 26、WubiFrequencyTest 18；失败/错误均为 0。覆盖最长后缀、完整选区不做局部替换、单字多候选、未知/无效/过长目标，以及原韩语组字和五笔提交/词频规则。Lint XML 为 0 issue；构建保留既有系统 API 弃用提示，不影响结果。

## 隔离模拟器专项

只使用本项目已有 AVD `fansonIME_API31`、端口 `emulator-5580`，未删除或重建其他 AVD。实际命令：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Port 5580
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus lexicon_hanja
```

脚本校验 emulator serial 与 qemu 属性、关闭该模拟器网络，只对该模拟器安装应用和测试 APK。第一轮 15 组通过；增加会话再次核对、真实长按及性能/截图检查后，最终 19 组通过，`INSTRUMENTATION_CODE: -1`、无 failure。

| 分组 | 实际覆盖 |
| --- | --- |
| 五笔真实资源 | 常用词/首选、崇拜与迪拜重码、原一级简码、第五码提交、无匹配保留、个人短语优先 |
| 五笔查询测量 | 12 个固定合成编码、各 10 次，共 120 次实际 repository 查询；模拟器 P95 4,199 μs。只测查询，不是端到端按键耗时或真机性能承诺 |
| 韩语真实词典 | 整词、单字候选顺序、无匹配 |
| 韩语正文 UI | 正在组字的 한국→韓國、继续输入 한자→漢字、最长后缀仅替换后词 |
| 选区/布局 | emoji 前文 UTF-16 选区替换、关闭数字行仍可转换、单音节展开后选 家 |
| 取消/编辑 | 再点取消保留组字历史、继续输入自动取消、无匹配不改原文、真实光标移动和语言切换失效 |
| 宿主能力 | null 周边、offset=-1 均保留韩文；受控拒绝 commit/setSelection 时不先删原文，恢复光标 |
| 异步与策略 | 延迟查询后取消、会话变化、原文变化拒绝旧结果；选词时再次核对会话；密码策略禁止查询 |
| 引号 | 真实 DOWN/保持超过系统长按阈值/UP，保留直双引号原操作并结束 composing，无转换候选 |

测试全部使用项目词典或合成 EditText/受控 InputConnection；未读取真实聊天、密码或剪贴板。截图从该模拟器测试缓存拉取至 `.local/qa-0.6.0/hanja-word.png`、`hanja-expanded.png`，已目视检查整词候选条及展开列表：原韩文提示、候选、返回键和按键布局可见，无明显重叠/裁切。截图未作为应用资源或官网截图发布。

## 最终产物与权限

- Debug APK：`app/build/outputs/apk/debug/app-debug.apk`，52,514,740 字节。
- SHA-256：`2546687e8ca677e9debe417fa43500ebc720ab4dd01d6e83394cc0a551c040e5`。
- 实际执行 `E:\Android\SDK\build-tools\36.0.0\aapt.exe dump badging app/build/outputs/apk/debug/app-debug.apk`：应用 ID `com.fanson.ime`，版本 `0.6.0 / 26`，minSdk 31、targetSdk 35；仅 `android.permission.VIBRATE`，无 INTERNET。
- 原始/压缩第三方数据、固定来源、构建脚本和完整许可保留，新增关于页入口及 APK 内修改说明。
- 最后用 Python 检查三个新增文档的相对链接、APK 内两数据库/元数据/三份新增声明与源码产物逐字节一致，以及 JVM XML 数量和 Lint XML；全部通过。`git diff --check` 通过，仅有仓库既有 LF/CRLF 转换提示。本次启动的隔离模拟器测试后执行 `adb -s emulator-5580 emu kill` 关闭，AVD 文件保留。

## 首轮未验证项与边界（补充结果见上文）

- 未安装或操作真机；不同宿主、厂商、横屏、大字体、长期耗电/流畅度及最终用户输入习惯待验收。截图仅为 Android 12 模拟器默认布局，不扩大为全设备验证。
- 未运行无关 emoji、剪贴板、个人备份、英文专名等完整仪器回归，未做正式签名 release 构建。原个人库 schema/备份格式未改，本轮未重跑历史旧库迁移专项。
- 新词可能没有整词读音，沿用单字回退；未知取码词跳过并保留审计，不声称词汇全覆盖。新增重码及首选变化需用户体验确认。
- 韩语保留上游汉字/兼容字形与顺序，词组首项不保证是语境中最合适的汉字；不做语义消歧、助词分析或整句翻译。宿主拒绝/谎报编辑仍受 Android 协议和已有 G01 限制，不声称已实现全局事务回滚。

## 2026-11-22 用户授权正式签名真机覆盖安装

用户明确要求安装真机并自行测试，同时提醒手机已有正式版本。操作前已告知先核对签名和版本，禁止用 Debug 异签名包卸载重装或清空数据。只对已核对的唯一 USB 真机 HUAWEI NOH-AN00（Android API 31）操作，没有运行模拟器测试脚本或仪器测试。

### 安装前核对与正式产物

- 真机原安装为 `com.fanson.ime`，正式版 0.5.3 / 25，无 DEBUGGABLE；原默认输入法为 `com.fanson.ime/.ime.FansonInputMethodService`。
- 通过 `pm path` 拉取原公开 APK，只做签名检查，不读取应用个人数据库或输入内容。原证书 SHA-256：`2411c63623758ac354c9a9aee9837063b59d0b1578762b4cb38ec58d73c2d9b0`。Debug 证书不同，因此没有安装此前的 Debug 包。
- 本机正式证书与手机原证书一致。签名前，说明文档的密码字段是引用说明，初次密钥库校验未通过，没有继续签名或安装；按目标密钥库记录定位实际签名凭据后，私钥条目证书比对通过。签名凭据仅通过子进程环境传递，不写入仓库、命令参数或日志；不记录密钥路径、别名或口令。
- 使用已完成压缩构建的 `app-release-unsigned.apk` 生成正式签名包 `dist/FansonIME-0.6.0-release.apk`，签名前核对五笔/韩语数据库和元数据与已测试源产物逐字节一致。正式包 45,716,528 字节，SHA-256：`6f2db85ca619ee143a1deb7860e5f5cf37e34ddff635de40d868d279cb814872`，附 `.apk.sha256`；签名验证通过，证书与原正式版相同。
- aapt 检查应用 ID、版本 0.6.0 / 26、minSdk 31 / targetSdk 35，无 application-debuggable，仅 VIBRATE 权限，无 INTERNET。

### 实际操作与结果

下列命令中的设备序列号、签名路径及别名以占位符记录，避免把本机配置和签名信息写入共享文档；没有在真机执行卸载、清数据、降级、仪器回归或输入测试。

```powershell
adb devices -l
adb -s <已核对的唯一真机> shell dumpsys package com.fanson.ime
adb -s <已核对的唯一真机> shell pm path com.fanson.ime
adb -s <已核对的唯一真机> pull <原公开APK路径> .local/device-package-0.6.0/installed-before.apk
# keytool 比对条目公钥证书，apksigner 通过环境变量读取签名凭据；参数不含口令明文。
apksigner sign --ks <本机正式密钥库> --ks-key-alias <正式别名> --ks-pass env:FANSON_TASK_STORE_PASS --key-pass env:FANSON_TASK_KEY_PASS --out dist/FansonIME-0.6.0-release.apk app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --print-certs dist/FansonIME-0.6.0-release.apk
adb -s <已核对的唯一真机> install -r dist/FansonIME-0.6.0-release.apk
adb -s <已核对的唯一真机> shell dumpsys package com.fanson.ime
adb -s <已核对的唯一真机> shell cmd package list packages -U com.fanson.ime
adb -s <已核对的唯一真机> shell settings get secure default_input_method
adb -s <已核对的唯一真机> pull <升级后公开APK路径> .local/device-package-0.6.0/installed-after.apk
```

覆盖安装返回 `Success`。版本核对为 0.6.0 / 26；UID 安装前后同为 10527，首次安装时间保持 `2026-11-14 22:23:59`，更新时间为 `2026-11-22 16:18:37`，默认输入法保持原值。采用保留现有数据的同签名覆盖升级，没有卸载或清库；未读取个人库来比对其内容。

再次拉取升级后的公开 APK，SHA-256 与正式归档逐字节相同，apksigner 验证通过且证书与旧正式版本一致。临时公开 APK 副本位于已忽略的 `.local/device-package-0.6.0/`；正式归档与签名文件位于已忽略的 `dist/`，均不纳入提交。

此处仅确认安装、包身份、签名和默认 IME 状态，不等于用户已经验收功能。等待用户在真实应用测试五笔常用词、韩语转换及原有输入体验；未提交、未推送。

## 2026-11-22 用户真机验收与提交授权

用户反馈“测了下，没问题”，确认可以韩文转汉字，五笔词库扩大后能输入更多词语，并要求先提交本轮 Git，再讨论汉字转韩文方案。此反馈记录为本轮用户验收，不扩大为所有宿主、横屏/大字体或长期性能已验证。

当前只实现韩文读音到汉字，汉字转韩文尚未实现；本次提交如实保留单向能力边界，反向转换待方案对齐后另行实施。用户授权本地提交，没有授权推送；未为此修改运行时代码或重新安装手机。
