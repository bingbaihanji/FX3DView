# 多视口同步与统一展示状态 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让多视口模式下的模型加载/清空/着色/线框/背面剔除/显隐状态与单视口保持一致，对暂不支持的功能做显式禁用，保护正交投影状态，并在模型导入后自动适应视图。

**Architecture:** 新增 `scene.ModelPresentation` 作为唯一的模型展示状态（着色模式、背面剔除、可见性），并维护“活动模型根节点”列表（单视口的 `moleculeGroup` + 多视口克隆根节点）。所有材质/DrawMode/CullFace 变更由它统一应用；多视口克隆从原始材质创建并注册到该状态。`MainLayout` 负责多视口切换时通知菜单禁用/启用，并在模型变化后刷新克隆。`CameraSystem` / `MultiViewportLayout` 负责按模型包围盒适配相机。

**Tech Stack:** Java 25、JavaFX 25.0.3、Maven、Lombok。

---

## File Structure

- Create: `src/main/java/com/bingbaihanji/scene/ModelPresentation.java`
- Move: `src/main/java/com/bingbaihanji/menu/ShadingMode.java` → `src/main/java/com/bingbaihanji/scene/ShadingMode.java`
- Modify: `src/main/java/com/bingbaihanji/camera/CameraConfig.java`
- Modify: `src/main/java/com/bingbaihanji/camera/CameraSystem.java`
- Modify: `src/main/java/com/bingbaihanji/menu/ShadingHandler.java`
- Modify: `src/main/java/com/bingbaihanji/menu/MenuEvent.java`
- Modify: `src/main/java/com/bingbaihanji/interaction/KeyboardInteraction.java`
- Modify: `src/main/java/com/bingbaihanji/interaction/PickingController.java`
- Modify: `src/main/java/com/bingbaihanji/app/ViewerComponents.java`
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java`
- Modify: `src/main/java/com/bingbaihanji/ui/MainLayout.java`
- Modify: `src/main/java/com/bingbaihanji/ui/MultiViewportLayout.java`

测试规则：本项目默认不编写测试类；验证方式为 `mvn -q compile` + 用户人工验证。

---

### Task 1: 移动 ShadingMode 并新增 ModelPresentation

**Files:**
- Move: `src/main/java/com/bingbaihanji/menu/ShadingMode.java` → `src/main/java/com/bingbaihanji/scene/ShadingMode.java`
- Create: `src/main/java/com/bingbaihanji/scene/ModelPresentation.java`

- [ ] **Step 1: 移动枚举并改包名**

```bash
git mv src/main/java/com/bingbaihanji/menu/ShadingMode.java src/main/java/com/bingbaihanji/scene/ShadingMode.java
```

把文件第一行改为 `package com.bingbaihanji.scene;`，枚举值保持不变。

- [ ] **Step 2: 新建 ModelPresentation**

核心字段与接口：

```java
public class ModelPresentation {
    public static final String OVERLAY_ID = "presentationOverlay";

    private final ObjectProperty<ShadingMode> shadingMode =
            new SimpleObjectProperty<>(ShadingMode.TEXTURED);
    private final List<Group> roots = new ArrayList<>();
    private final Map<Group, List<MeshView>> overlaysByRoot = new IdentityHashMap<>();
    private final Map<MeshView, Material> originalMaterials = new IdentityHashMap<>();
    private boolean cullFaceEnabled;
    private boolean modelVisible = true;
    private Runnable beforeApply;

