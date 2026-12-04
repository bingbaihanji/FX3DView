# 工作台左置、主题统一与模型树双击高亮 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将模型工作台移到左侧，统一工作台全部控件的应用暗/亮主题，并支持双击模型树任意节点时高亮其对应网格；同时修复剖切、多视口同步与测量拾取的相关问题。

**Architecture:** 工作台仍由 `ModelWorkspacePanel` 维护，新增作用域 CSS 与 theme-dark/theme-light 样式类；双击通过面板回调把网格 ID 交给 `Fx3DViewerApp`，由 `SceneModelAdapter` 与 `MultiViewportLayout` 定位 MeshView，再由扩展后的 `PickingController` 统一高亮。剖切通过 `AdaptedScene` 的原始网格映射与缓存同步到多视口。

**Tech Stack:** Java 25、JavaFX 25.0.3、Maven、SLF4J、现有 `ModelWorkspace` / `SceneModelAdapter` 架构。

---

## File Structure

- Create: `src/main/resources/css/workspace-theme.css`
- Modify: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java`
- Modify: `src/main/java/com/bingbaihanji/ui/MainLayout.java`
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java`
- Modify: `src/main/java/com/bingbaihanji/interaction/PickingController.java`
- Modify: `src/main/java/com/bingbaihanji/ui/MultiViewportLayout.java`
- Modify: `src/main/java/com/bingbaihanji/workspace/SceneModelAdapter.java`
- Modify: `src/main/java/com/bingbaihanji/clip/ClipController.java`
- Modify: `src/main/java/com/bingbaihanji/measurement/MeasurementController.java`
- Modify: `src/main/java/com/bingbaihanji/measurement/MeasurementOverlay.java`

验证方式：`mvn -q compile` + 人工业务验证；本计划不新增测试类，也不自动提交 git。

---

### Task 1: 工作台左置、初始隐藏与菜单状态同步

**Files:**
- Modify: `src/main/java/com/bingbaihanji/ui/MainLayout.java:151-156`
- Modify: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java:130-155`
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java:173,216,316-318`

- [ ] **Step 1: 将工作台放到 BorderPane 左侧并默认隐藏**

`MainLayout` 构造器末尾改为：

```java
rootPane.setCenter(centerPane);
rootPane.setTop(menuBar);
rootPane.setBottom(statusBar);
rootPane.setLeft(modelWorkspacePanel);
modelWorkspacePanel.setVisible(false);
modelWorkspacePanel.setManaged(false);
```

- [ ] **Step 2: 由面板自身负责显示/隐藏**

`ModelWorkspacePanel.showDocument(...)` 开头增加：

```java
setVisible(true);
setManaged(true);
```

`ModelWorkspacePanel.clearDocument()` 结尾增加：

```java
setVisible(false);
setManaged(false);
```

- [ ] **Step 3: 同步“模型信息”菜单勾选**

`Fx3DViewerApp.createMenuAndLayout()` 中：

```java
c.menuNode.getModelInfoToggle().setSelected(false);
```

`onModelLoaded()` 在 `showDocument(...)` 之后：

```java
c.menuNode.getModelInfoToggle().setSelected(true);
```

清空模型回调中，将原来的手动隐藏改为：

```java
c.modelWorkspacePanel.clearDocument();
c.menuNode.getModelInfoToggle().setSelected(false);
```

并删除紧随其后的 `setVisible(false)` / `setManaged(false)` 两行。

- [ ] **Step 4: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 2: 工作台作用域主题

**Files:**
- Create: `src/main/resources/css/workspace-theme.css`
- Modify: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java:107-122,226-233`

- [ ] **Step 1: 新增工作台主题样式表**

```css
.workspace-panel {
    -fx-background-color: -fx-background;
}

.workspace-panel.theme-dark {
    -fx-base: #3c3f41;
    -fx-background: #2b2b2b;
    -fx-control-inner-background: #333638;
    -fx-control-inner-background-alt: derive(-fx-control-inner-background, 4%);
    -fx-text-background-color: #e0e0e0;
    -fx-accent: #4a90d9;
    -fx-focus-color: #4a90d9;
    -fx-faint-focus-color: #4a90d922;
    -fx-selection-bar: #4a90d9;
    -fx-selection-bar-non-focused: #5a5e61;
}

