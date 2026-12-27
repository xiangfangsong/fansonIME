# 技术文档入口

后续开发主线为输入性能与可靠性。项目永久离线。先读 [输入性能路线图与后续功能计划](2026-12-26-input-performance-roadmap.md)，优先排查聊天窗口首键遗漏和高速连打漏键。[手机五笔 100 字/分钟优化方案](proposals/2026-12-27-input-performance.md)已实施首批调整，见[验证记录](../validation/VALIDATION-0.8.1.md#input-performance-implementation)。用户真机试用确认打字明显加快，持续输入速度待量化。

当前开发版 **0.9.0 / 33** 新增五笔编码反查、添加短语自动取码和「符号 → 短语」列表。详见[设计与实施](../technical/proposals/2026-12-27-wubi-0.9.0.md)和[验证记录](../validation/VALIDATION-0.9.0.md)。

此前 **0.8.1 / 32** 新增[注音与共享中文词库](ZHUYIN.md)。见[方案](proposals/2026-12-12-zhuyin.md)和[验证](../validation/VALIDATION-0.8.1.md)。

此前 **0.8.0 / 31** 新增离线中文整句听写。见 [语音维护](VOICE.md)、[实施方案](proposals/2026-12-12-voice.md) 和 [验证记录](../validation/VALIDATION-0.8.0.md)。

此前 **0.7.0 / 30** 增加独立离线中文手写键盘。内置笔画匹配器提供逐笔候选，复用读音与候选控件，支持原字、简体、繁體输出。见 [手写维护](HANDWRITING.md) 和 [验证记录](../validation/VALIDATION-0.7.0.md)。

此前 **0.6.3 / 29** 补充常用五笔地名，同版本后续修复将系统当前剪贴板和本地历史的有效期统一为 15 分钟。见 [词库](LEXICON_AND_HANJA.md)、[数据与隐私](DATA_AND_PRIVACY.md) 和 [剪贴板修复验证](../validation/VALIDATION-0.6.3.md#2026-12-12-剪贴板过期修复)。

此前 **0.6.2 / 28** 支持默认关闭的算式计算候选。以有界的正文快照计算，在点选时重核对光标和原式。用户真机试用暂未发现问题，已授权提交。见 [输入链路](INPUT_PIPELINE.md)、[方案](proposals/2026-11-29-calculation-candidates.md) 与 [0.6.2 验证](../validation/VALIDATION-0.6.2.md)。

此前 **0.6.1 / 27** 补齐汉字到韩文及常见简体兼容。原正向记录保持，新增反向索引与构建期简体别名；普通韩语组字、worker 归属、个人库及备份协议保持。见 [转换维护](LEXICON_AND_HANJA.md)、[反向方案](proposals/2026-11-22-reverse-hanja.md)、[0.6.1 验证](../validation/VALIDATION-0.6.1.md)。本版已同签名覆盖安装真机，用户确认测试通过并授权提交；未授权推送；下段为 0.6.0 已验收记录。
此前开发版 **0.6.0 / 26** 增加可配置的五笔常用词构建与韩语汉字转换；五笔原查询及词频协议、韩语组字主线程归属保持。新增量、候选变化、目标核对和词库维护入口见 [五笔补充与韩语汉字](LEXICON_AND_HANJA.md)、[技术方案](proposals/2026-11-22-lexicon-and-hanja.md)。实际检查见 [0.6.0 验证](../validation/VALIDATION-0.6.0.md)；已按授权使用同一正式证书覆盖升级真机；用户已确认韩文转汉字和五笔扩词使用正常，并授权提交本轮，未授权推送。下方保留历史记录。 追加完整测试已完成：173 项 JVM、234 组模拟器、7 项构建期检查通过；实际警告和未验证项见本版验证记录。

此前开发版 **0.5.3 / 25** 修复长按退格删空后持续删除，以及宿主周边位置不可用时英文补全遗漏首字母；英文候选新增 English、England 等常见专名的规范大小写。新增对应回归及真实光标/选区检查；实际验证和未验证项见 [0.5.3 验证](../validation/VALIDATION-0.5.3.md)。用户已反馈问题修复并授权提交本轮改动，未授权推送。

2026-11-14 新增独立于应用的[静态官网](OFFICIAL_WEB.md)，代码在 [`official_web/`](../../official_web/README.md)。2026-12-27 已按 0.8.1 更新[线上六页](../validation/VALIDATION-0.8.1.md#web-update)。检查与浏览器验证限制见 [0.5.2 官网补记](../validation/VALIDATION-0.5.2.md#2026-11-14-官网开发补记)。

此前 **0.5.2 / versionCode 24**：普通候选条惰性测量/复用，展开用原生 ListView 每批 40 项按需显示；前缀补全、完整词库及引擎协议保持。新增绿色键盘与划线地球原创矢量图标，无新依赖/权限。实现见 [候选性能](CANDIDATE_PERFORMANCE.md)、[方案](proposals/2026-11-13-candidate-performance.md)，实际检查见 [0.5.2 验证](../validation/VALIDATION-0.5.2.md)。用户已于 2026-11-14 确认真机验收通过并授权提交，未授权推送；下方状态为历史记录。

此前 **0.5.1 / versionCode 23**：新增四类可选 JSON 导入/导出，系统文件选择器不增加权限；短语合并、emoji/词频还原、设置白名单覆盖。实现与线程边界见 [个人备份](PERSONAL_BACKUP.md)、[方案](proposals/2026-11-13-personal-backup.md)，当前实际检查见 [0.5.1 验证](../validation/VALIDATION-0.5.1.md)。用户已于 2026-11-13 确认真机验收通过并授权提交，未授权推送；下方状态保留历史语境。

此前 **0.5.0 / versionCode 22**：新增离线“全拼26键”和五笔 Z 长按临时拼音，五笔词库保持原样。实现规则见 [拼音维护](PINYIN_INPUT.md)、[方案](proposals/2026-11-12-pinyin.md)，用户已确认本版真机验收通过并授权提交，未授权推送，实际执行与限制见 [0.5.0 验证](../validation/VALIDATION-0.5.0.md)。下方保留历史验收，不代替本次结果。

2026-11-12 同版本补充英韩功能键引号：数字行开启时，句号长按 `?`、逗号左侧功能键长按单个 `"`，关闭时保持原布局。用户已确认真机验收通过并授权提交；另按要求添加设置页 Gitee/GitHub 超链接。实际检查见 [英韩补记](../validation/VALIDATION-0.4.2.md#2026-11-12-英韩功能键引号补记) 与 [链接补记](../validation/VALIDATION-0.4.2.md#2026-11-12-项目链接与提交)，下段验收状态属于 2026-11-11 的上一轮中文调整。

这组文档记录 FansonIME 当前代码实现。以下为此前 **0.4.2 / versionCode 21** 的记录，2026-11-11 新增英语句首大写和缩写候选，并修订 L 右上角提示、三语数字行/标点长按及中文成对引号，长按规则见 [维护说明](KEYBOARD_SHORTCUTS.md)，实施与维护见 [英语输入说明](ENGLISH_INPUT.md)，实际验证见 [0.4.2 记录](../validation/VALIDATION-0.4.2.md)。本版 144 项 JVM、43 项专项模拟器检查、资源及零问题 Lint 通过；已覆盖安装真机，用户于 2026-11-11 确认最终验收通过并授权提交，未授权推送。0.4.1 / `8b51b32` 已获用户真机验收；0.4.0 词频长期体验继续观察。词频完整说明见 [维护说明](WUBI_FREQUENCY.md)，命名边界见 [命名约定](NAMING.md)。

后续开发遵循仓库根目录的 [AGENTS.md](../../AGENTS.md)。技术文档已按基线源码核对，但不承诺无遗漏；开始修改前必须核对相关源码和测试，发现偏差时同步修正文档。

2026-11-10 增加 B/L/O/P 字根同版本修正，仍为 0.3.3 / 18；其他键保持。相关界面、资源生成与验证说明已同步，用户已确认本次真机验收通过并授权提交，未授权推送，状态见 [字根修正补记](../validation/VALIDATION-0.3.3.md#2026-11-10-字根修正补记)。本次验证与上段原版验收分别保留。

## 阅读顺序

1. [架构与运行时](ARCHITECTURE.md)：先了解依赖与线程边界。
2. [输入链路与引擎](INPUT_PIPELINE.md)：理解状态如何转为宿主编辑操作。
3. [界面与面板](UI_AND_PANELS.md)：理解显示条件与辅助输入目标。
4. [数据与隐私](DATA_AND_PRIVACY.md)：核对持久化、资源及隐私约束。
5. [开发与验证](DEVELOPMENT.md)：按变更范围选择检查，再查 [待改进事项](KNOWN_GAPS.md)。

## 最先定位的代码

源码根目录为 [`app/src/main/java/com/fanson/ime`](../../app/src/main/java/com/fanson/ime)。

| 问题 | 代码入口 |
| --- | --- |
| 输入框切换、上屏、按键路由、面板切换 | [`FansonInputMethodService.kt`](../../app/src/main/java/com/fanson/ime/ime/FansonInputMethodService.kt) |
| 密码、数字、邮箱、网址字段判断 | [`EditorPolicy.kt`](../../app/src/main/java/com/fanson/ime/ime/EditorPolicy.kt) |
| 引擎契约、五笔状态机、回车策略 | [`WubiEngine.kt`](../../app/src/main/java/com/fanson/ime/engine/WubiEngine.kt) |
| 英文前缀补全、韩语组字 | [`EnglishEngine.kt`](../../app/src/main/java/com/fanson/ime/engine/EnglishEngine.kt)、[`KoreanEngine.kt`](../../app/src/main/java/com/fanson/ime/engine/KoreanEngine.kt) |
| 用户数据和五笔 SQL | [`LocalStore.kt`](../../app/src/main/java/com/fanson/ime/data/LocalStore.kt)，其中同时声明了 `WubiRepository` |
| 数字行/标点长按、L 角标及引号光标 | [长按维护说明](KEYBOARD_SHORTCUTS.md)、`KeyboardShortcuts`、`CornerHintButton`、`PairedQuoteCursor` |
| 候选条布局 | [`CandidateStrip.kt`](../../app/src/main/java/com/fanson/ime/keyboard/CandidateStrip.kt)、[`CandidateRowLayout.kt`](../../app/src/main/java/com/fanson/ime/keyboard/CandidateRowLayout.kt) |
| 设置页面和偏好写入 | [`MainActivity.kt`](../../app/src/main/java/com/fanson/ime/settings/MainActivity.kt) |

新增词频开发优先读 [五笔本地词频维护说明](WUBI_FREQUENCY.md)：参数、来源键、成功反馈、隐藏保存、并发、容量与迁移的完整契约。

## 本文档的约定

- “上屏”指经 `InputConnection` 向宿主提交文字；“预编辑”指仍可被引擎修改的临时输入。五笔和全拼编码保存在输入法内部，英文和韩语的预编辑还显示在宿主 composing 区域。
- “会话”对应服务维护的 `session` 令牌，用于拒绝跨输入框或失效后的异步任务；它不是用户身份，也不落盘。
- “主线程”负责 Android View、宿主编辑操作和英文/韩语状态；“worker”是服务的单线程执行器，负责五笔、全拼与离线资源加载。
- 描述的是已实现行为；建议和未完成能力只放在待改进事项或状态明确的方案中。文档中的实现决策是基于源码整理的当前选择，不追溯虚构的历史讨论。

## 后续如何维护

| 变更类型 | 需要同步的技术文档 |
| --- | --- |
| 生命周期、线程、依赖方向、初始化 | 架构与运行时；必要时输入链路 |
| 引擎规则、提交方式、语言或编辑器适配 | 输入链路与引擎；开发与验证 |
| 顶部行、面板、弹层、候选布局 | 界面与面板；开发与验证 |
| 设置键、表结构、资源版本、持久化范围 | 数据与隐私；涉及兼容性时附迁移方案 |
| 修复已登记限制或新增测试 | 待改进事项；开发与验证 |

小改动直接更新相应章节。新增语言、引入依赖、改变提交协议、迁移数据库或跨模块重构，先按 [技术方案模板](PROPOSAL_TEMPLATE.md) 在 `docs/technical/proposals/` 新建方案；方案注明状态，实现后把稳定规则归入上述文档。该目录在首次有方案时创建。

提交前检查文档中的类名、方法名、默认值、SQL 限制和命令仍与代码一致。功能变化同时更新产品文档与版本记录，测试结果统一写入 `docs/validation/VALIDATION-<版本>.md` 并更新 [验证索引](../validation/README.md)，不要把计划执行的检查写成已通过。
