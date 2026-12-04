package com.bingbaihanji.menu;

import com.bingbaihanji.camera.CameraSystem;
import com.bingbaihanji.camera.ViewPreset;
import com.bingbaihanji.lighting.LightManager;
import com.bingbaihanji.loading.ImporterRegistry;
import com.bingbaihanji.loading.ModelLoadService;
import com.bingbaihanji.rotation.MatrixRotation;
import com.bingbaihanji.rotation.QuaternionRotation;
import com.bingbaihanji.scene.ModelPresentation;
import com.bingbaihanji.scene.Scene3DManager;
import com.bingbaihanji.scene.ShadingMode;
import com.bingbaihanji.ui.MainLayout;
import com.bingbaihanji.view.ViewingAxes;
import javafx.concurrent.Task;
import javafx.scene.Group;
import javafx.scene.SubScene;
import javafx.scene.transform.Affine;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.util.StringJoiner;
import java.util.function.Consumer;

/**
 * 菜单事件门面(实例级,支持多窗口独立状态)
 * <p>
 * 将具体操作委托给各专用处理器:
 * - {@link ScreenshotHandler} — 截图,背景色
 * - {@link PointCloudHandler} — 点云模式
 * - {@link LightingEventHandler} — 环境光
 * - {@link ShadingHandler} — 着色模式
 * </p>
 *
 * @author bingbaihanji
 */
@Slf4j
public class MenuEvent {

    /**
     * 共享展示状态
     */
    private final ModelPresentation presentation;

    /**
     * 着色模式处理器
     */
    private final ShadingHandler shadingHandler;

    /**
     * 截图处理器
     */
    private final ScreenshotHandler screenshotHandler = new ScreenshotHandler();

    /**
     * 点云处理器
     */
    private final PointCloudHandler pointCloudHandler = new PointCloudHandler();

    /**
     * 环境光处理器
     */
    private final LightingEventHandler lightingEventHandler = new LightingEventHandler();

    public MenuEvent(ModelPresentation presentation) {
        this.presentation = presentation;
        this.shadingHandler = new ShadingHandler(presentation);
    }

    // ==================== 菜单事件注册方法(委托给Handler) ====================

    /**
     * 导入3D模型(含进度回调,动态构建文件过滤器)
     * <p>
     * FileChooser 的扩展过滤器从 {@link ImporterRegistry} 动态生成,
     * 新增文件格式只需在注册表中注册即可自动出现在菜单导入对话框中.
     * </p>
     *
     * @param primaryStage  主舞台
     * @param menuNode      菜单节点
     * @param world         世界Group
     * @param moleculeGroup 模型Group
     * @param onModelLoaded 模型加载完成回调
     * @param onTaskCreated 加载任务创建回调
     * @param registry      导入器注册表,按扩展名获取 Importer
     */
    public void import3DModel(Stage primaryStage, MenuNode menuNode,
                              Group world, Group moleculeGroup,
                              Runnable onModelLoaded,
                              Consumer<Task<?>> onTaskCreated,
                              ImporterRegistry registry) {
        ModelLoadService loadService = new ModelLoadService(
                world, moleculeGroup, registry, null, onModelLoaded,
                task -> {
                    if (onTaskCreated != null) {
                        onTaskCreated.accept(task);
                    }
                });
        import3DModel(primaryStage, menuNode, loadService, registry);
    }

    /**
     * 导入3D模型(使用窗口级加载服务,避免连续导入竞态).
     */
    public void import3DModel(Stage primaryStage, MenuNode menuNode,
                              ModelLoadService modelLoadService,
                              ImporterRegistry registry) {
        menuNode.getImportObj().setOnAction(event -> {
            FileChooser fileChooser = new FileChooser();

            // 从注册表动态构建扩展过滤器
            for (String ext : registry.getSupportedExtensions()) {
                String upperExt = ext.toUpperCase();
                fileChooser.getExtensionFilters().add(
                        new FileChooser.ExtensionFilter(upperExt + " 文件 (*." + ext + ")", "*." + ext));
            }

            // 构建"所有支持格式"聚合过滤器
            StringJoiner patternJoiner = new StringJoiner(", ");
            StringJoiner nameJoiner = new StringJoiner(", ");
            for (String ext : registry.getSupportedExtensions()) {
                patternJoiner.add("*." + ext);
                nameJoiner.add(ext.toUpperCase());
            }
            fileChooser.getExtensionFilters().add(0,
                    new FileChooser.ExtensionFilter("所有支持的3D格式 (" + nameJoiner + ")",
                            patternJoiner.toString()));

            File filePath = fileChooser.showOpenDialog(primaryStage);

            if (filePath != null) {
                modelLoadService.load(filePath);
            }
        });
    }