.workspace-panel.theme-light {
    -fx-base: #ececec;
    -fx-background: #e0e0e0;
    -fx-control-inner-background: #ffffff;
    -fx-control-inner-background-alt: derive(-fx-control-inner-background, -2%);
    -fx-text-background-color: #1a1a1a;
    -fx-accent: #3a7bd5;
    -fx-focus-color: #3a7bd5;
    -fx-faint-focus-color: #3a7bd522;
    -fx-selection-bar: #3a7bd5;
    -fx-selection-bar-non-focused: #b8c9dd;
}

.workspace-panel .label,
.workspace-panel .check-box,
.workspace-panel .radio-button,
.workspace-panel .tab-label {
    -fx-text-fill: -fx-text-background-color;
}

.workspace-panel .tree-view,
.workspace-panel .list-view {
    -fx-background-color: -fx-control-inner-background;
}

.workspace-panel .tree-cell,
.workspace-panel .list-cell {
    -fx-text-fill: -fx-text-background-color;
}

.workspace-panel .tab-pane {
    -fx-background-color: -fx-background;
}

.workspace-panel .tab-pane > .tab-header-area > .tab-header-background {
    -fx-background-color: -fx-background;
}

.workspace-panel .tab-pane > .tab-header-area > .headers-region > .tab {
    -fx-background-color: -fx-base;
}

.workspace-panel .tab-pane > .tab-header-area > .headers-region > .tab:selected {
    -fx-background-color: -fx-control-inner-background;
}

.workspace-panel .button {
    -fx-text-fill: -fx-text-background-color;
}

.workspace-panel .combo-box-base {
    -fx-background-color: -fx-base;
}
```

- [ ] **Step 2: 面板构造器挂载样式表与样式类**

`ModelWorkspacePanel` 构造器开头：

```java
getStyleClass().add("workspace-panel");
getStylesheets().add(Objects.requireNonNull(
        getClass().getResource("/css/workspace-theme.css")).toExternalForm());
```

- [ ] **Step 3: applyTheme 只切换样式类**

把原 `applyTheme(boolean dark)` 方法整体替换为：

```java
public void applyTheme(boolean dark) {
    getStyleClass().removeAll("theme-dark", "theme-light");
    getStyleClass().add(dark ? "theme-dark" : "theme-light");
}
```

同时删除 `Background`、`BackgroundFill`、`Color` 等仅用于旧内联主题的 import，并删除 `modelTree.setStyle(...)`、`performanceValues...setTextFill(...)`、`measurementStatus.setTextFill(...)` 三处程序化配色。

- [ ] **Step 4: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 3: PickingController 支持多网格高亮

**Files:**
- Modify: `src/main/java/com/bingbaihanji/interaction/PickingController.java`

- [ ] **Step 1: 用高亮状态列表替换单网格字段**

删除 `pickedMesh`、`pickedOldMaterial`、`pickedOldDrawMode`、`pickedOldCullFace` 字段，改为：

```java
private final List<PickedMesh> pickedMeshes = new ArrayList<>();

private boolean pickedWireframe;

private Consumer<String> onPickedMeshChanged;

private record PickedMesh(MeshView meshView, Material material,
                          DrawMode drawMode, CullFace cullFace) {
}
```

添加 `java.util.ArrayList`、`java.util.Collection`、`java.util.LinkedHashSet`、`java.util.List` import。

- [ ] **Step 2: 实现单网格与多网格高亮入口**

```java
public void highlightPickedMesh(MeshView mesh) {
    if (pickedMeshes.size() == 1 && pickedMeshes.get(0).meshView() == mesh) {
        clearPickedMesh();
        return;
    }
    applyHighlight(List.of(mesh), true);
}

public void highlightPickedMeshes(Collection<MeshView> meshes) {
    applyHighlight(meshes == null ? List.of() : meshes, false);
}

