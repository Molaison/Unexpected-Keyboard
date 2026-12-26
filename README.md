# Unexpected Keyboard [<img src="https://hosted.weblate.org/widget/unexpected-keyboard/svg-badge.svg" alt="État de la traduction" />](https://hosted.weblate.org/engage/unexpected-keyboard/)

**豆包版**　[下载最新正式版](https://github.com/Molaison/Unexpected-Keyboard/releases/latest) · [中文输入、剪贴板与 Termux 操作指南](doc/ui-redesign/README.md)

已安装 2.1.3 的用户可在应用首页点「检查更新」，再点版本按钮下载并覆盖安装。请保留旧版，避免丢失设置、固定片段和用户词库。

---

⚠️ Google wants to kill the open-source Android community.

See [keepandroidopen.org](https://keepandroidopen.org/) and the [F-Droid blog](https://f-droid.org/en/2025/09/29/google-developer-registration-decree.html).

---

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
     alt="Get it on F-Droid"
     height="80">](https://f-droid.org/packages/juloo.keyboard2/)
[<img src="https://play.google.com/intl/en_us/badges/images/generic/en-play-badge.png"
     alt="Get it on Google Play"
     height="80">](https://play.google.com/store/apps/details?id=juloo.keyboard2)

Lightweight and privacy-conscious virtual keyboard for Android.

https://github.com/Julow/Unexpected-Keyboard/assets/2310568/28f8f6fe-ac13-46f3-8c5e-d62443e16d0d

The main feature is that you can type more characters by swiping the keys towards the corners.

This application was originally designed for programmers using Termux.
Now perfect for everyday use.

This application contains no ads and is open source.

Slide from a key toward a corner to enter its secondary symbol. Tap the four-loop
icon above the keys to open the tools menu, then tap the gear for settings.

### Doubao edition

Get the [latest release](https://github.com/Molaison/Unexpected-Keyboard/releases/latest)
to update the Doubao edition in place. The screenshots show Android 10 and 15.
See the [keyboard and Termux guide](doc/ui-redesign/README.md).

| Pinyin | Nine-key Pinyin | Custom toolbar |
| --- | --- | --- |
| ![Pinyin suggestions](doc/ui-redesign/screens/pinyin.png) | ![Nine-key input in dark mode](doc/ui-redesign/screens/nine.png) | ![Toolbar editor](doc/ui-redesign/screens/toolbar.png) |
| **Termux** | **Programming symbols** | **Paste one line** |
| ![Ctrl, Alt and arrow keys](doc/ui-redesign/screens/terminal.png) | ![Programming symbols in Termux](doc/ui-redesign/screens/symbols.png) | ![Multiline command preview](doc/ui-redesign/screens/commands.png) |

## Help translate the application

Improve the application translations [using Weblate](https://hosted.weblate.org/engage/unexpected-keyboard/).

[<img src="https://hosted.weblate.org/widget/unexpected-keyboard/multi-auto.svg" alt="État de la traduction" />](https://hosted.weblate.org/engage/unexpected-keyboard/)

## 中文输入、剪贴板与 Termux

[GitHub Releases](https://github.com/Molaison/Unexpected-Keyboard/releases/latest)
提供签名的豆包版 APK，包名为 `com.molaison.unexpectedkeyboard.doubao`。
正式版打开首页时每天自动检查一次更新，也可随时手动检查。发现新版后，
点版本按钮在浏览器下载，再打开 APK 由 Android 确认安装。

开发者可以用 `./gradlew assemblePreview` 构建独立的 **Unexpected Keyboard · Preview**。
预览版与正式版可以并存，设置、固定片段和用户词库相互独立。

本分支提供 **26 键全拼和九宫格拼音**。点中英键切换语言，点工具栏的键盘图标
选择布局。输入时，拼音和候选在工具栏原位出现。左右划动浏览候选，点下箭头
展开多行。支持声母简拼、全拼混输、常见
模糊音和错序、邻键、多按字母的容错候选，如 `zg`、`zongguo`、`zhognguo`
都能选出「中国」。空格选择首选，回车原样输入拼音，`v` 输入 `ü`，`m` 键左下角是隔音符号
`'`。密码与数字输入框保持直接输入，电子邮件和网址默认使用英文。

中文输入使用 AOSP 拼音解码器和雾凇拼音的 **545,441 条字词及读音**，
词库随 APK 提供，支持整句、分词选字、后续词联想和本地用户词库。
来源、许可证、使用说明和验证记录见 [中文全拼说明](doc/Chinese-Pinyin.md)。

长按工具箱图标可以自定义工具栏，把固定片段、文字编辑或终端快捷键放到手边。

**剪贴板**会短暂显示刚复制的文字，点一下即可粘贴。点剪贴板图标能固定片段，
打开「连贴」可以连续粘贴、移动光标和退格。最近历史默认关闭。

**Termux** 默认英文，自动显示 Esc、Tab、Alt 和方向键。点 `>_` 切换终端键行，
长按打开 F1–F12 和导航键。如果已经启用 Termux 的附加按键，可以在「终端工具栏」
改选 Ctrl 组合键。终端里粘贴多行命令会先预览，可以只粘贴其中一行。
详见[键盘与终端操作指南](doc/ui-redesign/README.md)。

**豆包语音**需要联网。点麦克风开始，点「完成」结束。也可以按住空格说话，
松开结束，按住上滑可取消。识别流程和历史验证记录见[豆包语音说明](doc/Voice-Input.md)。

## Contributing

For instructions on building the application, see
[Contributing](CONTRIBUTING.md).

## Acknowledgement

The [NLnet foundation](https://nlnet.nl/) funded the work on the spell checking feature.