    /**
     * 环境光菜单(委托给 LightingEventHandler,多视口模式下分发光源到所有视口)
     */
    public void menuSetupLighting(MenuNode menuNode, Group world, MainLayout mainLayout) {
        menuNode.getSetupLighting().setOnAction(event -> {
            if (mainLayout.isMultiViewport() && mainLayout.getMultiViewportLayout() != null) {
                mainLayout.getMultiViewportLayout().toggleLighting();
            } else {
                lightingEventHandler.setupLighting(world);
            }
        });
    }

    /**
     * 线框菜单
     * <p>
     * 作为着色模式 WIREFRAME 的快捷入口，避免维护第二套线框状态。
     * </p>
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

    /**
     * 点云菜单(委托给 PointCloudHandler)
     */
    public void menuSetDotPlots(MenuNode menuNode, Group modelGroup) {
        menuSetDotPlots(menuNode, modelGroup, modelGroup);
    }

    /**
     * 点云菜单(只采样模型组,可指定点云挂载父节点).
     */
    public void menuSetDotPlots(MenuNode menuNode, Group modelGroup, Group renderParent) {
        menuNode.getPlotsMode().setOnAction(event -> pointCloudHandler.toggleDotPlots(modelGroup, renderParent));
    }

    /**
     * 根据相机旋转刷新点云 billboard 方向
     * <p>
     * 仅在点云模式下生效,由相机旋转回调驱动.
     * </p>
     *
     * @param cameraAffine 当前相机旋转仿射
     */
    public void refreshPointCloud(Affine cameraAffine) {
        pointCloudHandler.refreshPointCloud(cameraAffine);
    }

    /**
     * 包围盒菜单
     */
    public void menuToggleBoundingBox(MenuNode menuNode, Scene3DManager sceneManager) {
        menuNode.getBoundingBoxToggle().setOnAction(event -> sceneManager.toggleBoundingBox());
    }

    /**
     * 法线可视化菜单
     */
    public void menuToggleNormals(MenuNode menuNode, Scene3DManager sceneManager) {
        menuNode.getNormalToggle().setOnAction(event -> sceneManager.toggleNormalVisibility());
    }

    /**
     * 背面剔除菜单
     * <p>
     * CheckMenuItem 会自动切换勾选状态，这里以它的选中状态作为目标状态。
     * </p>
     */
    public void menuToggleBackFaceCulling(MenuNode menuNode) {
        menuNode.getBackFaceCullingToggle().setOnAction(event -> {
            boolean enabled = menuNode.getBackFaceCullingToggle().isSelected();
            presentation.setCullFaceEnabled(enabled);
            log.info(enabled ? "背面剔除已开启" : "背面剔除已关闭");
        });
    }

    /**
     * 旋转引擎切换菜单
     */
    public void setupRotationEngineMenu(MenuNode menuNode, CameraSystem cameraSystem,
                                        ViewingAxes viewingAxes,
                                        Runnable onQuaternion, Runnable onMatrix) {
        menuNode.getEngineQuaternion().setOnAction(e -> {
            cameraSystem.setRotationStrategy(new QuaternionRotation());
            viewingAxes.updateAxes(cameraSystem.getRotationStrategy().getRotationAffine());
            onQuaternion.run();
        });
        menuNode.getEngineMatrix().setOnAction(e -> {
            cameraSystem.setRotationStrategy(new MatrixRotation());
            viewingAxes.updateAxes(cameraSystem.getRotationStrategy().getRotationAffine());
            onMatrix.run();
        });
    }

    /**
     * 重置视角菜单(与快捷键 Z 功能一致,支持多视口模式)
     */
    public void menuResetView(MenuNode menuNode, CameraSystem cameraSystem,
                              ViewingAxes viewingAxes, MainLayout mainLayout) {
        menuNode.getResetView().setOnAction(event -> {
            if (mainLayout.isMultiViewport() && mainLayout.getMultiViewportLayout() != null) {
                // 多视口模式:重置所有四个视口
                mainLayout.getMultiViewportLayout().resetAllViewports();
            } else {
                // 单视图模式:与快捷键 Z 一致
                cameraSystem.resetCamera();
            }
            mainLayout.fitCurrentModelToView();
            viewingAxes.updateAxes(cameraSystem.getRotationStrategy().getRotationAffine());
            log.info("视角已重置");
        });
    }

    /**
     * 多视口切换菜单
     */
    public void menuToggleMultiView(MenuNode menuNode, MainLayout mainLayout) {
        menuNode.getMultiViewToggle().setOnAction(event -> mainLayout.toggleMultiViewport());
    }

    /**
     * 正交投影切换菜单
     */
    public void menuToggleOrtho(MenuNode menuNode, CameraSystem cameraSystem, SubScene subScene) {
        menuNode.getOrthoToggle().setOnAction(event -> {
            if (subScene.getScene() == null) {
                log.warn("多视口模式下不支持正交投影");
                menuNode.getOrthoToggle().setSelected(cameraSystem.isOrthographic());
                return;
            }
            cameraSystem.toggleProjection(subScene);
        });
    }

