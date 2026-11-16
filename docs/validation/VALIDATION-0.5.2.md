# 0.5.2 / 24 验证记录

日期：2026-11-13—14；基于 `b85d1a0`。范围：[候选显示性能和离线键盘图标](../technical/CANDIDATE_PERFORMANCE.md)。

状态：电脑端验证完成，已按用户授权于 2026-11-14 覆盖安装真机；用户同日确认验收通过并授权提交，未授权推送。

## 实际执行

- `tools/build_debug.ps1 -Offline`（PowerShell -NoProfile -ExecutionPolicy Bypass）：构建、资源校验、163 JVM（0 failures）、测试 APK 和零问题 Lint 通过。新增布局惰性探测 3 项、分页边界 4 项。
- 迁移图标资源目录时，增量合并曾漏掉新的 mipmap，资源链接失败；执行 `gradlew.bat :app:clean --offline --console=plain` 后再运行构建脚本，78 项任务全部执行并通过。未改 Gradle 模块或 IDE 配置。
- `tools/test_emulator.ps1 -Serial emulator-5580 -Focus candidates`：首轮修正后 8 组通过；追加竞态修复后，最终包 9 组通过，脚本退出 0，INSTRUMENTATION_CODE: -1，无 failure。仅指定隔离 API31 AVD，脚本仍校验 qemu，不用于真机。
- `tools/test_emulator.ps1 -Serial emulator-5580`：185 项完整回归通过，退出 0、INSTRUMENTATION_CODE: -1，无 failure。该轮主 APK SHA-256 为 `960ccd0bd78868f7e5a860bb6efa73c41bb805a0244a5d79a255ea146a32fe4c`。其后只追加旧展开残留时的失效/关闭处理，最终包重新运行上述 9 组候选和下述 48 项拼音专项；不将该轮 185 项描述为在最终字节包上重新执行。
- `tools/test_emulator.ps1 -Serial emulator-5580 -Focus pinyin`：最终包 48 项通过，退出 0、INSTRUMENTATION_CODE: -1，无 failure，包含实际拼音、临时模式、原 FIFO 正文提交/会话与搜索隔离。最终构建仍为 163 JVM、0 failures / 0 errors、零问题 Lint。

## 测试中发现与修正

首轮专项在重复绑定离屏测量 Button 时触发 API31 TextView 的 LayoutParams 空指针，已为探针和复用单元预设参数。对应真实多候选重复测量/展开复用检查继续回归。

滚动锚点用例最初把首屏定位到旧页物理末尾以下，系统正常钳制至末尾，修正为仍有余量的第 9 行偏移 -17px；随后针对每批增加验证原行/像素偏移保持。另修正测试对 scrollListBy 的误用：平台一次调用限制位移，测试改为多次逐屏滚动后观察下一页，未通过改变产品分页行为绕过断言。

首轮完整回归在测试弹窗关闭后立即请求输入法，框架记录 EditText 尚未 served 而忽略 showSoftInput；测试补齐编辑框焦点、窗口焦点与 isActive 的就绪等待，再启动本轮完整回归。没有修改产品输入时序绕过测试。复用箭头同时更新 tooltip 与无障碍名称，专项核对展开后文字一致。

原生图标初轮圆形预览中徽标靠边，调整原创路径至安全区域；最终图标在 API31 实际以 AdaptiveIconDrawable 加载，240/128/64/48px 与单色矢量预览已导出并目视核对，无边缘截断。单色层原生渲染不冒充 Android 13+ 启动器主题验收。

完整回归后补查到边界：新字母在 worker 查询中，用户立即展开上一快照；查询返回虽然设置 expanded=false，旧列表仍可能附着。新增同一主线程回合内“输入 i 后展开”的用例，修复前明确记录新编码已显示而 old_expansion_attached_after_new_result=true，并在关闭旧列表断言超时，捕获实际缺陷。修复在 renderCandidates 中立即 invalidateSnapshot，禁用旧选择/加载，再按实例身份合并关闭；保留正文发布和 FIFO，避免选择后双重重建。最终该用例在拼音 zh→zhi 与五笔 w→wq 两路径均记录 false 并通过，新输入保留。

这组新增测试还修正了自身时序前置：等候选箭头完成布局后点击；同语言 restartInput 通过隐藏/重新显示键盘形成会话屏障，避免把旧会话或尚未就绪的按键当成新输入。不改变产品线程、添加睡眠或修改引擎规则来绕过测试。

