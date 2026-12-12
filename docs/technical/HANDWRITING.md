# 离线中文手写

## 入口与操作

长按地球键，在「ㄓㄨˋㄧㄣ」下方选择「中文手写」。独立的 `handwriting` 语言值可用于默认语言和现有地球回切。画板接收逐笔单字笔迹。每次抬笔尝试更新候选，用户看到目标字即可点选。接受上屏后清空笔迹，宿主拒绝提交时保留笔迹。绘制期间和清空后旧候选失效。

底栏左侧通过原字、简体、繁體按钮弹出三个直接选项。档位存入 `handwriting_output`，初次使用默认原字。其余键依次为撤一笔、清空、空格、退格、回车，均用图标，有独立的无障碍名称。候选显示当前档位的最终单字，切换档位会按现有笔迹重新识别和显示。

## 匹配与候选

`HandwritingRecognizer` 比较输入与标准笔画模板的等距坐标。各模板按输入笔数取前缀，归一化前缀整体的位置和大小，按轨迹距离及未完成笔数给已完成字和预测字排序。匹配阶段允许一次相邻笔交换及额外的尾笔。快写和草写的准确率需在实际设备与不同人的笔迹上继续验证。

识别最多保留 64 个原始匹配。候选先按选定模式做单字转换，再稳定去重，最多向界面交付 24 项。OpenCC 一简多繁会保留各个字形，未收录映射的字形按原字处理，包括简繁共用字。使用现有 `PronunciationRepository` 查询显示字形的拼音，多音字以 ` / ` 分隔。没有读音数据时显示「暂无读音」。首屏用 `CandidateStrip` 的宽度探测和候选按钮池，展开用 `ExpandedCandidateList` 的列表视图回收。

## 线程与数据

主线程接收触摸、画线和处理宿主编辑。`HandwritingController` 使用独立串行线程，从 APK 按需加载模板。待处理任务被新输入替换，已开始的任务可结束，只会发布与当前代数一致的结果。撤销、清空、语言或输入框切换、辅助面板切换和会话结束都会失效旧结果。口令输入没有手写画板。

笔迹仅保留于会话内存，识别和读音无需联网。`tools/prepare_handwriting_data.py` 从固定的 `third_party/handwriting/graphics-medians.jsonl.gz` 离线构建资产。需要从上游复现源中线文件时，可传 `--import-graphics <固定版本 graphics.txt>`，工具会核对原始文件和 Git blob 哈希。简繁映射使用固定版本 OpenCC，许可与来源见 [第三方声明](../THIRD_PARTY_NOTICES.md)。

专项运行 `tools/test_emulator.ps1 -Serial emulator-5580 -Focus handwriting`。见 [技术方案](proposals/2026-12-12-chinese-handwriting.md) 和 [实际验证](../validation/VALIDATION-0.7.0.md)。
