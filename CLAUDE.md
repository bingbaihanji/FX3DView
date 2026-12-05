# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 构建与运行

```bash
# 编译
mvn compile

# 打包 fat JAR（shade 插件输出到 bin/，非 target/）
mvn package

# 运行（打包后）
java -jar bin/FX3DView-4.0-SNAPSHOT-shaded.jar
```

- Java 25，JavaFX 25.0.3，Maven 项目。
- 主类：`com.bingbaihanji.StartMain`（shade 插件 MANIFEST 中指定）。
- 项目未配置 `javafx-maven-plugin`，**`mvn javafx:run` 会报 `No plugin found for prefix 'javafx'`**。开发时在 IDE 中直接运行 `StartMain`，或先 `mvn package` 再执行上面的 jar 命令。
- 全项目使用 Lombok（@Slf4j、@Getter）；maven-compiler-plugin 已配置注解处理器。
- 日志：SLF4J + Logback（`src/main/resources/logback.xml`），输出到 `logs/`，按 INFO / DEBUG / WARN / ERROR 四类分文件，均 7 天滚动；另有彩色控制台输出。
- shade 插件输出到 `bin/`（`shadedArtifactAttached=false`），实际产物为 `bin/FX3DView-4.0-SNAPSHOT-shaded.jar`。antrun 在 initialize 阶段创建 `bin/` 目录。shade 还会在根目录生成 `dependency-reduced-pom.xml`（已提交），不要手动编辑。
- 没有测试框架依赖（无 JUnit）；`src/test/java/` 仅有实验性几何类，`mvn test` 不会执行实际测试。

## 架构

JavaFX 3D 模型查看器，核心是旋转策略模式：`CameraSystem` 的旋转变换层由 `RotationStrategy` 提供。启动时注入四元数或矩阵实现，运行时也可通过菜单切换。

### 启动链

```
StartMain.main()
  → QuaternionViewerLauncher.main()（或 MatrixViewerLauncher）
    → Application.launch(...)
      → WindowsThemeJavaFXApp.start(Stage)          // final，先应用暗色标题栏
        → Fx3DViewerApp.startWindowsThemeUI(Stage)  // 抽象方法的具体实现
```

`WindowsThemeJavaFXApp.start()` 是 `final` 的，子类只能覆盖 `startWindowsThemeUI()`。每个启动器向 `Fx3DViewerApp` 构造器注入一个 `RotationStrategy`；两个启动器无其他区别，共享逻辑全部在 `Fx3DViewerApp`。

### 启动装配顺序

`Fx3DViewerApp.startWindowsThemeUI()` 依次调用：

1. `createCoreComponents()` — 创建 `Scene3DManager`、`ModelPresentation`、`CameraSystem`、`ViewingAxes`、`LightManager`、`StatusBar`、`ModelWorkspacePanel`、`MeasurementOverlay`、`MeasurementController`；创建 `ImporterRegistry` 并注册 `ObjImporter`；创建窗口级 `ModelLoadService`（含失败反馈回调）。
2. `addCameraToScene()` — 把相机变换层级挂到 `sceneManager.getRoot()`。
3. `createInteractions()` — 创建 `PickingController`、`MouseInteraction`、`KeyboardInteraction`，并把 M 键回调绑定到 `MainLayout.toggleMultiViewport()`。
4. `createMenuAndLayout()` — 创建 `MenuEvent`、`MenuNode`、`MainLayout`，并按当前策略预选旋转引擎菜单项。
5. `attachDragDrop()` — 把 `DragDropHandler` 绑定到 `MainLayout` 的中心 Pane。
6. `addThemeToggleMenu()`、`bindInteractions()`、`configureWindow()` — 主题切换、鼠标/键盘事件绑定、窗口图标与标题。
7. `setupMenuFunctions()` — 注册全部菜单功能，并设置 `primaryStage.setOnCloseRequest(disposeComponents)`。
8. `syncViewingAxes()`、`setupMiniAxesSync()` — 初始辅助轴同步；拖拽旋转后同步多视口迷你轴并刷新点云 billboard。