## 实际覆盖与限制

专项首轮修正后 8 组通过：固定 zhi/shi/qi/wei 的精确数与 pinyi 前缀补全；普通条只创建 4 个可见候选按钮并在展开时复用；40→80→125，固定滚动锚点不跳；末项及回收后首项可选；关闭取消回调/旧按钮、新快照隔离；读音两列与完整横滑；真实拼音输入选择第 40 条后项目；原生自适应图标。完整回归包含这 8 组，最终候选专项增加上述竞态后共 9 组通过。图标原创，无外部素材、依赖、权限或个人库迁移；临时 Z Toast 每次 show 的现状保持。

[新图标原生尺寸预览](../screenshots/60-offline-keyboard-icon-0.5.2.png) 与 [大量拼音候选首屏](../screenshots/61-pinyin-recycled-candidates-0.5.2.png) 已目视检查。候选视口末行允许部分显示并继续滚动，按钮文字与三列布局正常。

## 性能对照与最终产物

同一隔离模拟器、固定公开词库、同样 320dp 测量宽度，每项先预热两次再取五次中位数。旧策略在测试中复现全量候选按钮创建和自然宽度测量，新策略执行普通候选条 submit/measure/layout。均不含 SQL、输入排队、宿主编辑和实际显示帧，不是对历史 APK 或真机整体延迟的直接测量。

| 固定用例 | 总候选 | 旧全量策略中位数 | 新普通条中位数 | 新可见按钮 |
| --- | ---: | ---: | ---: | ---: |
| zhi | 604 | 67.29ms | 0.96ms | 4 |
| shi | 404 | 46.50ms | 1.05ms | 4 |
| qi | 536 | 56.14ms | 1.27ms | 4 |
| wei | 434 | 50.66ms | 0.92ms | 4 |

125 项合成展开初始开放 40 项，首屏附着 12 个按钮；滚动后控件有界并可选末项。原始报告见 [本版性能 JSON](candidate-performance-0.5.2.json)，只含固定/合成用例与非敏感指标。

最终归档 `dist/FansonIME-0.5.2-debug.apk`，32,357,756 字节，SHA-256 `81eb3a5e977cbd8f592932c9af2f43060981be128edfb5e0a850dd26045514a2`，附 `.apk.sha256`；与最终 9/48 项专项的主包相同。aapt 核对应用 ID com.fanson.ime、versionName 0.5.2 / versionCode 24、minSdk31 / targetSdk35，权限仅 VIBRATE；apksigner 验证有效，证书 SHA-256 保持 `ab6097e0e833022396da5aa6d697e8b065dee781ff64ac16c586105e764d4ba2`。逐项对照 data_info.json 的 APK 内全部已登记 assets 哈希一致，Git 无词库或个人库 schema 变化。

性能报告也保留在指定模拟器 externalCacheDir/qa/candidate-performance-0.5.2.json；仅比较主线程构建与测量策略，不代表真机首帧、连续输入总延迟或整机性能。Android 13+ 实际主题图标、其他厂商启动器、release 与长期使用未验证。

## 2026-11-14 真机覆盖安装

续接核对：使用 Python `hashlib`/`zipfile` 重新核对最终归档 APK 的字节数、SHA-256、旁置哈希文件及 `data_info.json` 登记的全部内置资源，全部一致；`git diff --check` 返回 0，扫描本轮修改/新增 Markdown 的本地链接无缺失。此轮仅补齐记录与静态核对，未重复安装或在真机执行测试。

用户本轮已明确授权验证后安装真机，执行前再次告知。目标为已核对的唯一在线真机 NOH_AN00 / API31，原版本 0.5.1 / 23；仅从 pm path 返回的代码路径拉取 base.apk 到忽略目录 `.local/phone-before-0.5.2-base.apk`，验证证书与新包一致。未读取个人库、正文或剪贴板。

执行 `adb -s <本轮已核对的真机序列号> install -r dist/FansonIME-0.5.2-debug.apk`（设备序列号在共享记录脱敏），返回 Success。随后同一目标 `dumpsys package com.fanson.ime` 核对 versionName 0.5.2 / versionCode 24、lastUpdateTime 2026-11-14 00:13:35。没有卸载、清数据、在真机执行测试脚本、切换默认输入法或注入正文；采用保留数据的覆盖更新。

## 2026-11-14 用户验收与提交授权