    /**
     * 模型信息面板菜单
     */
    public void menuToggleModelInfo(MenuNode menuNode, javafx.scene.Node infoPanel) {
        menuNode.getModelInfoToggle().setOnAction(event -> {
            boolean show = !infoPanel.isVisible();
            infoPanel.setVisible(show);
            infoPanel.setManaged(show);
        });
    }

    /**
     * 背景颜色菜单(委托给 ScreenshotHandler)
     */
    public void setBackgroundColor(MenuNode menuNode, SubScene subScene) {
        screenshotHandler.setBackgroundColor(menuNode, subScene);
    }

    /**
     * 截图菜单(委托给 ScreenshotHandler)
     */
    public void screenshots(Stage primaryStage, MenuNode menuNode, SubScene subScene) {
        screenshotHandler.screenshots(primaryStage, menuNode, subScene);
    }

    /**
     * 预设视角菜单
     */
    public void setupPresetViews(MenuNode menuNode, CameraSystem cameraSystem, ViewingAxes viewingAxes) {
        menuNode.getViewFront().setOnAction(e -> applyPreset(cameraSystem, viewingAxes, ViewPreset.FRONT));
        menuNode.getViewBack().setOnAction(e -> applyPreset(cameraSystem, viewingAxes, ViewPreset.BACK));
        menuNode.getViewLeft().setOnAction(e -> applyPreset(cameraSystem, viewingAxes, ViewPreset.LEFT));
        menuNode.getViewRight().setOnAction(e -> applyPreset(cameraSystem, viewingAxes, ViewPreset.RIGHT));
        menuNode.getViewTop().setOnAction(e -> applyPreset(cameraSystem, viewingAxes, ViewPreset.TOP));
        menuNode.getViewBottom().setOnAction(e -> applyPreset(cameraSystem, viewingAxes, ViewPreset.BOTTOM));
    }

    private void applyPreset(CameraSystem cameraSystem, ViewingAxes viewingAxes, ViewPreset preset) {
        cameraSystem.setPresetView(preset);
        viewingAxes.updateAxes(cameraSystem.getRotationStrategy().getRotationAffine());
    }

    // ==================== 内部辅助方法 ====================

    /**
     * 方向光开关菜单
     */
    public void menuToggleDirectionalLight(MenuNode menuNode, LightManager lightManager) {
        menuNode.getDirectionalLightToggle().setOnAction(event -> lightManager.toggle());
    }

    /**
     * 方向光设置菜单
     */
    public void menuDirectionalLight(MenuNode menuNode, LightManager lightManager) {
        menuNode.getDirectionalLight().setOnAction(event -> lightManager.openControlDialog());
    }

    /**
     * 清空模型菜单
     * <p>
     * 清空当前加载的模型,包围盒和法线可视化,
     * 重置展示状态. 模型卸载后的多视口刷新由清空回调负责.
     * </p>
     *
     * @param menuNode     菜单节点
     * @param sceneManager 场景管理器
     * @param onCleared    清空后的UI更新回调(状态栏,信息面板等)
     */
    public void menuClearModel(MenuNode menuNode, Scene3DManager sceneManager, Runnable onCleared) {
        menuNode.getClearModel().setOnAction(event -> {
            resetModelVisualization(menuNode);
            sceneManager.clearModel();
            if (onCleared != null) {
                onCleared.run();
            }
            log.info("模型已清空");
        });
    }

    // ==================== 静态工具方法 ====================

    /**
     * 着色模式菜单(委托给 ShadingHandler)
     */
    public void setupShadingModes(MenuNode menuNode) {
        shadingHandler.setupShadingModes(menuNode);
    }

    /**
     * 重置依赖当前模型节点的临时可视化状态, 并同步菜单勾选.
     * <p>
     * 展示状态全部由 ModelPresentation 统一应用, 这里只重置状态值.
     * </p>
     */
    public void resetModelVisualization(MenuNode menuNode) {
        pointCloudHandler.reset();
        presentation.resetModelState();
        menuNode.getTexturedMode().setSelected(true);
        menuNode.getBackFaceCullingToggle().setSelected(false);
    }

    /**
     * 多视口模式下禁用暂不支持的功能, 并同步多视口菜单勾选状态.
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
     * 进入多视口前关闭点云模式, 避免克隆出隐藏网格与点云混杂的状态.
     */
    public void resetPointCloudMode() {
        boolean wasDotPlotMode = pointCloudHandler.isDotPlotMode();
        pointCloudHandler.reset();
        if (wasDotPlotMode) {
            // 点云隐藏的原网格恢复可见后，重新应用一次当前着色/叠加状态
            presentation.applyAll();
        }
    }
}