`ViewerComponents` 聚合：ModelPresentation、Scene3DManager、CameraSystem、ViewingAxes、PickingController、MouseInteraction、KeyboardInteraction、MainLayout、MenuEvent、LightManager、StatusBar、ModelWorkspacePanel、MenuNode、DragDropHandler、ImporterRegistry、ModelLoadService、MeasurementController、MeasurementOverlay。

### RotationStrategy 接口

```java
void applyDragRotation(width, height, prevX, prevY, currX, currY, factor);

void applyAutoRotation(angleRad);

void reset(initXAngle, initYAngle);

Affine getRotationAffine();

String getStrategyName();

void applyRandomRotation();

void updateFromAffine();
```

- **QuaternionRotation**（默认/推荐）：四元数 + NLERP 插值，无万向节锁。
- **MatrixRotation**（教学对比）：3×3 矩阵 lerp（阻尼系数 0.95 向单位矩阵混合）。
- **运行时切换**：`MenuEvent.setupRotationEngineMenu` → `CameraSystem.setRotationStrategy()`。切换时先把旧 Affine 复制给新策略（`setToTransform` + `updateFromAffine`），因此不会跳视角。
- `matrix` 包和 `quaternion` 包是独立的数学原语层（Vector3、ArcBall、工具类）。两个策略只是委托给它们的薄适配器；`matrix.Vector3` 是项目中唯一的自定义 Vector3 类。

### 相机系统

`CameraSystem` 把相机封装在三层 `GroupTransform` 中：旋转 → 平移 → 相机。三层均使用 `RotateOrder.YZX`，第三层 `cameraTransform3` 额外 `RotateZ(180)` 调整朝向。

- 旋转层包含 `RotationStrategy` 的 `Affine`；平移层由右键拖拽驱动。
- 透视相机 `PerspectiveCamera` 与正交相机 `ParallelCamera` 可运行时切换（`toggleProjection`）。正交模式把 `ParallelCamera` 放进 `orthoScaleGroup`，用 `Scale` 匹配当前 FOV 的可见范围（可见世界高度 = screenH × scale）；`MainLayout` 在 SubScene 尺寸变化时调用 `syncOrthoScale`。`orthographicProperty()` 供菜单同步勾选状态；进入多视口前会强制切回透视。
- `GroupTransform` 扩展 `Group`，预填充 Translate、Rotate×3、Scale 和 pivot 变换，通过 `RotateOrder` 枚举配置旋转顺序（XYZ、YZX 等）。
- `ViewPreset` 枚举定义六个预设视角（FRONT、BACK、LEFT、RIGHT、TOP、BOTTOM），直接提供 x/y 角度值。

### 多视口系统

按 M 键或菜单在单视口与 2×2 GridPane 四视口之间切换（`MainLayout.toggleMultiViewport()`）。

- 视口 0（左上，标签“透视”）：复用 `CameraSystem` 主相机和主 `MouseInteraction`，旋转/平移/缩放与单视图同步。
- 视口 1–3（右上“正面”、左下“右面”、右下“底部”）：各自独立 `PerspectiveCamera`，包在 Group 中施加方向旋转（正面无旋转，右面 Y-90°，底部 X-90°，三者再统一 Z-180° 以补偿 JavaFX 的 Y 轴向下坐标系）。这些视口使用内联的旋转/平移/滚轮交互。
- 每个视口右下角有 `MiniAxes`，左上角有半透明名称标签；单击激活（cornflowerblue 边框），双击最大化/恢复。
- 环境光开关会为 4 个视口分别增删 `AmbientLight`。
- **相机归属约束**：JavaFX 的一个 Camera 节点只能属于一个 SubScene/场景图。进入多视口时，相机变换层级会从主场景根移入视口 0 的根节点并执行 `subScene.setCamera(null)`；切回单视图时反向操作。修改这块逻辑时必须保留移除/重挂步骤。
- 模型通过 `MultiViewportLayout.populateFromModel()` 克隆到各视口：每个 `MeshView` 复制节点与变换，但共享同一个 `TriangleMesh`（节省 GPU 内存）；法线组（id `normalLines`）不克隆。每次进入多视口都会重新克隆。
- 克隆优先使用 `SceneModelAdapter` 保存的原始网格映射，避免主视口已剖切时把派生网格当成原始网格。
- 进入多视口和刷新克隆时同步工作区可见性、当前剖切结果与 `ModelPresentation` 展示状态；四视口下测量工具禁用，避免 overlay 不显示和坐标转换错位。
- 模型树双击高亮会把主场景节点和四个视口克隆一起交给 `PickingController`，因此四视口均能看到高亮。
- `Fx3DViewerApp.setupMiniAxesSync()` 在拖拽旋转时同步视口 0 的迷你轴，并调用 `MenuEvent.refreshPointCloud()` 刷新点云 billboard。

