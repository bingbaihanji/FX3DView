package com.bingbaihanji.workspace;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;

import java.util.Collections;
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
        for (ModelMesh modelMesh : document.getMeshes()) {
            MeshView meshView = new MeshView();
            meshView.setId(modelMesh.getId());
            meshView.setMesh(modelMesh.getMesh());
            meshView.setMaterial(modelMesh.getMaterial());
            meshView.setCullFace(CullFace.NONE);
            meshView.setVisible(modelMesh.isVisible());
            root.getChildren().add(meshView);
            nodesByMeshId.put(modelMesh.getId(), meshView);
        }
        return new AdaptedScene(root, nodesByMeshId);
    }

    /**
     * Holds generated scene nodes and their stable mesh identifiers.
     */
    public static final class AdaptedScene {

        private final Group root;

        private final Map<String, Node> nodesByMeshId;

        private AdaptedScene(Group root, Map<String, Node> nodesByMeshId) {
            this.root = Objects.requireNonNull(root, "Root cannot be null");
            this.nodesByMeshId = Collections.unmodifiableMap(new LinkedHashMap<>(nodesByMeshId));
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
    }
}
