package com.bingbaihanji.measurement;

import javafx.geometry.Bounds;
import javafx.geometry.Point3D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.paint.PhongMaterial;
import javafx.scene.shape.Cylinder;
import javafx.scene.shape.Sphere;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.transform.Rotate;

import java.util.List;

/** Lightweight 3D overlay attached only to the primary scene root. */
public final class MeasurementOverlay {

    private final Group group = new Group();

    private final PhongMaterial material = new PhongMaterial(Color.CYAN);

    private Node coordinateParent;

    private Group modelRoot;

    private Color textColor = Color.WHITE;

    private List<MeasurementRecord> lastRecords = List.of();

    private double markerRadius = 0.01;

    private double lineRadius = 0.003;

    private double labelFontSize = 0.05;

    public MeasurementOverlay() {
        material.setSpecularColor(Color.CYAN.brighter());
        // 测量标记和文字不参与拾取，避免点击 overlay 时又新增一条测量记录。
        group.setMouseTransparent(true);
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

    /**
     * 应用当前应用主题到测量标记与文字。
     *
     * @param dark 是否深色主题
     */
    public void applyTheme(boolean dark) {
        Color markerColor = dark ? Color.CYAN : Color.DARKBLUE;
        material.setDiffuseColor(markerColor);
        material.setSpecularColor(markerColor.brighter());
        textColor = dark ? Color.WHITE : Color.BLACK;
        refresh(lastRecords);
    }

    /**
     * 设置用于计算测量标记尺寸的模型根节点。
     *
     * @param modelRoot 当前模型 Group
     */
    public void setModelRoot(Group modelRoot) {
        this.modelRoot = modelRoot;
    }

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
        lastRecords = List.of();
        group.getChildren().clear();
    }

    public void refresh(List<MeasurementRecord> records) {
        lastRecords = List.copyOf(records);
        group.getChildren().clear();
        updateMarkerSizes();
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
                    addLabel(points.get(1), formatValue(record.value()) + "°");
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
                default -> {
                }
            }
        }
    }

    private Point3D toOverlayPoint(Point3D scenePoint) {
        if (coordinateParent instanceof Group parent && parent.getScene() != null) {
            return parent.sceneToLocal(scenePoint);
        }
        return scenePoint;
    }

    // 标记尺寸按模型包围盒对角线缩放，避免小模型上出现巨大球体。
    private void updateMarkerSizes() {
        double diagonal = 0.0;
        if (modelRoot != null) {
            Bounds bounds = modelRoot.getBoundsInLocal();
            if (!bounds.isEmpty()) {
                diagonal = Math.sqrt(bounds.getWidth() * bounds.getWidth()
                        + bounds.getHeight() * bounds.getHeight()
                        + bounds.getDepth() * bounds.getDepth());
            }
        }
        if (diagonal <= 0.0) {
            markerRadius = 0.01;
            lineRadius = 0.003;
            labelFontSize = 0.05;
            return;
        }
        markerRadius = Math.max(0.0001, diagonal * 0.004);
        lineRadius = Math.max(0.00003, markerRadius * 0.3);
        labelFontSize = Math.max(0.0005, diagonal * 0.02);
    }

    private void addPoint(Point3D point) {
        Sphere sphere = new Sphere(markerRadius);
        sphere.setMaterial(material);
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
        Cylinder line = new Cylinder(lineRadius, length);
        line.setMaterial(material);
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
        text.setFill(textColor);
        text.setFont(Font.font(labelFontSize));
        text.setTranslateX(point.getX());
        text.setTranslateY(point.getY());
        text.setTranslateZ(point.getZ());
        group.getChildren().add(text);
    }
}