### 模型加载管线

```
.obj → ImporterRegistry.getImporter("obj") → ObjImporter
     → TriangleMesh / PolygonMesh → MeshView / PolygonMeshView
     → ModelLoadService.installModel() → moleculeGroup
```

- `ImporterRegistry` 用 `Supplier<Importer>` 工厂按扩展名注册（目前仅 `obj`）。菜单导入的文件过滤器和拖放支持都从注册表动态生成；新增格式只需实现 `Importer`，并在 `Fx3DViewerApp.createCoreComponents()` 中 `register(ext, XxxImporter::new)`。
- `ModelLoadService` 是窗口级加载协调器：每次加载先取消上一个任务，并用递增的 `loadSequence` 丢弃过期结果；加载在 daemon 线程 `"Load Model Thread"` 中执行 `Task<Group>`，`onSucceeded` 回调自动回到 FX 线程。
- `installModel()` 清空 `moleculeGroup` 后放入新模型（模型 Group 带 `Rotate(-180, Z)`，`MeshView` 设 `CullFace.NONE`），再按包围盒中心平移 `moleculeGroup` 使其居中。清空动作会移除法线组，所以 `Fx3DViewerApp.onModelLoaded()` 必须调用 `sceneManager.rebuildNormals()` 把 `normalGroup` 重新加回去。
- 进度与取消：`Importer.ProgressCallback` → `Task.updateProgress/updateMessage`，由 `StatusBar.bindToLoadingTask()` 绑定进度条和取消按钮。
- `ObjImporter` 将 OBJ 解析为 `TriangleMesh`（`MeshView`）或 `PolygonMesh`（`PolygonMeshView`），缓冲区 64KB。内部类 `ObjModel` 用关键字→解析器分发；`PolyObjModel` 额外存储多边形面。
- `loading/` 包关键类：`Model3D`、`MaterialData`、`MtlReader`、`SmoothingGroups`、`PolygonMesh`、`PolygonMeshView`。

### 模型工作区、测量与剖切

- `workspace` 包：`ModelDocument` 持有 OBJ 元数据与 `ModelMesh`，`ModelWorkspace` 持有选择、逐网格可见性和一次隔离快照，`SceneModelAdapter` 是唯一创建文档 MeshView 的组件并保存稳定网格 ID 映射。
- `ModelLoadService` 解析成功后先安装文档到 `ModelWorkspace` 与 `currentScene`，再由 `onModelLoaded` 显示工作台并适配相机。
- `ModelWorkspacePanel` 固定在 `BorderPane` 左侧（320px），无模型时隐藏；页签为模型/测量/剖切/性能。
- 模型树双击节点会收集其下全部网格 ID，高亮主场景与四视口克隆；单击选择会清除旧高亮。右键菜单支持显示/隐藏/隔离/适应选中/恢复。
- `MeasurementController` 只接受带稳定网格 ID 的 MeshView；`MeasurementOverlay` 设置 mouseTransparent，标记尺寸按模型包围盒缩放，颜色随主题切换。四视口下测量页禁用并提示，四视口恢复时重新启用。
- `ClipController` + `SceneModelAdapter` 按 X/Y/Z 轴派生剖切网格；`ClipMeshBuilder` 对 POINT_TEXCOORD 三角形执行真实平面求交，其他格式回退为整三角过滤。关闭/重置/取消极大模型确认必须恢复原始网格，派生缓存每次重建前清空。
- `MultiViewportLayout` 同步工作区可见性、剖切结果和高亮；克隆使用 `ModelWorkspacePanel.getOriginalMeshes()` 提供的原始网格映射。

### 菜单、布局与 UI

