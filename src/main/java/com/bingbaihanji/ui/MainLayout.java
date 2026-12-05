package com.bingbaihanji.ui;

import com.bingbaihanji.camera.CameraSystem;
import com.bingbaihanji.interaction.MouseInteraction;
import com.bingbaihanji.interaction.PickingController;
import com.bingbaihanji.scene.ModelPresentation;
import com.bingbaihanji.scene.Scene3DManager;
import com.bingbaihanji.view.ViewingAxes;
import com.bingbaihanji.workspace.ModelWorkspace;
import javafx.geometry.Bounds;
import javafx.scene.Group;
import javafx.scene.SceneAntialiasing;
import javafx.scene.SubScene;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.MenuBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.TriangleMesh;

import java.util.Map;
import java.util.function.Consumer;

/**
 * 主布局管理器
 * <p>
 * 负责组装应用程序的UI布局:
 * - 顶部:菜单栏
 * - 中心:3D子场景 + 辅助轴画布
 * </p>
 *
 * @author bingbaihanji
 */
public class MainLayout {

    private final BorderPane rootPane = new BorderPane();

    private final Pane centerPane = new Pane();

    private final SubScene subScene;

    private final Canvas axesCanvas;

    private final MenuBar menuBar;

    private final StatusBar statusBar;

    private final ModelWorkspacePanel modelWorkspacePanel;

    private final Scene3DManager sceneManager;

    private final CameraSystem cameraSystem;

    private final MouseInteraction mouseInteraction;

    private final PickingController pickingController;

    private final ViewingAxes viewingAxes;

    private final ModelPresentation presentation;

    private final ModelWorkspace modelWorkspace;

    private MultiViewportLayout multiViewportLayout;

    private boolean isMultiViewport = false;

    /**
     * 进入多视口前的准备动作（例如关闭点云模式）
     */
    private Runnable beforeMultiViewportEnter;

    /**
     * 多视口模式变化回调（用于启用/禁用菜单项）
     */
    private Consumer<Boolean> onMultiViewportChanged;

    /**
     * 最近一次为多视口相机执行 fit 的模型包围盒
     */
    private Bounds lastFitBounds;

    /**
     * 构造函数
     *
     * @param sceneManager 场景管理器
     * @param cameraSystem 相机系统
     * @param viewingAxes  辅助轴视图
     * @param menuBar      菜单栏(已配置好的)
     * @param statusBar    状态栏
     */
    public MainLayout(Scene3DManager sceneManager,
                      CameraSystem cameraSystem,
                      ViewingAxes viewingAxes,
                      MenuBar menuBar,
                      StatusBar statusBar,
                      ModelWorkspacePanel modelWorkspacePanel,
                      MouseInteraction mouseInteraction,
                      PickingController pickingController,
                      ModelPresentation presentation,
                      ModelWorkspace modelWorkspace) {

        // 创建3D子场景
        this.subScene = new SubScene(
                sceneManager.getRoot(),
                800, 600,
                true,
                SceneAntialiasing.BALANCED
        );
        subScene.setCamera(cameraSystem.getCamera());
        subScene.setFill(Color.valueOf("#808080"));

        // 辅助轴画布
        this.axesCanvas = viewingAxes.getCanvas();
        setupAxesCanvas();

        // 布局组装
        centerPane.setPrefSize(800, 600);
        centerPane.getChildren().addAll(subScene, axesCanvas);
        axesCanvas.setLayoutX(15);
        axesCanvas.setLayoutY(15);

        // 用监听器替代 bind,避免初始化时 centerPane 尺寸为 0 导致 SubScene 零尺寸
        centerPane.widthProperty().addListener((obs, old, w) -> {
            double width = w.doubleValue();
            if (width > 0) {
                subScene.setWidth(width);
                cameraSystem.syncOrthoScale(subScene);
            }
        });
        centerPane.heightProperty().addListener((obs, old, h) -> {
            double height = h.doubleValue();
            if (height > 0) {
                subScene.setHeight(height);
                cameraSystem.syncOrthoScale(subScene);
            }
        });

        // 菜单栏(直接使用传入的已配置好的MenuBar)
        this.menuBar = menuBar;

        this.sceneManager = sceneManager;
        this.cameraSystem = cameraSystem;
        this.statusBar = statusBar;
        this.modelWorkspacePanel = modelWorkspacePanel;
        this.mouseInteraction = mouseInteraction;
        this.pickingController = pickingController;
        this.viewingAxes = viewingAxes;
        this.presentation = presentation;
        this.modelWorkspace = modelWorkspace;
        rootPane.setCenter(centerPane);
        rootPane.setTop(menuBar);
        rootPane.setBottom(statusBar);
        rootPane.setLeft(modelWorkspacePanel);
        // 无模型时不占用屏幕宽度，导入成功后由工作台自己显示
        modelWorkspacePanel.setVisible(false);
        modelWorkspacePanel.setManaged(false);
    }

