package com.bingbaihanji.menu;

import com.bingbaihanji.scene.ModelPresentation;
import com.bingbaihanji.scene.ShadingMode;
import javafx.beans.property.ReadOnlyObjectProperty;

/**
 * 着色模式处理器
 * <p>
 * 菜单只负责切换状态，实际材质/DrawMode 应用由 {@link ModelPresentation}
 * 统一完成。这样单视口和四视口的模型副本共享同一份展示状态，并且每次切换
 * 都从原始材质重新计算，避免模式之间残留临时材质。
 * </p>
 *
 * @author bingbaihanji
 */
public class ShadingHandler {

    private final ModelPresentation presentation;

    public ShadingHandler(ModelPresentation presentation) {
        this.presentation = presentation;
    }

    /**
     * 获取当前着色模式(只读属性,供外部观察)
     */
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