    public void setBeforeApply(Runnable beforeApply);
    public void registerRoot(Group root);       // 捕获原始材质并应用当前状态
    public void unregisterRoot(Group root);     // 移除叠加节点与材质缓存
    public void resetForNewModel(Group modelRoot);
    public Material originalMaterialOf(MeshView meshView);
    public void setShadingMode(ShadingMode mode);
    public ShadingMode getShadingMode();
    public ReadOnlyObjectProperty<ShadingMode> shadingModeProperty();
    public void setCullFaceEnabled(boolean enabled);
    public boolean isCullFaceEnabled();
    public void setModelVisible(boolean visible);
    public boolean isModelVisible();
    public void toggleModelVisibility();
    public void resetModelState();
    public void applyAll();
}
```

实现规则：

1. `applyRoot(root)` 先 `removeOverlays(root)`，把每个 `MeshView` 恢复为原始材质、`DrawMode.FILL`、按状态设置 `CullFace`，再 `root.setVisible(modelVisible)`。
2. 按 `ShadingMode` 应用：`SOLID` 使用共享 `PhongMaterial`（LIGHTGRAY/WHITE）；`WIREFRAME` 设 `DrawMode.LINE`；`OVERLAY` 为每个可见 `MeshView` 的父 Group 添加一个共享 `OVERLAY_ID` 的线框 `MeshView`（scale 1.001、`CullFace.NONE`、`mouseTransparent`）；`NORMAL_COLOR` 复用原 `ShadingHandler` 的平均法线取色算法，为每个 `MeshView` 创建材质。
3. `applyAll()` 先执行 `beforeApply`（用于重置拾取高亮），再遍历所有根节点应用。
4. `registerRoot` 用 `IdentityHashMap.putIfAbsent` 捕获当前材质；多视口克隆在注册前必须已设置为源节点的原始材质。
5. `resetForNewModel` 先移除所有旧根节点的叠加节点，清空三个集合，再注册新根节点。

- [ ] **Step 3: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 2: CameraSystem fit-to-view 与正交投影保护

**Files:**
- Modify: `src/main/java/com/bingbaihanji/camera/CameraConfig.java`
- Modify: `src/main/java/com/bingbaihanji/camera/CameraSystem.java`

- [ ] **Step 1: 新增适应视图边距常量**

在 `CameraConfig` 中添加：

```java
/**
 * 适应视图时在包围球外留出的边距系数
 */
public static final double FIT_MARGIN = 1.2;
```

- [ ] **Step 2: 新增 fitToView 方法**

在 `CameraSystem` 中添加（放在 `resetCamera()` 之后）：

```java
/**
 * 根据模型包围盒调整相机距离与裁剪面，使模型完整可见。
 * <p>
 * 以包围球半径计算距离：distance = radius / sin(FOV/2) * FIT_MARGIN，
 * 同时重置平移层，正交模式下同步正交缩放。
 * </p>
 */
public void fitToView(Bounds bounds, SubScene subScene) {
    if (bounds == null || bounds.isEmpty()) {
        return;
    }
    double radius = Math.max(bounds.getWidth(), Math.max(bounds.getHeight(), bounds.getDepth())) / 2.0;
    if (radius <= 0) {
        return;
    }

    double fovRad = Math.toRadians(camera.getFieldOfView());
    double distance = radius / Math.sin(fovRad / 2.0) * CameraConfig.FIT_MARGIN;

    cameraTransform2.translate.setX(0.0);
    cameraTransform2.translate.setY(0.0);
    camera.setTranslateZ(-distance);
    camera.setNearClip(Math.max(0.01, distance - radius * 1.5));
    camera.setFarClip(Math.max(CameraConfig.FAR_CLIP, distance + radius * 1.5));

    if (orthographic.get() && subScene != null
            && subScene.getWidth() > 0 && subScene.getHeight() > 0) {
        orthoCamera.setTranslateZ(-distance);
        orthoCamera.setNearClip(0.01);
        orthoCamera.setFarClip(camera.getFarClip());
        syncOrthoScale(subScene);
    }
}
```

添加 import：`import javafx.geometry.Bounds;`。

- [ ] **Step 3: 正交投影保护**

在 `toggleProjection(SubScene subScene)` 方法开头加：

```java
if (subScene == null || subScene.getScene() == null) {
    // 多视口模式下主 SubScene 已脱离场景，切换投影会破坏视口 0 的相机挂载
    return;
}
```

并把 `toggleProjection` 里的：

```java
orthoCamera.setFarClip(CameraConfig.FAR_CLIP);
```

改为：

```java
orthoCamera.setFarClip(camera.getFarClip());
```

这样大模型 fit-to-view 后切正交不会被默认远裁剪面截断。

---

### Task 3: ShadingHandler 改为委托 ModelPresentation

**Files:**
- Modify: `src/main/java/com/bingbaihanji/menu/ShadingHandler.java`

- [ ] **Step 1: 整体重写 ShadingHandler**

删除 `originalMaterials`、`overlayMeshViews`、材质遍历/叠加逻辑，保留菜单绑定：

```java
package com.bingbaihanji.menu;