用户反馈“已经验收通过了，真机没问题哦，提交代码吧”，确认本版真机验收通过并授权提交。该反馈属于用户实际体验，不扩展为 Android 13+ 主题图标、其他设备或长期量化验证。提交前仅同步验收记录并复核差异、文档链接和待提交文件；未修改已验收的应用代码，未重新构建、安装或重复测试。未授权推送。

## 2026-11-14 用户正式包与 JSON 迁移反馈

用户报告已发布其自行构建的 `app/release/FansonIME-v0.5.2.apk`，在手机上卸载 Debug 版、安装正式版，再通过 JSON 导入恢复个人数据，“完全没问题”。这是用户执行与反馈，代理本轮未重新安装、读取个人 JSON、核对该 release APK 的哈希或独立执行升级测试，不把此前 Debug 检查套用到 release 字节。

## 2026-11-14 官网开发补记

用户授权在仓库 `official_web/` 本地开发纯静态官网，待其确认后另行提交。六页：首页、特色功能、隐私承诺、五笔故事、下载与使用、许可来源；静态 HTML/CSS/JavaScript，无框架、构建、包安装或服务端。站内使用相对链接，下载统一指向用户指定的 Gitee 发行页。未改 Android 运行时、权限、依赖、资源或版本，未操作手机、提交、推送或部署。

### 本轮执行

- `python official_web/tools/verify_site.py`：通过，6 个 HTML 页面；167 处本地链接/资源/锚点；4 张截图来源 SHA-256 一致；临时本机 HTTP 服务对 26 个页面/资源请求均返回 200 且非空，HTML MIME 正常。服务仅绑定 `127.0.0.1` 随机端口，检查后已关闭，不请求第三方站点。
- 检查覆盖 HTML 标签闭合、唯一 ID、单个 h1/main、标题/描述/语言、图片 alt/尺寸、CSP 的禁连接与对象规则、无自动远程图片/脚本/字体，无 fetch/XHR/WebSocket/浏览器存储/Cookie API。确认脚本仅用于菜单，具备 aria-expanded、Escape 和焦点返回代码；静态存在不等于已验证真实交互。
- `node --check official_web/assets/site.js`：退出码 0，脚本语法检查通过。
- CSS 以本机脚本整理为可读规则块，括号与引号配对正常；设置移动/平板断点、键盘焦点样式和减少动态效果偏好，不据此宣称浏览器布局已通过。
- 本轮通过资料检索重新打开新华社、王永民访谈及 2024 公民实验室报告，官网为原创概述与观点，附原始链接，没有复制文章全文或新闻图片。

### 素材、内容与边界

四张公开/合成模拟器截图从仓库原字节复制，图注标明 0.2.0/0.3.3/0.4.2/0.5.0 的历史来源，CSS 裁切显示，不冒充本轮截图。来源记录在 [`ASSET_SOURCES.json`](../../official_web/assets/ASSET_SOURCES.json)，保留字体/码表/读音的适用署名与完整许可。网站图标为既有原创几何图形的 SVG 改写，无新增外部素材或字体文件。

内容按本地词频公式、Z 长按代码、Manifest 与个人备份契约核对；明确永不联网为长期原则，本地记录范围、剪贴板、目标应用和用户主动选择云文件提供方的边界分别说明。广告推荐仅为情境，不作为输入法泄漏证据；历史漏洞研究明确日期与受测范围，不宣称今天所有产品状态。不声称唯一算法、三天熟练、绝对安全或人物背书。

### 未验证与验收状态

尝试 `cua.getState()` 获取浏览器验证通道，返回原生 pipe 不可用（os error 2）且 browser access host 不可用，没有可用浏览器表面。因此**未进行**真实桌面/手机渲染、触摸/键盘菜单、禁用 JavaScript、实际网络请求监测、缩放/横向溢出或无障碍工具检查；HTTP 与静态结构不替代这些检查。远程发行页及其他外链可用性不在本机脚本覆盖范围；本轮没有确定托管域名、访问日志策略或上线。

本地入口 [`official_web/index.html`](../../official_web/index.html)，[预览命令与维护说明](../../official_web/README.md)。待用户预览反馈后再调整，不在本轮自动提交或发布。最终 `git diff --check` 退出码 0（仅提示本机 Git 行尾转换，无空白错误）；扫描本轮修改及新增 Markdown 的 250 处本地文件链接，无缺失。官网共 27 个文件、约 1.2 MB，检查不包含个人数据、签名或 APK；Git 变更未涉及 `app/`。本次不重复执行 Android 构建或历史测试。

