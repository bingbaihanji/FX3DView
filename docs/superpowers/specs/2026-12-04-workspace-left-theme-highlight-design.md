# 工作台左置、主题统一与模型树双击高亮 Design

**日期：** 2026-12-04

## 目标

把今天新增的右侧模型工作台移到左侧，统一工作台内按钮、页签、列表、树、滑块等控件的暗/亮主题，并支持双击模型树节点时在 3D 场景中高亮对应网格。同时修复本次改动直接涉及的剖切、多视口同步、测量拾取和面板可见性问题。

本次不新增模型格式、不实现模型编辑、不重构整个应用主题系统。

## 范围

### 1. 工作台位置与可见性

- `MainLayout` 将 `ModelWorkspacePanel` 从 `BorderPane` 右侧移到左侧，保持约 320px 固定宽度。
- 无模型时工作台隐藏；模型导入成功后显示；清空模型后隐藏。
- `模型信息` 菜单勾选状态与面板实际可见性同步：
  - 启动/清空后未选中；
  - 导入成功后选中；
  - 用户手动通过菜单显示/隐藏时保持 JavaFX CheckMenuItem 的自动切换。
- 面板显示/隐藏后中心 3D 区域自动扩展，沿用现有 SubScene 尺寸监听。

### 2. 工作台主题

- 新增 `src/main/resources/css/workspace-theme.css`，仅在 `ModelWorkspacePanel` 上生效。
- 面板增加 `workspace-panel` 样式类，并切换 `theme-dark` / `theme-light`。
- 暗色沿用状态栏背景 `#2b2b2b`，浅色沿用 `#e0e0e0`；通过 `-fx-base`、`-fx-background`、`-fx-control-inner-background`、`-fx-text-background-color`、`-fx-accent`、`-fx-focus-color`、`-fx-selection-bar` 等 looked-up 颜色统一控件。
- 显式覆盖 TabPane 页签/标题区、TreeView/ListView 单元格、Button、CheckBox、RadioButton、Slider、ComboBox 按钮区和 Label 文本。
- `ModelWorkspacePanel.applyTheme(boolean)` 只切换样式类；删除当前只覆盖面板背景、TreeView 和少量 Label 的内联样式。
- 测量 overlay 的标记与文字颜色随主题切换（暗色为青/白，浅色为深蓝/黑），避免浅色 3D 背景上白字不可读。
- 主题来源仍是应用内“视图 → 切换主题”的暗/亮状态，不跟随操作系统自动切换。

### 3. 模型树双击高亮

- 双击任意树节点：
  - 叶子“网格”节点 → 高亮该网格；
  - “对象 / 组 / 材质”节点 → 高亮其下全部子孙网格；
  - 双击事件 `consume()`，避免默认展开/折叠干扰。
- 单击仍只更新选择和操作可用性；选择变化时清除上一轮视觉高亮，但不清空树选择。
- `PickingController` 扩展为支持多 MeshView 高亮：
  - 保存每个网格的原始 `Material`、`DrawMode`、`CullFace`；
  - `highlightPickedMeshes(...)` 用于工作台双击，不触发选择监听器；
  - `highlightPickedMesh(...)` 保留 Ctrl/Shift 视口拾取并通知树同步；
  - `restorePickedVisuals()` 只恢复视觉，不通知选择，供 `ModelPresentation` 应用着色前调用；
  - 原 `restorePickedMesh()` / `clearPickedMesh()` 保留通知语义。
- 主场景节点通过 `SceneModelAdapter.findNodeByMeshId` 查找；多视口通过 `MultiViewportLayout` 遍历已注册的克隆根节点，按 `userData` 中的稳定网格 ID 查找并高亮四个视口对应网格。
- 隐藏中的网格保持隐藏，不因高亮自动显示。

### 4. 一并修复的相关问题