import com.bingbaihanji.scene.ModelPresentation;
import com.bingbaihanji.scene.ShadingMode;
import javafx.beans.property.ReadOnlyObjectProperty;

/**
 * 着色模式处理器：菜单只负责切换状态，实际材质应用由 ModelPresentation 统一完成。
 */
public class ShadingHandler {

    private final ModelPresentation presentation;

    public ShadingHandler(ModelPresentation presentation) {
        this.presentation = presentation;
    }

    public ReadOnlyObjectProperty<ShadingMode> shadingModeProperty() {
        return presentation.shadingModeProperty();
    }

    public ShadingMode getShadingMode() {
        return presentation.getShadingMode();
    }

    public void setupShadingModes(MenuNode menuNode) {
        menuNode.getTexturedMode().setOnAction(e ->
                presentation.setShadingMode(ShadingMode.TEXTURED));
        menuNode.getSolidMode().setOnAction(e ->
                presentation.setShadingMode(ShadingMode.SOLID));
        menuNode.getWireframeMode().setOnAction(e ->
                presentation.setShadingMode(ShadingMode.WIREFRAME));
        menuNode.getOverlayMode().setOnAction(e ->
                presentation.setShadingMode(ShadingMode.OVERLAY));
        menuNode.getNormalColorMode().setOnAction(e ->
                presentation.setShadingMode(ShadingMode.NORMAL_COLOR));
    }
}
```

注意：`ShadingMode` 已移动到 `com.bingbaihanji.scene`。

---

### Task 4: MenuEvent 状态统一、菜单禁用与正交保护

**Files:**
- Modify: `src/main/java/com/bingbaihanji/menu/MenuEvent.java`

- [ ] **Step 1: 构造器与字段**

把字段：

```java
private final ShadingHandler shadingHandler = new ShadingHandler();
private boolean isDrawModeIsLINE = false;
private boolean isCullFace = false;
```

改为：

```java
private final ModelPresentation presentation;
private final ShadingHandler shadingHandler;

public MenuEvent(ModelPresentation presentation) {
    this.presentation = presentation;
    this.shadingHandler = new ShadingHandler(presentation);
}
```

添加 import：`com.bingbaihanji.scene.ModelPresentation`、`com.bingbaihanji.scene.ShadingMode`。

- [ ] **Step 2: 线框菜单统一为着色模式**

把 `menuSetDrawMode(MenuNode menuNode, Group world)` 和 `setModelDrawMode(Group)` 删除，改为：

```java
/**
 * 线框菜单：作为着色模式 WIREFRAME 的快捷入口，避免两套线框状态
 */
public void menuSetDrawMode(MenuNode menuNode) {
    menuNode.getWireframes().setOnAction(event -> {
        if (presentation.getShadingMode() == ShadingMode.WIREFRAME) {
            presentation.setShadingMode(ShadingMode.TEXTURED);
            menuNode.getTexturedMode().setSelected(true);
        } else {
            presentation.setShadingMode(ShadingMode.WIREFRAME);
            menuNode.getWireframeMode().setSelected(true);
        }
        log.info("着色模式: {}", presentation.getShadingMode());
    });
}
```

- [ ] **Step 3: 背面剔除统一由 ModelPresentation 处理**

把 `menuToggleBackFaceCulling(MenuNode menuNode, Group moleculeGroup)` 和 `setCullFace(Group)` 改为：

```java
public void menuToggleBackFaceCulling(MenuNode menuNode) {
    menuNode.getBackFaceCullingToggle().setOnAction(event -> {
        boolean enabled = menuNode.getBackFaceCullingToggle().isSelected();
        presentation.setCullFaceEnabled(enabled);
        log.info(enabled ? "背面剔除已开启" : "背面剔除已关闭");
    });
}
```

同时删除不再使用的静态遍历方法 `traverseAndSetDrawMode`、`traverseAllMeshViews`、`traverseAndSetCullFace`，以及 `DrawMode`、`CullFace`、`MeshView` 等 import。

- [ ] **Step 4: 重置逻辑**

把两个 `resetModelVisualization` 方法改为：

```java
/**
 * 重置依赖当前模型节点的临时可视化状态与展示状态。
 */