- `MainLayout` 组装 `BorderPane`：顶部 `MenuBar`，中央 Pane（`SubScene` + 左上 `ViewingAxes` 叠加画布），底部 `StatusBar`，左侧 `ModelWorkspacePanel`（无模型时隐藏）。SubScene 尺寸跟随中心 Pane。
- `MenuEvent` 是实例级门面，委托给 `ShadingHandler`、`PointCloudHandler`、`LightingEventHandler`、`ScreenshotHandler`；线框/背面剔除/可见性由 `ModelPresentation` 统一管理。
- 功能入口：导入/清空模型、截图、背景色、光照、着色模式、点云、包围盒、法线显示、背面剔除、模型信息面板、预设视角、正交投影、多视口、重置视角、切换旋转引擎；“视图”菜单另有切换主题。
- 工作台主题：`src/main/resources/css/workspace-theme.css` + `theme-dark/theme-light` 样式类；`ModelWorkspacePanel.applyTheme` 只切换样式类，`ViewingAxes` 画布背景和测量 overlay 颜色也随主题变化。
- `KeyboardInteraction` 快捷键：Z 重置视角（重置后重新 fit 当前模型）、X 切换坐标轴、V 切换模型显隐、Space 自动旋转、R 随机旋转、M 切换多视口。
- `MouseInteraction`：左键拖拽 ArcBall 旋转（Ctrl 减速）、右键拖拽平移（Ctrl 减速 / Shift 加速）、滚轮缩放（最大放大到模型几何中心，Shift 加速，近裁剪面随缩放距离调整）、Ctrl+滚轮调 FOV、Ctrl+左键拾取（Shift 切换线框）。普通左键点击只消费事件，不执行拾取。
- `StatusBar` 显示 FPS、顶点/面/尺寸、相机 Z、旋转策略，以及加载进度与取消按钮。
- 加载失败和不支持格式通过 `ModelLoadService.onLoadFailed` 与 `DragDropHandler.onUnsupportedFile` 弹出提示。

### Windows 暗色标题栏

`WindowsThemeJavaFXApp` 通过 JNA 调用 DWM API（`DWMWA_USE_IMMERSIVE_DARK_MODE=20`、`DWMWA_WINDOW_CORNER_PREFERENCE=33`）实现原生标题栏沉浸式暗色模式 + 圆角。仅在 Windows 生效，调用失败时静默忽略。所有应用类均继承此基类，并实现 `startWindowsThemeUI()`。

### 着色模式

`ShadingMode` 枚举支持五种模式：`TEXTURED`（贴图）、`SOLID`（纯色）、`WIREFRAME`（线框）、`OVERLAY`（线框叠加）、`NORMAL_COLOR`（法线着色）。`ShadingHandler` 只负责菜单绑定，实际材质/DrawMode/CullFace 由 `ModelPresentation` 应用到主场景和四视口根节点。

### 点云渲染

`PointCloudBuilder` 使用单个 `TriangleMesh` 批量渲染所有采样点（billboard 模式：每个点为一个始终面朝相机的正方形）。`PointCloudHandler.refreshPointCloud()` 在相机旋转时重建 Mesh（约 60fps 节流），确保点云从任意视角可见；采样上限 100,000 点。

### 配置类

`CameraConfig` 和 `InteractionConfig` 为常量持有类（私有构造器）。需要调整缩放速度、旋转阻尼、自动旋转速度、FOV 范围、最大放大位置（`MAX_ZOOM_Z`）等参数时修改这两个文件。

### 生命周期管理

`Lifecycle` 接口（`com.bingbaihanji.core.Lifecycle`）为持有线程/定时器资源的组件定义统一生命周期：`start()` / `stop()` / `dispose()`。实现类：`AutoRotationAnimation`、`StatusBar`、`KeyboardInteraction`、`DragDropHandler`、`ModelLoadService`。窗口关闭时 `Fx3DViewerApp.disposeComponents()` 依次释放 `ModelLoadService`、`DragDropHandler`、`KeyboardInteraction`、`StatusBar`；新增持有资源的组件时应同步加入该处。

### 遗留代码

