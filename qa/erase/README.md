# 去手写训练与复测

应用只读取 res/raw/hand_model.bin。以下工具使用桌面 JDK 和 Python 在本机离线训练。原始相片、扫描中间文件、训练特征和对比图不随源码发布。仅凭仓库文件无法重跑私人照片实验。

## 输入

每个编号对应一个子目录，0.jpg 为校正透视后的原色图，1.jpg、2.jpg 分别为同页笔记、黑白输出。全部来自同一组 31 张照片。沿用既有编号分组，以原图为单位划分。所有变体跟随原图。手写页包括抄写的题目、答案和作图，彩印教材含插图和表格。

- 训练组为 3332、3333、4537 至 4545、4552 至 4556、4685、4686、4687 和 4689。
- 复测组为 3335、4546 至 4549、4557 至 4559、4690 至 4692。复测页未用于拟合。看过第一轮结果后调整过特征和混排训练，因而这些页只用于开发验证。

## 运行

在工程根目录用独立工作目录运行。示例使用 PowerShell。环境中已有 NumPy 2.5.4 和 scikit-learn 1.9.1。将 $scans 设为上述扫描目录的绝对路径。

```powershell
$root = (Get-Location).Path
$job = New-Item -ItemType Directory -Path (Join-Path $env:TEMP ([guid]::NewGuid().ToString()))
Set-Location $job
javac -encoding UTF-8 -d classes "$root/src/StrokeMask.java" "$root/src/Pixels.java" "$root/qa/erase/StrokeBench.java" "$root/qa/erase/PageCheck.java"
java -Xmx1300m -cp classes ink.scan.StrokeBench $scans
python "$root/qa/erase/train.py"
java -Xmx1300m -cp classes ink.scan.StrokeBench $scans hand_model.bin 60
java -Xmx1300m -cp classes ink.scan.PageCheck $scans hand_model.bin
Set-Location $root
```

仅复测时跳过特征提取和训练，后两行 Java 命令把 hand_model.bin 换为 "$root/res/raw/hand_model.bin"。训练结果需人工核对再替换安装包资源。

## 标注和评估

StrokeBench 将测试和训练图规整到 1190 × 1600。先在原色、笔记、黑白页上对中央区域连通笔画做页级弱标注，再为每张训练手写页的笔记和黑白版本合成偏移混排图。仅在亮背景放置笔迹，连通区域内超过 85% 的点来自手写层才标为手写。训练特征只使用局部亮度、颜色、宽高、边缘、邻近字符基线等信息，48 维，无编号或绝对坐标。28 棵随机树的分数经量化后取平均。标准阈值为 60。

- erase.csv 的 photo 为照片，mix 为 8 张笔记混排页。仅叠加在亮度大于 195 的区域，不模拟真实交叉遮挡。统计中央范围亮度低于 96 且处理后达到 165 的像素。原色模式下有大块暗背景，固定阈值会把阴影当成墨迹。保留该结果供诊断。
- contrast.csv 复测时保持宽高比，长边最多 1600。取横向中间 87.5%、纵向中间 80%。在亮度不超过 135 且比半径 10 像素邻域的采样峰值暗至少 85 的像素中，统计被提亮到距峰值不超过 25 或更亮的比例。按像素总数加权。照片没有逐字真值，手写页内的印刷字和教材插图都会影响结果。
- 对照组为旧「去彩笔」自动步骤，使用相同的输入和分辨率。两组均不做人工作业。比率只度量变亮程度，无法证明题意或排版无损。
