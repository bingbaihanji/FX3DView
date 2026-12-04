package com.bingbaihanji.ui;

import com.bingbaihanji.clip.ClipAxis;
import com.bingbaihanji.clip.ClipController;
import com.bingbaihanji.clip.ClipPlaneState;
import com.bingbaihanji.measurement.MeasurementController;
import com.bingbaihanji.measurement.MeasurementRecord;
import com.bingbaihanji.measurement.MeasurementTool;
import com.bingbaihanji.workspace.ModelDocument;
import com.bingbaihanji.workspace.ModelMesh;
import com.bingbaihanji.workspace.ModelWorkspace;
import com.bingbaihanji.workspace.SceneModelAdapter;
import javafx.scene.shape.TriangleMesh;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioButton;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 模型工作区面板, 显示文档层级和导入性能摘要.
 */
public final class ModelWorkspacePanel extends BorderPane {

    private static final double PANEL_WIDTH = 320.0;

    // 文档层级树.
    private final TreeView<WorkspaceEntry> modelTree = new TreeView<>();

    // 通过稳定网格标识快速定位树叶.
    private final Map<String, TreeItem<WorkspaceEntry>> meshItemsById = new LinkedHashMap<>();

    // 性能页使用的字段标签.
    private final Map<String, Label> performanceValues = new LinkedHashMap<>();

    private final ListView<MeasurementRecord> measurementList = new ListView<>();

    private final Label measurementStatus = new Label("请选择测量工具");

    private final ToggleGroup measurementTools = new ToggleGroup();

    // 页签容器与测量页控件, 用于四视口下禁用测量.
    private TabPane tabs;

    private VBox measureContent;

    private RadioButton measureNoneButton;

    private boolean measurementAvailable = true;

    private MeasurementController measurementController;

    // 模型操作按钮.
    private final Button hideSelectedButton = new Button("隐藏选中");

    private final Button isolateSelectedButton = new Button("隔离选中");

    private final Button restoreVisibilityButton = new Button("恢复显示");

    private final Button fitSelectedButton = new Button("适应选中");

    private final CheckBox clipEnabled = new CheckBox("启用剖切");

    private final ComboBox<ClipAxis> clipAxis = new ComboBox<>();

    private final Slider clipPosition = new Slider(0.0, 1.0, 0.5);

    private final CheckBox clipReverse = new CheckBox("反向剖切");

    private final Button clipReset = new Button("重置剖切");

    private final CheckBox clipExtremeConfirmation = new CheckBox("确认对极大模型执行剖切");

    private final ClipController clipController = new ClipController();

    // 当前工作区和主场景映射.
    private ModelWorkspace workspace;

    private SceneModelAdapter.AdaptedScene scene;

    // 防止外部拾取更新树时回写选择状态.
    private boolean updatingTreeSelection;

    // 可见性变更后的外部布局同步回调.
    private Runnable onVisibilityChanged;

    private Runnable onClipApplied;

    private Consumer<List<String>> onMeshesActivated;

    private Runnable onSelectionChanged;

    private Consumer<List<String>> onFitSelection;

    private boolean updatingClipControls;

    /** 创建固定宽度的模型工作区面板. */
    public ModelWorkspacePanel() {
        getStyleClass().add("workspace-panel");
        getStylesheets().add(Objects.requireNonNull(
                getClass().getResource("/css/workspace-theme.css")).toExternalForm());
        clipAxis.getStylesheets().addAll(getStylesheets());
        setPrefWidth(PANEL_WIDTH);
        setMinWidth(PANEL_WIDTH);
        setMaxWidth(PANEL_WIDTH);
        setCenter(createTabs());
        configureModelTree();
        configureClipControls();
        clipController.setOnApplied(() -> {
            if (onClipApplied != null) {
                onClipApplied.run();
            }
        });
        updateActionState();
        applyTheme(true);
    }

    /**
     * 显示一次成功导入后的活动文档和主场景状态.
     *
     * @param workspace 活动模型工作区
     * @param scene 主视口中的渲染场景
     */
    public void showDocument(ModelWorkspace workspace, SceneModelAdapter.AdaptedScene scene) {
        setVisible(true);
        setManaged(true);
        this.workspace = Objects.requireNonNull(workspace, "Workspace cannot be null");
        this.scene = scene;
        workspace.getDocument().ifPresentOrElse(this::populateDocument, this::clearDocument);
        if (scene != null) {
            clipController.install(workspace, scene);
            syncClipControls();
        } else {
            clipController.clear();
        }
        if (scene != null) {
            scene.applyVisibility(workspace);
        }
        updateActionState();
    }