private void applyHighlight(Collection<MeshView> meshes, boolean notifySelection) {
    restorePickedVisuals();
    PhongMaterial selectedMaterial = createSelectedMaterial();
    LinkedHashSet<MeshView> unique = new LinkedHashSet<>();
    for (MeshView mesh : meshes) {
        if (mesh == null || !unique.add(mesh)) {
            continue;
        }
        pickedMeshes.add(new PickedMesh(mesh, mesh.getMaterial(),
                mesh.getDrawMode(), mesh.getCullFace()));
        mesh.setMaterial(selectedMaterial);
    }
    pickedWireframe = false;
    if (notifySelection) {
        notifyPickedMeshChanged(pickedMeshes.isEmpty() ? null : pickedMeshes.get(0).meshView());
    }
}
```

- [ ] **Step 3: 恢复视觉与通知语义分离**

```java
public void restorePickedVisuals() {
    for (PickedMesh picked : pickedMeshes) {
        MeshView mesh = picked.meshView();
        if (picked.material() != null) {
            mesh.setMaterial(picked.material());
        }
        if (picked.drawMode() != null) {
            mesh.setDrawMode(picked.drawMode());
        }
        if (picked.cullFace() != null) {
            mesh.setCullFace(picked.cullFace());
        }
        mesh.setScaleX(1.0);
        mesh.setScaleY(1.0);
        mesh.setScaleZ(1.0);
    }
    pickedMeshes.clear();
    pickedWireframe = false;
}

public void restorePickedMesh() {
    restorePickedVisuals();
    notifyPickedMeshChanged(null);
}

public void clearPickedMesh() {
    restorePickedMesh();
}
```

- [ ] **Step 4: 线框切换作用于全部高亮网格**

```java
public void togglePickedWireframe() {
    if (pickedMeshes.isEmpty()) {
        return;
    }
    if (!pickedWireframe) {
        PhongMaterial cyan = new PhongMaterial(Color.CYAN);
        for (PickedMesh picked : pickedMeshes) {
            MeshView mesh = picked.meshView();
            mesh.setDrawMode(DrawMode.LINE);
            mesh.setCullFace(CullFace.NONE);
            mesh.setMaterial(cyan);
            mesh.setScaleX(1.001);
            mesh.setScaleY(1.001);
            mesh.setScaleZ(1.001);
        }
        pickedWireframe = true;
    } else {
        PhongMaterial selectedMaterial = createSelectedMaterial();
        for (PickedMesh picked : pickedMeshes) {
            MeshView mesh = picked.meshView();
            mesh.setDrawMode(picked.drawMode() != null ? picked.drawMode() : DrawMode.FILL);
            mesh.setCullFace(picked.cullFace() != null ? picked.cullFace() : CullFace.NONE);
            mesh.setMaterial(selectedMaterial);
            mesh.setScaleX(1.0);
            mesh.setScaleY(1.0);
            mesh.setScaleZ(1.0);
        }
        pickedWireframe = false;
    }
}
```

新增高亮材质工厂：

```java
private static PhongMaterial createSelectedMaterial() {
    PhongMaterial material = new PhongMaterial();
    material.setDiffuseColor(Color.DARKORANGE);
    material.setSpecularColor(Color.DARKORANGE.deriveColor(0, 1.0, 0.6, 1.0));
    material.setSpecularPower(8);
    return material;
}
```

- [ ] **Step 5: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 4: 模型树双击回调

**Files:**
- Modify: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java:436-450`

- [ ] **Step 1: 增加回调字段与 setter**

```java
private Consumer<List<String>> onMeshesActivated;

private Runnable onSelectionChanged;

public void setOnMeshesActivated(Consumer<List<String>> callback) {
    this.onMeshesActivated = callback;
}

public void setOnSelectionChanged(Runnable callback) {
    this.onSelectionChanged = callback;
}
```

添加 `javafx.scene.input.MouseButton` 与 `java.util.function.Consumer` import。

- [ ] **Step 2: TreeCell 双击事件**

`configureModelTree()` 的 `setCellFactory` 改为：

