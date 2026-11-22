# 0.6.1 验证记录

日期：2026-11-22；版本 0.6.1 / 27；基于已验收提交 `1204286`。范围：韩汉双向及常见简体反查。[方案](../technical/proposals/2026-11-22-reverse-hanja.md)、[维护说明](../technical/LEXICON_AND_HANJA.md)。

本轮按影响范围的验证已完成：178 项 JVM、13 项构建期测试、26 组词库/韩汉专项通过，Debug/Release 构建及 Lint 任务通过。用户随后明确本次无需完整回归，已停止未完成的全量运行，不声明全套通过。随后按用户授权同签名覆盖安装真机 0.6.0 / 26 → 0.6.1 / 27，用户确认本轮真机测试通过并授权提交，未授权推送；不复用 0.6.0 通过数量。以下构建及模拟器记录保留安装前范围，真机安装证据见末节。

## 数据、构建与 JVM（已完成）

实际使用 Python 3.11、JDK 17、项目 wrapper 和离线缓存：

```powershell
python tools/prepare_hanja_data.py
python tools/test_hanja_aliases.py
python tools/test_wubi_builder.py
python tools/verify_assets.py
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:lintRelease --offline --console=plain
```

- 构建期别名测试 6 项、五笔构建测试 7 项通过，使用合成数据。全部 18 个 JVM 测试文件共 **178 项通过**，失败/错误为 0，新增方向、整选区不得局部回退、最长后缀、16 个扩展区码点限制及代理对边界检查。
- 从 Git 基线 `1204286` 取旧 hanja.db，只读逐条比较排序后的 entries，266,569 条读音、汉字、rank、comment 完全一致；非 Hanja 全部资源哈希与基线元数据一致，包括五笔、拼音、英文、读音。
- 内置韩语数据库 user_version=2；新增 167,874 条别名、165,147 个别名键，64 个/词上限的溢出清单为空。核对 韩国/汉字/中国/银行 和 干 的合并多读音；EXPLAIN QUERY PLAN 确认原字形反查走 entries_reverse、别名反查走 reverse_aliases_rank，均为索引 SEARCH，无临时排序树。
- 再次生成韩语资源，数据库、data_info.json 和反向审计 SHA-256 与生成前一致。资源校验通过全部源/产物哈希、SQLite integrity_check、许可一致性和静态隐私/备份边界。首次本地重复性核对脚本仍持有只读 SQLite 连接，Windows 拒绝替换；显式关闭该脚本连接后重跑通过，生产生成器已显式关闭，未因此修改运行时代码。
- Debug、Release/R8、测试 APK 和 Lint 任务通过。Debug Lint 0 issue；Release 0 error、1 条既有 UnusedResources 警告，仍为本次未改的 drawable/ic_launcher.xml。测试代码仍有平台 SHOW_FORCED 弃用编译提示。
- APK 中资源、元数据及全部许可文件逐字节与当前源码产物一致。aapt 核对 Release 为 0.6.1 / 27、原 applicationId、仅 VIBRATE 权限；没有正式签名或安装本版真机。
- Debug APK 68,586,131 字节，SHA-256 `3eda463ecef62077db686a7f3d6acc54da7f28e6abb0b80b412b54f064cc5a3a`；未签名 Release 60,936,171 字节，SHA-256 `238d1f631590ffdae1edc0960a63ded4cdfcbbc0fb6d7f59af35d7d23ae375be`。新增反向索引及别名使内置 hanja.db 从 25,710,592 增至 59,424,768 字节，Release 包较 0.6.0 约增加 14.5 MiB；这是本版查询及覆盖能力的空间成本。哈希命名旧运行副本继续保留，不清空个人库。

## 隔离模拟器（专项完成，全量按用户要求停止）