public void resetModelVisualization(MenuNode menuNode) {
    pointCloudHandler.reset();
    presentation.resetModelState();
    menuNode.getTexturedMode().setSelected(true);
    menuNode.getBackFaceCullingToggle().setSelected(false);
}
```

并把 `menuClearModel` 中的调用改为 `resetModelVisualization(menuNode)`。

- [ ] **Step 5: 着菜单绑定与多视口菜单状态**

`setupShadingModes` 改为：

```java
public void setupShadingModes(MenuNode menuNode) {
    shadingHandler.setupShadingModes(menuNode);
}
```

新增：

```java
/**
 * 多视口模式下禁用暂不支持的功能，并同步多视口菜单勾选状态。
 */
public void applyMultiViewportMenuState(MenuNode menuNode, boolean multiViewport) {
    menuNode.getPlotsMode().setDisable(multiViewport);
    menuNode.getBoundingBoxToggle().setDisable(multiViewport);
    menuNode.getNormalToggle().setDisable(multiViewport);
    menuNode.getOrthoToggle().setDisable(multiViewport);
    menuNode.getDirectionalLightToggle().setDisable(multiViewport);
    menuNode.getDirectionalLight().setDisable(multiViewport);
    menuNode.getScreenshots().setDisable(multiViewport);
    menuNode.getSetBackgroundColor().setDisable(multiViewport);
    menuNode.getMultiViewToggle().setSelected(multiViewport);
}

/**
 * 进入多视口前关闭点云模式，避免克隆出隐藏网格与点云混杂的状态。
 */
public void resetPointCloudMode() {
    pointCloudHandler.reset();
}
```

- [ ] **Step 6: 正交投影保护**

`menuToggleOrtho` 的 handler 改为：

```java
menuNode.getOrthoToggle().setOnAction(event -> {
    if (subScene.getScene() == null) {
        log.warn("多视口模式下不支持正交投影");
        menuNode.getOrthoToggle().setSelected(cameraSystem.isOrthographic());
        return;
    }
    cameraSystem.toggleProjection(subScene);
});
```

- [ ] **Step 7: 编译检查**

Run: `mvn -q compile`
Expected: 仍有 Fx3DViewerApp 调用点未更新导致的编译错误，Task 5-8 修复后通过。

---

### Task 5: KeyboardInteraction / PickingController / ViewerComponents

**Files:**
- Modify: `src/main/java/com/bingbaihanji/interaction/KeyboardInteraction.java`
- Modify: `src/main/java/com/bingbaihanji/interaction/PickingController.java`
- Modify: `src/main/java/com/bingbaihanji/app/ViewerComponents.java`

- [ ] **Step 1: V 键改为操作统一展示状态**

`KeyboardInteraction` 增加字段与构造参数：

```java
private final ModelPresentation presentation;

