package com.bingbaihanji.loading;

import com.bingbaihanji.workspace.ModelDocument;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.paint.Material;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Legacy importer model that stores mesh views and materials.
 */
public class Model3D {

    private final Map<String, Material> materials = new HashMap<>();

    private final Map<String, Node> meshViews = new HashMap<>();

    private ModelDocument document;

    public final Set<String> getMeshNames() {
        return Collections.unmodifiableSet(meshViews.keySet());
    }

    public final void addMeshView(String key, Node view) {
        meshViews.put(Objects.requireNonNull(key, "Mesh key cannot be null"),
                Objects.requireNonNull(view, "Mesh view cannot be null"));
    }

    public final Node getMeshView(String key) {
        return meshViews.get(key);
    }

    public final List<Node> getMeshViews() {
        return new ArrayList<>(meshViews.values());
    }

    public final void addMaterial(String key, Material material) {
        materials.put(Objects.requireNonNull(key, "Material key cannot be null"),
                Objects.requireNonNull(material, "Material cannot be null"));
    }

    public final Set<String> getMaterialNames() {
        return Collections.unmodifiableSet(materials.keySet());
    }

    public final Material getMaterial(String key) {
        return materials.get(key);
    }

    public final List<Material> getMaterials() {
        return new ArrayList<>(materials.values());
    }

    public Optional<Timeline> getTimeline() {
        return Optional.empty();
    }

    /**
     * Stores the document produced by an importer without exposing it to legacy callers.
     *
     * @param document parsed model document
     */
    protected final void setDocument(ModelDocument document) {
        this.document = Objects.requireNonNull(document, "Document cannot be null");
    }

    /**
     * Returns the document created while parsing this model.
     *
     * @return parsed model document
     */
    protected final ModelDocument requireDocument() {
        return Objects.requireNonNull(document, "Model document is not available");
    }

    public final Node removeMeshView(String key) {
        return meshViews.remove(key);
    }

    public final Material removeMaterial(String key) {
        return materials.remove(key);
    }

    public final void clearMeshViews() {
        meshViews.clear();
    }

    public final void clearMaterials() {
        materials.clear();
    }

    public final boolean containsMesh(String key) {
        return meshViews.containsKey(key);
    }

    public final boolean containsMaterial(String key) {
        return materials.containsKey(key);
    }

    public final int getMeshCount() {
        return meshViews.size();
    }

    public final int getMaterialCount() {
        return materials.size();
    }
}
