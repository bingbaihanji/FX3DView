package com.bingbaihanji.measurement;

import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Cylinder;
import javafx.scene.shape.Sphere;
import javafx.scene.transform.Rotate;
import javafx.scene.text.Text;

import java.util.List;

/** Lightweight 3D overlay attached only to the primary scene root. */
public final class MeasurementOverlay {
    private static final PhongMaterial MATERIAL = new PhongMaterial(Color.CYAN);
    private final Group group = new Group();
    private Node coordinateParent;

    public Group getGroup() {
        return group;
    }

    public void attachTo(Group parent) {
        if (coordinateParent != null && coordinateParent instanceof Group oldParent) {
            oldParent.getChildren().remove(group);
        }
        coordinateParent = parent;
        if (!parent.getChildren().contains(group)) {
            parent.getChildren().add(group);
        }
    }

    public void clear() {
        group.getChildren().clear();
    }

    public void refresh(List<MeasurementRecord> records) {
        group.getChildren().clear();
        for (MeasurementRecord record : records) {
            List<Point3D> points = record.points().stream().map(this::toOverlayPoint).toList();
            switch (record.tool()) {
                case COORDINATE -> {
                    addPoint(points.get(0));
                    addLabel(points.get(0), record.label());
                }
                case DISTANCE -> {
                    addPoint(points.get(0));
                    addPoint(points.get(1));
                    addSegment(points.get(0), points.get(1));
                    addLabel(midpoint(points.get(0), points.get(1)), formatValue(record.value()));
                }
                case ANGLE -> {
                    addPoint(points.get(0));
                    addPoint(points.get(1));
                    addPoint(points.get(2));
                    addSegment(points.get(0), points.get(1));
                    addSegment(points.get(1), points.get(2));
                    addLabel(points.get(1), formatValue(record.value()) + " deg");
                }
                case TRIANGLE_AREA -> {
                    addPoint(points.get(0));
                    addPoint(points.get(1));
                    addPoint(points.get(2));
                    addSegment(points.get(0), points.get(1));
                    addSegment(points.get(1), points.get(2));
                    addSegment(points.get(2), points.get(0));
                    addLabel(centroid(points), formatValue(record.value()));
                }
                default -> { }
            }
        }
    }

    private Point3D toOverlayPoint(Point3D scenePoint) {
        if (coordinateParent instanceof Group parent && parent.getScene() != null) {
            return parent.sceneToLocal(scenePoint);
        }
        return scenePoint;
    }

    private void addPoint(Point3D point) {
        Sphere sphere = new Sphere(2.5);
        sphere.setMaterial(MATERIAL);
        sphere.setTranslateX(point.getX());
        sphere.setTranslateY(point.getY());
        sphere.setTranslateZ(point.getZ());
        group.getChildren().add(sphere);
    }

    private void addSegment(Point3D start, Point3D end) {
        Point3D direction = end.subtract(start);
        double length = direction.magnitude();
        if (length < 1e-9) {
            return;
        }
        Cylinder line = new Cylinder(0.8, length);
        line.setMaterial(MATERIAL);
        Point3D midpoint = midpoint(start, end);
        line.setTranslateX(midpoint.getX());
        line.setTranslateY(midpoint.getY());
        line.setTranslateZ(midpoint.getZ());
        Point3D yAxis = new Point3D(0, 1, 0);
        Point3D axis = yAxis.crossProduct(direction);
        if (axis.magnitude() > 1e-9) {
            line.getTransforms().add(new Rotate(yAxis.angle(direction), axis));
        } else if (yAxis.dotProduct(direction) < 0) {
            line.getTransforms().add(new Rotate(180, Rotate.X_AXIS));
        }
        group.getChildren().add(line);
    }

    private void addLabel(Point3D point, String value) {
        Text text = new Text(value);
        text.setFill(Color.WHITE);
        text.setTranslateX(point.getX());
        text.setTranslateY(point.getY());
        text.setTranslateZ(point.getZ());
        group.getChildren().add(text);
    }

    private static Point3D midpoint(Point3D a, Point3D b) {
        return a.midpoint(b);
    }

    private static Point3D centroid(List<Point3D> points) {
        return new Point3D((points.get(0).getX() + points.get(1).getX() + points.get(2).getX()) / 3.0,
                (points.get(0).getY() + points.get(1).getY() + points.get(2).getY()) / 3.0,
                (points.get(0).getZ() + points.get(1).getZ() + points.get(2).getZ()) / 3.0);
    }

    private static String formatValue(double value) {
        return String.format("%.3f", value);
    }
}
