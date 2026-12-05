package com.bingbaihanji.app;

import com.bingbaihanji.WindowsThemeJavaFXApp;
import com.bingbaihanji.animation.AutoRotationAnimation;
import com.bingbaihanji.camera.CameraSystem;
import com.bingbaihanji.interaction.DragDropHandler;
import com.bingbaihanji.interaction.KeyboardInteraction;
import com.bingbaihanji.interaction.MouseInteraction;
import com.bingbaihanji.interaction.PickingController;
import com.bingbaihanji.lighting.LightManager;
import com.bingbaihanji.loading.ImporterRegistry;
import com.bingbaihanji.loading.ModelLoadService;
import com.bingbaihanji.loading.ObjImporter;
import com.bingbaihanji.measurement.MeasurementController;
import com.bingbaihanji.measurement.MeasurementOverlay;
import com.bingbaihanji.menu.MenuEvent;
import com.bingbaihanji.menu.MenuNode;
import com.bingbaihanji.rotation.QuaternionRotation;
import com.bingbaihanji.rotation.RotationStrategy;
import com.bingbaihanji.scene.ModelPresentation;
import com.bingbaihanji.scene.Scene3DManager;
import com.bingbaihanji.ui.MainLayout;
import com.bingbaihanji.ui.ModelWorkspacePanel;
import com.bingbaihanji.ui.StatusBar;
import com.bingbaihanji.view.ViewingAxes;
import com.bingbaihanji.workspace.ModelCapability;
import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.scene.Scene;
import javafx.scene.SubScene;
import javafx.scene.control.Alert;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.paint.Color;
import javafx.scene.shape.MeshView;
import javafx.stage.Stage;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * 统一的3D查看器应用程序
 * <p>
 * 通过策略模式支持不同的旋转算法(四元数/矩阵)
 * 使用 ViewerComponents 聚合核心组件,将启动过程拆分为小方法
 * </p>
 *
 * @author bingbaihanji
 */
@Slf4j
public class Fx3DViewerApp extends WindowsThemeJavaFXApp {

    private final RotationStrategy rotationStrategy;

    private final String windowTitle;

    private final ViewerComponents c = new ViewerComponents();

    // 主窗口引用, 用于加载失败对话框的 owner.
    private Stage primaryStage;

    /**
     * 无参构造器,供 GraalVM native-image 反射实例化使用
     */
    public Fx3DViewerApp() {
        this(new QuaternionRotation(), "Fx3DView");
    }

    public Fx3DViewerApp(RotationStrategy rotationStrategy, String windowTitle) {
        this.rotationStrategy = rotationStrategy;
        this.windowTitle = windowTitle;
    }

    // 合并两个包围盒.
    private static Bounds unionBounds(Bounds current, Bounds next) {
        if (current == null) {
            return next;
        }
        double minX = Math.min(current.getMinX(), next.getMinX());
        double minY = Math.min(current.getMinY(), next.getMinY());
        double minZ = Math.min(current.getMinZ(), next.getMinZ());
        double maxX = Math.max(current.getMaxX(), next.getMaxX());
        double maxY = Math.max(current.getMaxY(), next.getMaxY());
        double maxZ = Math.max(current.getMaxZ(), next.getMaxZ());
        return new BoundingBox(minX, minY, minZ, maxX - minX, maxY - minY, maxZ - minZ);
    }

    @Override
    public void startWindowsThemeUI(Stage primaryStage) {
        log.info("启动 {} 版本", rotationStrategy.getStrategyName());
        this.primaryStage = primaryStage;

        createCoreComponents();
        addCameraToScene();
        createInteractions();
        createMenuAndLayout();
        attachDragDrop();
        addThemeToggleMenu(primaryStage);
        bindInteractions(primaryStage);
        configureWindow(primaryStage);
        setupMenuFunctions(primaryStage);
        syncViewingAxes();
        setupMiniAxesSync();

        log.info("应用程序启动完成");
    }

