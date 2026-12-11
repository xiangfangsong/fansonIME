# 0.6.3 验证记录

日期 2026-12-11，版本 0.6.3 / 29，基于 `57adffd`。[产品规则](../DESIGN.md)、[词库维护](../technical/LEXICON_AND_HANJA.md)、[剪贴板迁移方案](../technical/proposals/2026-12-11-clipboard-expiry.md)。

## 词库与构建

```powershell
python -X utf8 tools/prepare_data.py
python -X utf8 tools/test_wubi_builder.py
python -X utf8 tools/verify_assets.py
powershell -NoProfile -ExecutionPolicy Bypass -File tools/build_debug.ps1 -Offline
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:lintRelease --offline --console=plain
git diff --check
```

- 两次重建的最终五笔库哈希一致。8 项构建期测试和资源校验通过。清单 1,052 个写法全部可在五笔库找到，新增 436 条。
- 用 Git 基线资源做 SQLite 双向差集，原 355,727 条记录的编码、词面、权重和 stem 保留。查询各旧编码的 `ORDER BY weight DESC,text` 首选，均未变化。108 个原四码唯一编码变为重码。单码最大记录数仍为 89，低于运行时 200 项上限。
- 核对 `rajf` 对应拱墅、`wtsy` 对应余杭，两者均排固定候选第二位。拱墅区 `rjaq`、余杭区 `wsaq`、铜锣湾 `qqiy`、路氹 `khni`、台中市 `ckym`、雷克雅未克 `fdad` 有精确记录。
- 五笔 SQLite 资产从 26,718,208 字节增至 26,742,784 字节，SHA-256 为 `beb138500a00ee5ffb293dcd46b5943b6fdd45f63e14b8a0ec4e2b46955101a9`。其他词典资产哈希保持。
- JDK 17 离线构建生成 Debug、测试 APK 和未签名 Release（含 R8）。183 项 JVM 测试通过，0 失败、0 错误、0 跳过。Debug Lint 无问题，Release Lint 有 1 条既有未使用图标警告。模拟器测试代码有 `SHOW_FORCED` 弃用提示。
- `aapt dump badging` 和 `aapt dump permissions` 核对两种 APK 均为 `com.fanson.ime` 0.6.3 / 29，只有 `android.permission.VIBRATE` 权限。
- 用 Python `zipfile` 比对模拟器 Debug APK 与真机正式签名 Release APK，34 个 `assets/` 条目逐字节一致。

| 构建产物 | SHA-256 |
| --- | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `8d1129aa9fa82f9345821887827257ec37941dd1f42782bfef9fca1e2aa9c30b` |
| `app/build/outputs/apk/release/app-release-unsigned.apk` | `77ed5cc58bdc60a05af7bf95055b6d60a9d67678710c037af03e20d45d2d71ce` |

## 隔离模拟器

使用本项目保留的 API 31 AVD，序列号 `emulator-5580`，仅使用合成数据。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/start_test_emulator.ps1 -Port 5580
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus input_tail
powershell -NoProfile -ExecutionPolicy Bypass -File tools/test_emulator.ps1 -Serial emulator-5580 -Focus pinyin
```

- 首轮在重新打包前结束。最终 APK 的全量回归已运行并通过计算、共享输入、五笔/韩汉、英文回归、候选及备份专项，随后在 `checkPinyinUi` 的按键查找中抛出 `NoSuchElementException`，整轮计为失败。
- 最终 APK 的五笔检查实际输入 `rajf`、`wtsy` 并选中第二候选，覆盖带后缀的地址写法，以及港澳台和国际地名的精确查询。
- `input_tail` 的 123 组检查通过，脚本退出码 0，`INSTRUMENTATION_CODE: -1`。合成 version 1/2 数据库迁移至 3，保留设定、短语、emoji、原本地剪贴板记录及既有词频。可控时钟覆盖 29:59.999、30:00.000、旧时间戳重复读取、主动复制、时钟回拨和重开数据库。
- 给隐藏键盘时的真实系统复制核对了入库时间戳。重新弹出键盘后直接查询 SQLite，确认注入的过期行已删除，未到期行和系统当前内容仍可用。手动清空两处、容量上限、敏感内容及粘贴回归也通过。
- 全拼专项复跑 50 组通过，脚本退出码 0，`INSTRUMENTATION_CODE: -1`。本轮专项未复现全量的按键查找失败。
- 用户真机验收后，用同一 Debug APK 和测试 APK 在 `emulator-5580` 重新执行默认全量脚本。**253 组全部通过**，退出码 0，`INSTRUMENTATION_CODE: -1`。按检查名称对照 0.6.2 的全量报告，本次覆盖并通过了原有全部 249 组，另通过 4 组新增地名、旧库迁移、过期边界和键盘弹出清理检查。整轮复跑未复现初次全量的按键查找失败。

构建和模拟器原始日志保存在本机 `.local/` 下，分别为 `build-final-0.6.3.log`、`emulator-final-0.6.3.log`、`emulator-input-tail-0.6.3.log`、`emulator-pinyin-0.6.3.log` 和最终全量复跑的 `emulator-complete-0.6.3.log`。

## 验收范围

用户已确认真机验收通过，并反馈能输入许多新增地名。历史过期使用系统墙钟，回拨时有未来时间戳的本地历史会被过滤并在弹出时删除。自动清理作用于本地历史，Android 当前剪贴板可通过面板「一键清空」手动清除。

## 正式签名真机覆盖安装

- 用户授权在正式版设备覆盖安装。HUAWEI NOH-AN00（API 31）升级前安装的是 0.6.2 / 28，读取的公开 APK 与本地正式归档哈希一致。
- 对已验证的未签名 Release 使用同一正式证书签名，证书 SHA-256 为 `2411c63623758ac354c9a9aee9837063b59d0b1578762b4cb38ec58d73c2d9b0`。`apksigner verify --verbose --print-certs` 通过，`aapt dump badging` 和 `aapt dump permissions` 核对包名 `com.fanson.ime`、版本 0.6.3 / 29 和 `android.permission.VIBRATE`。签名口令仅经子进程环境传递。
- 签名产物 `dist/FansonIME-0.6.3-release.apk` 为 60,978,224 字节，SHA-256 为 `2d645aaeec0a235ea1bc1e5a8bff6cbc7b6c4204b0be0c6c1522637773f99cf1`，附本地校验文件。
- `adb -s <指定真机> install -r dist/FansonIME-0.6.3-release.apk` 返回 `Success`。核对版本升至 0.6.3 / 29，更新时间为 2026-12-11 22:36:33，应用 UID、首次安装时间和默认输入法保持。安装后的公开 APK 与签名归档 SHA-256 一致。
- 用户验收通过并授权提交。提交前再次运行 `python -X utf8 tools/test_wubi_builder.py` 和 `python -X utf8 tools/verify_assets.py`，8 项构建期测试及资源检查均通过。
