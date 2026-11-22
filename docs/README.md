# 文档导航

0.6.0 五笔常用词与韩语汉字转换：[实现及扩展维护](technical/LEXICON_AND_HANJA.md)、[技术方案](technical/proposals/2026-11-22-lexicon-and-hanja.md)、[实际验证](validation/VALIDATION-0.6.0.md)。真机待用户验收。

当前开发版 **0.5.3 / 25** 修复长按退格删空后持续删除，以及宿主周边位置不可用时英文补全遗漏首字母；英文候选新增 English、England 等常见专名的规范大小写。新增对应回归及真实光标/选区检查；实际验证和未验证项见 [0.5.3 验证](validation/VALIDATION-0.5.3.md)。用户已反馈问题修复并授权提交本轮改动，未授权推送。

新增[静态官网维护](technical/OFFICIAL_WEB.md)与[本地预览入口](../official_web/index.html)：六个原生 HTML 页面，未部署，待用户审阅；[实际检查及浏览器验证限制](validation/VALIDATION-0.5.2.md#2026-11-14-官网开发补记)。

此前 **0.5.2 / 24** 新增 [候选按需显示与离线图标说明](technical/CANDIDATE_PERFORMANCE.md)，保留完整候选和前缀补全，展开按每批 40 条开放并回收控件。实际验证见 [0.5.2](validation/VALIDATION-0.5.2.md)，用户已于 2026-11-14 确认真机验收通过并授权提交，未授权推送；下方保留历史记录。

此前 **0.5.1 / 23** 新增 [个人 JSON 备份](technical/PERSONAL_BACKUP.md)，四类内容双向可选、缺失类别禁用，无新权限或依赖。当前实际检查与限制见 [0.5.1](validation/VALIDATION-0.5.1.md)；用户已于 2026-11-13 确认真机验收通过并授权提交，未授权推送。下方为历史验收状态。

此前开发版本 0.5.0 / 22，新增 [全拼与五笔临时拼音](technical/PINYIN_INPUT.md)，用户已确认本版真机验收通过并授权提交，未授权推送，实际状态见 [0.5.0 验证](validation/VALIDATION-0.5.0.md)。下方为历史验收记录。


产品文档解释功能与交互，技术文档解释代码如何实现，版本验证记录保存当次验收证据。新增功能时需要同步维护对应技术章节，不能只在版本记录里追加说明。

## 技术文档

2026-11-12 英韩功能键引号与句号问号已获用户真机验收和提交授权，另按要求添加设置页项目超链接；实际检查见 [英韩补记](validation/VALIDATION-0.4.2.md#2026-11-12-英韩功能键引号补记) 与 [链接补记](validation/VALIDATION-0.4.2.md#2026-11-12-项目链接与提交)。下段为上一轮验收记录。

从 [技术文档入口](technical/README.md) 开始阅读。当前同步 0.4.2 英语句首大写与缩写，本版 144 项 JVM、43 项专项模拟器检查及零问题 Lint 通过，已覆盖安装真机，用户于 2026-11-11 确认最终验收通过并授权提交，未授权推送；0.4.1 已真机验收，0.4.0 长期词频体验继续观察。历史验收不代替本次检查。

| 文档 | 解决的问题 |
| --- | --- |
| [架构与运行时](technical/ARCHITECTURE.md) | 模块职责、依赖、初始化、线程归属、生命周期和实现决策 |
| [输入链路与引擎](technical/INPUT_PIPELINE.md) | 按键到上屏、四种引擎、会话隔离、回车、退格和光标处理 |
| [界面与面板](technical/UI_AND_PANELS.md) | 顶部行、候选测量、面板状态、emoji 搜索、弹层和事件入口 |
| [数据与隐私](technical/DATA_AND_PRIVACY.md) | 数据库结构、设置键、资源生成、缓存、剪贴板和持久化边界 |
| [开发与验证](technical/DEVELOPMENT.md) | 构建命令、测试分层、修改入口、排查顺序和交付记录 |
| [主键盘长按维护](technical/KEYBOARD_SHORTCUTS.md) | L 角标、PC 数字行、开关双态标点、中文引号及光标安全条件 |
| [英语输入维护](technical/ENGLISH_INPUT.md) | 句首判断、三状态 Shift、取消/位置回调、缩写表及性能/隐私边界 |
| [离线全拼与临时拼音](technical/PINYIN_INPUT.md) | 正式/临时共用引擎、Z 切换屏障、只读数据、许可和维护 |
| [五笔本地词频](technical/WUBI_FREQUENCY.md) | 衰减算法、参数、来源与简繁、内存容量、隐藏保存、并发与清空、迁移和维护 |
| [待改进事项](technical/KNOWN_GAPS.md) | 已确认的实现限制、测试缺口及后续优化的验收方向 |
| [技术方案模板](technical/PROPOSAL_TEMPLATE.md) | 新增功能或跨模块改动前，如何记录设计与验证计划 |
| [命名与兼容性](technical/NAMING.md) | FansonIME 的现行写法、应用身份与历史标识保留范围 |
| [项目开发约定](../AGENTS.md) | 修改前阅读文档、实施边界、文档同步与验证要求 |

## 产品、版本与资料

| 文档 | 用途 |
| --- | --- |
| [项目 README](../README.md) | 项目介绍、功能范围、快速构建与交付入口 |
| [产品设计与历次修订](DESIGN.md) | 需求、交互约定及早期设想；历史章节应结合后续修订阅读 |
| [版本记录](CHANGELOG.md) | 用户可见功能与修复的版本归属 |
| [验证记录索引](validation/README.md) | 所有版本的验证证据，统一存放在 `docs/validation/` |
| [0.4.2 验证记录](validation/VALIDATION-0.4.2.md) | 英语句首/缩写、L 裁切修复和三语数字/标点长按；本版实际验证、历次修订与最终真机验收状态 |
| [0.4.1 验证记录](validation/VALIDATION-0.4.1.md) | 轻震动滑动条、保存/预览、硬件退化与作者邮箱 |
| [0.4.0 验证记录](validation/VALIDATION-0.4.0.md) | 五笔词频、独立清空、增量迁移及性能实测；真机确认生效，长期体验继续观察 |
| [0.3.3 验证记录](validation/VALIDATION-0.3.3.md) | 原版符号自动返回及 2026-11-10 同版本字根修正的独立验证状态 |
| [0.3.2 验证记录](validation/VALIDATION-0.3.2.md) | 地球快捷切换与默认语言的构建、回归及设备状态 |
| [0.3.1 验证记录](validation/VALIDATION-0.3.1.md) | 已验收版本及 IDE 本地配置恢复记录 |
| [0.3.0 验证记录](validation/VALIDATION-0.3.0.md) | 韩语版本与命名整理的历史验证 |
| [初版验证记录](validation/VALIDATION.md) | 0.1.0 的历史证据；其他版本见 [验证记录索引](validation/README.md) |
| [第三方声明](THIRD_PARTY_NOTICES.md) | 数据、字体、作者、许可及转换说明 |
| [截图目录](screenshots) | 各版本的界面验收截图 |

代码行为以源码为准；技术文档出现偏差时，核对源码、测试和产品要求后一起修正。历史验证记录不代表本次重新运行，也不自动代表后续版本仍已通过。
