# 0.9.0 / 33 五笔反查与短语验证

2026-12-27，基于 `dbe011a` 的本地开发版。见[方案](../technical/proposals/2026-12-27-wubi-0.9.0.md)与[版本记录](../CHANGELOG.md)。本轮仅使用合成内容和项目隔离模拟器，未安装真机。

## 构建与资源

- Windows、Python 3.11、JDK 17。运行 `python -X utf8 tools/prepare_wubi_reverse.py` 从现有中文库生成独立反查索引，原 chinese.db 未修改。SQLite integrity_check 正常，352,103 个不同词面、70,100 条单字组词依据。EXPLAIN QUERY PLAN 确认文字查询走主键。
- `python -X utf8 tools/verify_assets.py` 通过，逐条确认 356,752 条原五笔记录均能反查。另运行 `python -X utf8 tools/test_wubi_builder.py` 8 项、`python -X utf8 tools/test_hanja_aliases.py` 6 项通过。
- `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest --offline --console=plain` 通过，JUnit XML 共 195 项。Lint 0 错误、1 条 ChromeOsAbiSupport 警告，源于既有 Release 双 ARM 配置。构建仍提示系统 API 已弃用及 JNA、Vosk 原生库未剥离。
- 检查 Debug 合并 Manifest 和 Build Tools 36.0.0 的 `aapt dump permissions`、`aapt dump badging`，包名 com.fanson.ime，0.9.0 / 33，仅 VIBRATE、RECORD_AUDIO，无 INTERNET。用 Python zipfile 核对 Debug APK 中的中文库、反查库及 WUBI-SUPPLEMENT-NOTICE.txt 与工作区一致，两库哈希匹配 data_info.json。反查库 7,012,352 字节，Debug APK 中压缩后 3,350,157 字节。

重复生成反查库，SHA-256 一致（`3a10c2ec06c6980c61ecf5b355c61b4319c2228cc7f06a8530b5de4c63344b04`）。最终 Debug 产物 `app/build/outputs/apk/debug/app-debug.apk` 的 SHA-256 为 `68B90D9B5236161667DD8669CF28D5E16EB5ECF6C2CC2CCBDC77AC183CD28664`，Build Tools 36.0.0 的 `apksigner verify --verbose` 通过 v2 签名检查。仅用于调试，不用它覆盖正式签名安装。

## 隔离模拟器

使用 `tools/start_test_emulator.ps1 -Port 5580` 启动已有 API 31 x86_64 测试 AVD，脚本仅指定 emulator-5580。

- `tools/test_emulator.ps1 -Serial emulator-5580 -Focus pinyin` 首轮 53 项通过，含「你好」取码 wqvb、手填保护、缺码和重新取码，真实长按「微信」查 tmwy 并保留拼音，临时拼音和短语原文插入。此轮后调整了编码标签并补充测试。

第一次全套在关闭注音反查、选「媽」并立即续打后等待下一组注音超时。将反查弹窗改为不抢编辑框焦点，补焦点断言。随后一次注音专项中，测试辅助函数在主线程查找按键时抛出 NoSuchElementException，未能确定具体缺少哪个键。为异步进入表情搜索增加注音键可见等待，保留反查后立即续打的原检查，没有放宽通过条件。

- `tools/test_emulator.ps1 -Serial emulator-5580 -Focus zhuyin` 修订后 43 项通过，含反查期间编辑框焦点和选择后续打。
- `tools/test_emulator.ps1 -Serial emulator-5580 -Focus pinyin` 修订后 55 项通过，新增手填保存重码提示、关闭自动返回、已删除条目保护和恢复制表网格。上述专项与全套有重叠，数量不相加。

第二次全套在临时拼音测试中断，模拟器崩溃栈定位到仪器测试的 findKeyboardButton。进入表情搜索后增加对空关键词提示和临时拼音状态的等待。改动仅在测试端，选词后立即续打检查不加等待。

最终重新执行上述四项 Gradle 任务，运行 `tools/test_emulator.ps1 -Serial emulator-5580`，全套 283 项通过，INSTRUMENTATION_CODE 为 -1。覆盖手写普通与展开反查保留笔迹、注音焦点和续打、全拼和临时拼音、手填保存、短语面板两种返回设置、失效条目、隐私字段、原 JSON 备份及五笔首键暂存、选词后按住下一键、横向键缝、切换隔离。脚本输出含模拟器 OpenGL 的 s_glBindAttribLocation 消息。

## 定速回归

`tools/test_emulator.ps1 -Serial emulator-5580 -Focus wubi_speed` 两档通过。每秒 5 键共 1,500 次，核对 600 字，299.852 秒，最大注入迟到 3 ms。每秒 15 键共 1,000 次，核对 400 字，66.657 秒，最大注入迟到 15 ms。两档最终正文和预期一致，编码已清空。这里测的是固定节奏下的正确性，注入迟到并非候选绘制延迟。未做同设备真机前后对照。

## 真机覆盖安装

2026-12-27 经用户授权，在 HUAWEI NOH-AN00 上执行安装及状态核对。通过 `adb -s <真机> shell pm path com.fanson.ime` 和 `adb -s <真机> pull` 获取原 0.8.1 / 32 的 APK。JDK 17 下执行 `.\gradlew.bat :app:assembleRelease --offline --console=plain` 成功。keytool 核对证书，Build Tools 36.0.0 的 apksigner 正式签名并执行 `verify --verbose --print-certs`，v3 通过，新旧证书 SHA-256 同为 `2411c63623758ac354c9a9aee9837063b59d0b1578762b4cb38ec58d73c2d9b0`。

Release 合并 Manifest 及 aapt dump badging 显示仅 VIBRATE、RECORD_AUDIO。ARM64 与 ARM32，Python zipfile 核对包内许可和资源哈希通过。签名包 `.local/ime090-install/FansonIME-0.9.0.apk` 共 98,119,117 字节。执行 `adb -s <真机> install -r` 成功，dumpsys package 确认 0.9.0 / 33，首次安装时间未变。设备 base.apk 的 sha256sum 与本地签名包一致，均为 `65a2ca70805842406c28d12aac2788af9363d4e1c657fcb37074a6046a80cdb3`。系统默认输入法仍为 FansonIME。未清除数据，未检查私人内容，未在真机运行测试脚本。

用户已确认 0.9.0 真机验收通过，并授权提交和推送本版改动。

## 未验证范围

真机输入速度与帧时、不同宿主和屏幕尺寸、真实双指交叠、超长短语的大字体布局、全部字形的人工正确性、Android Studio 导入均未验证。未改个人库结构、备份格式、依赖和模块结构。