    /** 清除已加载文档的层级和性能信息. */
    public void clearDocument() {
        workspace = null;
        scene = null;
        clipController.clear();
        meshItemsById.clear();
        modelTree.setRoot(null);
        setPerformanceValues(null);
        updateActionState();
        setVisible(false);
        setManaged(false);
    }

    /**
     * 将外部拾取的稳定网格标识同步到层级树.
     *
     * @param meshId 被拾取的网格标识, null 表示取消选择
     */
    public void selectMesh(String meshId) {
        updatingTreeSelection = true;
        try {
            modelTree.getSelectionModel().clearSelection();
            TreeItem<WorkspaceEntry> meshItem = meshItemsById.get(meshId);
            if (meshItem != null) {
                modelTree.getSelectionModel().select(meshItem);
                scrollTo(meshItem);
            }
        } finally {
            updatingTreeSelection = false;
        }
        updateActionState();
    }

    /**
     * 设置可见性变更后的布局同步回调.
     *
     * @param callback 多视口刷新回调
     */
    public void setOnVisibilityChanged(Runnable callback) {
        this.onVisibilityChanged = callback;
    }

    /** Binds the measure tab to the viewer measurement controller. */
    public void bindMeasurementController(MeasurementController controller) {
        measurementController = Objects.requireNonNull(controller, "controller");
        measurementList.setItems(controller.getRecords());
        measurementStatus.setText(measurementAvailable
                ? controller.getStatusMessage() : "四视口暂不支持测量");
        controller.setOnChanged(changed -> {
            measurementStatus.setText(measurementAvailable
                    ? changed.getStatusMessage() : "四视口暂不支持测量");
            measurementList.refresh();
        });
    }

    /**
     * Enables or disables measurement tools for the current viewport mode.
     *
     * @param available true when measurement is supported
     */
    public void setMeasurementAvailable(boolean available) {
        measurementAvailable = available;
        if (measureContent != null) {
            measureContent.setDisable(!available);
        }
        if (!available) {
            if (measurementController != null) {
                measurementController.setActiveTool(MeasurementTool.NONE);
            }
            if (measureNoneButton != null) {
                measureNoneButton.setSelected(true);
            }
            measurementStatus.setText("四视口暂不支持测量");
            if (tabs != null) {
                tabs.getSelectionModel().select(0);
            }
        } else {
            measurementStatus.setText(measurementController == null
                    ? "请选择测量工具" : measurementController.getStatusMessage());
        }
    }

    /** Sets the callback invoked after a non-preview clipping operation is applied. */
    public void setOnClipApplied(Runnable callback) {
        this.onClipApplied = callback;
    }

    /**
     * 设置模型树双击激活回调。
     *
     * @param callback 接收双击节点下所有网格的稳定标识
     */
    public void setOnMeshesActivated(Consumer<List<String>> callback) {
        this.onMeshesActivated = callback;
    }

    /**
     * 设置模型树选择变化回调（用于清除上一轮视觉高亮）。
     *
     * @param callback 选择变化后的回调
     */
    public void setOnSelectionChanged(Runnable callback) {
        this.onSelectionChanged = callback;
    }

    /**
     * 设置适应选中网格的回调.
     *
     * @param callback 接收选中网格标识
     */
    public void setOnFitSelection(Consumer<List<String>> callback) {
        this.onFitSelection = callback;
    }

    /** Returns the current primary-viewport clipping state. */
    public ClipPlaneState getClipState() {
        return clipController.getState();
    }

    /** Returns the controller for final-apply synchronization with cloned viewports. */
    public ClipController getClipController() {
        return clipController;
    }

    /**
     * 返回当前主视口的剖切派生网格.
     *
     * @return 稳定网格标识到派生网格的映射
     */
    public Map<String, TriangleMesh> getClippedMeshes() {
        return scene == null ? Map.of() : scene.getClippedMeshesByMeshId();
    }

    /**
     * 返回当前主场景使用的原始三角网格映射.
     *
     * @return 稳定网格标识到原始 TriangleMesh 的映射
     */
    public Map<String, TriangleMesh> getOriginalMeshes() {
        return scene == null ? Map.of() : scene.getOriginalMeshesByMeshId();
    }

