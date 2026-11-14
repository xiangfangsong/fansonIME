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