public KeyboardInteraction(CameraSystem cameraSystem,
                           Scene3DManager sceneManager,
                           ViewingAxes viewingAxes,
                           ModelPresentation presentation) {
    this.cameraSystem = cameraSystem;
    this.sceneManager = sceneManager;
    this.viewingAxes = viewingAxes;
    this.presentation = presentation;
    this.autoRotation = new AutoRotationAnimation(cameraSystem, viewingAxes);
}
```

`handleKeyPressed` 中：

```java
case V -> presentation.toggleModelVisibility();
```

添加 import `com.bingbaihanji.scene.ModelPresentation`。

- [ ] **Step 2: PickingController 备份/恢复 CullFace**

增加字段：

```java
private CullFace pickedOldCullFace;
```

`highlightPickedMesh` 备份：

```java
pickedOldCullFace = mesh.getCullFace();
```

`restorePickedMesh` 恢复：

```java
if (pickedOldCullFace != null) {
    pickedMesh.setCullFace(pickedOldCullFace);
}
```

并在最后清空：

```java
pickedOldCullFace = null;
```

`togglePickedWireframe` 退出线框时，把：

```java
pickedMesh.setCullFace(CullFace.BACK);
```

改为：

```java
pickedMesh.setCullFace(pickedOldCullFace != null ? pickedOldCullFace : CullFace.NONE);
```

- [ ] **Step 3: ViewerComponents 增加展示状态字段**

```java
import com.bingbaihanji.scene.ModelPresentation;

class ViewerComponents {
    ModelPresentation presentation;
    // 其余字段保持不变
}
```

---

### Task 6: MainLayout 多视口回调、模型刷新与 fit

**Files:**
- Modify: `src/main/java/com/bingbaihanji/ui/MainLayout.java`

- [ ] **Step 1: 字段与构造参数**

增加：

```java
private final ModelPresentation presentation;
private Runnable beforeMultiViewportEnter;
private Consumer<Boolean> onMultiViewportChanged;
private Bounds lastFitBounds;
```

构造器末尾增加 `ModelPresentation presentation` 参数并赋值。

添加 import：`com.bingbaihanji.scene.ModelPresentation`、`javafx.geometry.Bounds`、`java.util.function.Consumer`。

- [ ] **Step 2: 设置回调**

```java
public void setBeforeMultiViewportEnter(Runnable action) {
    this.beforeMultiViewportEnter = action;
}

public void setOnMultiViewportChanged(Consumer<Boolean> action) {
    this.onMultiViewportChanged = action;
}
```

- [ ] **Step 3: toggleMultiViewport 调整**

在方法开头（进入多视口前）执行：

```java
if (!isMultiViewport && beforeMultiViewportEnter != null) {
    beforeMultiViewportEnter.run();
}
if (pickingController != null) {
    pickingController.restorePickedMesh();
}
```

创建 `MultiViewportLayout` 时传入 `presentation`；每次 `populateFromModel()` 后调用：

```java
fitMultiViewportIfNeeded(sceneManager.getMoleculeGroup().getBoundsInParent());
```

退出多视口时，在移动相机之前执行：

```java
multiViewportLayout.unregisterModelRoots();
```

方法最后通知：

```java
if (onMultiViewportChanged != null) {
    onMultiViewportChanged.accept(isMultiViewport);
}
```

- [ ] **Step 4: 新增模型刷新与 fit 辅助方法**

```java
/**
 * 模型加载/清空后刷新多视口克隆。
 */
public void refreshMultiViewportModels(Bounds bounds) {
    if (!isMultiViewport || multiViewportLayout == null) {
        return;
    }
    multiViewportLayout.populateFromModel();
    fitMultiViewportIfNeeded(bounds);
}

private void fitMultiViewportIfNeeded(Bounds bounds) {
    if (bounds == null || bounds.isEmpty()) {
        lastFitBounds = null;
        return;
    }
    if (lastFitBounds != null && sameBounds(lastFitBounds, bounds)) {
        return;
    }
    multiViewportLayout.fitToView(bounds);
    lastFitBounds = bounds;
}