```java
modelTree.setCellFactory(tree -> {
    TreeCell<WorkspaceEntry> cell = new TreeCell<>() {
        @Override
        protected void updateItem(WorkspaceEntry entry, boolean empty) {
            super.updateItem(entry, empty);
            setText(empty || entry == null ? null : entry.label());
        }
    };
    cell.setOnMouseClicked(event -> {
        if (event.getButton() == MouseButton.PRIMARY
                && event.getClickCount() == 2
                && !cell.isEmpty()) {
            TreeItem<WorkspaceEntry> item = cell.getTreeItem();
            if (item != null) {
                modelTree.getSelectionModel().select(item);
                List<String> meshIds = new ArrayList<>();
                collectMeshIds(item, meshIds);
                if (!meshIds.isEmpty() && onMeshesActivated != null) {
                    onMeshesActivated.accept(List.copyOf(meshIds));
                }
                event.consume();
            }
        }
    });
    return cell;
});
```

- [ ] **Step 3: 选择变化时清除视觉高亮**

选择监听器改为：

```java
modelTree.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) -> {
    if (!updatingTreeSelection) {
        selectTreeItem(selected);
        if (onSelectionChanged != null) {
            onSelectionChanged.run();
        }
    }
});
```

- [ ] **Step 4: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 5: 多视口网格查找、原始网格映射与剖切同步

**Files:**
- Modify: `src/main/java/com/bingbaihanji/ui/MultiViewportLayout.java`
- Modify: `src/main/java/com/bingbaihanji/ui/MainLayout.java`

- [ ] **Step 1: MultiViewportLayout 保存原始网格映射**

增加字段：

```java
private Map<String, TriangleMesh> originalMeshesByMeshId = Map.of();
```

新增 setter：

```java
public void setOriginalMeshes(Map<String, TriangleMesh> originalMeshes) {
    this.originalMeshesByMeshId = originalMeshes == null ? Map.of() : Map.copyOf(originalMeshes);
}
```

- [ ] **Step 2: 克隆时优先使用原始网格**

在 `buildSharedModelGroup()` 顶层 MeshView 分支与 `cloneNodeHierarchy(...)` 的 MeshView 分支中：

```java
TriangleMesh meshGeometry = mesh.getUserData() instanceof String meshId
        ? originalMeshesByMeshId.getOrDefault(meshId, mesh.getMesh())
        : mesh.getMesh();
MeshView copy = new MeshView(meshGeometry);
```

其余 id/userData/material/drawMode/cullFace/visible/transforms 复制保持不变。

- [ ] **Step 3: 新增按网格 ID 查找克隆节点**

```java
/**
 * 在工作台网格 ID 集合对应的所有多视口克隆中查找 MeshView.
 */
public List<MeshView> findMeshViews(Collection<String> meshIds) {
    List<MeshView> meshes = new ArrayList<>();
    for (Group root : registeredModelRoots) {
        collectMeshViews(root, meshIds, meshes);
    }
    return meshes;
}

private void collectMeshViews(Node node, Collection<String> meshIds, List<MeshView> meshes) {
    if (node instanceof MeshView meshView
            && meshView.getUserData() instanceof String meshId
            && meshIds.contains(meshId)) {
        meshes.add(meshView);
        return;
    }
    if (node instanceof Group group) {
        for (Node child : group.getChildren()) {
            collectMeshViews(child, meshIds, meshes);
        }
    }
}
```

添加 `java.util.Collection` import。

- [ ] **Step 4: MainLayout 进入/刷新多视口时传入原始网格与剖切结果**

在 `toggleMultiViewport()` 进入分支的两次 `populateFromModel()` 之前：

```java
multiViewportLayout.setOriginalMeshes(modelWorkspacePanel.getOriginalMeshes());
```

在两次 `applyWorkspaceVisibility(modelWorkspace)` 之后：

```java
multiViewportLayout.applyClippedMeshes(modelWorkspacePanel.getClippedMeshes());
```

`refreshMultiViewportModels(Bounds bounds)` 中同样在 `populateFromModel()` 前设置原始网格，在 `applyWorkspaceVisibility` 后应用剖切：

```java
multiViewportLayout.setOriginalMeshes(modelWorkspacePanel.getOriginalMeshes());
multiViewportLayout.populateFromModel();
multiViewportLayout.applyWorkspaceVisibility(modelWorkspace);
multiViewportLayout.applyClippedMeshes(modelWorkspacePanel.getClippedMeshes());
```

