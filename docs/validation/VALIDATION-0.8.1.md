# 0.8.1 / 32 注音与统一中文词库验证

2026-12-12，基于 2ba3096。见[实现说明](../technical/ZHUYIN.md)。本次未连接真机调试，未签署发布包。

## 数据

- 执行 `python -X utf8 tools/prepare_pinyin_data.py`。调整构建入口后再次离线重建，chinese.db 两次 SHA-256 一致，为 `dc8f71e6b0307e408739ca49f1ee68a6059147bdb78be74e132288fc0dd0595e`。内置两份旧库共 75,751,424 字节，合并后 41,185,280 字节。此处统计未压缩资产，升级可能保留旧缓存。
- `python -X utf8 tools/test_wubi_builder.py` 8 项通过。`python -X utf8 tools/verify_assets.py` 通过，含来源、许可、哈希、外键引用、调值、音节转换、134 个两岸补充词和 25 个简码首选检查。
- Python sqlite3 将两份旧库与新视图按原字段做 EXCEPT，旧五笔 356,163 条、全拼 324,206 条均无缺失。按权重降序和文字排序对比旧五笔各编码首选，无变化。新增 589 条五笔索引，有 111 个原唯一四码出现新同码候选，可能需要手选。
- 352,835 个不同词面。五笔 356,752 条、全拼 357,129 条、注音 331,703 条索引。按词 ID 取交集，三者共有 323,246 个词面。仅五笔 28,842 个，其中单字 27,664 个。全拼有而五笔缺 732 个，其中单字 729 个。全拼中有 15 个词面无注音索引。未对全部读音和地区用法做人工校对。

## 构建与检查

JDK 17 下执行 `.\gradlew.bat --console=plain :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:lintRelease --offline`。构建通过，192 项 JVM 测试通过。Debug lint 无问题，Release lint 零错误，提示 ic_launcher 未使用。

用 Python zipfile 比对 Debug 和未签名 Release 中的共享库及两份更新说明，未混入旧库。用 aapt dump permissions 检查 Debug 和 Release，仅振动与录音。

## 隔离模拟器

通过 `tools/start_test_emulator.ps1 -Port 5580` 启动现有隔离 AVD。使用合成测试数据，运行 `tools/test_emulator.ps1 -Serial emulator-5580 -Focus zhuyin`。仪器返回 RESULT_OK，41 项通过，其中注音专项 4 组，覆盖数字行开关、长按数字、空格、替换声调、候选点击、两岸词、简繁记忆、失配与重开会话。外层 PowerShell 合并 stderr 时将模拟器图形日志标作错误，以仪器结果为准。

运行 `tools/test_emulator.ps1 -Serial emulator-5580`，全量 267 项通过，脚本退出码 0，INSTRUMENTATION_CODE 为 -1。含语音、手写、个人库升级、备份、五笔、全拼、注音、跨键盘回归及候选测试。

全量后新增注音搜索用例，核对繁体键盘下只写简体关键词。首次截图发现首排角标随横向滚动移出键面，改为限制行数并给角标留白，补充滚动位置断言。重新执行上述 Gradle 命令和注音专项，42 项通过，脚本退出码 0。人工核对 60-zhuyin-first-tone-0.8.1.png 确认十个数字角标与候选读音可见。最后这次键帽调整后未重复整套模拟器回归。

待真机验收窄屏键位、长按手感、常用词排序及连续输入流畅度。