private static boolean sameBounds(Bounds a, Bounds b) {
    return Double.compare(a.getMinX(), b.getMinX()) == 0
            && Double.compare(a.getMinY(), b.getMinY()) == 0
            && Double.compare(a.getMinZ(), b.getMinZ()) == 0
            && Double.compare(a.getWidth(), b.getWidth()) == 0
            && Double.compare(a.getHeight(), b.getHeight()) == 0
            && Double.compare(a.getDepth(), b.getDepth()) == 0;
}
```

---

### Task 7: MultiViewportLayout 克隆原始材质、注册根节点与 fit

**Files:**
- Modify: `src/main/java/com/bingbaihanji/ui/MultiViewportLayout.java`

- [ ] **Step 1: 字段与构造参数**

增加：

```java
private static final String NORMAL_GROUP_ID = "normalLines";
private static final String POINT_CLOUD_GROUP_ID = "dotPlotGroup";

private final ModelPresentation presentation;
private final List<Group> registeredModelRoots = new ArrayList<>();
```

构造器末尾增加 `ModelPresentation presentation` 参数并赋值。

添加 import：`com.bingbaihanji.scene.ModelPresentation`、`javafx.geometry.Bounds`、`java.util.ArrayList`、`java.util.List`。

- [ ] **Step 2: populateFromModel 注册/注销根节点**

```java
public void populateFromModel() {
    unregisterModelRoots();
    this.sharedModel = buildSharedModelGroup();
    for (int i = 0; i < NUM_VIEWPORTS; i++) {
        modelContainers[i].getChildren().clear();
        Group clone = cloneNodeHierarchy(sharedModel);
        modelContainers[i].getChildren().add(clone);
        presentation.registerRoot(clone);
        registeredModelRoots.add(clone);
    }
}

/**
 * 注销当前所有视口模型根节点（退出多视口或重新克隆前调用）。
 */
public void unregisterModelRoots() {
    for (Group root : registeredModelRoots) {
        presentation.unregisterRoot(root);
    }
    registeredModelRoots.clear();
}
```

- [ ] **Step 3: 克隆使用原始材质并跳过叠加节点**

`buildSharedModelGroup` 顶部遍历中，把 `"normalLines".equals(child.getId())` 改为：

```java
if (NORMAL_GROUP_ID.equals(child.getId()) || POINT_CLOUD_GROUP_ID.equals(child.getId())) {
    continue;
}
```

`buildSharedModelGroup` 和 `cloneNodeHierarchy` 中的：

```java
copy.setMaterial(mesh.getMaterial());
```

改为：

```java
copy.setMaterial(presentation.originalMaterialOf(mesh));
```

`cloneNodeHierarchy` 的 MeshView 分支开头增加：

```java
if (ModelPresentation.OVERLAY_ID.equals(mesh.getId())) {
    continue;
}
```

- [ ] **Step 4: 新增 fitToView**

```java
/**
 * 根据模型包围盒调整三个独立视口相机的距离与裁剪面，并重置模型平移。
 */
public void fitToView(Bounds bounds) {
    if (bounds == null || bounds.isEmpty()) {
        return;
    }
    double radius = Math.max(bounds.getWidth(), Math.max(bounds.getHeight(), bounds.getDepth())) / 2.0;
    if (radius <= 0) {
        return;
    }

    for (PerspectiveCamera camera : subCameras) {
        if (camera == null) {
            continue;
        }
        double fovRad = Math.toRadians(camera.getFieldOfView());
        double distance = radius / Math.sin(fovRad / 2.0) * CameraConfig.FIT_MARGIN;
        camera.setTranslateZ(-distance);
        camera.setNearClip(Math.max(0.01, distance - radius * 1.5));
        camera.setFarClip(Math.max(CameraConfig.FAR_CLIP, distance + radius * 1.5));
    }

    for (Group container : modelContainers) {
        if (container != null) {
            container.setTranslateX(0);
            container.setTranslateY(0);
            container.setTranslateZ(0);
        }
    }
}
```

- [ ] **Step 5: 重置独立相机裁剪面**

`resetAllViewports()` 中重置每个 subCamera 时补充：

```java
subCameras[gIdx].setNearClip(CameraConfig.NEAR_CLIP);
subCameras[gIdx].setFarClip(CameraConfig.FAR_CLIP);
```

---

### Task 8: Fx3DViewerApp 装配与加载/清空联动

**Files:**
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java`

