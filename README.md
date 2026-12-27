# 墨页 · InkScan

**简体中文** · [English](README.en.md)　|　[使用指南](docs/guide.zh-CN.md) · [反馈问题](https://github.com/Ark-Ash/InkScan/issues)

**把一叠手写笔记扫成一份清晰的 PDF。** 墨页是一款 Android 文档扫描应用。翻页时自动抓拍，拍完可直接调边框、裁剪、换滤镜。扫描和图像处理都在手机上完成，无需注册。

*An Android document scanner for handwritten notes, with automatic page capture, on-device image processing and PDF export.*

**1.1**　·　Android 8.0+　·　中文 / English　·　作者 [ArkAsh](https://github.com/Ark-Ash)

## 从拍摄到成片

| 文档首页 | 拍后预览 | 调整纸张边框 |
| :---: | :---: | :---: |
| ![首页的扫描与导入入口](docs/screenshots/home.png) | ![保存前预览笔记](docs/screenshots/preview.png) | ![拖动纸张角点时放大边缘](docs/screenshots/edges.png) |
| **裁剪局部** | **切换滤镜** | **全部工具** |
| ![在校正后的页面选取局部](docs/screenshots/crop.png) | ![对比笔记滤镜](docs/screenshots/filters.png) | ![文档与图片工具](docs/screenshots/tools.png) |

截图取自 Android 界面测试，使用示例笔记。实拍效果取决于光线、对焦和纸张状态。

### 第一次扫描

1. **对准纸面。** 点「拍摄扫描」，让纸张四边都留一点空隙。轻触有字的区域对焦。连续扫描时，看到页数增加再翻页。遇到空白页或两张几乎一样的表格，可用快门手动补拍。
2. **检查边框。** 手动拍摄或单页自动抓拍后，先在「调边框」里拉正纸张，可切换「智能去背景」与「保留纸边」，再用「微调旋转」按 0.1° 调整。多页自动抓拍会直接保存，点左下角缩略图即可调整上一页。
3. **选择滤镜。** 红线信纸和红蓝批注用「笔记」减轻纸面阴影，浅色细线试试「铅笔增强」，拍证件或彩色照片用「原色」。可放大对照原图，重点检查负号、小数点和上下标。
4. **保存或分享。** 拍后预览可直接导出无损 PNG。高清预览可查看 JPG 像素尺寸。 长按某一页可存入相册。首页多选后，可逐页保存照片、为每份文档分别导出 PDF，或按顺序合并成一个图像 PDF。

从「全部工具」还可进入证件拼版、书籍双页拆分、长图拼接和电子签名。签名支持去白底并另存透明 PNG。

## 选择版本

| 功能 | 标准版 | 精简版 |
| --- | --- | --- |
| 自动抓拍、笔记增强、裁剪、签名 | 本机处理 | 本机处理 |
| JPG 和图像 PDF | 支持 | 支持 |
| 简体中文和英文印刷体识别 | 内置离线模型 | 需自配视觉 API |
| 本机转 Word、简单表格转 Excel、可搜索 PDF | 支持 | 不支持 |

标准版可在本机筛选票据字段、提取印刷公式行、勾选错题和摘取原文重点句。翻译需要兼容的翻译应用或个人云服务。两版都能在试卷副本上去彩笔和框选擦除。

手写笔记增强用于改善画面。离线 OCR 主要面向印刷体，手写内容和公式请对照原件核对。两版共用应用 ID `ink.scan`，同一台设备选择一版即可。界面可在首页点 **EN** 切换，标准版的识别语言可单独设置。

## 文档和隐私

文档保存在应用私有目录，清除数据或卸载前请先导出。原图可能包含裁剪或遮挡掉的内容，分享时请确认选中的是处理后的成片。

云端功能可选。使用者自行配置兼容 Chat Completions 的 HTTPS 视觉服务，每次确认「上传此页」后才会发送所选页面。服务商决定收费和数据保留规则。详见[使用自己的 AI 服务](docs/guide.zh-CN.md#使用自己的-ai-服务)。

## 从源码构建

准备 Python 3、JDK 17 或更高版本、Android SDK Platform 35 和 Build Tools 35.0.0。设置 `ANDROID_HOME` 或 `INK_SDK`，确保 `java`、`javac`、`jar`、`keytool` 在 `PATH` 中。在仓库根目录选择一条命令运行。

```sh
python build.py         # 标准版
python build.py --lite  # 精简版
```

脚本下载并校验依赖，生成 `build/InkScan.apk`。每次构建都会清空 `build/`，如需两个版本，请先移出上一次生成的 APK。首次构建会生成独立的本机签名，请私下备份 `.sign/`。使用不同密钥签名的 APK 无法直接覆盖安装。

[完整使用指南](docs/guide.zh-CN.md) · [测试代码](test) · [源码](src)

## 第三方组件

图标来自 [Lucide](LUCIDE-LICENSE.txt)，二维码使用 [ZXing](ZXING-LICENSE.txt)。标准版使用 [Tesseract4Android 和 tessdata_fast](TESSERACT-LICENSE.txt)。另见 [Leptonica](leptonica_src_leptonica-license.txt-LICENSE.txt)、[libpng](libpng_src_LICENSE-LICENSE.txt) 和 [JPEG](JPEG-LICENSE.txt) 的许可说明。

This software is based in part on the work of the Independent JPEG Group.