只使用既有 AVD fansonIME_API31、明确序列号 emulator-5580；脚本拒绝物理设备，不删除 AVD。实际命令：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Port 5580
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus lexicon_hanja
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580
```

- 词库/韩汉专项 **26 组通过**，INSTRUMENTATION_CODE: -1，脚本退出码 0。覆盖原正向、常见繁简反查、兼容字、多读音及去重、五组双向往返、转换后继续组字、emoji 前缀选区与扩展区后缀位置、混合/变体/整选区未知词保留、实际光标移动失效、未知位置宿主退出；截图确认“韩文：汉字”与 한자 候选显示正常。
- 原共享检查的损坏 fixture 改为按当前资源哈希精确定位测试副本，以兼容同一保留 AVD 中新旧资源共存；只损坏 cache 内隔离副本，不触碰 IME 的活动词典。产品恢复逻辑不变。
- 曾沿用上一轮扩大验证要求启动默认完整回归；本轮用户明确无需全量后，立即只对 emulator-5580 执行 `am force-stop com.fanson.ime` 和 `am force-stop com.fanson.ime.test` 停止残余 instrumentation，确认对应 adb instrumentation 进程退出。脚本因此以非零结果结束，这是主动中止，不是产品用例断言失败；全量没有最终完整通过结果，不把中止轮或专项结果累加为全套通过。按本次反向查询、简体别名、选区/会话保护的影响范围，以上已完成的专项、资源、JVM 及构建检查作为本轮自动验证结论，不再重跑全量。
- 收尾关闭 emulator-5580，保留既有 AVD；检查文档相对链接及 `git diff --check`。真机仍等待用户另行授权。

本地日志 `.local/build-final-0.6.1.log`、`resource-release-0.6.1.log`、`emulator-hanja-0.6.1.log`、`emulator-full-0.6.1.log`，临时工具与合成界面截图在 .local，不提交。

## 未验证及限制

本版已按末节完成真机覆盖安装，用户随后反馈测试通过并授权提交；仍未系统验证厂商/实际聊天和网页宿主、横屏/大字体设备矩阵、长期耗电与内存。0.6.0 真机反馈不代替本版结果。简体兼容基于锁定数据关系，不保证任意混合简繁、任意汉字串或整句翻译；混合韩汉选区和变体选择符保守拒绝。多读音由用户选词，简体转韩文再转汉字可能得到词典繁体。既有 G01 全局事务回滚限制保留，测试不能保证没有 bug。

## 正式签名真机覆盖安装（2026-11-22）

用户明确授权“安装真机”，操作前已告知。唯一在线设备为 HUAWEI NOH-AN00，明确指定序列号执行；未在真机运行模拟器测试脚本或安装测试 APK。

- 安装前为正式签名 0.6.0 / 26。核对已安装公共 APK 的证书 SHA-256 为 `2411c63623758ac354c9a9aee9837063b59d0b1578762b4cb38ec58d73c2d9b0`；使用仓库外同一正式密钥为本轮已验证的未签名 Release 签名，不重新编译应用。密码只通过子进程环境传递，不写入仓库、日志或命令参数。
- 签名后再次验证证书一致、包名版本及权限，执行 `adb -s <指定真机> install -r dist/FansonIME-0.6.1-release.apk`，返回 Success。未卸载、未清库、未改应用 ID、未使用降级参数。
- 正式 APK 60,949,552 字节，SHA-256 `d6fcbd02c5ea017ce51e2a6d5feac3f2df6d31225cea3fac9aa5d5370103feb0`；文件及校验记录保存在 Git 忽略的 dist。安装后拉取公共 base.apk，与该产物哈希一致。
- 核对安装后为 0.6.1 / 27；UID 10527、首次安装时间 2026-11-14 22:23:59、默认输入法组件均保持，最后更新时间为 2026-11-22 17:02:22。没有读取个人库、输入内容或剪贴板；不以包管理器核对代替用户对个人数据及功能的实际验收。
- 安装前后公共 APK 和包元数据保存在忽略目录 `.local/device-package-0.6.1/`。安装后交由用户手动测试；用户随后反馈“可以了，提交代码吧”。记录为本轮真机验收通过并授权提交，用户未逐项列出所测用例，不扩大为全部宿主或设备矩阵通过；未授权推送。

## 提交前收尾

用户于本轮真机测试后明确授权提交。同步本版产品、版本、技术入口、方案及验收状态，保留全量回归主动中止事实；没有因提交重新扩大测试范围。提交前再次运行 `python tools/verify_assets.py`、文档相对链接和 `git diff --check`，检查暂存文件仅包含本轮源码、测试、内置资源、来源审计及文档，不含本机配置、签名密钥、个人数据、日志或 APK。未授权推送。
