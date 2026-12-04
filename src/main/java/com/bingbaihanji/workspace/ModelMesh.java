package com.bingbaihanji.workspace;

import javafx.scene.paint.Material;
import javafx.scene.shape.TriangleMesh;

import java.util.Objects;

/**
 * 与 JavaFX 视图节点分离的 OBJ 网格负载.
 * TriangleMesh 和 Material 是文档拥有并可共享的渲染资源, 不保证深度不可变.
 */
public final class ModelMesh {

    private final String id;
    private final String objectName;
    private final String groupName;
    private final String materialName;
    private final TriangleMesh mesh;
    private final Material material;
    private final boolean visible;

    /**
     * 创建一个结构不可变的网格负载.
     *
     * @param id 文档内稳定的网格标识
     * @param objectName 所属 OBJ 对象名称
     * @param groupName 所属 OBJ 组名称
     * @param materialName 当前 OBJ 材质名称
     * @param mesh 文档共享的 JavaFX 三角网格
     * @param material 文档共享的 JavaFX 材质
     * @param visible 初始可见状态
     */
    public ModelMesh(String id, String objectName, String groupName, String materialName,
                     TriangleMesh mesh, Material material, boolean visible) {
        this.id = requireText(id, "Mesh id");
        this.objectName = requireText(objectName, "Object name");
        this.groupName = requireText(groupName, "Group name");
        this.materialName = requireText(materialName, "Material name");
        this.mesh = Objects.requireNonNull(mesh, "Mesh cannot be null");
        this.material = Objects.requireNonNull(material, "Material cannot be null");
        this.visible = visible;
    }

    /**
     * 返回文档内稳定的网格标识.
     *
     * @return 网格标识
     */
    public String getId() {
        return id;
    }

    /**
     * 返回解析此网格时生效的 OBJ 对象名称.
     *
     * @return 对象名称
     */
    public String getObjectName() {
        return objectName;
    }

    /**
     * 返回解析此网格时生效的 OBJ 组名称.
     *
     * @return 组名称
     */
    public String getGroupName() {
        return groupName;
    }

    /**
     * 返回解析此网格时生效的 OBJ 材质名称.
     *
     * @return 材质名称
     */
    public String getMaterialName() {
        return materialName;
    }

    /**
     * 返回文档共享的三角网格渲染资源.
     *
     * @return 三角网格
     */
    public TriangleMesh getMesh() {
        return mesh;
    }

    /**
     * 返回文档共享的材质渲染资源.
     *
     * @return 材质
     */
    public Material getMaterial() {
        return material;
    }

    /**
     * 返回文档创建时的网格可见状态.
     *
     * @return 网格初始可见时返回 true
     */
    public boolean isVisible() {
        return visible;
    }

    // 校验文档层级使用的名称.
    private static String requireText(String value, String label) {
        String text = Objects.requireNonNull(value, label + " cannot be null").trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException(label + " cannot be blank");
        }
        return text;
    }
}
