package com.bingbaihanji.workspace;

import java.util.Objects;

/**
 * OBJ 完整导入前收集的轻量源文件摘要.
 *
 * @param fileSizeBytes 源文件字节数
 * @param vertices OBJ 顶点声明数量
 * @param faces OBJ 面声明数量
 * @param objects OBJ 对象声明数量
 * @param groups OBJ 组声明数量
 * @param materials OBJ 材质使用声明数量
 * @param capability 由源文件大小和面数量推导的保护级别
 */
public record ModelPreflight(long fileSizeBytes, int vertices, int faces, int objects, int groups,
                             int materials, ModelCapability capability) {

    /** 启用大型模型保护的面数量阈值. */
    public static final int LARGE_FACE_THRESHOLD = 250_000;

    /** 启用大型模型保护的文件大小阈值. */
    public static final long LARGE_FILE_SIZE_BYTES = 150L * 1024L * 1024L;

    /** 启用超大模型保护的面数量阈值. */
    public static final int EXTREME_FACE_THRESHOLD = 1_000_000;

    /** 启用超大模型保护的文件大小阈值. */
    public static final long EXTREME_FILE_SIZE_BYTES = 500L * 1024L * 1024L;

    /** 校验预检数据和推导出的保护级别. */
    public ModelPreflight {
        if (fileSizeBytes < 0 || vertices < 0 || faces < 0 || objects < 0 || groups < 0 || materials < 0) {
            throw new IllegalArgumentException("Preflight counts cannot be negative");
        }
        ModelCapability expectedCapability = determineCapability(fileSizeBytes, faces);
        if (Objects.requireNonNull(capability, "Capability cannot be null") != expectedCapability) {
            throw new IllegalArgumentException("Capability does not match source thresholds");
        }
    }

    /**
     * 为非 OBJ 源文件创建空预检摘要.
     *
     * @param fileSizeBytes 源文件字节数
     * @return 带有适用保护级别的空摘要
     */
    public static ModelPreflight forFileSize(long fileSizeBytes) {
        return new ModelPreflight(fileSizeBytes, 0, 0, 0, 0, 0, determineCapability(fileSizeBytes, 0));
    }

    /**
     * 根据源文件摘要确定保护级别.
     *
     * @param fileSizeBytes 源文件字节数
     * @param faces OBJ 面声明数量
     * @return 源文件适用的保护级别
     */
    public static ModelCapability determineCapability(long fileSizeBytes, int faces) {
        if (faces >= EXTREME_FACE_THRESHOLD || fileSizeBytes >= EXTREME_FILE_SIZE_BYTES) {
            return ModelCapability.EXTREME;
        }
        if (faces >= LARGE_FACE_THRESHOLD || fileSizeBytes >= LARGE_FILE_SIZE_BYTES) {
            return ModelCapability.LARGE;
        }
        return ModelCapability.NORMAL;
    }
}
