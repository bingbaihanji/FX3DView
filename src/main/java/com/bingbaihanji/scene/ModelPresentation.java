package com.bingbaihanji.scene;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.paint.Material;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.DrawMode;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 模型展示状态：统一管理着色模式、背面剔除和模型可见性，
 * 并把状态应用到所有活动模型根节点（单视口主模型 + 多视口克隆）。
 * <p>
 * 所有方法必须在 JavaFX Application Thread 调用。多视口克隆时通过
 * {@link #originalMaterialOf(MeshView)} 取得原始材质，再注册根节点，
 * 确保克隆不会继承已经被替换的临时材质。
 * </p>
 *
 * @author bingbaihanji
 */
public class ModelPresentation {

    /**
     * 线框叠加节点 ID，多视口克隆时需要跳过这些节点
     */
    public static final String OVERLAY_ID = "presentationOverlay";

    private static final PhongMaterial SOLID_MATERIAL = createSolidMaterial();

    private static final PhongMaterial OVERLAY_MATERIAL = createOverlayMaterial();

    private final ObjectProperty<ShadingMode> shadingMode =
            new SimpleObjectProperty<>(ShadingMode.TEXTURED);

    /**
     * 当前所有需要应用展示状态的模型根节点
     */
    private final List<Group> roots = new ArrayList<>();

    /**
     * 每个根节点下由线框叠加模式创建的临时节点
     */
    private final Map<Group, List<MeshView>> overlaysByRoot = new IdentityHashMap<>();

    /**
     * 每个 MeshView 首次注册时的原始材质（用于恢复贴图）
     */
    private final Map<MeshView, Material> originalMaterials = new IdentityHashMap<>();

    private boolean cullFaceEnabled;

    private boolean modelVisible = true;

    /**
     * 应用状态前执行的回调（用于先重置拾取高亮）
     */
    private Runnable beforeApply;

    private static PhongMaterial createSolidMaterial() {
        PhongMaterial material = new PhongMaterial();
        material.setDiffuseColor(Color.LIGHTGRAY);
        material.setSpecularColor(Color.WHITE);
        return material;
    }

    private static PhongMaterial createOverlayMaterial() {
        PhongMaterial material = new PhongMaterial();
        material.setDiffuseColor(Color.BLACK);
        material.setSpecularColor(Color.BLACK);
        return material;
    }

    /**
     * 递归遍历 Group/MeshView 层级
     */
    private static void traverseMeshViews(Node node, Consumer<MeshView> consumer) {
        if (node instanceof MeshView meshView) {
            consumer.accept(meshView);
        } else if (node instanceof Group group) {
            for (Node child : group.getChildren()) {
                traverseMeshViews(child, consumer);
            }
        }
    }

    /**
     * 设置应用状态前执行的回调（通常用于先重置拾取高亮）
     */
    public void setBeforeApply(Runnable beforeApply) {
        this.beforeApply = beforeApply;
    }

    /**
     * 注册一个模型根节点并立即应用当前展示状态
     */
    public void registerRoot(Group root) {
        if (root == null || roots.contains(root)) {
            return;
        }
        roots.add(root);
        traverseMeshViews(root, mesh -> originalMaterials.putIfAbsent(mesh, mesh.getMaterial()));
        applyRoot(root);
    }

    /**
     * 注销模型根节点，并移除其叠加节点与材质缓存
     */
    public void unregisterRoot(Group root) {
        if (root == null) {
            return;
        }
        removeOverlays(root);
        roots.remove(root);
        traverseMeshViews(root, originalMaterials::remove);
    }

    /**
     * 新模型安装完成后重置根节点列表与原始材质缓存
     */
    public void resetForNewModel(Group modelRoot) {
        for (Group root : roots) {
            removeOverlays(root);
        }
        roots.clear();
        originalMaterials.clear();
        overlaysByRoot.clear();
        registerRoot(modelRoot);
    }

    /**
     * 多视口克隆时获取源 MeshView 的原始材质（未注册时退回当前材质）
     */
    public Material originalMaterialOf(MeshView meshView) {
        Material original = originalMaterials.get(meshView);
        return original != null ? original : meshView.getMaterial();
    }

    public void setShadingMode(ShadingMode mode) {
        if (mode == null || mode == shadingMode.get()) {
            return;
        }
        shadingMode.set(mode);
        applyAll();
    }

    public ShadingMode getShadingMode() {
        return shadingMode.get();
    }

    public ReadOnlyObjectProperty<ShadingMode> shadingModeProperty() {
        return shadingMode;
    }

    public void setCullFaceEnabled(boolean enabled) {
        if (cullFaceEnabled == enabled) {
            return;
        }
        cullFaceEnabled = enabled;
        if (beforeApply != null) {
            beforeApply.run();
        }
        CullFace cullFace = enabled ? CullFace.BACK : CullFace.NONE;
        for (Group root : roots) {
            traverseMeshViews(root, mesh -> mesh.setCullFace(cullFace));
        }
    }

    public boolean isCullFaceEnabled() {
        return cullFaceEnabled;
    }

    public void setModelVisible(boolean visible) {
        if (modelVisible == visible) {
            return;
        }
        modelVisible = visible;
        if (beforeApply != null) {
            beforeApply.run();
        }
        for (Group root : roots) {
            root.setVisible(modelVisible);
        }
    }

    public boolean isModelVisible() {
        return modelVisible;
    }

    public void toggleModelVisibility() {
        setModelVisible(!modelVisible);
    }

    /**
     * 重置为默认展示状态；仍会重新应用一次以清掉线框叠加
     */
    public void resetModelState() {
        shadingMode.set(ShadingMode.TEXTURED);
        cullFaceEnabled = false;
        modelVisible = true;
        applyAll();
    }

    /**
     * 把当前状态应用到所有注册的模型根节点
     */
    public void applyAll() {
        if (beforeApply != null) {
            beforeApply.run();
        }
        for (Group root : roots) {
            applyRoot(root);
        }
    }

    private void applyRoot(Group root) {
        removeOverlays(root);
        root.setVisible(modelVisible);

        traverseMeshViews(root, mesh -> {
            // 点云等后添加的 MeshView 在首次应用时补记原始材质
            originalMaterials.putIfAbsent(mesh, mesh.getMaterial());
            Material original = originalMaterials.get(mesh);
            if (original != null) {
                mesh.setMaterial(original);
            }
            mesh.setDrawMode(DrawMode.FILL);
            mesh.setCullFace(cullFaceEnabled ? CullFace.BACK : CullFace.NONE);
        });

        switch (shadingMode.get()) {
            case TEXTURED -> {
                // 已恢复原始材质，无需额外处理
            }
            case SOLID -> traverseMeshViews(root, mesh -> mesh.setMaterial(SOLID_MATERIAL));
            case WIREFRAME -> traverseMeshViews(root, mesh -> mesh.setDrawMode(DrawMode.LINE));
            case OVERLAY -> addOverlays(root);
            case NORMAL_COLOR ->
                    traverseMeshViews(root, mesh -> mesh.setMaterial(createNormalMaterial(mesh)));
        }
    }

    /**
     * 为每个可见 MeshView 添加一个轻微放大的线框副本
     * <p>
     * 先收集目标再添加节点，避免在遍历 children 时修改同一集合。
     * </p>
     */
    private void addOverlays(Group root) {
        List<MeshView> targets = new ArrayList<>();
        traverseMeshViews(root, mesh -> {
            if (mesh.isVisible()) {
                targets.add(mesh);
            }
        });

        List<MeshView> overlays = new ArrayList<>();
        for (MeshView mesh : targets) {
            if (!(mesh.getParent() instanceof Group parent)) {
                continue;
            }
            MeshView overlay = new MeshView(mesh.getMesh());
            overlay.setId(OVERLAY_ID);
            overlay.setDrawMode(DrawMode.LINE);
            overlay.setMaterial(OVERLAY_MATERIAL);
            overlay.setScaleX(1.001);
            overlay.setScaleY(1.001);
            overlay.setScaleZ(1.001);
            overlay.setCullFace(CullFace.NONE);
            overlay.setMouseTransparent(true);
            parent.getChildren().add(overlay);
            overlays.add(overlay);
        }
        overlaysByRoot.put(root, overlays);
    }

    private void removeOverlays(Group root) {
        List<MeshView> overlays = overlaysByRoot.remove(root);
        if (overlays == null) {
            return;
        }
        for (MeshView overlay : overlays) {
            if (overlay.getParent() instanceof Group parent) {
                parent.getChildren().remove(overlay);
            }
        }
    }

    /**
     * 按平均面法线为整个 MeshView 生成法线颜色材质
     * <p>
     * getNormals() 在 OBJ 导入流程中可能为空，因此直接从面数据计算；
     * 取绝对值避免对称模型法线互相抵消。
     * </p>
     */
    private static PhongMaterial createNormalMaterial(MeshView mesh) {
        if (!(mesh.getMesh() instanceof TriangleMesh triangleMesh)) {
            return SOLID_MATERIAL;
        }
        int[] faces = triangleMesh.getFaces().toArray(null);
        float[] points = triangleMesh.getPoints().toArray(null);
        double ax = 0, ay = 0, az = 0;
        int faceCount = 0;
        int maxFaces = Math.min(faces.length / 6, 5000);

        for (int i = 0; i < maxFaces * 6; i += 6) {
            if (i + 4 >= faces.length) {
                break;
            }
            int vi0 = faces[i] * 3;
            int vi1 = faces[i + 2] * 3;
            int vi2 = faces[i + 4] * 3;
            if (vi0 + 2 >= points.length || vi1 + 2 >= points.length || vi2 + 2 >= points.length) {
                continue;
            }
            double e1x = points[vi1] - points[vi0];
            double e1y = points[vi1 + 1] - points[vi0 + 1];
            double e1z = points[vi1 + 2] - points[vi0 + 2];
            double e2x = points[vi2] - points[vi0];
            double e2y = points[vi2 + 1] - points[vi0 + 1];
            double e2z = points[vi2 + 2] - points[vi0 + 2];
            double nx = e1y * e2z - e1z * e2y;
            double ny = e1z * e2x - e1x * e2z;
            double nz = e1x * e2y - e1y * e2x;
            ax += Math.abs(nx);
            ay += Math.abs(ny);
            az += Math.abs(nz);
            faceCount++;
        }

        if (faceCount > 0) {
            double len = Math.sqrt(ax * ax + ay * ay + az * az);
            if (len > 1e-9) {
                ax /= len;
                ay /= len;
                az /= len;
            }
        }
        double r = (ax + 1) / 2, g = (ay + 1) / 2, b = (az + 1) / 2;
        PhongMaterial material = new PhongMaterial();
        material.setDiffuseColor(new Color(r, g, b, 1));
        material.setSpecularColor(Color.BLACK);
        return material;
    }
}
