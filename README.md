# 墨页 · InkScan

**简体中文** · [English](README.en.md)　|　[使用指南](docs/guide.zh-CN.md) · [反馈问题](https://github.com/Ark-Ash/InkScan/issues)

**把一叠手写笔记扫成一份清晰的 PDF。** 墨页会在取景时标出纸边。点快门拍照，检查边框、裁剪和滤镜后再保存。扫描和图像处理都在手机上完成，无需注册。

*An Android document scanner for handwritten notes, with manual capture, on-device edge detection and PDF export.*

**1.1.9-test · 24**　·　Android 8.0+　·　中文 / English　·　作者 [ArkAsh](https://github.com/Ark-Ash)

> **日常扫描推荐标准版。** 扫描文档、试卷和数学笔记，去手写、识别印刷文字或导出 PDF，用标准版就够了。**只有需要框选单条手写数学公式并转成 LaTeX 时，才建议安装公式增强版。** 三个版本的纸张识别和扫描画质相同。公式增强版首次使用模型还需约 110 MB 缓存。

[下载标准版（16.8 MiB）](https://github.com/Ark-Ash/InkScan/releases/download/v1.1.9-test24/InkScan-1.1.9-test24-Standard.apk) · [其他版本和校验值](https://github.com/Ark-Ash/InkScan/releases/tag/v1.1.9-test24) · [正式版](https://github.com/Ark-Ash/InkScan/releases/latest)

**1.1.9 内测**　单页和多页都由你按快门。新增小纸张检测和近距离纸边判断。笔记模式可在缺角处补白并延伸能确认的红色横线。点「保留纸边」可关闭这一步。

导入、识别和导出等菜单已适配深浅主题。参见 [二级菜单说明](docs/Build21.md)。

## 从拍摄到成片

| 文档首页 | 拍后预览 | 调整纸张边框 |
| :---: | :---: | :---: |
| ![首页的扫描与导入入口](docs/screenshots/home.png) | ![保存前预览笔记](docs/screenshots/preview.png) | ![拖动纸张角点时放大边缘](docs/screenshots/edges.png) |
| **裁剪局部** | **切换滤镜** | **全部工具** |
| ![在校正后的页面选取局部](docs/screenshots/crop.png) | ![对比笔记滤镜](docs/screenshots/filters.png) | ![文档与图片工具](docs/screenshots/tools.png) |

截图取自 Android 界面测试，使用示例笔记。实拍效果取决于光线、对焦和纸张状态。

### 第一次扫描

1. **对准纸面。** 进入「拍摄扫描」，四边尽量留出空隙。点字迹对焦，点白色快门拍照。
2. **检查边框。** 在「调边框」里拉正纸张，可切换「智能去背景」与「保留纸边」，再用「微调旋转」按 0.1° 调整。多页模式下，点「继续扫描」保存当前页，再拍下一页。
3. **选择滤镜。** 红线信纸和红蓝批注用「笔记」减轻纸面阴影，浅色细线试试「铅笔增强」，拍证件或彩色照片用「原色」。可放大对照原图，重点检查负号、小数点和上下标。
4. **保存或分享。** 拍后预览可直接导出无损 PNG。高清预览可查看 JPG 像素尺寸。 长按某一页可存入相册。首页多选后，可逐页保存照片、为每份文档分别导出 PDF，或按顺序合并成一个图像 PDF。

从「全部工具」还可进入证件拼版、书籍双页拆分、长图拼接和电子签名。签名支持去白底并另存透明 PNG。

## 选择版本

| 功能 | **标准版** | 精简版 | 公式增强版 |
| --- | --- | --- | --- |
| 安装包大小 | 16.8 MiB | 1.1 MiB | 118.2 MiB |
| 手动拍摄、笔记增强、签名、图片和图像 PDF | 支持 | 支持 | 支持 |
| 整页试读手写短公式、去手写、校对公式 | 支持 | 支持 | 支持 |
| 简体中文与英文印刷体识别、可搜索 PDF | 支持 | 不支持 | 支持 |
| 当前页转 Word、简单表格转 Excel | 支持 | 不支持 | 支持 |
| 票据字段、按题号整理错题、原句摘要 | 支持 | 不支持 | 支持 |
| 框选手写公式转 LaTeX | 不支持 | 不支持 | 支持 |

三版共用应用 ID `ink.scan`，同一台设备选择一版即可。界面语言可在设置中切换，标准版和公式增强版还可单独设置识别语言。手写公式请对照原图检查积分上下限、分式和上下标。

## 文档和隐私

文档保存在应用私有目录，清除数据或卸载前请先导出。原图可能包含裁剪或遮挡掉的内容，分享时请确认选中的是处理后的成片。

三个版本均可离线处理文档。仅点「设置 → 关于墨页 → 检查更新」时，应用联网查询 GitHub 发布版本。主页和安装包下载地址可离线复制。分享或另存时，请核对系统选择器中的接收应用和保存位置。详见[本版说明](docs/Build24.md)。

## 从源码构建

准备 Python 3、JDK 17 或更高版本、Android SDK Platform 35 和 Build Tools 35.0.0。设置 `ANDROID_HOME` 或 `INK_SDK`，确保 `java`、`javac`、`jar`、`keytool` 在 `PATH` 中。在仓库根目录选择一条命令运行。

```sh
python build.py         # 标准版
python build.py --lite  # 精简版
python build.py --ai    # 公式增强版
```

脚本下载并校验依赖，生成 `build/InkScan.apk`。每次构建都会清空 `build/`，如需多个版本，请先移出上一次生成的 APK。首次构建会生成独立的本机签名，请私下备份 `.sign/`。使用不同密钥签名的 APK 无法直接覆盖安装。

[完整使用指南](docs/guide.zh-CN.md) · [测试代码](test) · [源码](src)

## 第三方组件

图标来自 [Lucide](LUCIDE-LICENSE.txt)，二维码使用 [ZXing](ZXING-LICENSE.txt)。标准版和公式增强版使用 [Tesseract4Android 和 tessdata_fast](TESSERACT-LICENSE.txt)。另见 [Leptonica](leptonica_src_leptonica-license.txt-LICENSE.txt)、[libpng](libpng_src_LICENSE-LICENSE.txt) 和 [JPEG](JPEG-LICENSE.txt) 的许可说明。

公式增强版使用 [UniMERNet Tiny 和 ONNX Runtime](ai/MODELS.txt)。纸边分类器使用了部分 [SmartDoc 2015 数据](SMARTDOC-LICENSE.txt)进行训练。

This software is based in part on the work of the Independent JPEG Group.
