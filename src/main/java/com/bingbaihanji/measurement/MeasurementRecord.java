package com.bingbaihanji.measurement;

import javafx.geometry.Point3D;

import java.util.List;
import java.util.Objects;

/** Immutable completed measurement. Points are expressed in scene/world coordinates. */
public record MeasurementRecord(String label, MeasurementTool tool, List<Point3D> points, double value) {

    public MeasurementRecord {
        label = Objects.requireNonNull(label, "label");
        tool = Objects.requireNonNull(tool, "tool");
        points = List.copyOf(points);
    }
}
