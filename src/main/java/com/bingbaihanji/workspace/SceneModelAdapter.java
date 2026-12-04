package com.bingbaihanji.workspace;

import com.bingbaihanji.clip.ClipAxis;
import com.bingbaihanji.clip.ClipMeshBuilder;
import com.bingbaihanji.clip.ClipPlaneState;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.transform.Rotate;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Converts a workspace document into JavaFX scene nodes.
 * The adapter is the only workspace component that consumes mutable mesh and material resources.
 */
public final class SceneModelAdapter {

    /**
     * Creates a render tree and a stable mesh-id-to-node mapping.
     *
     * @param document document to render
     * @return rendered scene data
     */
    public AdaptedScene adapt(ModelDocument document) {
        Objects.requireNonNull(document, "Document cannot be null");

        Group root = new Group();
        root.getTransforms().add(new Rotate(-180, Rotate.Z_AXIS));

        Map<String, Node> nodesByMeshId = new LinkedHashMap<>();
        Map<String, TriangleMesh> originalMeshesByMeshId = new LinkedHashMap<>();
        for (ModelMesh modelMesh : document.getMeshes()) {
            MeshView meshView = new MeshView();
            meshView.setId(modelMesh.getId());
            meshView.setUserData(modelMesh.getId());
            meshView.setMesh(modelMesh.getMesh());
            meshView.setMaterial(modelMesh.getMaterial());
            meshView.setCullFace(CullFace.NONE);
            meshView.setVisible(modelMesh.isVisible());
            root.getChildren().add(meshView);
            nodesByMeshId.put(modelMesh.getId(), meshView);
            originalMeshesByMeshId.put(modelMesh.getId(), modelMesh.getMesh());
        }
        return new AdaptedScene(root, nodesByMeshId, originalMeshesByMeshId);
    }

    /**
     * Holds generated scene nodes and their stable mesh identifiers.
     */
    public static final class AdaptedScene {

        private final Group root;

        private final Map<String, Node> nodesByMeshId;

        private final Map<String, TriangleMesh> originalMeshesByMeshId;

        private final Map<String, TriangleMesh> clippedMeshesByMeshId = new LinkedHashMap<>();

        private final Map<ClipAxis, double[]> planeBoundsByAxis = new EnumMap<>(ClipAxis.class);

        private AdaptedScene(Group root, Map<String, Node> nodesByMeshId,
                             Map<String, TriangleMesh> originalMeshesByMeshId) {
            this.root = Objects.requireNonNull(root, "Root cannot be null");
            this.nodesByMeshId = Collections.unmodifiableMap(new LinkedHashMap<>(nodesByMeshId));
            this.originalMeshesByMeshId = Collections.unmodifiableMap(new LinkedHashMap<>(originalMeshesByMeshId));
            cacheAxisBounds(this.originalMeshesByMeshId);
        }

        /**
         * Returns the rendered model root.
         *
         * @return model root
         */
        public Group getRoot() {
            return root;
        }

        /**
         * Returns the stable mesh-id-to-node mapping.
         *
         * @return immutable node mapping
         */
        public Map<String, Node> getNodesByMeshId() {
            return nodesByMeshId;
        }

        /** Returns the exact source mesh references used when this scene was adapted. */
        public Map<String, TriangleMesh> getOriginalMeshesByMeshId() {
            return originalMeshesByMeshId;
        }

        /** Returns the most recently derived clipped mesh for each mesh ID. */
        public Map<String, TriangleMesh> getClippedMeshesByMeshId() {
            return Collections.unmodifiableMap(new LinkedHashMap<>(clippedMeshesByMeshId));
        }

        /** Drops derived meshes while retaining the source references. */
        public void clearClipCache() {
            clippedMeshesByMeshId.clear();
        }

        /** Applies a clip state to primary viewport nodes without mutating source meshes. */
        public void applyClip(ClipPlaneState state, ClipMeshBuilder builder) {
            Objects.requireNonNull(state, "Clip state cannot be null");
            Objects.requireNonNull(builder, "Clip mesh builder cannot be null");
            // 关闭剖切时必须清空派生缓存，否则旧剖切网格会继续被同步到多视口。
            clippedMeshesByMeshId.clear();
            double plane = state.enabled() ? planeCoordinate(state) : 0.0;
            originalMeshesByMeshId.forEach((meshId, original) -> findNodeByMeshId(meshId).ifPresent(node -> {
                if (node instanceof MeshView meshView) {
                    if (state.enabled()) {
                        TriangleMesh clipped = builder.build(original, state.axis(), plane, state.reversed());
                        clippedMeshesByMeshId.put(meshId, clipped);
                        meshView.setMesh(clipped);
                    } else {
                        meshView.setMesh(original);
                    }
                }
            }));
        }

        // 文档安装时按三个轴缓存包围范围，滑块预览时无需重复扫描全部顶点。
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

        /**
         * 返回指定稳定标识对应的主场景网格节点.
         *
         * @param meshId 文档内稳定网格标识
         * @return 存在时返回对应节点
         */
        public java.util.Optional<Node> findNodeByMeshId(String meshId) {
            return java.util.Optional.ofNullable(nodesByMeshId.get(
                    Objects.requireNonNull(meshId, "Mesh id cannot be null")));
        }

        /**
         * 从节点携带的稳定用户数据读取网格标识.
         *
         * @param node 场景中的候选网格节点
         * @return 节点表示文档网格时返回其标识
         */
        public java.util.Optional<String> findMeshId(Node node) {
            if (node == null || !nodesByMeshId.containsValue(node)) {
                return java.util.Optional.empty();
            }
            Object userData = node.getUserData();
            return userData instanceof String meshId ? java.util.Optional.of(meshId) : java.util.Optional.empty();
        }

        /**
         * 将工作区可见性状态应用到主场景中的网格节点.
         *
         * @param workspace 当前模型工作区
         */
        public void applyVisibility(ModelWorkspace workspace) {
            Objects.requireNonNull(workspace, "Workspace cannot be null");
            workspace.getVisibilityByMeshId().forEach((meshId, visible) ->
                    findNodeByMeshId(meshId).ifPresent(node -> node.setVisible(Boolean.TRUE.equals(visible))));
        }
    }
}
