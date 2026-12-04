package com.bingbaihanji.interaction;

import javafx.scene.paint.Color;
import javafx.scene.paint.Material;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.DrawMode;
import javafx.scene.shape.MeshView;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * 拾取控制器
 * <p>
 * 维护一组被高亮网格及其原始材质、DrawMode、CullFace。
 * 单网格拾取仍保留“再次点击同一网格取消高亮”的交互；
 * 工作台双击可以一次高亮一个对象/组/材质下的全部网格。
 * </p>
 *
 * @author bingbaihanji
 */
public class PickingController {

    private final List<PickedMesh> pickedMeshes = new ArrayList<>();

    private boolean pickedWireframe;

    // 拾取状态变更后接收稳定网格标识的监听器.
    private Consumer<String> onPickedMeshChanged;

    /**
     * 单个网格拾取入口；再次点击同一个网格时取消高亮。
     */
    public void highlightPickedMesh(MeshView mesh) {
        if (mesh == null) {
            return;
        }
        if (pickedMeshes.size() == 1 && pickedMeshes.get(0).meshView() == mesh) {
            clearPickedMesh();
            return;
        }
        applyHighlight(List.of(mesh), true);
    }

    /**
     * 工作台双击入口：一次高亮一组网格，不改变树的选择监听状态。
     *
     * @param meshes 要高亮的网格，null 或空集合表示清除高亮
     */
    public void highlightPickedMeshes(Collection<MeshView> meshes) {
        applyHighlight(meshes == null ? List.of() : meshes, false);
    }

    private void applyHighlight(Collection<MeshView> meshes, boolean notifySelection) {
        restorePickedVisuals();
        PhongMaterial selectedMaterial = createSelectedMaterial();
        LinkedHashSet<MeshView> uniqueMeshes = new LinkedHashSet<>();
        for (MeshView mesh : meshes) {
            if (mesh == null || !uniqueMeshes.add(mesh)) {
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

    /**
     * 只恢复视觉状态，不发布取消选择事件。
     * <p>
     * 供 ModelPresentation 在应用着色、显隐、剖切等展示状态前调用，
     * 避免临时高亮材质被写入原始材质缓存，同时保留工作区树的选择。
     * </p>
     */
    public void restorePickedVisuals() {
        for (PickedMesh picked : pickedMeshes) {
            MeshView mesh = picked.meshView();
            mesh.setMaterial(picked.material());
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

    /**
     * 恢复高亮并发布“取消拾取”状态，供显式取消选择使用。
     */
    public void restorePickedMesh() {
        restorePickedVisuals();
        notifyPickedMeshChanged(null);
    }

    /** 清除当前拾取的视觉高亮并发布用户取消选择状态。 */
    public void clearPickedMesh() {
        restorePickedMesh();
    }

    /**
     * 设置拾取网格变化监听器。
     *
     * @param listener 接收稳定网格标识，取消拾取时接收 null
     */
    public void setOnPickedMeshChanged(Consumer<String> listener) {
        this.onPickedMeshChanged = listener;
    }

    /**
     * Shift + 左键：切换当前所有高亮网格的线框状态。
     */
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

    // 将节点用户数据中的稳定网格标识发布给非渲染层.
    private void notifyPickedMeshChanged(MeshView mesh) {
        if (onPickedMeshChanged == null) {
            return;
        }
        Object userData = mesh == null ? null : mesh.getUserData();
        if (mesh != null && !(userData instanceof String)) {
            return;
        }
        onPickedMeshChanged.accept(userData instanceof String meshId ? meshId : null);
    }

    private static PhongMaterial createSelectedMaterial() {
        PhongMaterial material = new PhongMaterial();
        material.setDiffuseColor(Color.DARKORANGE);
        material.setSpecularColor(Color.DARKORANGE.deriveColor(0, 1.0, 0.6, 1.0));
        material.setSpecularPower(8);
        return material;
    }

    private record PickedMesh(MeshView meshView, Material material,
                              DrawMode drawMode, CullFace cullFace) {
    }
}