    private static boolean sameBounds(Bounds a, Bounds b) {
        return Double.compare(a.getMinX(), b.getMinX()) == 0
                && Double.compare(a.getMinY(), b.getMinY()) == 0
                && Double.compare(a.getMinZ(), b.getMinZ()) == 0
                && Double.compare(a.getWidth(), b.getWidth()) == 0
                && Double.compare(a.getHeight(), b.getHeight()) == 0
                && Double.compare(a.getDepth(), b.getDepth()) == 0;
    }

    /**
     * 配置辅助轴画布
     */
    private void setupAxesCanvas() {
        axesCanvas.setMouseTransparent(true);
        axesCanvas.setTranslateX(10);
        axesCanvas.setTranslateY(-10);
        applyTheme(true);
    }

    /**
     * 应用主题到辅助轴画布背景.
     *
     * @param dark 是否深色主题
     */
    public void applyTheme(boolean dark) {
        axesCanvas.setStyle(dark
                ? "-fx-background-color: rgba(43,43,43,0.82);"
                : "-fx-background-color: rgba(255,255,255,0.82);");
    }

    /**
     * 获取根面板
     */
    public BorderPane getRootPane() {
        return rootPane;
    }

    /**
     * 获取3D子场景
     */
    public SubScene getSubScene() {
        return subScene;
    }

    /**
     * 获取中心面板
     */
    public Pane getCenterPane() {
        return centerPane;
    }

    /**
     * 获取菜单栏
     */
    public MenuBar getMenuBar() {
        return menuBar;
    }

    /**
     * 获取状态栏
     */
    public StatusBar getStatusBar() {
        return statusBar;
    }

    /**
     * 获取模型工作区面板.
     *
     * @return 模型工作区面板
     */
    public ModelWorkspacePanel getModelWorkspacePanel() {
        return modelWorkspacePanel;
    }

    /**
     * 兼容旧调用方的模型信息面板访问方法.
     *
     * @return 当前模型工作区面板
     */
    @Deprecated
    public ModelWorkspacePanel getModelInfoPanel() {
        return modelWorkspacePanel;
    }

    /**
     * 切换多视口模式
     */
    public void toggleMultiViewport() {
        // 进入多视口前先关闭点云等会产生额外节点树的状态
        if (!isMultiViewport && beforeMultiViewportEnter != null) {
            beforeMultiViewportEnter.run();
        }
        // 拾取高亮属于当前视口的克隆节点，切换模式前只需还原视觉，保留工作区选择
        if (pickingController != null) {
            pickingController.restorePickedVisuals();
        }

        isMultiViewport = !isMultiViewport;

        if (isMultiViewport) {
            // 正交投影模式下先强制切回透视投影,再进入多视口
            cameraSystem.setPerspective(subScene);
            // 1. 将相机变换层级从主场景图移到视口 0(Camera 节点不能同时属于两个场景图)
            sceneManager.getRoot().getChildren().remove(cameraSystem.getCameraRootTransform());
            // 2. 释放主 SubScene 的相机引用(JavaFX Camera 只能属于一个 SubScene)
            subScene.setCamera(null);

            if (multiViewportLayout == null) {
                multiViewportLayout = new MultiViewportLayout(
                        cameraSystem,
                        sceneManager.getMoleculeGroup(),
                        viewingAxes,
                        pickingController,
                        mouseInteraction,
                        presentation
                );
                multiViewportLayout.setOriginalMeshes(modelWorkspacePanel.getOriginalMeshes());
                multiViewportLayout.populateFromModel();
                multiViewportLayout.applyWorkspaceVisibility(modelWorkspace);
                multiViewportLayout.bindToPane(centerPane);
            } else {
                // 已有布局:将相机层级移回视口 0 并重新挂载相机引用
                multiViewportLayout.reattachCameraToViewport0();
                multiViewportLayout.setOriginalMeshes(modelWorkspacePanel.getOriginalMeshes());
                multiViewportLayout.populateFromModel();
                multiViewportLayout.applyWorkspaceVisibility(modelWorkspace);
            }
            multiViewportLayout.applyClippedMeshes(modelWorkspacePanel.getClippedMeshes());
            centerPane.getChildren().clear();
            centerPane.getChildren().add(multiViewportLayout);
            fitMultiViewportIfNeeded(sceneManager.getMoleculeGroup().getBoundsInParent());
        } else {
            // 切回单视图:先注销多视口克隆根节点
            if (multiViewportLayout != null) {
                multiViewportLayout.unregisterModelRoots();
                if (multiViewportLayout.getMainSubScene() != null) {
                    multiViewportLayout.getMainSubScene().setCamera(null);
                }
            }
            // 将相机变换层级从视口 0 移回主场景图
            if (cameraSystem.getCameraRootTransform().getParent() instanceof Group g) {
                g.getChildren().remove(cameraSystem.getCameraRootTransform());
            }
            sceneManager.getRoot().getChildren().add(cameraSystem.getCameraRootTransform());
            // 恢复主 SubScene 的相机引用
            subScene.setCamera(cameraSystem.getCamera());

            centerPane.getChildren().clear();
            centerPane.getChildren().addAll(subScene, axesCanvas);
            // 切回单视图后重新绑定鼠标交互到主 SubScene
            mouseInteraction.attachToSubScene(subScene);
        }

        if (onMultiViewportChanged != null) {
            onMultiViewportChanged.accept(isMultiViewport);
        }
    }

