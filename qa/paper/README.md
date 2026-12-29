# 纸张定位与回放

应用已带有 PageVotes.java。常规构建和扫描均不需要联网训练。只在本机复现实验时需要 Python、NumPy、OpenCV、PyArrow、scikit-learn 与 JDK。以下命令在本目录的空白实验副本中执行。把示例中的目录换成本机路径，Windows 以分号分隔 Java 类路径。

## 训练

使用 [SmartDoc 2015 数据集](https://github.com/jchazalon/smartdoc15-ch1-dataset) 的 [Parquet 镜像](https://huggingface.co/datasets/dronefreak/SmartDoc2015-Page-Detection/tree/main/default)。许可证和作者见项目根目录的 SMARTDOC-LICENSE.txt。只需 sample-00000 分片就可训练。在单独目录运行以免覆盖已有输出。

```
python prepare.py D:/SmartDoc/default
python train.py
```

训练取 background00 的 datasheet001、letter001，每三帧取一帧，跳过 rejected。共 130 帧，按四个方向采样，叠加两档对比度及小幅噪声。随机种子为 24。用 15 个亮度差特征训练最大深度为 7 的决策树。输出 PageVotes.java，在比对差异后放到 src。不要把 public 目录、录屏或照片打进源码包。

## 检测回归

另准备 test 分片 00001、00004、00007、00010、00013。每个分片读取第一个行组，以及第一个包含 paper00 的行组之后的一个行组，分别取 magazine001 和 paper001。按各行组内的行号每三帧取一帧，跳过 rejected。镜像若变更分片，先核对每个片段和行号。当前共 163 帧，图像为 960 × 540 灰度图。每帧分别调用取景检测和无预览提示的照片检测。只测纸张位置，不含文字识别。

```
python prepare.py D:/SmartDoc/default --evaluate
javac -encoding UTF-8 -cp D:/new/code.jar -d classes Probe.java
java -cp "classes;D:/old/code.jar" ink.scan.Probe > old.txt
java -cp "classes;D:/new/code.jar" ink.scan.Probe > new.txt
python metrics.py old.txt new.txt
```

四边形与标注均使用归一化图像坐标。输出平均交并比和交并比至少为 0.90 的帧数。无框记 0，整图回退按其真实交并比计。相邻帧相关，开发时已据此调节阈值，不能作为独立盲测或官方赛题得分。

## 连续取景

stream.py 是此次 626 × 1280 竖屏录屏的复现脚本。它从第 2 至 11 秒每 100 毫秒取一个实际时间戳不早于目标的帧。按当前录屏取景区截取，逆时针旋转到相机坐标。其他录屏需按实际布局调整。运行后对每个版本分别使用它自己的 test/Replay.java 和 code.jar。

```
python stream.py D:/recording.mp4
javac -encoding UTF-8 -cp D:/new/code.jar -d classes ../../test/Replay.java
java -cp "classes;D:/new/code.jar" ink.scan.Replay replay.y > tracking.txt
```

有框帧末尾包含 8 个归一化坐标。录屏中已经叠加了旧版的指示框和提示文字。回放只检查短时连续性，不等价于传感器实测，也不能据此判断四角是否准确。