- [ ] **Step 5: ModelWorkspacePanel 暴露原始网格映射**

```java
/**
 * 返回当前主场景使用的原始三角网格映射.
 */
public Map<String, TriangleMesh> getOriginalMeshes() {
    return scene == null ? Map.of() : scene.getOriginalMeshesByMeshId();
}
```

- [ ] **Step 6: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 6: Fx3DViewerApp 双击高亮与拾取视觉恢复接线

**Files:**
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java:136-141,167-173,194-198,306-321`
- Modify: `src/main/java/com/bingbaihanji/ui/MainLayout.java:232`

- [ ] **Step 1: 着色/主题/剖切变化前只恢复视觉，不清空树选择**

`createInteractions()` 中：

```java
c.presentation.setBeforeApply(c.pickingController::restorePickedVisuals);
```

`MainLayout.toggleMultiViewport()` 中把 `pickingController.restorePickedMesh()` 改为：

```java
pickingController.restorePickedVisuals();
```

- [ ] **Step 2: 绑定工作台双击与选择变化回调**

`createMenuAndLayout()` 在现有 `setOnVisibilityChanged` / `setOnClipApplied` 后增加：

```java
c.modelWorkspacePanel.setOnMeshesActivated(this::highlightWorkspaceMeshes);
c.modelWorkspacePanel.setOnSelectionChanged(c.pickingController::restorePickedVisuals);
```

- [ ] **Step 3: 实现高亮查找方法**

```java
private void highlightWorkspaceMeshes(List<String> meshIds) {
    if (meshIds == null || meshIds.isEmpty()) {
        c.pickingController.restorePickedVisuals();
        return;
    }
    List<MeshView> meshes = new ArrayList<>();
    c.modelLoadService.getCurrentScene().ifPresent(scene -> {
        for (String meshId : meshIds) {
            scene.findNodeByMeshId(meshId)
                    .filter(MeshView.class::isInstance)
                    .map(MeshView.class::cast)
                    .ifPresent(meshes::add);
        }
    });
    if (c.mainLayout.isMultiViewport() && c.mainLayout.getMultiViewportLayout() != null) {
        meshes.addAll(c.mainLayout.getMultiViewportLayout().findMeshViews(meshIds));
    }
    c.pickingController.highlightPickedMeshes(meshes);
}
```

添加 `javafx.scene.shape.MeshView` 与 `java.util.ArrayList` import。

- [ ] **Step 4: 模型加载/清空时同步面板与菜单**

`onModelLoaded()` 的 `showDocument(...)` 后：

```java
c.menuNode.getModelInfoToggle().setSelected(true);
```

清空回调中使用：

```java
c.modelWorkspacePanel.clearDocument();
c.menuNode.getModelInfoToggle().setSelected(false);
```

删除 `c.modelWorkspacePanel.setVisible(false)` / `setManaged(false)`。

- [ ] **Step 5: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 7: 剖切缓存、关闭恢复与平面范围缓存

**Files:**
- Modify: `src/main/java/com/bingbaihanji/workspace/SceneModelAdapter.java:55-139`
- Modify: `src/main/java/com/bingbaihanji/clip/ClipController.java:89-148`

- [ ] **Step 1: 每次 applyClip 先清空派生网格缓存**

`AdaptedScene.applyClip` 开头增加：

```java
clippedMeshesByMeshId.clear();
```

关闭剖切时只把每个 MeshView 的 mesh 设回 original，不往缓存写入任何条目。

- [ ] **Step 2: 缓存每个轴的包围范围**

`AdaptedScene` 增加字段：

```java
private final Map<ClipAxis, double[]> planeBoundsByAxis = new EnumMap<>(ClipAxis.class);
```

在构造器中调用：

```java
cacheAxisBounds(originalMeshesByMeshId);
```

实现：

```java
private void cacheAxisBounds(Map<String, TriangleMesh> meshes) {
    for (ClipAxis axis : ClipAxis.values()) {
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (TriangleMesh mesh : meshes.values()) {
            float[] points = new float[mesh.getPoints().size()];
            mesh.getPoints().toArray(points);
            for (int i = 0; i + 2 < points.length; i += 3) {
                double coordinate = axis.coordinate(points[i], points[i + 1], points[i + 2]);
                min = Math.min(min, coordinate);
                max = Math.max(max, coordinate);
            }
        }
        if (!Double.isFinite(min) || !Double.isFinite(max)) {
            min = 0.0;
            max = 0.0;
        }
        planeBoundsByAxis.put(axis, new double[]{min, max});
    }
}