    /**
     * 是否为多视口模式
     */
    public boolean isMultiViewport() {
        return isMultiViewport;
    }

    /**
     * 获取多视口布局(可能为 null)
     */
    public MultiViewportLayout getMultiViewportLayout() {
        return multiViewportLayout;
    }

    /** 将当前工作区可见性刷新到多视口克隆. */
    public void applyWorkspaceVisibility() {
        if (isMultiViewport && multiViewportLayout != null) {
            multiViewportLayout.applyWorkspaceVisibility(modelWorkspace);
        }
    }

    /**
     * 将主视口剖切结果同步到多视口克隆.
     *
     * @param clippedMeshes 稳定网格标识到派生网格的映射
     */
    public void applyClippedMeshes(Map<String, TriangleMesh> clippedMeshes) {
        if (multiViewportLayout != null) {
            multiViewportLayout.applyClippedMeshes(clippedMeshes);
        }
    }

    /**
     * 设置进入多视口前的准备动作（例如关闭点云模式）
     */
    public void setBeforeMultiViewportEnter(Runnable action) {
        this.beforeMultiViewportEnter = action;
    }

    /**
     * 设置多视口模式变化回调（用于启用/禁用菜单项）
     */
    public void setOnMultiViewportChanged(Consumer<Boolean> action) {
        this.onMultiViewportChanged = action;
    }

    /**
     * 模型加载/清空后刷新多视口克隆，并在模型变化时重新适配独立相机
     */
    public void refreshMultiViewportModels(Bounds bounds) {
        if (!isMultiViewport || multiViewportLayout == null) {
            return;
        }
        multiViewportLayout.setOriginalMeshes(modelWorkspacePanel.getOriginalMeshes());
        multiViewportLayout.populateFromModel();
        multiViewportLayout.applyWorkspaceVisibility(modelWorkspace);
        multiViewportLayout.applyClippedMeshes(modelWorkspacePanel.getClippedMeshes());
        fitMultiViewportIfNeeded(bounds);
    }

    /**
     * 适配指定包围盒, 可用于模型树适应选中.
     *
     * @param bounds 目标包围盒
     * @param centerOnSelection 是否将包围盒中心平移到视图中心
     */
    public void fitToBounds(Bounds bounds, boolean centerOnSelection) {
        if (bounds == null || bounds.isEmpty()) {
            return;
        }
        cameraSystem.fitToView(bounds, subScene, centerOnSelection);
        if (isMultiViewport && multiViewportLayout != null) {
            multiViewportLayout.fitToView(bounds);
            // 选中适配不是完整模型适配, 下一次进入多视口时仍应重新适配.
            lastFitBounds = null;
        }
    }

    /**
     * 重新适配当前模型到主相机和多视口相机.
     */
    public void fitCurrentModelToView() {
        Bounds bounds = sceneManager.getMoleculeGroup().getBoundsInParent();
        if (bounds == null || bounds.isEmpty()) {
            return;
        }
        cameraSystem.fitToView(bounds, subScene);
        if (isMultiViewport && multiViewportLayout != null) {
            multiViewportLayout.fitToView(bounds);
            lastFitBounds = bounds;
        } else {
            // 单视口重新 fit 后, 下次进入多视口需要重新适配独立相机.
            lastFitBounds = null;
        }
    }

    /**
     * 只在模型包围盒发生变化时执行 fit，避免每次切换多视口都重置用户视角
     */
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
}