- [ ] **Step 1: createCoreComponents**

```java
c.sceneManager = new Scene3DManager();
c.presentation = new ModelPresentation();
c.presentation.registerRoot(c.sceneManager.getMoleculeGroup());
```

添加 import `com.bingbaihanji.scene.ModelPresentation`。

- [ ] **Step 2: createInteractions**

```java
c.pickingController = new PickingController();
c.presentation.setBeforeApply(c.pickingController::restorePickedMesh);
c.mouseInteraction = new MouseInteraction(c.cameraSystem, c.viewingAxes, c.pickingController);
c.keyboardInteraction = new KeyboardInteraction(
        c.cameraSystem, c.sceneManager, c.viewingAxes, c.presentation);
```

- [ ] **Step 3: createMenuAndLayout**

```java
c.menuEvent = new MenuEvent(c.presentation);
```

`MainLayout` 构造调用末尾传入 `c.presentation`，随后：

```java
c.mainLayout.setBeforeMultiViewportEnter(c.menuEvent::resetPointCloudMode);
c.mainLayout.setOnMultiViewportChanged(this::onMultiViewportChanged);
```

新增：

```java
private void onMultiViewportChanged(boolean multiViewport) {
    c.menuEvent.applyMultiViewportMenuState(c.menuNode, multiViewport);
}
```

- [ ] **Step 4: setupMenuFunctions 调用点**

```java
c.menuEvent.menuSetDrawMode(c.menuNode);
c.menuEvent.menuToggleBackFaceCulling(c.menuNode);
c.menuEvent.setupShadingModes(c.menuNode);
```

其余调用保持。

- [ ] **Step 5: beforeModelInstall**

```java
private void beforeModelInstall() {
    c.pickingController.restorePickedMesh();
    c.menuEvent.resetModelVisualization(c.menuNode);
}
```

- [ ] **Step 6: onModelLoaded**

```java
private void onModelLoaded() {
    c.statusBar.updateModelStats();
    Bounds bounds = c.sceneManager.getMoleculeGroup().getBoundsInParent();
    c.sceneManager.rebuildBoundingBox(bounds);
    c.sceneManager.rebuildNormals();
    c.modelInfoPanel.updateFromModel(c.sceneManager.getMoleculeGroup(), "已加载模型");

    c.presentation.resetForNewModel(c.sceneManager.getMoleculeGroup());
    c.cameraSystem.fitToView(bounds, c.mainLayout.getSubScene());
    c.mainLayout.refreshMultiViewportModels(bounds);
}
```

添加 import `javafx.geometry.Bounds`。

- [ ] **Step 7: 清空模型回调**

`menuClearModel` 的 `onCleared` 回调中补充：

```java
c.pickingController.restorePickedMesh();
c.presentation.resetForNewModel(c.sceneManager.getMoleculeGroup());
c.mainLayout.refreshMultiViewportModels(
        c.sceneManager.getMoleculeGroup().getBoundsInParent());
```

- [ ] **Step 8: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 9: 人工验证清单

- [ ] 启动应用，导入一个小模型和一个大模型：模型应自动完整可见，不再需要手动滚动缩放。
- [ ] 单视口下切换五种着色模式、线框菜单、背面剔除、V 显隐：行为与原版一致。
- [ ] 进入多视口：着色模式、线框、背面剔除、V 显隐在四个视口同步生效。
- [ ] 多视口下导入/清空模型：四个视口立即刷新，新模型自动 fit。
- [ ] 多视口下点云、包围盒、法线、正交投影、方向光、截图、背景色菜单为禁用状态；退出后恢复可用。
- [ ] 单视口开启正交投影后再进入多视口：自动切回透视，视口 0 正常显示。
- [ ] 多视口下用 M 键或菜单切换：菜单“多视口”勾选状态与实际一致。
- [ ] 拾取高亮后切换着色模式或导入新模型：不再残留橙色/青色材质或错误 CullFace。