private double planeCoordinate(ClipPlaneState state) {
    double[] range = planeBoundsByAxis.get(state.axis());
    if (range == null) {
        return 0.0;
    }
    return range[0] + (range[1] - range[0]) * state.normalizedPosition();
}
```

删除原 `planeCoordinate(Map<String, TriangleMesh>, ClipPlaneState)` 的遍历实现，`applyClip` 改为调用 `planeCoordinate(state)`。添加 `java.util.EnumMap` import。

- [ ] **Step 3: 关闭状态始终恢复原网格**

`ClipController.applyState` 改为：

```java
private void applyState(boolean finalApply) {
    if (scene == null) {
        return;
    }
    if (state.enabled() && !isControlsAllowed()) {
        return;
    }
    scene.applyClip(state, meshBuilder);
    if (onPreviewChanged != null) {
        onPreviewChanged.run();
    }
    if (finalApply && onApplied != null) {
        onApplied.run();
    }
}
```

`setExtremeConfirmed` 改为：

```java
public void setExtremeConfirmed(boolean confirmed) {
    extremeConfirmed = confirmed;
    if (!confirmed && isExtremeModel()) {
        state = new ClipPlaneState(false, state.axis(), state.normalizedPosition(), state.reversed());
    }
    applyState(true);
}
```

- [ ] **Step 4: 编译检查**

Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 8: 测量拾取保护与文案清理

**Files:**
- Modify: `src/main/java/com/bingbaihanji/measurement/MeasurementOverlay.java:17-24`
- Modify: `src/main/java/com/bingbaihanji/measurement/MeasurementController.java:63-100`
- Modify: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java:294-299,269-274`

- [ ] **Step 1: 测量 overlay 不参与拾取**

`MeasurementOverlay` 构造器/group 初始化处增加：

```java
group.setMouseTransparent(true);
```

- [ ] **Step 2: 只接受模型 MeshView**

`MeasurementController.handlePick` 取到 node 后增加：

```java
if (!(node instanceof MeshView meshView)
        || !(meshView.getUserData() instanceof String)) {
    statusMessage = "请点击模型表面";
    notifyChanged();
    return true;
}
```

三角面面积分支复用该 node；无需重复类型判断时可保留现有 `triangleAreaRecord` 的防御检查。

- [ ] **Step 3: 角度单位使用 °**

`ModelWorkspacePanel` 的测量列表 cell：

```java
setText(record.label() + ": " + String.format("%.3f°", record.value()));
```

`MeasurementOverlay` 角度标签：

```java
addLabel(points.get(1), formatValue(record.value()) + "°");
```

- [ ] **Step 4: 删除未使用方法并编译**

删除 `ModelWorkspacePanel.createUnavailableContent()`。Run: `mvn -q compile`
Expected: BUILD SUCCESS

---

### Task 9: 最终编译与人工验证清单

- [ ] `mvn -q compile`：BUILD SUCCESS。
- [ ] `mvn -q package -DskipTests`：BUILD SUCCESS。
- [ ] 启动应用检查：无模型时左侧工作台隐藏；导入模型后出现；清空后隐藏；菜单勾选同步。
- [ ] 暗/亮主题切换：按钮、Tab、Tree、List、Slider、ComboBox、CheckBox、RadioButton 全部一致。
- [ ] 双击叶子/对象/组/材质：对应网格高亮；四视口四个视口均高亮；单击切换选择时旧高亮清除。
- [ ] 剖切开启 → 进入多视口：四个视口剖切一致；关闭/重置/取消极大模型确认后原网格恢复。
- [ ] 测量工具点击 overlay 不新增记录；角度显示 °。