### 同日审阅修订：新标签下载、B 键字根与国内新闻来源

用户要求保留官网页面、替换 P 键截图，并在加拿大研究之外补充可供国内读者核对的官方新闻出处。本轮完成：

- 六页共 20 个下载入口（导航站内下载页及 Gitee 发行页链接）均加 `target="_blank" rel="noopener noreferrer"` 与新标签提示；下载页说明同步。无需脚本打开窗口。
- 字根示例改用 `docs/screenshots/43-corrected-roots-b-0.3.3.png`，原字节复制到官网 `roots.png`，同步 B 键 alt、图注及资源来源记录；SHA-256 `4f23bb53480af176f76b8a157155dd6dccc3de5dbac1d73e1c69cabeed754fc4`。未修改仓库原始截图或申请新素材。
- 隐私页在境外研究之前增加央视网 2021-05-01 [报道](https://news.cctv.com/2021/05/01/ARTIxpvlSWz5gyywwURpvQha210501.shtml)，并附[国家网信办原始通报](https://www.cac.gov.cn/2021-04/30/c_1621370239178608.htm)。本轮通过 Web 工具打开两页，核对标题、发布日期、输入法等 App 的检测范围及整改要求；不将总共 33 款 App 写成 33 款输入法，也不把它说成 315 晚会报道。许可来源页同步出处，未复制新闻图片或全文。
- 加拿大研究保留并标记境外链接与访问限制。国内违规收集使用通报、境外传输漏洞研究和广告情境分别说明，保留历史适用范围；Web 工具能够取得正文不等于已从用户所在网络或全部大陆网络验证可达性。

本轮重新执行 `python official_web/tools/verify_site.py`，6 页、167 处本地链接/资源/锚点、4 个资源哈希、26 个本机 HTTP 请求全部通过。另通过一次性标准库 HTMLParser 核对全部 20 个下载入口的新标签及 rel 属性，比较 B 键原图字节/哈希/图注，并确认隐私页与许可页均含国内两条出处，全部通过；`git diff --check` 退出码 0，仅有行尾提示。未变更 JavaScript 或 Android 应用，未重复旧语法/应用测试。

延续前述浏览器通道限制，本轮未宣称实际标签打开或网页视觉已在浏览器验收。未提交、推送、部署或操作真机。

### 2026-11-15 官网截图更新

按用户要求将首页和特色页中的旧版应用截图全部换成 0.5.2 截图，并为无图功能补充截图图库。只使用项目专用 AVD `.local/avd/fansonIME_API31`（`emulator-5580`，Android 12 / API 31，`ro.kernel.qemu=1`），没有连接或操作真机。

- `powershell -NoProfile -ExecutionPolicy Bypass -File tools\start_test_emulator.ps1 -Sdk E:\Android\SDK -Port 5580`：启动已有项目 AVD；`adb -s emulator-5580 shell getprop sys.boot_completed` 返回 `1`。保留 AVD 既有目录，没有删除/重建。
- `adb -s emulator-5580 install -r dist\FansonIME-0.5.2-debug.apk`：安装成功。APK SHA-256 为 `81eb3a5e977cbd8f592932c9af2f43060981be128edfb5e0a850dd26045514a2`；IME 服务信息为 versionName 0.5.2 / versionCode 24。启用状态原已开启，再选为当前输入法。
- 通过模拟器触摸输入合成的 `qvtf`、`xian`，手动打开字根卡、Z 读音、临时拼音、Emoji、数学、希腊字母和剪贴板面板；以 `adb shell screencap -p /sdcard/<name>.png` 与 `adb pull` 截取。没有运行仪器测试或脚本。
- 更新/新增截图归档：[`62 主键盘`](../screenshots/62-main-keyboard-0.5.2.png)、[`63 B 键字根`](../screenshots/63-root-card-b-0.5.2.png)、[`64 Z 查读音`](../screenshots/64-z-pronunciation-0.5.2.png)、[`65 临时拼音`](../screenshots/65-temporary-pinyin-0.5.2.png)、[`66 Emoji`](../screenshots/66-emoji-categories-0.5.2.png)、[`67 数学符号`](../screenshots/67-mathematics-symbols-0.5.2.png)、[`68 希腊字母`](../screenshots/68-greek-symbols-0.5.2.png)、[`69 剪贴板`](../screenshots/69-clipboard-viewer-0.5.2.png)。均为 1080×1920 PNG；网站资源 SHA-256 与归档原图一致，逐项记录于 [`ASSET_SOURCES.json`](../../official_web/assets/ASSET_SOURCES.json)。
- 剪贴板截图仅含合成字符串 `TESTCODE2026`，未使用个人输入或剪贴板内容。完成后清空模拟器剪贴板与其历史、清除试打框，并关闭临时开启的字根提示；屏幕显示剪贴板 `0 / 10`、键盘字根提示已恢复关闭。完成后以 `adb -s emulator-5580 emu kill` 正常关闭模拟器。
- 特色页新增 Emoji、数学符号、希腊字母和剪贴板四张图，旧版截图说明均改为 0.5.2 / Android 12 AVD。站点浏览器通道不可用，本轮未执行浏览器视觉检查，也未运行网站检查脚本；不据截图生成宣称浏览器布局已验收。未改 Android 源码/版本，未提交、部署或推送。
- 后续按用户提供的“浙ICP备18034075号”在六页页脚加入备案信息；随后依据工信部规章和浙江通信管理局办事说明，将备案号居中显示并使编号本身链接工信部系统。仅做静态 HTML/CSS 和文档核对，未运行网站脚本或浏览器视觉检查，也未部署。

### 2026-11-15 临时拼音截图与手机版裁切修订

用户指出特色页“偶尔借助拼音，继续用好五笔”截图没有显示候选框，并要求检查手机版。核对 `temporary.png` 原图（1080×1920）后确认候选栏完整存在；问题来自 `.crop.temporary` 仅显示原图底部 680px，底部对齐时从候选栏下方开始裁切。特色页移动版继承相同规则，因此也有此问题。

- 桌面临时拼音裁切高度改为原图 1000px；窄屏改为 1120px，均底部对齐，候选栏和键盘都在显示区域内。手机版 `.split` 改为单列后仍使用对应的窄屏裁切。
- 原截图资源未修改。原生浏览器预览通道不可用，因此依据源图和媒体查询/CSS 规则确认裁切范围，未完成实际桌面或手机浏览器渲染检查；未操作真机、未部署或提交。

### 2026-11-15 开源项目链接

按用户要求，将下载页“查看开源项目”按钮设置为新标签打开，并加上 `rel="noopener noreferrer"`，让访客保留官网标签页。静态核对该按钮属性及 `git diff --check`；未运行网站脚本或浏览器视觉检查，未部署或提交。

### 2026-11-16 连续删除与英文首字母补全排查

范围：按用户要求先分析、寻找稳定复现，不修复应用代码。仅修改本排查记录、索引及技术边界说明，未改 Android 源码、既有测试、版本或构建配置，未提交/推送，未连接或调试真机。

环境与实际命令：

- `powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Sdk E:/Android/SDK`：启动原项目专用 `emulator-5580`，保留 `.local/avd/fansonIME_API31.avd`，`adb -s emulator-5580 shell getprop sys.boot_completed` 返回 1。
- `adb -s emulator-5580 install -r dist/FansonIME-0.5.2-debug.apk` 成功；`Get-FileHash dist/FansonIME-0.5.2-debug.apk -Algorithm SHA256` 为 `81EB3A5E977CBD8F592932C9AF2F43060981BE128EDFB5E0A850DD26045514A2`，与本版归档记录一致。选中 `com.fanson.ime/.ime.FansonInputMethodService`。
- 在被忽略的 `.local/repro-20261116/` 创建独立 Java Instrumentation 探针（`Repro.java`、`AndroidManifest.xml`、`run.ps1`），未放入应用源码或既有测试。脚本用 JDK17 javac/jar、SDK34 d8/aapt/apksigner 编译并签署独立 `local.probe` 测试 APK。`powershell -NoProfile -ExecutionPolicy Bypass -File .local/repro-20261116/run.ps1` 安装探针并运行 `adb -s emulator-5580 shell am instrument -w local.probe/local.probe.Repro`；最终返回 `INSTRUMENTATION_CODE: -1`。原始合成结果在 `.local/repro-20261116/result.txt`（本机临时文件，不作为版本受控测试）。
- 探针在 MainActivity 内创建合成 EditText，通过实际字母按钮 `performClick()` 输入、系统 `sendPointerSync()` 发送退格 DOWN/UP。反射仅用于读服务状态、选择英语、在对照组临时改变句首大写内存值及清理捕获的遗留任务。独立编辑器的 InputConnectionWrapper 可选择正常转发或返回 null 的 `getSurroundingText()`。不打印输入原文或候选，仅记录状态、长度和队列布尔值。
- 准备阶段曾遇到临时 Java 文件 BOM 导致编译失败，以及 Instrumentation 启动后 IMMS 仍保留旧绑定导致未找到键盘；已分别改为无 BOM、参照既有 SmokeInstrumentation 在 Activity 附着后重新选择 IME 并强制显示。前述失败不算应用故障或复现结果。最终完整探针执行通过。

删除稳定复现：

1. 英语、自动拼写及句首自动大写开启，空白普通文本框。
2. 点 a，让首字母成为 composing，句首 AUTO 被消费为 LOWER。
3. 按住退格约 650ms（超过 420ms 连发启动阈值），删空后松手。
4. 再点 b；立即可见预编辑长度为 1，240ms 后变为 0。

最终探针 5/5 次复现。松手后每次 `Handler.hasCallbacks(原Runnable)=true`，但 `repeatAction=null`，旧退格 View 已脱离窗口。关闭句首自动大写的 5 次对照中，松手后队列无旧任务，旧 View 仍附着，240ms 后新输入长度仍为 1（0/5 故障）。对照通过临时内存字段实现，不代表实测了设置页面操作。

源码因果：`deleteButton()` 的 Runnable 执行 `deleteKey()` 后无条件 `postDelayed(this,85)`；删空触发 `refreshEnglishCase()` 的 LOWER→AUTO，继而 `renderBody()`→`cancelRepeat()`。此时 Runnable 正在运行，取消只能移除已排队回调并清空引用；回到 run 尾部又重新入队，从而产生未被跟踪的连删任务。后续 UP/CANCEL 再调用 cancelRepeat 已无引用可移除。此路径不依赖中文 worker 积压。定时回调每次读取当前会话/语言，并不绑定原按下事件；跨语言、隐藏后的影响仍需后续专门回归，不能据此视为已实测。

英文首字母稳定复现：

1. 测试宿主正常接受 composing/提交，但让 `getSurroundingText(0,0,0)` 返回 null。
2. 新建输入会话或进入英语，自动拼写开启。
3. 点 a 并等待正常位置回调：正文长度 1，但服务预编辑长度变成 0。
4. 再点 p：正文长度 2，预编辑长度仅 1，即补全从第二个字母开始。

最终探针 5/5 次复现；正常转发周边位置的 5 次对照均保持首字母预编辑长度 1、第二字母后长度 2（0/5 故障）。没有修改补全词库或引擎规则。Android 官方文档明确允许该接口在宿主未实现、无法响应或连接无效时返回 null：[InputConnection.getSurroundingText](https://developer.android.com/reference/android/view/inputmethod/InputConnection#getSurroundingText(int,int,int))。

源码因果：`resetEnglishPosition()` 在 null 时重置为 (-1,-1)，`EnglishEditorPosition.compose()` 对未知位置无法建立预测；首字母后的 `onUpdateSelection()` 因 `matches=false` 进入外部变化分支，实时查询仍为 null 时也不阻止清词，于是 finishComposing 并 reset 英文引擎。分支随后将预测对齐到首字母后的回调位置，因此第二个字母开始正常预编辑。这是正常位置回调被误判，并非词表漏掉首字母。

边界：删除组使用真实长按触摸，字母使用现有按钮点击入口；英文 null 组是可控宿主兼容性复现，尚未证明用户遇到问题的具体应用确实返回 null，也未覆盖 offset=-1、延迟回调、宿主主动调整 composing 等其他可能。没有运行完整 JVM、Lint、资源或历史仪器回归（未改实现，不把旧结果算作本次通过）。两项仍待修复。结束后卸载独立探针并正常关闭本轮启动的项目模拟器，保留 AVD。

用户后续反馈：连续删除问题已由用户在真机稳定复现；英文首字母补全问题仍难以复现。前者增加真机症状证据，但不代表修复验收；后者仅确认受控宿主下存在缺陷路径，实际故障根因仍待核实。本轮未由代理连接或调试真机，继续遵守先分析、不修改代码的要求。