    /**
     * 应用工作区面板颜色主题.
     *
     * @param dark 是否使用深色主题
     */
    public void applyTheme(boolean dark) {
        getStyleClass().removeAll("theme-dark", "theme-light");
        getStyleClass().add(dark ? "theme-dark" : "theme-light");
    }

    // 创建模型, 占位和性能标签页.
    private TabPane createTabs() {
        Tab modelTab = new Tab("模型", createModelContent());
        modelTab.setClosable(false);

        Tab measureTab = new Tab("测量", createMeasureContent());
        measureTab.setClosable(false);

        Tab clipTab = new Tab("剖切", createClipContent());
        clipTab.setClosable(false);

        Tab performanceTab = new Tab("性能", createPerformanceContent());
        performanceTab.setClosable(false);

        tabs = new TabPane(modelTab, measureTab, clipTab, performanceTab);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        return tabs;
    }

    // 创建模型层级和可见性操作区.
    private VBox createModelContent() {
        VBox content = new VBox(8.0);
        content.setPadding(new Insets(10.0));
        VBox.setVgrow(modelTree, Priority.ALWAYS);

        FlowPane actions = new FlowPane();
        actions.setHgap(6.0);
        actions.setVgap(6.0);
        actions.getChildren().addAll(
                hideSelectedButton, isolateSelectedButton, restoreVisibilityButton, fitSelectedButton);
        hideSelectedButton.setOnAction(event -> hideSelected());
        isolateSelectedButton.setOnAction(event -> isolateSelected());
        restoreVisibilityButton.setOnAction(event -> restoreVisibility());
        fitSelectedButton.setOnAction(event -> fitSelected());
        content.getChildren().addAll(modelTree, actions);
        return content;
    }

