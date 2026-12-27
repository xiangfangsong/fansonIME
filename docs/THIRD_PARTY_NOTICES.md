# 第三方数据与构建工具

## 0.9.0 五笔反查

[生成脚本](../tools/prepare_wubi_reverse.py)从已校验的 chinese.db 提取五笔编码、单字取码依据，生成 wubi_reverse.db。未引入新来源，派生码表保留 LGPL-3.0 和原词汇适用的署名、许可及修改说明。分发时一并提供原数据、锁定记录和生成脚本，APK 内 WUBI-SUPPLEMENT-NOTICE.txt 已记录加工方式。

## 0.8.1 共享中文词库

`chinese.db` 将 Rime 五笔、万象、THUOCL IT、pinyin-data 与 phrase-pinyin-data 的既有数据按词面合并，并生成独立编码和带调索引。各来源继续适用下列许可。项目补充的两岸词表见 `tools/chinese_regional.txt`。构建入口为 `tools/prepare_pinyin_data.py`，同版本源码、原始数据、锁定记录和转换脚本应随分发提供。APK 内的 `WUBI-SUPPLEMENT-NOTICE.txt` 和 `PINYIN-NOTICE.txt` 记录加工变更。字形转换复用原有 OpenCC 数据。

## 0.8.0 普通话离线听写