    /**
     * 创建核心组件并注入旋转策略
     */
    private void createCoreComponents() {
        c.sceneManager = new Scene3DManager();
        c.measurementOverlay = new MeasurementOverlay();
        c.measurementOverlay.attachTo(c.sceneManager.getRoot());
        c.measurementOverlay.setModelRoot(c.sceneManager.getMoleculeGroup());
        c.measurementOverlay.applyTheme(true);
        c.measurementController = new MeasurementController();
        c.measurementController.setWorldTransform(c.sceneManager.getRoot()::sceneToLocal);
        c.measurementController.setOnChanged(controller ->
                c.measurementOverlay.refresh(controller.getRecords()));
        c.presentation = new ModelPresentation();
        c.presentation.registerRoot(c.sceneManager.getMoleculeGroup());
        c.cameraSystem = new CameraSystem(rotationStrategy);
        c.viewingAxes = new ViewingAxes(180.0);
        c.lightManager = new LightManager(c.sceneManager.getWorld());
        // 方向光默认关闭,不调用 attachToScene(),由用户通过菜单手动开启
        c.statusBar = new StatusBar(c.cameraSystem, c.sceneManager);
        c.modelWorkspacePanel = new ModelWorkspacePanel();
        c.modelWorkspacePanel.bindMeasurementController(c.measurementController);

        // 创建导入器注册表并注册 OBJ 格式(新增格式在此注册即可)
        c.importerRegistry = new ImporterRegistry();
        c.importerRegistry.register(ObjImporter.SUPPORTED_EXT, ObjImporter::new);
        c.modelLoadService = new ModelLoadService(
                c.sceneManager.getWorld(),
                c.sceneManager.getMoleculeGroup(),
                c.importerRegistry,
                this::beforeModelInstall,
                this::onModelLoaded,
                task -> c.statusBar.bindToLoadingTask(task),
                this::showLoadFailure);
    }

    /**
     * 将相机添加到场景图
     */
    private void addCameraToScene() {
        c.sceneManager.getRoot().getChildren().add(c.cameraSystem.getCameraRootTransform());
    }

    /**
     * 创建交互处理器
     */
    private void createInteractions() {
        c.pickingController = new PickingController();
        c.pickingController.setOnPickedMeshChanged(this::syncPickedMeshSelection);
        // 展示状态变化前只还原高亮视觉，保留模型树选择
        c.presentation.setBeforeApply(c.pickingController::restorePickedVisuals);
        c.mouseInteraction = new MouseInteraction(c.cameraSystem, c.viewingAxes, c.pickingController);
        c.mouseInteraction.setMeasurementController(c.measurementController);
        c.keyboardInteraction = new KeyboardInteraction(
                c.cameraSystem, c.sceneManager, c.viewingAxes, c.presentation);
        c.keyboardInteraction.setOnMultiViewportToggle(() -> c.mainLayout.toggleMultiViewport());
    }

    /**
     * 创建菜单和UI布局
     */
    private void createMenuAndLayout() {
        // 菜单事件处理器(实例级状态管理)
        c.menuEvent = new MenuEvent(c.presentation);
        c.menuNode = new MenuNode();

        // 根据当前策略预选旋转引擎菜单项
        String strategyName = rotationStrategy.getStrategyName();
        if (strategyName.contains("四元数")) {
            c.menuNode.getEngineQuaternion().setSelected(true);
        } else {
            c.menuNode.getEngineMatrix().setSelected(true);
        }

        // 创建UI布局
        c.mainLayout = new MainLayout(c.sceneManager, c.cameraSystem, c.viewingAxes,
                c.menuNode.getMenuBar(), c.statusBar, c.modelWorkspacePanel,
                c.mouseInteraction, c.pickingController, c.presentation,
                c.modelLoadService.getWorkspace());
        c.mainLayout.setBeforeMultiViewportEnter(c.menuEvent::resetPointCloudMode);
        c.mainLayout.setOnMultiViewportChanged(this::onMultiViewportChanged);
        c.keyboardInteraction.setOnViewResetCompleted(c.mainLayout::fitCurrentModelToView);
        c.modelWorkspacePanel.setOnVisibilityChanged(c.mainLayout::applyWorkspaceVisibility);
        c.modelWorkspacePanel.setOnClipApplied(() ->
                c.mainLayout.applyClippedMeshes(c.modelWorkspacePanel.getClippedMeshes()));
        c.modelWorkspacePanel.setOnMeshesActivated(this::highlightWorkspaceMeshes);
        c.modelWorkspacePanel.setOnSelectionChanged(c.pickingController::restorePickedVisuals);
        c.modelWorkspacePanel.setOnFitSelection(this::fitWorkspaceSelection);
        c.menuNode.getModelInfoToggle().setSelected(false);
    }