    private VBox createMeasureContent() {
        VBox content = new VBox(8.0);
        content.setPadding(new Insets(10.0));
        measureContent = content;
        RadioButton none = measurementRadio("无", MeasurementTool.NONE);
        measureNoneButton = none;
        RadioButton coordinate = measurementRadio("坐标", MeasurementTool.COORDINATE);
        RadioButton distance = measurementRadio("距离", MeasurementTool.DISTANCE);
        RadioButton angle = measurementRadio("角度", MeasurementTool.ANGLE);
        RadioButton area = measurementRadio("三角面面积", MeasurementTool.TRIANGLE_AREA);
        none.setSelected(true);
        content.getChildren().add(new VBox(4.0, none, coordinate, distance, angle, area));
        measurementStatus.setWrapText(true);
        measurementList.setPlaceholder(new Label("暂无测量记录"));
        measurementList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(MeasurementRecord record, boolean empty) {
                super.updateItem(record, empty);
                if (empty || record == null) {
                    setText(null);
                } else if (record.tool() == MeasurementTool.COORDINATE) {
                    setText(record.label());
                } else if (record.tool() == MeasurementTool.ANGLE) {
                    setText(record.label() + ": " + String.format("%.3f°", record.value()));
                } else {
                    setText(record.label() + ": " + String.format("%.3f", record.value()));
                }
            }
        });
        VBox.setVgrow(measurementList, Priority.ALWAYS);
        Button delete = new Button("删除选中");
        delete.setOnAction(event -> {
            if (measurementController != null) {
                measurementController.deleteRecord(measurementList.getSelectionModel().getSelectedItem());
            }
        });
        Button clear = new Button("清空全部");
        clear.setOnAction(event -> {
            if (measurementController != null) {
                measurementController.clearRecords();
            }
        });
        content.getChildren().addAll(measurementStatus, measurementList, new HBox(6.0, delete, clear));
        return content;
    }

    private RadioButton measurementRadio(String label, MeasurementTool tool) {
        RadioButton radio = new RadioButton(label);
        radio.setToggleGroup(measurementTools);
        radio.setOnAction(event -> {
            if (measurementController != null) {
                measurementController.setActiveTool(tool);
            }
        });
        return radio;
    }

    private VBox createClipContent() {
        VBox content = new VBox(10.0);
        content.setPadding(new Insets(12.0));
        clipAxis.getItems().setAll(ClipAxis.values());
        clipAxis.setValue(ClipAxis.X);
        clipAxis.setMaxWidth(Double.MAX_VALUE);
        clipPosition.setMaxWidth(Double.MAX_VALUE);
        clipReset.setOnAction(event -> {
            clipController.reset();
            syncClipControls();
        });
        content.getChildren().addAll(clipEnabled, new Label("剖切轴"), clipAxis,
                new Label("剖切位置"), clipPosition, clipReverse, clipExtremeConfirmation, clipReset);
        return content;
    }

    private void configureClipControls() {
        clipEnabled.selectedProperty().addListener((obs, oldValue, selected) -> {
            if (!updatingClipControls) {
                clipController.setEnabled(selected);
            }
        });
        clipAxis.valueProperty().addListener((obs, oldValue, selected) -> {
            if (!updatingClipControls && selected != null) {
                clipController.setAxis(selected);
            }
        });
        clipPosition.valueProperty().addListener((obs, oldValue, selected) -> {
            if (!updatingClipControls) {
                clipController.setPositionPreview(selected.doubleValue());
            }
        });
        clipPosition.valueChangingProperty().addListener((obs, oldValue, changing) -> {
            if (!changing && !updatingClipControls) {
                clipController.applyPositionNow();
            }
        });
        clipReverse.selectedProperty().addListener((obs, oldValue, selected) -> {
            if (!updatingClipControls) {
                clipController.setReversed(selected);
            }
        });
        clipExtremeConfirmation.selectedProperty().addListener((obs, oldValue, selected) -> {
            if (!updatingClipControls) {
                clipController.setExtremeConfirmed(selected);
                updateClipActionState();
            }
        });
    }

    private void syncClipControls() {
        updatingClipControls = true;
        try {
            var state = clipController.getState();
            clipEnabled.setSelected(state.enabled());
            clipAxis.setValue(state.axis());
            clipPosition.setValue(state.normalizedPosition());
            clipReverse.setSelected(state.reversed());
            clipExtremeConfirmation.setSelected(false);
        } finally {
            updatingClipControls = false;
        }
        updateClipActionState();
    }

    private void updateClipActionState() {
        boolean hasDocument = workspace != null && workspace.getDocument().isPresent();
        boolean allowed = hasDocument && clipController.isControlsAllowed();
        clipEnabled.setDisable(!allowed);
        clipAxis.setDisable(!allowed);
        clipPosition.setDisable(!allowed);
        clipReverse.setDisable(!allowed);
        clipReset.setDisable(!hasDocument);
        clipExtremeConfirmation.setVisible(clipController.isExtremeModel());
        clipExtremeConfirmation.setManaged(clipController.isExtremeModel());
    }

    // 创建性能摘要表格.
    private GridPane createPerformanceContent() {
        GridPane grid = new GridPane();
        grid.setPadding(new Insets(12.0));
        grid.setHgap(8.0);
        grid.setVgap(8.0);
        addPerformanceRow(grid, 0, "来源");
        addPerformanceRow(grid, 1, "文件大小");
        addPerformanceRow(grid, 2, "网格数");
        addPerformanceRow(grid, 3, "顶点数");
        addPerformanceRow(grid, 4, "面数");
        addPerformanceRow(grid, 5, "对象数");
        addPerformanceRow(grid, 6, "组数");
        addPerformanceRow(grid, 7, "材质数");
        addPerformanceRow(grid, 8, "性能等级");
        return grid;
    }

    // 添加单个性能标签和值标签.
    private void addPerformanceRow(GridPane grid, int row, String labelText) {
        Label label = new Label(labelText);
        Label value = new Label("--");
        value.setWrapText(true);
        performanceValues.put(labelText, value);
        grid.addRow(row, label, value);
    }

    // 配置层级树选择, 可见性文本和右键操作.
    private void configureModelTree() {
        modelTree.setShowRoot(false);
        modelTree.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) -> {
            if (!updatingTreeSelection) {
                selectTreeItem(selected);
                if (onSelectionChanged != null) {
                    onSelectionChanged.run();
                }
            }
        });

        ContextMenu treeMenu = new ContextMenu();
        MenuItem showItem = new MenuItem("显示选中");
        showItem.setOnAction(event -> showSelected());
        MenuItem hideItem = new MenuItem("隐藏选中");
        hideItem.setOnAction(event -> hideSelected());
        MenuItem isolateItem = new MenuItem("隔离选中");
        isolateItem.setOnAction(event -> isolateSelected());
        MenuItem fitItem = new MenuItem("适应选中");
        fitItem.setOnAction(event -> fitSelected());
        MenuItem restoreItem = new MenuItem("恢复显示");
        restoreItem.setOnAction(event -> restoreVisibility());
        treeMenu.getItems().addAll(showItem, hideItem, isolateItem, fitItem, restoreItem);

        modelTree.setCellFactory(tree -> {
            TreeCell<WorkspaceEntry> cell = new TreeCell<>() {
                @Override
                protected void updateItem(WorkspaceEntry entry, boolean empty) {
                    super.updateItem(entry, empty);
                    if (empty || entry == null) {
                        setText(null);
                        setOpacity(1.0);
                        return;
                    }
                    boolean hidden = entry.meshId() != null && workspace != null
                            && workspace.getDocument().isPresent()
                            && workspace.getVisibilityByMeshId().containsKey(entry.meshId())
                            && !workspace.isMeshVisible(entry.meshId());
                    setText(entry.label() + (hidden ? " (隐藏)" : ""));
                    setOpacity(hidden ? 0.55 : 1.0);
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
            cell.setOnContextMenuRequested(event -> {
                if (!cell.isEmpty() && cell.getTreeItem() != null) {
                    modelTree.getSelectionModel().select(cell.getTreeItem());
                    treeMenu.show(cell, event.getScreenX(), event.getScreenY());
                    event.consume();
                }
            });
            return cell;
        });
    }

    // 根据文档元数据建立 Object -> Group -> Material -> Mesh 层级.
    private void populateDocument(ModelDocument document) {
        meshItemsById.clear();
        TreeItem<WorkspaceEntry> root = new TreeItem<>(new WorkspaceEntry(documentName(document), null));
        Map<String, Map<String, Map<String, List<ModelMesh>>>> hierarchy = new LinkedHashMap<>();
        for (ModelMesh mesh : document.getMeshes()) {
            hierarchy.computeIfAbsent(mesh.getObjectName(), ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(mesh.getGroupName(), ignored -> new LinkedHashMap<>())
                    .computeIfAbsent(mesh.getMaterialName(), ignored -> new ArrayList<>())
                    .add(mesh);
        }

        hierarchy.forEach((objectName, groups) -> {
                TreeItem<WorkspaceEntry> objectItem = new TreeItem<>(new WorkspaceEntry("对象: " + objectName, null));
            root.getChildren().add(objectItem);
            groups.forEach((groupName, materials) -> {
                TreeItem<WorkspaceEntry> groupItem = new TreeItem<>(new WorkspaceEntry("组: " + groupName, null));
                objectItem.getChildren().add(groupItem);
                materials.forEach((materialName, meshes) -> {
                    TreeItem<WorkspaceEntry> materialItem = new TreeItem<>(
                            new WorkspaceEntry("材质: " + materialName, null));
                    groupItem.getChildren().add(materialItem);
                    for (ModelMesh mesh : meshes) {
                        TreeItem<WorkspaceEntry> meshItem = new TreeItem<>(
                                new WorkspaceEntry("网格: " + mesh.getId(), mesh.getId()));
                        materialItem.getChildren().add(meshItem);
                        meshItemsById.put(mesh.getId(), meshItem);
                    }
                    materialItem.setExpanded(true);
                });
                groupItem.setExpanded(true);
            });
            objectItem.setExpanded(true);
        });
        root.setExpanded(true);
        modelTree.setRoot(root);
        setPerformanceValues(document);
    }

    // 将树中的选择归一化成文档网格选择.
    private void selectTreeItem(TreeItem<WorkspaceEntry> selected) {
        if (workspace == null) {
            return;
        }
        List<String> meshIds = new ArrayList<>();
        collectMeshIds(selected, meshIds);
        workspace.selectMeshes(meshIds);
        updateActionState();
    }

    // 收集一个层级节点下的全部叶网格标识.
    private void collectMeshIds(TreeItem<WorkspaceEntry> item, Collection<String> meshIds) {
        if (item == null) {
            return;
        }
        WorkspaceEntry entry = item.getValue();
        if (entry != null && entry.meshId() != null) {
            meshIds.add(entry.meshId());
        }
        for (TreeItem<WorkspaceEntry> child : item.getChildren()) {
            collectMeshIds(child, meshIds);
        }
    }

    // 显示当前所选网格.
    private void showSelected() {
        if (workspace == null) {
            return;
        }
        workspace.getSelectedMeshIds().forEach(meshId -> workspace.setMeshVisible(meshId, true));
        applyWorkspaceVisibility();
    }

    // 应用隐藏所选网格操作.
    private void hideSelected() {
        if (workspace == null) {
            return;
        }
        workspace.hideSelected();
        applyWorkspaceVisibility();
    }

    // 应用隔离所选网格操作.
    private void isolateSelected() {
        if (workspace == null) {
            return;
        }
        workspace.isolateSelected();
        applyWorkspaceVisibility();
    }

    // 应用可见性恢复操作.
    private void restoreVisibility() {
        if (workspace == null) {
            return;
        }
        workspace.restoreVisibility();
        applyWorkspaceVisibility();
    }

    // 适应当前所选网格.
    private void fitSelected() {
        if (workspace == null || onFitSelection == null) {
            return;
        }
        List<String> meshIds = new ArrayList<>(workspace.getSelectedMeshIds());
        if (!meshIds.isEmpty()) {
            onFitSelection.accept(List.copyOf(meshIds));
        }
    }

    // 将工作区可见性投射到主场景节点.
    private void applyWorkspaceVisibility() {
        if (scene != null) {
            scene.applyVisibility(workspace);
        }
        if (onVisibilityChanged != null) {
            onVisibilityChanged.run();
        }
        modelTree.refresh();
        updateActionState();
    }

    // 根据当前文档和选择状态更新操作可用性.
    private void updateActionState() {
        boolean hasDocument = workspace != null && workspace.getDocument().isPresent();
        boolean hasSelection = hasDocument && !workspace.getSelectedMeshIds().isEmpty();
        hideSelectedButton.setDisable(!hasSelection);
        isolateSelectedButton.setDisable(!hasSelection);
        restoreVisibilityButton.setDisable(!hasDocument);
        fitSelectedButton.setDisable(!hasSelection);
        updateClipActionState();
    }

    // 设置性能页值或其空状态.
    private void setPerformanceValues(ModelDocument document) {
        if (document == null) {
            performanceValues.values().forEach(label -> label.setText("--"));
            return;
        }
        performanceValues.get("来源").setText(documentName(document));
        performanceValues.get("文件大小").setText(formatBytes(document.getPreflight().fileSizeBytes()));
        performanceValues.get("网格数").setText(Integer.toString(document.getMeshes().size()));
        performanceValues.get("顶点数").setText(String.format("%,d", document.getPreflight().vertices()));
        performanceValues.get("面数").setText(String.format("%,d", document.getPreflight().faces()));
        performanceValues.get("对象数").setText(String.format("%,d", document.getPreflight().objects()));
        performanceValues.get("组数").setText(String.format("%,d", document.getPreflight().groups()));
        performanceValues.get("材质数").setText(String.format("%,d", document.getPreflight().materials()));
        performanceValues.get("性能等级").setText(capabilityLabel(document.getPreflight().capability()));
    }

    // 返回适用于面板显示的源文件名称.
    private String documentName(ModelDocument document) {
        return document.getSourcePath().map(this::fileName)
                .or(() -> document.getSourceUri().map(URI::toString))
                .or(() -> document.getSourceUrl().map(Object::toString))
                .orElse("Unknown source");
    }

    // 返回路径末段文件名称.
    private String fileName(Path path) {
        Path fileName = path.getFileName();
        return fileName == null ? path.toString() : fileName.toString();
    }

    // 格式化源文件字节数.
    private String formatBytes(long bytes) {
        if (bytes < 1024L) {
            return bytes + " B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private String capabilityLabel(com.bingbaihanji.workspace.ModelCapability capability) {
        return switch (capability) {
            case NORMAL -> "普通";
            case LARGE -> "大型模型";
            case EXTREME -> "极大模型";
        };
    }

    // 将拾取到的树叶滚动到可见区域.
    private void scrollTo(TreeItem<WorkspaceEntry> item) {
        int row = modelTree.getRow(item);
        if (row >= 0) {
            modelTree.scrollTo(row);
        }
    }

    // 树节点的显示文本和可选稳定网格标识.
    private record WorkspaceEntry(String label, String meshId) {
    }
}
