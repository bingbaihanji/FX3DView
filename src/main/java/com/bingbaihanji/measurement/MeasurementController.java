package com.bingbaihanji.measurement;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.input.PickResult;
import javafx.scene.shape.MeshView;
import javafx.scene.shape.TriangleMesh;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/** Coordinates active measurement picks and completed records. */
public final class MeasurementController {

    private final ObservableList<MeasurementRecord> records = FXCollections.observableArrayList();

    private final List<Point3D> pendingPoints = new ArrayList<>();

    private MeasurementTool activeTool = MeasurementTool.NONE;

    private String statusMessage = "请选择测量工具";

    private Consumer<MeasurementController> onChanged;

    private Function<Point3D, Point3D> worldTransform = point -> point;

    private static int requiredPoints(MeasurementTool tool) {
        return switch (tool) {
            case COORDINATE -> 1;
            case DISTANCE -> 2;
            case ANGLE -> 3;
            default -> 1;
        };
    }

    private static String hintFor(MeasurementTool tool) {
        return switch (tool) {
            case COORDINATE -> "请点击一个点";
            case DISTANCE -> "请点击两个点";
            case ANGLE -> "请点击三个点, 中间点为顶点";
            case TRIANGLE_AREA -> "请点击一个三角面";
            default -> "请选择测量工具";
        };
    }

    private static String formatPoint(Point3D point) {
        return String.format("%.3f, %.3f, %.3f", point.getX(), point.getY(), point.getZ());
    }

    public MeasurementTool getActiveTool() {
        return activeTool;
    }

    public void setActiveTool(MeasurementTool tool) {
        MeasurementTool next = Objects.requireNonNull(tool, "tool");
        if (activeTool != next) {
            activeTool = next;
            pendingPoints.clear();
            statusMessage = next == MeasurementTool.NONE
                    ? "请选择测量工具"
                    : hintFor(next);
            notifyChanged();
        }
    }

    public ObservableList<MeasurementRecord> getRecords() {
        return records;
    }

    public List<Point3D> getPendingPoints() {
        return List.copyOf(pendingPoints);
    }

    public String getStatusMessage() {
        return statusMessage;
    }

    public void setOnChanged(Consumer<MeasurementController> listener) {
        onChanged = listener;
    }

    /** Sets the inverse primary-root transform used to remove camera/view rotation. */
    public void setWorldTransform(Function<Point3D, Point3D> transform) {
        worldTransform = Objects.requireNonNull(transform, "transform");
    }

    /** Handles one primary viewport pick. Returns true when the pick was consumed. */
    public boolean handlePick(PickResult pickResult) {
        if (activeTool == MeasurementTool.NONE) {
            return false;
        }
        if (pickResult == null || pickResult.getIntersectedNode() == null
                || pickResult.getIntersectedPoint() == null) {
            statusMessage = "请点击可见的模型表面";
            notifyChanged();
            return true;
        }

        Node node = pickResult.getIntersectedNode();
        // 只接受文档模型网格；测量 overlay、坐标轴等辅助节点不产生测量记录。
        if (!(node instanceof MeshView) || !(node.getUserData() instanceof String)) {
            statusMessage = "请点击模型表面";
            notifyChanged();
            return true;
        }
        if (activeTool == MeasurementTool.TRIANGLE_AREA) {
            MeasurementRecord area = triangleAreaRecord(pickResult, node);
            if (area == null) {
                statusMessage = "三角面面积需要点击三角面";
                notifyChanged();
                return true;
            }
            records.add(area);
            statusMessage = "三角面面积已记录, 可继续点击或选择其他工具";
            notifyChanged();
            return true;
        }

        pendingPoints.add(toWorldPoint(node, pickResult.getIntersectedPoint()));
        int required = requiredPoints(activeTool);
        if (pendingPoints.size() == required) {
            records.add(createRecord(activeTool, pendingPoints));
            pendingPoints.clear();
            statusMessage = hintFor(activeTool) + " 已记录";
        } else {
            statusMessage = hintFor(activeTool) + " (" + pendingPoints.size() + "/" + required + ")";
        }
        notifyChanged();
        return true;
    }

    public void cancelPending() {
        if (!pendingPoints.isEmpty()) {
            pendingPoints.clear();
            statusMessage = activeTool == MeasurementTool.NONE
                    ? "请选择测量工具"
                    : hintFor(activeTool);
            notifyChanged();
        }
    }

    public void deleteRecord(MeasurementRecord record) {
        if (records.remove(record)) {
            notifyChanged();
        }
    }

    public void clearRecords() {
        if (!records.isEmpty() || !pendingPoints.isEmpty()) {
            records.clear();
            pendingPoints.clear();
            statusMessage = activeTool == MeasurementTool.NONE
                    ? "请选择测量工具"
                    : hintFor(activeTool);
            notifyChanged();
        }
    }

    private MeasurementRecord triangleAreaRecord(PickResult pickResult, Node node) {
        if (!(node instanceof MeshView meshView) || !(meshView.getMesh() instanceof TriangleMesh mesh)) {
            return null;
        }
        int face = pickResult.getIntersectedFace();
        int faceOffset = face * 6;
        if (face < 0 || faceOffset < 0 || faceOffset + 5 >= mesh.getFaces().size()) {
            return null;
        }
        List<Point3D> points = new ArrayList<>(3);
        for (int i = 0; i < 3; i++) {
            int pointIndex = mesh.getFaces().get(faceOffset + i * 2);
            int pointOffset = pointIndex * 3;
            if (pointIndex < 0 || pointOffset < 0 || pointOffset + 2 >= mesh.getPoints().size()) {
                return null;
            }
            Point3D local = new Point3D(mesh.getPoints().get(pointOffset),
                    mesh.getPoints().get(pointOffset + 1), mesh.getPoints().get(pointOffset + 2));
            points.add(toWorldPoint(node, local));
        }
        Point3D ab = points.get(1).subtract(points.get(0));
        Point3D ac = points.get(2).subtract(points.get(0));
        double area = ab.crossProduct(ac).magnitude() * 0.5;
        return new MeasurementRecord("三角面面积", MeasurementTool.TRIANGLE_AREA, points, area);
    }

    private MeasurementRecord createRecord(MeasurementTool tool, List<Point3D> points) {
        double value;
        String label;
        switch (tool) {
            case COORDINATE -> {
                value = 0.0;
                label = "坐标 (" + formatPoint(points.get(0)) + ")";
            }
            case DISTANCE -> {
                value = points.get(1).distance(points.get(0));
                label = "距离";
            }
            case ANGLE -> {
                Point3D first = points.get(0).subtract(points.get(1));
                Point3D second = points.get(2).subtract(points.get(1));
                value = first.angle(second);
                label = "角度";
            }
            default -> throw new IllegalArgumentException("Unsupported measurement tool: " + tool);
        }
        return new MeasurementRecord(label, tool, points, value);
    }

    private Point3D toWorldPoint(Node node, Point3D localPoint) {
        return worldTransform.apply(node.localToScene(localPoint));
    }

    private void notifyChanged() {
        if (onChanged != null) {
            onChanged.accept(this);
        }
    }
}