- Alpha Cephei 的 [Vosk Android 0.3.75](https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/0.3.75/) 使用 Apache-2.0，AAR SHA-256 为 `ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad`。
- [JNA 5.18.1](https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.18.1/) 选择双重许可中的 Apache-2.0，AAR SHA-256 为 `7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0`。
- [Vosk 中文移动模型](https://alphacephei.com/vosk/models) 使用 Apache-2.0。[原始 ZIP](https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip) 的 SHA-256 为 `3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba`。按原目录解压到 `app/src/main/assets/`，文件内容未修改，逐文件哈希见 `data_info.json`。APK 内附 `licenses/VOICE-NOTICE.txt` 和 `licenses/VOICE-APACHE-2.0.txt`。

## 0.7.0 中文手写

- 笔画中线来自 [Make Me a Hanzi](https://github.com/skishore/makemeahanzi/tree/bddc96d41bef78427ed0e034e9f7e31d71fd1b92) 的 `graphics.txt`，源自 Arphic PL KaitiM GB 与 Arphic PL UKai，遵循 **Arphic Public License**。源轨迹只提取汉字和笔画中线，二进制转换为等距坐标采样。源文件及二进制内含修改说明，来源、复现方式和哈希见 [`third_party/handwriting/`](../third_party/handwriting)。APK 随包提供 `HANDWRITING-ARPHICPL.txt` 和 `HANDWRITING-NOTICE.txt`。
- 单字简繁使用既有 OpenCC revision `556ed22496d650bd0b13b6c163be9814637970ae` 的 `STCharacters.txt` 与 `TSCharacters.txt`。映射数据遵循 Apache-2.0，复用 APK 的 OpenCC LICENSE/AUTHORS。识别器为独立实现。

## 0.6.1 韩汉反查别名

复用本仓库已锁定的 OpenCC `STCharacters.txt`、`STPhrases.txt`（Apache-2.0）关系，为 BSD-3-Clause 韩语词典生成简体及 NFC 兼容字形别名，没有引入 OpenCC 程序代码或新来源版本。保留原词及读音；不改变原 libhangul 词典许可。生成说明在 `third_party/hanja/NOTICE.txt`，APK 内同步 `HANJA-NOTICE.txt`，完整 OpenCC LICENSE/AUTHORS 继续随包分发。别名来源哈希和数量见 `third_party/hanja/reverse-coverage.json`；原锁记录不变。

## 0.6.0 五笔补充与韩语汉字数据

- 五笔补充词汇及词频复用本项目已锁定的 [amzxyz/rime-wanxiang-data](https://github.com/amzxyz/rime-wanxiang-data)，revision `78aff0746503c0b9ab7f0a60e1cc8a7e38247c9c`，CC BY 4.0；仅使用数据，不复制其程序代码。保留原 Rime 单字取码及 LGPL-3.0 边界。筛选、编码、校准与合并修改说明见 `third_party/wubi/NOTICE.txt`，APK 内为 `WUBI-SUPPLEMENT-NOTICE.txt`，既有万象完整许可/署名继续随包。
- 0.6.3 地名自 `tools/wubi_place_names.txt` 人工编选，清单适用 Apache-2.0，五笔86取码及派生产物遵循上述 Rime LGPL-3.0 边界。清单哈希及差异数量见 `third_party/wubi/coverage.json`。
- 韩语汉字词典来自 [libhangul hanja.txt](https://github.com/libhangul/libhangul/blob/23d2cd9d10d516d523d60c562dbcc7ea08139a09/data/hanja/hanja.txt)，revision `23d2cd9d10d516d523d60c562dbcc7ea08139a09`。该词典文件内单独声明 BSD-3-Clause，Copyright (c) 2005,2006 Choe Hwanjin；不复制 libhangul LGPL 程序代码，不使用来源不明确的独立频率表。
- 确定性 gzip 保留源文件，原始/压缩哈希见锁记录；修改为筛选现代音节及纯汉字输出、去重、保留候选顺序并转为 SQLite。完整声明与修改说明见 `third_party/hanja/`，同时打包为 `LIBHANGUL-HANJA-LICENSE.txt`、`HANJA-NOTICE.txt`，关于页可查看。
- 资源没有被改授权为 Apache-2.0；原始数据、构建脚本、来源锁、审计及适用许可证随源码保留。[维护与重建](technical/LEXICON_AND_HANJA.md)。

2026-11-14 官网补充：`official_web/` 仅新增原创网页代码、由项目图标改写的 SVG 及既有模拟器验证截图，不包含词典数据库或字体文件。截图字根字形保留 ARPHIC 许可，网站附字体、码表、读音的适用许可/作者说明；图像按原字节复制，路径及 SHA-256 见[网页资源记录](../official_web/assets/ASSET_SOURCES.json)。[网站许可页](../official_web/licenses.html)链接完整声明与历史/安全研究出处，未复制新闻图片、人物照片、外部图标库或网页字体；原许可边界不变。

项目原创代码和文档采用根目录的 [Apache License 2.0](../LICENSE)。本页列出的第三方内容及其派生产物继续遵循各自许可；项目主许可证不替代其版权声明、署名、源码或数据提供及相同方式共享等适用义务。许可范围见 [项目 README](../README.md#许可证)。

0.5.2 的绿色键盘与划线地球图标为项目自行绘制的原生矢量资源，未使用外部图片、字体或图标库，遵循项目 Apache-2.0。候选列表使用 Android 平台控件，未新增运行时依赖；下列第三方资源、许可及 APK 内声明保持。

## Rime 五笔 86 码表

- 上游：https://github.com/rime/rime-wubi
- 固定 revision：`152a0d3f3efe40cae216d1e3b338242446848d07`
- 来源文件：`third_party/wubi86.dict.yaml`
- 原始作者与修改者见文件头及 `third_party/RIME-AUTHORS.txt`。
- 上游标注许可：LGPL-3.0，完整文本见 `third_party/RIME-LGPL-3.0.txt`，并附 `third_party/GPL-3.0.txt`。
- 本项目的转换：读取原文件的数据段，保留 a-y 的 1～4 码记录；按编码与文本去重；保留词频与 stem；生成 SQLite 查询索引。原始源文件保持原样。
- 原始数据、转换脚本和生成资源均保存在本项目，便于重建或替换码表。许可和作者说明同时随 APK 打包，并可从“关于”查看。

## 离线全拼：万象数据与 THUOCL

- 主库：[amzxyz/rime-wanxiang-data](https://github.com/amzxyz/rime-wanxiang-data)，固定 revision `78aff0746503c0b9ab7f0a60e1cc8a7e38247c9c`，仅使用 `dicts/zi.dict.yaml`、`dicts/jichu.dict.yaml`。依上游 LICENSE-SCOPE，数据采用 **CC BY 4.0**；其程序未授权复用，本项目没有引入其程序/模型或 librime。
- 原作者 amzxyz 与上游贡献者；保留 LICENSE、LICENSE-SCOPE、NOTICE 和源数据。大词表无损 gzip 保存，解压后原始字节哈希及固定 URL 记录于 `resources.lock.json`。
- 补词：[清华大学自然语言处理实验室 THUOCL](https://github.com/thunlp/THUOCL)，固定 revision `a30ce79d895d01ab5132a5c74c29703ff7efb4cc`，仅使用 `THUOCL_IT.txt`，MIT。它不含读音，且数据较早；只补充现有 MIT phrase-pinyin-data 有整词读音的缺词，不猜测多音字排列。
- 自行编写的 `tools/prepare_pinyin_data.py` 校验、规范拼音、保留单字和按原频重取前 250,000 条的词组，补入 38 条 IT 词，生成只读数据库及前缀索引。修改说明见 [`third_party/pinyin/NOTICE.txt`](../third_party/pinyin/NOTICE.txt)，覆盖审计见 `third_party/pinyin/coverage.json`。派生词典继续遵循各自许可，不因项目代码 Apache-2.0 改授权。
- APK 同时提供 `PINYIN-NOTICE.txt`、`PINYIN-CC-BY-4.0.txt`、`PINYIN-LICENSE-SCOPE.md`、`PINYIN-UPSTREAM-NOTICE.md`、`THUOCL-MIT.txt`，复用读音资源的署名与 MIT 许可也保留；均可从设置“第三方数据与许可”查看。不暗示原作者认可本项目。

## Unicode emoji / CLDR

- Emoji 16.0：https://www.unicode.org/Public/emoji/16.0/emoji-test.txt
- CLDR 46：https://github.com/unicode-org/cldr
- CLDR 固定 revision：`e1d37acce5dae468c414172be53b666d58d45be8`
- 许可：`third_party/UNICODE-LICENSE.txt`；同时保留原始文件内说明。
- 转换：选取 fully-qualified emoji 序列，合并中文名称与搜索关键词，区分肤色变体，生成 JSON。面板使用系统字体，不内置第三方 emoji 图像。

## 简繁映射：OpenCC 1.1.9

- 来源：[BYVoid/OpenCC](https://github.com/BYVoid/OpenCC)，revision `556ed22496d650bd0b13b6c163be9814637970ae`。
- 只使用 `STCharacters.txt` 与 `STPhrases.txt` 数据，不嵌入其 C++ 运行库。原文件保留在 `third_party/`。
- Apache-2.0；作者和许可同时保留在项目及 APK 的 `OPENCC-AUTHORS.txt`、`OPENCC-LICENSE.txt`。
- 转换：合并字符及词组映射，移除注释，稳定排序键并保留全部映射值，生成 `traditional.tsv`；手机端独立实现词组优先的最长匹配。

## 离线英文：FrequencyWords 2018

- 作者：Hermit Dave 与贡献者；源自 OpenSubtitles 2018 / OPUS。
- [FrequencyWords](https://github.com/hermitdave/FrequencyWords)，revision `525f9b560de45753a5ea01069454e72e9aa541c6`，`content/2018/en/en_50k.txt`。
- 上游明确将内容许可为 **CC BY-SA 4.0**（代码的 MIT 不用于声明数据许可）。原始文件、README 和完整许可均保留。
- 转换：保留 1～32 字母的小写 ASCII 单词，去重，按原始词频降序及词文字稳定排序，移除计数字段，生成 46,717 词的 `english.txt`。该派生数据继续按 CC BY-SA 4.0 提供。
- APK“第三方数据与许可”提供署名、来源、修改说明和完整许可；项目保留原始数据和可离线重建脚本 `tools/prepare_completion_data.py`。不暗示原作者认可本项目。

## 五笔86字根卡片与专用字体

- 字根键位事实参考 [riku-ri/wubi-kb](https://github.com/riku-ri/wubi-kb)，revision `c65590f6a524fa7cb9459d2095be87d22bd839fc`，逐键来源及校验值见 `third_party/wubi_roots/keys.json`；原始提取表 25 键、258 项保留不变。2026-11-10 通过 `tools/wubi_root_corrections.json` 修正 B/L/O/P，当前 262 项；键位及笔形事实另参考 [五笔拆解查询](https://hantang.github.io/search-wubi/wiki/roots/)及其繁简字根图、[Benber 字根说明](https://wubi.benber.net/guide/roots)，未复制参考图或字体。
- 字形来自上游 font Release 的 `UMingCN-wubi-86-kb.ttf`，原始 SHA-256 为 `4b9d2a7a2473ff39e097565e8906875fbe1097deac7e0891c0b150244d71223a`。该字体以 CJK-Unifonts / AR PL UMing CN 为基础，为五笔特殊字根修改了部分字形。
- 字体按 **ARPHIC PUBLIC LICENSE** 提供。完整许可、原始版权与上游修改声明保存在 `third_party/wubi_roots/`，同时随 APK 打包并在“第三方数据与许可”展示。
- FansonIME 于 2026-11-08 仅保留所需字形并重命名为 **Fanson Wubi Roots**，当时字形轮廓不变；该历史声明与项目名旧拼写保留（见[命名约定](technical/NAMING.md)）。2026-11-10 补齐字形，并从 U+793B（礻）移除末尾右点派生独立的 U+E000，表示“礻去末点／衤去末两笔”；其余现有字形轮廓不变。本次修改声明追加到字体 name 表及 APK 的 `WUBI-ROOTS-NOTICE.txt`。派生字体随 APK 和项目提供，继续按原许可自由复制、修改、再分发，不提供担保。
- `tools/prepare_root_data.py --source-font PATH` 使用 FontTools 4.55.8 校验原始字体并重建 84,952 字节子集；源字体下载地址和校验值见 `resources.lock.json`。构建不会联网下载字体。专用字体仅用于卡片，不影响正文的系统字体。

## 离线候选读音

- 单字资料：[mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data)，revision `fe29ad32bdf352b31a02b9936e537f575432e9a6`，使用 `pinyin.txt`。Copyright (c) 2016 mozillazg，MIT。
- 词组资料：[mozillazg/phrase-pinyin-data](https://github.com/mozillazg/phrase-pinyin-data)，revision `4afa3226ce53c9138b939e83c3bb294dbe0da511`，使用 `pinyin.txt`。Copyright (c) 2017 mozillazg，MIT。
- 原始文件、README 和完整许可保存在 `third_party/pronunciation/`；单字资料的 Unihan 等来源、词组资料的初始来源见各上游 README。固定下载 URL 和 SHA-256 见 `resources.lock.json`。
- `tools/prepare_pronunciation_data.py` 离线生成 `pronunciation.db`：Unicode NFC、按原序稳定去重，保留全部已收录读音；使用现有 Apache-2.0 OpenCC 映射补充繁体词组查询键，原始整词记录优先，不增造读音。
- 最终含 44,440 单字、47,152 原始词组及 33,219 个繁体词组查询别名；覆盖报告在 `third_party/pronunciation/coverage.json`。未知读音不推断，词组未收录时仅提供明确标示的逐字参考。
- 原作者、来源、修改说明及两个项目的 MIT 全文同时随 APK 打包，可从“第三方数据与许可”查看。不暗示资料作者认可本项目。

## Gradle wrapper

标准 Gradle wrapper 脚本及 JAR，Gradle 8.9。脚本保留上游版权与许可头。Gradle 项目：https://github.com/gradle/gradle，许可：https://www.apache.org/licenses/LICENSE-2.0 。

每个下载源的 URL 和 SHA-256 记录在 `resources.lock.json`。更新第三方数据时需同步更新本文件和应用内说明。