    /**
     * 多视口模式变化时同步菜单可用状态与勾选状态。
     */
    private void onMultiViewportChanged(boolean multiViewport) {
        c.menuEvent.applyMultiViewportMenuState(c.menuNode, multiViewport);
        c.modelWorkspacePanel.setMeasurementAvailable(!multiViewport);
    }

    /**
     * 绑定拖放加载(含进度条绑定)
     */
    private void attachDragDrop() {
        c.dragDrop = new DragDropHandler(c.modelLoadService, c.importerRegistry);
        c.dragDrop.setOnUnsupportedFile(this::showUnsupportedDrop);
        c.dragDrop.attachToPane(c.mainLayout.getCenterPane());
    }

    /**
     * 显示模型加载失败对话框.
     *
     * @param file 加载失败的文件
     * @param error 失败异常
     */
    private void showLoadFailure(File file, Throwable error) {
        String detail = error == null || error.getMessage() == null
                ? "未知错误" : error.getMessage();
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("加载失败");
        alert.setHeaderText("无法加载模型: " + file.getName());
        alert.setContentText(detail);
        if (primaryStage != null) {
            alert.initOwner(primaryStage);
        }
        alert.showAndWait();
    }

    /**
     * 显示拖放文件格式不支持提示.
     *
     * @param file 不支持的文件
     */
    private void showUnsupportedDrop(File file) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("不支持的格式");
        alert.setHeaderText("无法导入文件: " + file.getName());
        alert.setContentText("当前仅支持已注册的 3D 模型格式.");
        if (primaryStage != null) {
            alert.initOwner(primaryStage);
        }
        alert.showAndWait();
    }

    /**
     * 安装新模型前清理依赖旧模型节点的可视化状态.
     */
    private void beforeModelInstall() {
        c.pickingController.restorePickedMesh();
        c.measurementController.clearRecords();
        c.menuEvent.resetModelVisualization(c.menuNode);
    }

    /**
     * 模型加载完成后的UI更新回调
     */
    private void onModelLoaded() {
        c.statusBar.updateModelStats();
        Bounds bounds = c.sceneManager.getMoleculeGroup().getBoundsInParent();
        c.sceneManager.rebuildBoundingBox(bounds);
        ModelCapability capability = c.modelLoadService.getWorkspace().getDocument()
                .map(document -> document.getPreflight().capability())
                .orElse(ModelCapability.NORMAL);
        c.sceneManager.resetNormals();
        c.menuNode.getNormalToggle().setDisable(capability != ModelCapability.NORMAL);
        c.menuNode.getPlotsMode().setDisable(capability != ModelCapability.NORMAL);
        if (capability == ModelCapability.NORMAL && c.menuNode.getNormalToggle().isSelected()) {
            c.sceneManager.rebuildNormals();
        }
        c.modelWorkspacePanel.showDocument(c.modelLoadService.getWorkspace(),
                c.modelLoadService.getCurrentScene().orElse(null));
        c.menuNode.getModelInfoToggle().setSelected(true);

        // 新模型安装后重置展示状态缓存，并按包围盒适配主相机
        c.presentation.resetForNewModel(c.sceneManager.getMoleculeGroup());
        c.cameraSystem.fitToView(bounds, c.mainLayout.getSubScene());
        c.statusBar.updateCameraLabel();
        // 多视口模式下同步刷新克隆并适配独立相机
        c.mainLayout.refreshMultiViewportModels(bounds);
    }

    /**
     * 添加主题切换菜单
     */
    private void addThemeToggleMenu(Stage primaryStage) {
        MenuBar menuBar = c.menuNode.getMenuBar();
        for (Menu menu : menuBar.getMenus()) {
            if (menu.getGraphic() instanceof Label label && "视图".equals(label.getText())) {
                MenuItem wTheme = new MenuItem("切换主题");
                wTheme.setOnAction(event -> toggleTheme(primaryStage));
                menu.getItems().add(wTheme);
                break;
            }
        }
    }

    /**
     * 切换主题(标题栏 + 菜单 + 背景 + 状态栏 + 信息面板)
     */
    private void toggleTheme(Stage primaryStage) {
        toggleDarkTitleBar(primaryStage);
        c.menuNode.toggleMenuTheme();
        setThemeBackground(primaryStage, c.mainLayout.getSubScene());
        c.statusBar.applyTheme(c.menuNode.isDarkTheme());
        c.modelWorkspacePanel.applyTheme(c.menuNode.isDarkTheme());
        c.measurementOverlay.applyTheme(c.menuNode.isDarkTheme());
        c.mainLayout.applyTheme(c.menuNode.isDarkTheme());
    }

    /**
     * 根据主题设置场景背景色
     */
    private void setThemeBackground(Stage primaryStage, SubScene subScene) {
        subScene.setFill(isDark(primaryStage) ? Color.valueOf("#808080") : Color.valueOf("#e6e6e6"));
    }

    /**
     * 绑定输入事件到场景
     */
    private void bindInteractions(Stage primaryStage) {
        c.mouseInteraction.attachToSubScene(c.mainLayout.getSubScene());
        Scene scene = new Scene(c.mainLayout.getRootPane());
        c.keyboardInteraction.attachToScene(scene);
        scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE
                    && c.measurementController.getActiveTool() != com.bingbaihanji.measurement.MeasurementTool.NONE) {
                c.measurementController.cancelPending();
                event.consume();
            }
        });
        primaryStage.setScene(scene);
    }

    /**
     * 配置窗口属性
     */
    private void configureWindow(Stage primaryStage) {
        setWindowIcon(primaryStage);
        primaryStage.setTitle(windowTitle + " - " + rotationStrategy.getStrategyName());
        primaryStage.show();
    }

    /**
     * 注册所有菜单功能
     */
    private void setupMenuFunctions(Stage primaryStage) {
        SubScene subScene = c.mainLayout.getSubScene();
        c.menuEvent.import3DModel(primaryStage, c.menuNode,
                c.modelLoadService,
                c.importerRegistry);
        c.menuEvent.screenshots(primaryStage, c.menuNode, subScene);
        c.menuEvent.setBackgroundColor(c.menuNode, subScene);
        c.menuEvent.menuSetupLighting(c.menuNode, c.sceneManager.getWorld(), c.mainLayout);
        c.menuEvent.menuSetDrawMode(c.menuNode);
        c.menuEvent.menuSetDotPlots(c.menuNode, c.sceneManager.getMoleculeGroup());
        c.menuEvent.menuToggleBoundingBox(c.menuNode, c.sceneManager);
        c.menuEvent.menuToggleNormals(c.menuNode, c.sceneManager);
        c.menuEvent.menuToggleBackFaceCulling(c.menuNode);
        c.menuEvent.menuToggleModelInfo(c.menuNode, c.modelWorkspacePanel);
        c.menuEvent.setupShadingModes(c.menuNode);
        c.menuEvent.menuToggleDirectionalLight(c.menuNode, c.lightManager);
        c.menuEvent.menuDirectionalLight(c.menuNode, c.lightManager);
        c.menuEvent.menuClearModel(c.menuNode, c.sceneManager, () -> {
            c.modelLoadService.cancelCurrentLoad();
            c.modelLoadService.clearCurrentScene();
            c.pickingController.restorePickedMesh();
            c.measurementController.clearRecords();
            c.modelLoadService.getWorkspace().clear();
            c.sceneManager.resetNormals();
            c.menuNode.getNormalToggle().setDisable(false);
            c.menuNode.getPlotsMode().setDisable(false);
            c.statusBar.updateModelStats();
            c.modelWorkspacePanel.clearDocument();
            c.menuNode.getModelInfoToggle().setSelected(false);
            c.presentation.resetForNewModel(c.sceneManager.getMoleculeGroup());
            c.mainLayout.refreshMultiViewportModels(
                    c.sceneManager.getMoleculeGroup().getBoundsInParent());
        });
        c.menuEvent.setupPresetViews(c.menuNode, c.cameraSystem, c.viewingAxes);
        c.menuEvent.menuToggleOrtho(c.menuNode, c.cameraSystem, subScene);
        // 同步菜单勾选状态与相机实际投影模式(多视口切换等情况可能程序化切回透视)
        c.cameraSystem.orthographicProperty().addListener((obs, old, isOrtho) ->
                c.menuNode.getOrthoToggle().setSelected(isOrtho));
        c.menuEvent.menuResetView(c.menuNode, c.cameraSystem, c.viewingAxes, c.mainLayout);
        c.menuEvent.menuToggleMultiView(c.menuNode, c.mainLayout);
        c.menuEvent.setupRotationEngineMenu(c.menuNode, c.cameraSystem, c.viewingAxes,
                () -> updateStrategyUI(primaryStage),
                () -> updateStrategyUI(primaryStage));

        primaryStage.setOnCloseRequest(event -> disposeComponents());
    }

    /**
     * 旋转策略切换后更新UI
     */
    private void updateStrategyUI(Stage primaryStage) {
        c.statusBar.updateStrategyLabel();
        primaryStage.setTitle(windowTitle + " - " + c.cameraSystem.getRotationStrategy().getStrategyName());
    }

    // 将主视口拾取同步到工作区和层级树, 不让高亮材质承担状态职责.
    private void syncPickedMeshSelection(String meshId) {
        if (meshId == null) {
            c.modelLoadService.getWorkspace().selectMeshes(List.of());
        } else {
            c.modelLoadService.getWorkspace().selectMeshes(List.of(meshId));
        }
        c.modelWorkspacePanel.selectMesh(meshId);
    }

    /**
     * 双击模型树节点后，在主场景和多视口克隆中高亮其全部网格。
     */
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

    /**
     * 将相机适配到模型树当前选中的网格.
     *
     * @param meshIds 选中的稳定网格标识
     */
    private void fitWorkspaceSelection(List<String> meshIds) {
        if (meshIds == null || meshIds.isEmpty()) {
            return;
        }
        List<MeshView> meshes = new ArrayList<>();
        if (c.mainLayout.isMultiViewport() && c.mainLayout.getMultiViewportLayout() != null) {
            meshes.addAll(c.mainLayout.getMultiViewportLayout().findMainViewportMeshViews(meshIds));
        } else {
            c.modelLoadService.getCurrentScene().ifPresent(scene -> {
                for (String meshId : meshIds) {
                    scene.findNodeByMeshId(meshId)
                            .filter(MeshView.class::isInstance)
                            .map(MeshView.class::cast)
                            .ifPresent(meshes::add);
                }
            });
        }
        Bounds selectionBounds = null;
        for (MeshView mesh : meshes) {
            Bounds nodeBounds = mesh.localToScene(mesh.getBoundsInLocal());
            if (nodeBounds.isEmpty()) {
                continue;
            }
            selectionBounds = unionBounds(selectionBounds, nodeBounds);
        }
        if (selectionBounds != null) {
            c.mainLayout.fitToBounds(selectionBounds, true);
        }
    }

    /**
     * 初始同步辅助轴
     */
    private void syncViewingAxes() {
        c.viewingAxes.updateAxes(c.cameraSystem.getRotationStrategy().getRotationAffine());
    }

    /**
     * 设置拖拽旋转后的同步回调(迷你轴 + 点云 billboard)
     */
    private void setupMiniAxesSync() {
        c.mouseInteraction.setOnRotationUpdated(() -> {
            // 同步迷你轴
            if (c.mainLayout.isMultiViewport() && c.mainLayout.getMultiViewportLayout() != null) {
                c.mainLayout.getMultiViewportLayout().syncViewport0MiniAxes();
            }
            // 刷新点云 billboard 方向,使其始终面朝相机
            c.menuEvent.refreshPointCloud(
                    c.cameraSystem.getRotationStrategy().getRotationAffine());
        });
    }

    /**
     * 设置窗口图标
     */
    private void setWindowIcon(Stage primaryStage) {
        URL iconUrl = getClass().getResource("/icon.png");
        if (iconUrl != null) {
            primaryStage.getIcons().add(new Image(iconUrl.toString()));
        } else {
            log.warn("窗口图标文件未找到");
        }
    }

    // ==================== Getters ====================

    public Scene3DManager getSceneManager() {
        return c.sceneManager;
    }

    public CameraSystem getCameraSystem() {
        return c.cameraSystem;
    }

    public ViewingAxes getViewingAxes() {
        return c.viewingAxes;
    }

    public AutoRotationAnimation getAutoRotation() {
        return c.keyboardInteraction.getAutoRotation();
    }

    private void disposeComponents() {
        if (c.modelLoadService != null) {
            c.modelLoadService.dispose();
        }
        if (c.dragDrop != null) {
            c.dragDrop.dispose();
        }
        if (c.keyboardInteraction != null) {
            c.keyboardInteraction.dispose();
        }
        if (c.statusBar != null) {
            c.statusBar.dispose();
        }
    }
}