`src/main/java/com/bingbaihanji/legacy/` 包含重构前的单体类（`.exclude` 扩展名，Maven 不会编译）。仅作参考，不在其中进行新开发。`src/main/resources/objmodel/` 的示例模型仅被 legacy 类引用，当前启动流程不会自动加载。

## 已知权衡

- **Vector3 已统一**：`matrix.Vector3`（double）为项目中唯一的自定义 Vector3 类，`loading.Vec3f` 已合并至此，`quaternion` 包也直接使用 `matrix.Vector3`。
- **`Matrix3.lerp()` vs `slerp()`**：小增量阻尼用 lerp 即可（误差可忽略）。需严格保持 SO(3) 时用 slerp。
- **MenuEvent** 为实例级（每个窗口独立管理灯光、线框、点云模式等状态）。旧版静态版本会导致跨窗口状态共享问题。
- **`matrix/package-info.java`** 包含详细的 ArcBall 算法中文文档。
- **`GroupTransform.RotateOrder`** 枚举包含 `XZY`，但构造器 switch 未处理该值（使用它不会添加任何变换）；新增顺序时需同时补枚举和构造器。
- **四视口测量**：`MeasurementOverlay` 只挂在主场景根，进入四视口时会禁用测量页并清空未完成拾取；后续要支持四视口测量，需要把 overlay 挂到视口 0 并修正坐标转换。
- **剖切截面**：`ClipMeshBuilder` 对 POINT_TEXCOORD 做真实求交，但不生成截面封口；其他顶点格式回退为整三角过滤。
- **工作台主题边界**：工作台按钮/页签/树/列表/滑块/ComboBox 按钮区、ViewingAxes 画布和测量 overlay 已随主题切换；JavaFX MenuBar 的 ContextMenu 仍是默认皮肤。

## 线程安全注意

- 模型加载由 `ModelLoadService` 在后台 `Task<Group>` 中执行；`AtomicLong loadSequence` + `volatile currentTask` 保证只有最新一次加载能更新场景，过期结果被丢弃。
- `Task` 的 `onSucceeded`/`onFailed`/`onCancelled` 回调在 FX 线程执行；`installModel()` 只应在 FX 线程调用。
- `LightManager.openControlDialog()` 在 FX 线程检查 `controlDialog.isShowing()` 并复用已显示的对话框（无同步锁，不要在后台线程调用）。
- `AutoRotationAnimation.isRunning` 和 `lastNow` 声明为 `volatile`，确保跨线程可见。
- `StatusBar.currentTask` 声明为 `volatile`，确保加载任务引用的跨线程可见；`bindToLoadingTask()` 通过监听 `stateProperty` 收尾，不会覆盖 Task 已有的 `onSucceeded` 等处理器。
- 所有 UI 状态（`MenuEvent`、`ShadingHandler`、`ModelWorkspacePanel`、`MeasurementController`、`ClipController`、`MultiViewportLayout` 实例字段）仅从 JavaFX Application Thread 访问。
- `ModelLoadService.onLoadFailed` 和 `DragDropHandler.onUnsupportedFile` 都在 FX 线程触发，可直接弹出 `Alert`。

## 扩展点

- **新增模型格式**：实现 `Importer`，在 `Fx3DViewerApp.createCoreComponents()` 中注册工厂；菜单过滤器和拖放会自动支持。
- **新增着色模式**：在 `ShadingMode` 增加枚举值，并在 `ModelPresentation.applyRoot()` 与 `MenuNode`/`ShadingHandler` 中补充对应菜单项。
- **新增快捷键**：在 `KeyboardInteraction.handleKeyPressed()` 的 switch 中添加。
- **新增预设视角**：在 `ViewPreset` 中添加枚举值，并在 `MenuNode`/`MenuEvent.setupPresetViews()` 中绑定菜单。
- **新增生命周期资源**：实现 `Lifecycle` 并在 `Fx3DViewerApp.disposeComponents()` 中释放。
- **新增工作台工具**：优先在 `ModelWorkspacePanel` 增加页签内容，通过 `ModelWorkspace`/`SceneModelAdapter` 操作文档状态，并通过 `MainLayout` 同步到多视口。

## 修改规则

- 对复杂代码务必添加中文注释。
