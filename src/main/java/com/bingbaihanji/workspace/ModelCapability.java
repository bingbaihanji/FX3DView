package com.bingbaihanji.workspace;

/** 模型源文件对应的性能保护级别. */
public enum ModelCapability {

    /** 常规模型不需要额外限制. */
    NORMAL,

    /** 大型模型需要减少高开销操作. */
    LARGE,

    /** 超大模型执行高开销操作前需要明确确认. */
    EXTREME
}
