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

<a id="input-performance-review"></a>
## 2026-12-27 输入性能方案只读分析

基于 `git rev-parse --short HEAD` 所示 `5534f5f`。见[方案草案](../technical/proposals/2026-12-27-input-performance.md)。执行 `git -c core.quotepath=false status --short -uall`、`Get-Content -Encoding utf8`、`rg -n` 复核文档、源码和测试。以下为本次桌面只读检查，未运行上文历史测试。

PowerShell 通过 here-string 管道执行 `python -`，Python 3.11.0、sqlite3 3.38.4，连接 `file:app/src/main/assets/chinese.db?mode=ro&immutable=1`，uri=True。仅内置数据，无个人库。entries 共 356,752 行。对 LocalStore.lookup 两条内置 SQL 执行 EXPLAIN QUERY PLAN，精确走 wubi 主键等值和 words 行号查找，右侧排序用临时 B 树。前缀走主键范围和 words 行号查找，排序用临时 B 树。

按 n=1、2、3 对 entries 按 substr(code,1,n) 分组，排除码长小于 n 的行，保留精确行数不足 40 且有更长码的组。统计更长码行数，按升序取零基下标 floor(组数/2) 为中位代表值。下表末两列为两条 SQL 的进度回调次数中位数。

| n | 组数 | 最小 | 中位代表值 | 最大 | 原 SQL | 备选 |
|---|---:|---:|---:|---:|---:|---:|
| 1 | 25 | 4775 | 12011 | 32472 | 1460 | 1829 |
| 2 | 625 | 31 | 424 | 3130 | 61 | 84 |
| 3 | 15452 | 1 | 15 | 553 | 3 | 5 |

对全部 16,102 个有更长码的前缀，以前缀和追加 z 的上界绑定下列两条语句，fetchall 逐行比较有序结果，差异组数为 0。按 ID 排序检查 words 的相邻词面非递增次数为 0。每次查询用 `set_progress_handler(step,100)` 计数，结束撤销，取 statistics.median。仅近似反映桌面虚拟机指令量，受取整和查询计划影响，不代表时间、手机排序一致性或端到端表现。

```sql
SELECT text,code FROM entries WHERE code>? AND code<?
ORDER BY length(code),weight DESC,text LIMIT 80;

SELECT text,code FROM (
  SELECT id,code,weight FROM wubi WHERE code>? AND code<?
  ORDER BY length(code),weight DESC,id,code LIMIT 80
) x JOIN words USING(id) ORDER BY length(code),weight DESC,id,code;
```

未跑 Gradle、资源生成、仪器或真机测试，未复现用户故障。
文档检查执行 `git diff --check` 和 `python -` 相对链接检查。跟踪文件无空白错误（Git 提示 LF/CRLF 转换），方案、技术入口、验证索引和本记录的 137 处链接目标均存在，另核对源码行号范围与新增锚点。未逐一验证历史标题锚点。

<a id="input-performance-implementation"></a>
## 2026-12-27 五笔输入性能首批实现

