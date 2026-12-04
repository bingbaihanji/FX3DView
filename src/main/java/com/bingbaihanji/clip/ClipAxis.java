package com.bingbaihanji.clip;

/** Axis used by the single-plane clipping tool. */
public enum ClipAxis {
    X("X 轴"),
    Y("Y 轴"),
    Z("Z 轴");

    private final String label;

    ClipAxis(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public float coordinate(float x, float y, float z) {
        return switch (this) {
            case X -> x;
            case Y -> y;
            case Z -> z;
        };
    }

    @Override
    public String toString() {
        return label;
    }
}