1. **剖切缓存复位**：`AdaptedScene.applyClip` 每次先清空 `clippedMeshesByMeshId`；关闭剖切时保持空映射，避免 `ModelWorkspacePanel.getClippedMeshes()` 把旧剖切网格同步到多视口。
2. **极大模型取消确认恢复**：`ClipController.applyState` 在状态关闭时始终应用原网格；仅“启用且未确认”时拒绝。`setExtremeConfirmed(true/false)` 后都触发一次应用。
3. **进入多视口同步剖切**：`MainLayout.toggleMultiViewport` 和 `refreshMultiViewportModels` 在克隆后调用 `applyClippedMeshes(modelWorkspacePanel.getClippedMeshes())`。同时把 `SceneModelAdapter` 保存的原始网格映射传给 `MultiViewportLayout`，克隆必须基于原始网格创建；否则主视口已被剖切时，进入多视口会把剖切网格误当成原始网格，关闭剖切后无法恢复。
4. **剖切平面范围缓存**：`AdaptedScene` 在构建时按 X/Y/Z 缓存原网格的 min/max，预览时用 O(1) 计算平面坐标。
5. **测量误拾取与标记尺寸**：`MeasurementOverlay` 设置 `mouseTransparent`；`MeasurementController` 只接受带稳定网格 ID 的 `MeshView`；角度显示使用 `°`；点/线段/文字的尺寸按模型包围盒对角线缩放，避免小模型上出现固定 2.5 世界单位的巨大标记。
6. **无用代码清理**：删除 `ModelWorkspacePanel.createUnavailableContent()`。

## 架构与数据流

```text
模型树双击
  -> ModelWorkspacePanel 收集选中的 mesh IDs
  -> Fx3DViewerApp.highlightWorkspaceMeshes(ids)
  -> 主场景 SceneModelAdapter.findNodeByMeshId
  -> 多视口 MultiViewportLayout.findMeshViews(ids)
  -> PickingController.highlightPickedMeshes(meshViews)

工作台主题切换
  -> Fx3DViewerApp.toggleTheme
  -> ModelWorkspacePanel.applyTheme(dark)
  -> 切换 workspace-panel 的 theme-dark/theme-light 样式类
  -> CSS looked-up 颜色作用于所有子控件

剖切应用
  -> ClipController.applyState
  -> AdaptedScene.applyClip（清空/重建 clippedMeshesByMeshId）
  -> ModelWorkspacePanel.onClipApplied
  -> MainLayout.applyClippedMeshes 同步多视口克隆
```

## 错误处理与边界

- 双击节点没有对应网格（例如空节点）时不执行高亮。
- 双击时若工作台/场景尚未安装文档，回调为空操作。
- 多视口切换、模型替换、清空模型、着色模式切换前先恢复拾取高亮的视觉状态，避免临时材质被写入 `ModelPresentation` 的原始材质缓存。
- 剖切关闭、重置、取消极大模型确认都必须恢复原始 `TriangleMesh` 引用；剖切派生网格缓存不能残留。
- 测量工具遇到非模型节点时提示“请点击模型表面”，不创建记录。

## 验证

1. `mvn -q compile` 通过。
2. 导入前左侧工作台隐藏；导入后显示；清空后隐藏；菜单勾选同步。
3. 暗/亮主题切换后，工作台按钮、Tab、Tree、List、Slider、ComboBox、CheckBox、RadioButton 颜色一致。
4. 双击叶子/对象/组/材质节点，单视口与四视口均高亮对应网格；单击切换选择时旧高亮清除。
5. 剖切开启后进入多视口，四个视口均显示剖切结果；关闭/重置/取消极大模型确认后均恢复原始网格。
6. 点击测量 overlay 不会新增测量记录；角度显示 `°`。

## 非目标

- 不跟随 Windows 系统主题自动切换。
- 不新增全局应用主题系统。
- 不实现模型树节点双击 fit-to-view/相机聚焦。
- 不新增模型格式、模型编辑或测量持久化。
