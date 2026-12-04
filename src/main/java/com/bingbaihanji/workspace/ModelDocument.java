package com.bingbaihanji.workspace;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * 单个导入源文件生成的结构不可变文档负载.
 * 网格中持有的 JavaFX 渲染资源可共享且可能发生渲染层面的变化.
 */
public final class ModelDocument {

    private final Path sourcePath;
    private final ModelPreflight preflight;
    private final List<ModelMesh> meshes;
    private final Map<String, ModelMesh> meshesById;
    private final Map<String, List<ModelMesh>> meshesByObjectName;
    private final Map<String, List<ModelMesh>> meshesByGroupName;
    private final Map<String, List<ModelMesh>> meshesByMaterialName;

    /**
     * 从有序网格负载创建文档.
     *
     * @param sourcePath 导入源路径
     * @param preflight 导入前收集的源文件摘要
     * @param meshes 有序导入的网格负载
     */
    public ModelDocument(Path sourcePath, ModelPreflight preflight, List<ModelMesh> meshes) {
        this.sourcePath = Objects.requireNonNull(sourcePath, "Source path cannot be null").toAbsolutePath().normalize();
        this.preflight = Objects.requireNonNull(preflight, "Preflight cannot be null");
        this.meshes = List.copyOf(Objects.requireNonNull(meshes, "Meshes cannot be null"));
        this.meshesById = indexById(this.meshes);
        this.meshesByObjectName = indexByName(this.meshes, ModelMesh::getObjectName);
        this.meshesByGroupName = indexByName(this.meshes, ModelMesh::getGroupName);
        this.meshesByMaterialName = indexByName(this.meshes, ModelMesh::getMaterialName);
    }

    /**
     * 返回导入源路径.
     *
     * @return 规范化的源路径
     */
    public Path getSourcePath() {
        return sourcePath;
    }

    /**
     * 返回导入源文件.
     *
     * @return 源文件
     */
    public File getSourceFile() {
        return sourcePath.toFile();
    }

    /**
     * 返回源文件预检数据.
     *
     * @return 预检数据
     */
    public ModelPreflight getPreflight() {
        return preflight;
    }

    /**
     * 按解析顺序返回导入的网格负载.
     *
     * @return 不可修改的有序网格列表
     */
    public List<ModelMesh> getMeshes() {
        return meshes;
    }

    /**
     * 返回按稳定标识索引的网格负载.
     *
     * @return 不可修改的网格标识映射
     */
    public Map<String, ModelMesh> getMeshesById() {
        return meshesById;
    }

    /**
     * 按稳定标识查找网格.
     *
     * @param meshId 稳定网格标识
     * @return 存在时返回匹配网格
     */
    public Optional<ModelMesh> findMesh(String meshId) {
        return Optional.ofNullable(meshesById.get(Objects.requireNonNull(meshId, "Mesh id cannot be null")));
    }

    /**
     * 返回按 OBJ 对象名称分组的网格负载.
     *
     * @return 不可修改的对象名称映射
     */
    public Map<String, List<ModelMesh>> getMeshesByObjectName() {
        return meshesByObjectName;
    }

    /**
     * 返回按 OBJ 组名称分组的网格负载.
     *
     * @return 不可修改的组名称映射
     */
    public Map<String, List<ModelMesh>> getMeshesByGroupName() {
        return meshesByGroupName;
    }

    /**
     * 返回按 OBJ 材质名称分组的网格负载.
     *
     * @return 不可修改的材质名称映射
     */
    public Map<String, List<ModelMesh>> getMeshesByMaterialName() {
        return meshesByMaterialName;
    }

    // 创建稳定标识索引并拒绝歧义文档.
    private static Map<String, ModelMesh> indexById(List<ModelMesh> meshes) {
        Map<String, ModelMesh> byId = new LinkedHashMap<>();
        for (ModelMesh mesh : meshes) {
            ModelMesh previous = byId.putIfAbsent(mesh.getId(), mesh);
            if (previous != null) {
                throw new IllegalArgumentException("Duplicate mesh id: " + mesh.getId());
            }
        }
        return Collections.unmodifiableMap(byId);
    }

    // 创建文档树索引且保持解析顺序.
    private static Map<String, List<ModelMesh>> indexByName(List<ModelMesh> meshes,
                                                             Function<ModelMesh, String> keyMapper) {
        Map<String, List<ModelMesh>> grouped = new LinkedHashMap<>();
        for (ModelMesh mesh : meshes) {
            grouped.computeIfAbsent(keyMapper.apply(mesh), ignored -> new ArrayList<>()).add(mesh);
        }
        Map<String, List<ModelMesh>> immutable = new LinkedHashMap<>();
        grouped.forEach((name, groupedMeshes) -> immutable.put(name, List.copyOf(groupedMeshes)));
        return Collections.unmodifiableMap(immutable);
    }
}
