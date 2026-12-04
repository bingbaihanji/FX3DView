package com.bingbaihanji.clip;

import java.util.Objects;

/** Immutable state for the one active axis-aligned clip plane. */
public record ClipPlaneState(boolean enabled, ClipAxis axis, double normalizedPosition, boolean reversed) {

    public ClipPlaneState {
        axis = Objects.requireNonNull(axis, "Axis cannot be null");
        if (!Double.isFinite(normalizedPosition)) {
            throw new IllegalArgumentException("Normalized position must be finite");
        }
        normalizedPosition = Math.max(0.0, Math.min(1.0, normalizedPosition));
    }

    public static ClipPlaneState reset() {
        return new ClipPlaneState(false, ClipAxis.X, 0.5, false);
    }
}
