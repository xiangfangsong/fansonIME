# 0.7.0 验证记录

日期 2026-12-12，版本 0.7.0 / 30，基于 `497ccd4`。见 [产品设计](../DESIGN.md)、[手写维护](../technical/HANDWRITING.md) 和 [技术方案](../technical/proposals/2026-12-12-chinese-handwriting.md)。

## 资产与构建

```powershell
python -X utf8 tools/prepare_handwriting_data.py --import-graphics .local/handwriting-original-graphics.txt
python -X utf8 tools/prepare_handwriting_data.py
python -X utf8 tools/verify_assets.py
powershell -NoProfile -ExecutionPolicy Bypass -File tools/build_debug.ps1 -Offline
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug :app:assembleRelease :app:lintRelease --offline --console=plain
git diff --check
```

- 固定上游原始 SHA-256 及 Git blob 均核对一致。导入上游文件及从检入的数据再生成时，`handwriting.bin` 哈希一致。模板 9,574 个，共 1,174,306 字节，双向单字表共 161,983 字节。离线资源校验通过。
- Debug、测试 APK、未签名 Release 构建及 Debug/Release Lint 任务通过，186 项 JVM 检查通过。Debug Lint 无问题，Release Lint 保留一条已有未使用资源警告。`aapt dump badging` 与 `aapt dump permissions` 核对版本 0.7.0 / 30、包名 `com.fanson.ime` 和权限 `android.permission.VIBRATE`。Debug 与 Release 的 38 个 APK 资产逐字节一致。

## 隔离模拟器

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Port 5580
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus handwriting
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580
.\gradlew.bat :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus input_tail
```

- 使用保留的 API 31 AVD，关闭 Wi-Fi 和移动数据，用合成触摸轨迹和测试输入框验证。早期回归发现语言菜单测试未等待键盘就绪、按宽度测量拼音按钮的离屏探针缺少布局参数、模式菜单点选后未收起，均已修复。
- 常规屏与 320dp 窄屏专项各 4 组通过，退出码 0，`INSTRUMENTATION_CODE: -1`。覆盖语言顺序、五个图标键、第一笔候选与展开上限、撤销、三档输出、宿主编辑、多音字、清空和跨输入框失效。合成第一笔到候选可见的两次采样约 302ms 和 229ms，包含首次资产准备和测试调度。结果不代表其他设备的识别延迟。
- 窄屏覆盖使用 `adb -s emulator-5580 shell wm size 840x1494` 临时缩小到 320dp，之后恢复原尺寸。查看了测试截图，图标键和模式键均完整显示，「行」的拼音可读。测试日志及合成截图在本机 `.local/emulator-handwriting-0.7.0-verified.log`、`.local/emulator-handwriting-0.7.0-narrow.log` 和 `.local/handwriting-0.7.0-narrow.png`。
- 默认全量先通过手写、计算、共享输入、五笔与韩汉、输入回归、候选性能、备份、全拼、词频、英文及长按检查，随后因旧测试断言仍期望四项语言的选中标记而结束，`INSTRUMENTATION_CODE: 0`。日志为 `.local/emulator-0.7.0-full.log`。将断言改为核对唯一选中项的文字，完整菜单顺序仍单独核对。
- 更新测试 APK 后，`input_tail` 的 126 组检查全部通过，退出码 0，`INSTRUMENTATION_CODE: -1`。该轮覆盖五项语言菜单、既有输入与面板、手写共享符号及剪贴板。回归证据按前后分段记录。最终后段日志为 `.local/emulator-0.7.0-input-tail.log`。

## 未验证范围

- 真机覆盖安装和不同用户实际笔迹的识别准确率待验证。已完成数据覆盖核对与合成轨迹检查，未使用真实用户笔迹作为测试数据。
