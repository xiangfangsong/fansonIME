# 0.8.0 / 31 普通话整句听写

2026-12-12，基于 f67c9b1。见 [产品设计](../DESIGN.md)、[技术方案](../technical/proposals/2026-12-12-voice.md) 和 [语音维护](../technical/VOICE.md)。

## 构建与资源

```powershell
.\gradlew.bat --console=plain :app:assembleDebug
python -X utf8 tools/verify_assets.py
.\gradlew.bat --console=plain :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:lintRelease --offline
aapt dump permissions app/build/outputs/apk/debug/app-debug.apk
aapt dump permissions app/build/outputs/apk/release/app-release-unsigned.apk
git diff --check
```

- JDK 17 首次解析 Maven 依赖后离线构建通过。最初测试编译中的列表类型不匹配已修复。Release R8 初次因 JNA 桌面窗口引用失败，按 R8 提示只排除四个 Android 不提供的 AWT 类告警。原生库打包时保留原文件。189 项 JVM 检查通过，无跳过。Debug Lint 无问题，Release Lint 保留原有 ic_launcher 未使用警告。
- 资源校验通过。另用 Python zipfile 与 hashlib 核对原模型包和检入的 14 个文件完全一致，两个 APK 内 data_info.json 所列资产逐项匹配。两个包均只声明 VIBRATE、RECORD_AUDIO。git diff --check 通过，Git 提示部分文本换行格式将转换。
- Debug 为 `app/build/outputs/apk/debug/app-debug.apk`，155945775 字节，SHA-256 为 `561adb9ce643dfb77818fa1f91eadc1dc5e02044d2f09c1a4d512ac4c1886053`。
- 未签名 Release 为 `app/build/outputs/apk/release/app-release-unsigned.apk`，147032230 字节，SHA-256 为 `0b7831d208daf152e64b4c7fe7371da5bba7c22365da509f33a3a545579a25d5`。

## API 31 隔离模拟器

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Port 5580
Add-Type -AssemblyName System.Speech
$synth = New-Object System.Speech.Synthesis.SpeechSynthesizer
$synth.SelectVoice('Microsoft Huihui Desktop')
$format = [System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000,[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono)
$stream = [System.IO.File]::Create((Join-Path (Get-Location) '.local/voice.pcm'))
try {
    $synth.SetOutputToAudioStream($stream,$format)
    $synth.Speak("今天天气很好")
    $stream.Write([byte[]]::new(48000),0,48000)
    $synth.Speak("我们一起去公园")
} finally {
    $synth.Dispose()
    $stream.Dispose()
}
adb -s emulator-5580 push .local/voice.pcm /data/local/tmp/fanson-synthetic-cn.pcm
adb -s emulator-5580 shell pm grant com.fanson.ime android.permission.RECORD_AUDIO
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus handwriting
adb -s emulator-5580 shell pm revoke com.fanson.ime android.permission.RECORD_AUDIO
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus voice_sample
adb -s emulator-5580 shell pm revoke com.fanson.ime android.permission.RECORD_AUDIO
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus input_tail
adb -s emulator-5580 shell rm /data/local/tmp/fanson-synthetic-cn.pcm
adb -s emulator-5580 emu kill
```

- 最终 input_tail 126 组通过，退出码 0，INSTRUMENTATION_CODE 为 -1。覆盖现有语言、空格、标点、候选、表情、符号面板、剪贴板、个人库迁移与服务生命周期。此次未跑全量模拟器套件。
- Windows System.Speech 的 Microsoft Huihui Desktop 合成“今天天气很好”和“我们一起去公园”，中间插入 48000 字节零值。原始 PCM 为 16 kHz 单声道 16 位小端，仅用于本地验证。AVD 关闭真实音频输入，测试脚本关闭 Wi-Fi 和移动数据。
- 早期 handwriting 专项 6 组通过，包含 4 组手写及 2 组空格手势。之后将需麦克风授权的交互移到 voice_sample 专项。最终 voice_sample 在未授权状态启动，8 组通过，INSTRUMENTATION_CODE 为 -1。包含模型静音、合成音频两段关键词与去空格、预览确认后单次回调、长按光标、系统授权后无自动录音、上滑取消、模拟器 AudioRecord 静音停止和切输入框丢弃。
- 合成音频直接送入 Vosk，单次上屏检查使用面板提交回调。自动化测试未通过真实麦克风到宿主做端到端听写，未评测真实口音、准确率、长句耗时、拒绝权限、ARM 或 Release 运行表现。

## 2026-12-12 正式签名真机覆盖安装

- 已核对 HUAWEI NOH-AN00 原版 0.7.0 / 30 和本地正式证书。使用 apksigner 签署上述未签名 Release，`apksigner verify --verbose --print-certs` 通过，升级前后证书 SHA-256 均为 `2411c63623758ac354c9a9aee9837063b59d0b1578762b4cb38ec58d73c2d9b0`。用 `aapt dump badging` 核对包名、版本及两项权限。
- `adb -s <真机> install -r dist/FansonIME-0.8.0-release.apk` 返回 Success。用 dumpsys package 和 settings get secure default_input_method 核对已升级为 0.8.0 / 31，应用 UID、首次安装时间和默认输入法保持。安装后核对时麦克风权限尚未授予。
- 正式包 147050423 字节。通过 pm path 与 sha256sum 核对已安装 APK 和本地归档 SHA-256 均为 `6b5b420e58e8420e0034003bb01cddc5d7149a486642a4c73d26a594298c27e2`。
- 用户真机试用后确认当前识别率可以接受，验收通过并授权提交。此次反馈为个人使用体验，未测量字错率。
- 提交前逐项核对暂存区 14 个模型文件和 2 个许可文件的 SHA-256，均与 data_info.json 一致。`git diff --cached --check` 仅报告上游 global_cmvn.stats 第 2 行的行尾空格。保留原始文件以维持哈希一致，排除该文件后其余变更检查通过。