基于 `5534f5f` 的本地未提交工作区，沿用 0.8.1 / 32。见[方案与实际范围](../technical/proposals/2026-12-27-input-performance.md#实施结果)。只使用已保留的隔离 AVD。未对手机执行设备查询、安装或测试。下列结果只针对本轮，前面的注音历史记录不计入。

### 环境与命令

- `powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1` 在无窗口模式启动项目 AVD。`adb -s emulator-5580 emu avd name` 为 fansonIME_API31，`adb -s emulator-5580 shell getprop ro.kernel.qemu` 为 1。启动早期曾返回 offline，等启动后再执行。测试脚本另校验模拟器、禁用模拟器网络，目标为 Android 12 / API 31、x86_64、软件 GPU、1080×1920、420 dpi。
- 增量构建运行 `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --offline --console=plain`。完整检查运行 `powershell -NoProfile -ExecutionPolicy Bypass -File tools/build_debug.ps1 -Offline`，JDK 17。资源、哈希、许可、备份排除项、195 项 JVM、Lint（No issues found）、Debug 和 AndroidTest APK 构建通过。仍有既有弃用 API 警告。`python -X utf8 tools/test_wubi_builder.py` 8 项通过。
- 对 `app/build/outputs/apk/debug/app-debug.apk` 执行 Build Tools 36.0.0 的 `aapt dump permissions`、`apksigner verify --verbose` 和 PowerShell `Get-FileHash`。仅 VIBRATE、RECORD_AUDIO，Debug 签名 v2 校验通过。SHA-256 为 `BD4DB948E518F75488FD6D255A80EF2DF8C6F1C2F1DF30EEB69EE63712900366`。这不是用于确认真机覆盖升级兼容性的正式签名包。

### 回归与定位

以下均通过 `powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580` 运行，专项追加对应 `-Focus`。

1. `shared_input` 在未改运行代码时通过 worker 闸门延迟选词，系统注入下一字母 DOWN，确认按压，释放选词，待正文变化后注入 UP。原版在下一码和旧按键仍附着的联合断言失败。移除普通选词主体重建后，第一轮专项 12 项通过。该证据可复现特定时序的打断，不能推断用户所有漏键均由此造成。
2. 后续新增模拟 ready 延迟、同框 restart 清除等待、禁止学习字段不暂存、面板切换保护及水平键缝系统触摸。ready 测试在已加载服务里控制就绪标志和完成回调，未实测全新安装资源复制耗时。重启用例直接调用服务回调，不能代替真实聊天宿主。
3. 首次完整回归和共享专项复跑发现韩汉候选打开时回车未换行。诊断显示音节已提交但回车动作没有完成。将 enter 状态发布放到 endBatchEdit 之前，避免同步回调看到旧 composing 后清会话。局部复测通过，移除临时诊断，恢复全套后重新构建。
4. `lexicon_hanja` 的 `wubi_lookup_p95_us` 测量 12 个固定长短码各 10 次，原程序 11,709 μs，首个缓存版 1,069 μs，两轮专项各 27 项通过。最终版保留非缓存查询提前停止，完整回归同一指标为 2,590 μs。25 个首码缓存冷热与禁用缓存结果逐项一致，个人短语增删立即生效。样本与系统负载有限，不据此推断手机候选刷新时间。

5. 最终 `tools/test_emulator.ps1 -Serial emulator-5580` 全套在 15:09 至 15:28 运行，返回 `count=275`、`INSTRUMENTATION_CODE: -1`，无 failure。已包含本轮新增的选词、启动、隔离、触摸与缓存回归。通过 `adb -s emulator-5580 pull` 查看本次合成环境临时拼音浅色截图，检查字母键间距、字根和选中 Z 键。另在长时间无状态输出期间检查了隔离模拟器窗口、帧计数和运行进度。

### 定速系统触摸

`tools/test_emulator.ps1 -Serial emulator-5580 -Focus wubi_speed` 单独执行。关闭词频，使用模拟器中的多行 EditText，重复两组合成四码重码词，每词空格确认。单指对准按钮中心，每次系统 DOWN 后等待 18 ms 再 UP。按绝对截止时刻调度，计时从开始发送至观察到目标长度及清码，稳定后整段逐字核对。不包括每键帧反馈检查，不能由最终文本推断没有中间延迟。

两档均通过，返回 `count=2`、`INSTRUMENTATION_CODE: -1`。最大迟到指注入开始时刻相对计划的偏差。

| 计划速率 | 按键数 | 核对字数 | 实际耗时 | 最大注入迟到 | 结果 |
|---|---:|---:|---:|---:|---|
| 5 键/秒 | 1,500 | 600 | 299.895 s | 4 ms | 约 120 字/分钟，正文一致、清码 |
| 15 键/秒 | 1,000 | 400 | 66.662 s | 7 ms | 正文一致、清码 |

`git diff --check` 及 `python -X utf8 -` 检查本次工作区文档本地链接目标、源码行号范围和新增验证锚点。未逐项验证历史标题锚点。检查结束后通过 `adb -s emulator-5580 emu kill` 停止本轮启动的模拟器，保留 AVD。

### 人工验收建议

手机安装须用户另行确认，先核对目标、版本和现有签名，保留个人数据，不在手机运行上述脚本。用合成聊天草稿且不发送，冷启动及热切换分别试首键，点选后立即按下一键与空格确认对照。比较单指、双指交叠、同键连按、键间边界、重码顶字和退格纠错，确认无串框。按方案持续输入并核对成稿和用时。只反馈发生环节、频率、模式和设备环境，不采集私人内容。

尚未覆盖真实宿主拒绝或部分成功的全链路、不同厂商/刷新率、逆序双指、多档键高误触率、10,000 次分组压力、首显 500 ms 和按键至呈现 P95 30 ms。不能据模拟器结果宣称手机已达 100 字/分钟。

<a id="performance-release-install"></a>
## 2026-12-27 性能调整正式包覆盖安装

用户明确授权后，仅做安装和安装状态核对。HUAWEI NOH-AN00 上原版本为 0.8.1 / 32。通过 `adb -s <真机> shell pm path com.fanson.ime` 定位并拉取原 APK，`apksigner verify --print-certs` 核对证书。原 APK SHA-256 为 `7d8879de81c779b82d00757a2cf9e9df6e2f00c07e933b6782fc509290ce88b4`。

- JDK 17 执行 `.\gradlew.bat :app:assembleRelease --offline --console=plain` 成功。用 keytool 核对本地私钥条目证书后，以 Build Tools 36.0.0 apksigner 正式签名，口令经子进程环境传入。`apksigner verify --verbose --print-certs` 通过 v3 验证，新旧证书 SHA-256 均为 `2411c63623758ac354c9a9aee9837063b59d0b1578762b4cb38ec58d73c2d9b0`。
- `aapt dump badging` 核对包名、版本与原版一致，仅 VIBRATE 和 RECORD_AUDIO。`zipalign -c 4` 通过，检查 APK 内第三方许可文件。本地归档 `dist/FansonIME-0.8.1-release.apk`，129277818 字节，SHA-256 为 `fd1655e18e06d5bd43b6e51dff2a925e61f6a31bc8c02ad566373d25979ce42f`。
- `adb -s <真机> install -r dist/FansonIME-0.8.1-release.apk` 返回 Success。通过 dumpsys package、settings get secure default_input_method、pm path 与 sha256sum 核对更新于 15:37:54，已安装 APK 与正式归档哈希一致。应用 UID、首次安装时间及默认输入法保持。未卸载或清数据，未读取个人库，未在手机运行自动化测试。

用户随后在真机试用，反馈“这版打字明显快多了”，确认本轮性能调整可提交。未提供真机定速数据，尚不能确认持续 100 字/分钟或所有首键遗漏场景均已解决。

<a id="release-arm-apk"></a>
## 2026-12-27 Release 双 ARM 架构与原生库压缩

在 `44974b6` 基础上调整打包。JDK 17 运行 `.\gradlew.bat :app:assembleRelease :app:assembleDebug --offline --console=plain` 通过。未签名 `app/build/outputs/apk/release/app-release-unsigned.apk` 为 94,991,364 字节（90.59 MiB），SHA-256 为 `9ed3c234a1a6dc13336e8dd4c7028ffdc97e5388cd257231b8ab162398107721`。

- Build Tools 36.0.0 的 `aapt dump badging`、`aapt dump xmltree` 和 `zipalign -c 4` 核对两包。Release 只有 arm64-v8a、armeabi-v7a，extractNativeLibs 开启。Debug 保留 x86_64 且关闭解压。两包仅有振动和录音权限。
- 用 Python zipfile 检查两包 CRC，Release 中 4 个 ARM 原生库均为 DEFLATE，解压内容与本地原通用包一致，53 个 assets 文件也逐一相同。
- 核对本地 IDE 工程关联和 app 运行配置仍指向 FansonIME.app。未执行 Android Studio 同步或签名打包，未安装新包或测试 ARM 设备听写。此前真机安装记录针对压缩调整前的包。

<a id="web-update"></a>
## 2026-12-27 官网六页更新与公网验证

按 0.8.1 更新[官网](https://ime.fansonx.com/)的五笔词库和连续输入说明、注音、手写、听写、韩汉转换、算式、剪贴板、权限、第三方资料与 ARM 兼容范围。保留截图、样式、脚本和下载入口。

- 运行 `python -X utf8 official_web/tools/verify_site.py`，6 页、176 个本地链接与资源或锚点、8 项来源哈希、30 个本地 HTTP 200 全部通过。`git diff --check` 通过。
- 部署前以 `sha256sum -c` 核对原页、站点外备份和上传文件，逐页替换后复查六页均匹配。以 `curl.exe -fsSL` 请求公网首页及其余五页，响应正文与本地文件逐字节一致。Gitee 发行页返回 200，可见 FansonIME v0.8.1。
- 用户已确认官网验收完成。部署检查未单独执行浏览器视觉与触控测试，未下载或安装 APK，未改变应用运行时。
