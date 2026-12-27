# FansonIME 官方网站

纯静态多页面官网，直接维护 HTML/CSS/JavaScript，无构建工具、包管理器、后端或运行时依赖。提供 Android 应用的功能介绍与下载指引，最新版本与更新说明统一以 Gitee 发行页为准，不包含 APK 文件。

## 本地查看

直接用浏览器打开 [index.html](index.html)，或在仓库根目录启动只监听本机的静态服务：

```powershell
python -m http.server 8765 --bind 127.0.0.1 --directory official_web
```

访问 `http://127.0.0.1:8765/`，结束后按 Ctrl+C 关闭服务。无需安装 npm 包。关闭 JavaScript 时正文、链接和原生 FAQ 仍可使用；移动菜单增强为 JavaScript 唯一用途。

## 页面

| 文件 | 内容 |
| --- | --- |
| [index.html](index.html) | 核心原则、实际键盘画面、特色摘要与下载入口 |
| [features.html](features.html) | 长按字根、Z 查读音、临时拼音、本地词频、𣁦扩展字、简繁转换、英文拼写，以及 Emoji、数学/希腊符号、剪贴板等实拍图库 |
| [privacy.html](privacy.html) | 永不联网承诺、本地数据、剪贴板与备份边界、历史研究出处 |
| [wubi.html](wubi.html) | 致敬王永民先生、五笔的历史与当代价值 |
| [download.html](download.html) | Gitee 下载、启用流程、JSON 恢复与常见问题 |
| [licenses.html](licenses.html) | 代码、截图、字根字体、应用资料与文章出处 |

## 维护

- 所有资源用相对路径；支持域名根路径、子目录部署及本地文件打开。导航与页尾直接写入各 HTML，修改共享内容时同步六页。
- 下载统一指向 `https://gitee.com/xiangfangsong/fanson-ime/releases`。导航中的站内下载页与全部 Gitee 发行页入口均以新标签打开，使用 `target="_blank" rel="noopener noreferrer"`，保留原官网页面。页面不固定展示应用版本号或“全新”发布文案；例行发版无需仅为版本号修改官网。功能或兼容性变化时再核对相关描述，截图拍摄版本保留在资源来源记录中，不在网站自动请求版本接口。
- 资源全部本地提供，不用在线字体、CDN、统计、Cookie、浏览器存储或 Service Worker；不调用 fetch/XHR/WebSocket。CSP 禁止脚本连接外部接口；第三方网站仅在点击链接后访问。
- 浏览网页需要向实际托管服务发送页面请求，托管访问日志与应用离线原则分别说明。当前未确定域名和托管方式，不预填虚假 canonical 或站点地图域名；备案号仅按用户提供的登记编号展示，不推断对应域名或托管主体。
- 网页布局在 760px、1050px 等断点适配；尊重减少动态效果的系统偏好，原生 FAQ 支持键盘操作，菜单支持 Escape 返回焦点。
- 应用截图从项目专用 Android 12 AVD 的 0.5.2 / versionCode 24 APK 手动截取；主键盘、B 键字根卡、Z 查读音、临时拼音、Emoji 分类、数学/希腊符号和剪贴板均有实拍，剪贴板只用合成文本。来源、哈希与许可见 `assets/ASSET_SOURCES.json`。
- 隐私案例先列央视网 2021-05-01 的输入法等 33 款 App 通报报道及国家网信办原始通报，再列境外传输漏洞研究并提示访问限制；两者均说明历史范围，不据此推断广告成因或当前产品状态。
- 特色页根据当前码表说明 CJK 扩展 B 字“𣁦”的 Wubi86 编码 `ygag`，并说明宿主字库决定显示效果；展示 53,076 条简繁映射及逐段转换；英文介绍 32 项缩写、句首大写和候选按需选择，不将建议描述为强制替换。
- 面向普通用户的迁移提示只介绍正式版 JSON 备份和恢复，不提开发用途的 Debug 包或签名差异。
- 原创代码、SVG 采用 [Apache-2.0](LICENSE.txt)。截图中的字根字形保留 ARPHIC 许可；[许可页](licenses.html)和[来源/哈希](assets/ASSET_SOURCES.json)随目录分发。

## 检查与部署

在仓库根目录运行：

```powershell
python official_web/tools/verify_site.py
git diff --check
```

检查静态结构、相对链接与锚点、发行页入口、资源哈希、关键隐私限制，以及本机临时 HTTP 服务的返回状态。该检查不代替真实浏览器视觉和无障碍验证。

部署时可直接把本目录作为静态站点根目录，无需 URL 重写或构建。保持 HTML、assets 和 LICENSE.txt 一起分发，勿把应用签名、个人 JSON 或 APK 随意复制到网站目录。[官网](https://ime.fansonx.com/) 已上线。见 [0.8.1 六页更新验证](../docs/validation/VALIDATION-0.8.1.md#web-update)。早期检查见 [0.5.2 官网补记](../docs/validation/VALIDATION-0.5.2.md#2026-11-14-官网开发补记)。
