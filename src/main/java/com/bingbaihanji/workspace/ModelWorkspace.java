package com.bingbaihanji.workspace;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** 管理活动文档的选择状态, 可见性和单个隔离快照. */
public final class ModelWorkspace {

    private final Set<String> selectedMeshIds = new LinkedHashSet<>();

    private final Map<String, Boolean> visibilityByMeshId = new LinkedHashMap<>();

    private ModelDocument document;

    private Map<String, Boolean> isolationVisibility;

    /**
     * 安装文档并重置文档相关的展示状态.
     *
     * @param document 活动导入文档
     */
    public void install(ModelDocument document) {
        this.document = Objects.requireNonNull(document, "Document cannot be null");
        selectedMeshIds.clear();
        visibilityByMeshId.clear();
        document.getMeshes().forEach(mesh -> visibilityByMeshId.put(mesh.getId(), mesh.isVisible()));
        isolationVisibility = null;
    }

    /**
     * 返回已安装的活动文档.
     *
     * @return 存在时返回活动文档
     */
    public Optional<ModelDocument> getDocument() {
        return Optional.ofNullable(document);
    }

    /**
     * 选择已知网格并丢弃已替换文档的选择状态.
     *
     * @param meshIds 要选择的稳定网格标识
     */
    public void selectMeshes(Collection<String> meshIds) {
        Objects.requireNonNull(meshIds, "Mesh ids cannot be null");
        selectedMeshIds.clear();
        for (String meshId : meshIds) {
            Objects.requireNonNull(meshId, "Mesh id cannot be null");
            if (visibilityByMeshId.containsKey(meshId)) {
                selectedMeshIds.add(meshId);
            }
        }
    }

    /**
     * 按插入顺序返回已选择的网格标识.
     *
     * @return 不可修改的已选择标识快照
     */
    public Set<String> getSelectedMeshIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(selectedMeshIds));
    }

    /** 隐藏当前所有已选择网格. */
    public void hideSelected() {
        selectedMeshIds.forEach(meshId -> visibilityByMeshId.put(meshId, false));
    }

    /**
     * 仅显示已选择网格并保留隔离前的可见性快照.
     * 重复隔离时保留首次快照, 以便恢复到隔离前状态.
     */
    public void isolateSelected() {
        if (selectedMeshIds.isEmpty()) {
            return;
        }
        if (isolationVisibility == null) {
            isolationVisibility = new LinkedHashMap<>(visibilityByMeshId);
        }
        visibilityByMeshId.replaceAll((meshId, ignored) -> selectedMeshIds.contains(meshId));
    }

    /** 恢复隔离快照, 没有快照时显示所有网格. */
    public void restoreVisibility() {
        if (isolationVisibility != null) {
            visibilityByMeshId.clear();
            visibilityByMeshId.putAll(isolationVisibility);
            isolationVisibility = null;
            return;
        }
        visibilityByMeshId.replaceAll((meshId, ignored) -> true);
    }

    /**
     * 修改活动文档中单个网格的可见性.
     *
     * @param meshId 稳定网格标识
     * @param visible 要应用的可见性
     */
    public void setMeshVisible(String meshId, boolean visible) {
        requireKnownMesh(meshId);
        visibilityByMeshId.put(meshId, visible);
    }

    /**
     * 返回活动网格是否可见.
     *
     * @param meshId 稳定网格标识
     * @return 网格可见时返回 true
     */
    public boolean isMeshVisible(String meshId) {
        requireKnownMesh(meshId);
        return Boolean.TRUE.equals(visibilityByMeshId.get(meshId));
    }

    /**
     * 按文档顺序返回当前可见性状态.
     *
     * @return 不可修改的可见性快照
     */
    public Map<String, Boolean> getVisibilityByMeshId() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(visibilityByMeshId));
    }

    /**
     * 返回当前文档是否存在可恢复的隔离快照.
     *
     * @return 可以恢复隔离时返回 true
     */
    public boolean hasIsolationSnapshot() {
        return isolationVisibility != null;
    }

    /** 清除活动文档及其所有展示状态. */
    public void clear() {
        document = null;
        selectedMeshIds.clear();
        visibilityByMeshId.clear();
        isolationVisibility = null;
    }

    // 拒绝不属于活动文档的可见性修改.
    private void requireKnownMesh(String meshId) {
        Objects.requireNonNull(meshId, "Mesh id cannot be null");
        if (!visibilityByMeshId.containsKey(meshId)) {
            throw new IllegalArgumentException("Unknown mesh id: " + meshId);
        }
    }
}
