# 选择面板的 Android 组件测试

PanelTest.java 使用 JUnit 4、Robolectric 4.15.1 和 Android 14 的原生图形模式。独立运行，不参与应用打包。

1. 按项目构建说明构建要测试的版本。保留 build/base.apk 和 build/code.jar。
2. 在此目录执行 `mvn org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies -DoutputDirectory=deps`，将 deps 里两个 AAR 中的 classes.jar 分别提取为独立的 JAR。
3. 使用 javac 编译 PanelTest.java 至独立目录。编译类路径首项为 Android 35 的 android.jar，随后加入下方的运行类路径。
4. 在测试输出目录创建 com/android/tools/test_config.properties，将 android_merged_manifest、android_merged_resources、android_resource_apk 分别指向项目 AndroidManifest.xml、res 和 build/base.apk，使用绝对路径与正斜杠。设置 android_custom_package=ink.scan。
5. 运行类路径包含测试输出目录、build/code.jar、build/classes.jar、build/onnx.jar（仅公式增强版）、zxing.jar 和 deps/*。运行 JUnitCore 的目标为 ink.scan.PanelTest，按构建版本添加 `-Dink.edition=Formula`、`-Dink.edition=Standard` 或 `-Dink.edition=Lite`，其余 JVM 参数使用 `-Drobolectric.dependency.dir=deps -Drobolectric.offline=true`。测试在工作目录写入 PNG 预览，建议在独立输出目录中运行并使用正确的依赖路径。

测试覆盖菜单、设置、导入方式、识别结果另存、深浅主题、横屏、平板及大字体。仅验证 Android 界面组件和交互，不测相机或模型推理。

可选本机参数 -Dink.crop=公式选区图片路径 和 -Dink.photo=测试页路径。提供测试页时会执行实际去手写预览，缺少测试页时仍用合成线条验证框选、撤销与副本。复制地址、浏览器意图、公式两种复制格式和导出文本也会被校验。测试输出可能包含私人笔记，仅限本机检查。
