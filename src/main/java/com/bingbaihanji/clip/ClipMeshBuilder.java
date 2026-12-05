package com.bingbaihanji.clip;

import javafx.collections.ObservableFloatArray;
import javafx.collections.ObservableIntegerArray;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.shape.VertexFormat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Builds a derived mesh by cutting source triangles on one side of an axis-aligned plane.
 * <p>
 * For POINT_TEXCOORD meshes each intersecting triangle is resolved into a clipped polygon
 * and triangulated again. Other vertex formats fall back to whole-triangle filtering.
 * </p>
 */
public final class ClipMeshBuilder {

    // Returns true when the signed distance is on the visible side.
    private static boolean isVisible(double distance, boolean reversed) {
        return reversed ? distance <= 0.0 : distance >= 0.0;
    }

    // Appends one output triangle.
    private static void appendFace(IntArrayBuilder faces, Vertex a, Vertex b, Vertex c) {
        faces.add(a.pointIndex());
        faces.add(a.texCoordIndex());
        faces.add(b.pointIndex());
        faces.add(b.texCoordIndex());
        faces.add(c.pointIndex());
        faces.add(c.texCoordIndex());
    }

    // Returns a valid texcoord index or 0 when the source index is invalid.
    private static int safeTexCoordIndex(int texCoordIndex, float[] texCoords) {
        return texCoordIndex >= 0 && texCoordIndex * 2 + 1 < texCoords.length ? texCoordIndex : 0;
    }

    private static float[] toArray(ObservableFloatArray values) {
        float[] result = new float[values.size()];
        values.toArray(result);
        return result;
    }

    private static int[] toArray(ObservableIntegerArray values) {
        int[] result = new int[values.size()];
        values.toArray(result);
        return result;
    }

    /**
     * Builds a mesh with the visible part of the source geometry.
     *
     * @param source source triangle mesh
     * @param axis clipping axis
     * @param plane plane coordinate on the axis
     * @param reversed whether the negative side is visible
     * @return clipped mesh
     */
    public TriangleMesh build(TriangleMesh source, ClipAxis axis, double plane, boolean reversed) {
        Objects.requireNonNull(source, "Source mesh cannot be null");
        Objects.requireNonNull(axis, "Axis cannot be null");
        if (!Double.isFinite(plane)) {
            throw new IllegalArgumentException("Plane must be finite");
        }
        if (source.getVertexFormat() != VertexFormat.POINT_TEXCOORD
                || source.getFaceElementSize() != 6) {
            return buildWholeTriangles(source, axis, plane, reversed);
        }
        return buildClippedTriangles(source, axis, plane, reversed);
    }

    // Resolves each triangle against the plane and emits the visible polygon.
    private TriangleMesh buildClippedTriangles(TriangleMesh source, ClipAxis axis,
                                               double plane, boolean reversed) {
        float[] sourcePoints = toArray(source.getPoints());
        float[] sourceTexCoords = toArray(source.getTexCoords());
        float[] sourceNormals = toArray(source.getNormals());
        int[] sourceFaces = toArray(source.getFaces());
        int[] sourceSmoothing = toArray(source.getFaceSmoothingGroups());

        FloatArrayBuilder points = new FloatArrayBuilder(sourcePoints.length);
        points.addAll(sourcePoints);
        FloatArrayBuilder texCoords = new FloatArrayBuilder(sourceTexCoords.length);
        texCoords.addAll(sourceTexCoords);
        IntArrayBuilder faces = new IntArrayBuilder(sourceFaces.length);
        IntArrayBuilder smoothing = new IntArrayBuilder(sourceSmoothing.length);

        int faceCount = sourceFaces.length / 6;
        for (int face = 0; face < faceCount; face++) {
            int offset = face * 6;
            Vertex[] vertices = new Vertex[3];
            double[] distances = new double[3];
            boolean valid = true;
            for (int i = 0; i < 3; i++) {
                int pointIndex = sourceFaces[offset + i * 2];
                int texCoordIndex = sourceFaces[offset + i * 2 + 1];
                int pointOffset = pointIndex * 3;
                if (pointIndex < 0 || pointOffset + 2 >= sourcePoints.length) {
                    valid = false;
                    break;
                }
                vertices[i] = new Vertex(pointIndex, safeTexCoordIndex(texCoordIndex, sourceTexCoords));
                distances[i] = axis.coordinate(sourcePoints[pointOffset],
                        sourcePoints[pointOffset + 1], sourcePoints[pointOffset + 2]) - plane;
            }
            if (!valid) {
                continue;
            }

            List<Vertex> polygon = new ArrayList<>(4);
            for (int i = 0; i < 3; i++) {
                Vertex current = vertices[i];
                Vertex next = vertices[(i + 1) % 3];
                if (isVisible(distances[i], reversed)) {
                    polygon.add(current);
                }
                if (isVisible(distances[i], reversed) != isVisible(distances[(i + 1) % 3], reversed)) {
                    Vertex intersection = intersect(current, next, distances[i],
                            distances[(i + 1) % 3], axis, plane, sourcePoints,
                            sourceTexCoords, points, texCoords);
                    if (intersection != null) {
                        polygon.add(intersection);
                    }
                }
            }

            if (polygon.size() < 3) {
                continue;
            }
            int smoothingGroup = face < sourceSmoothing.length ? sourceSmoothing[face] : 0;
            for (int i = 1; i + 1 < polygon.size(); i++) {
                appendFace(faces, polygon.get(0), polygon.get(i), polygon.get(i + 1));
                smoothing.add(smoothingGroup);
            }
        }

        return createMesh(source.getVertexFormat(), points.toArray(), texCoords.toArray(),
                sourceNormals, faces.toArray(), smoothing.toArray());
    }

    // Computes the intersection of one triangle edge with the plane.
    private Vertex intersect(Vertex start, Vertex end, double startDistance, double endDistance,
                             ClipAxis axis, double plane, float[] sourcePoints,
                             float[] sourceTexCoords, FloatArrayBuilder points,
                             FloatArrayBuilder texCoords) {
        double denominator = startDistance - endDistance;
        if (Math.abs(denominator) < 1e-12) {
            return null;
        }
        double t = startDistance / denominator;
        if (t < -1e-6 || t > 1.0 + 1e-6) {
            return null;
        }
        t = Math.max(0.0, Math.min(1.0, t));

        int startOffset = start.pointIndex() * 3;
        int endOffset = end.pointIndex() * 3;
        float x = (float) (sourcePoints[startOffset]
                + t * (sourcePoints[endOffset] - sourcePoints[startOffset]));
        float y = (float) (sourcePoints[startOffset + 1]
                + t * (sourcePoints[endOffset + 1] - sourcePoints[startOffset + 1]));
        float z = (float) (sourcePoints[startOffset + 2]
                + t * (sourcePoints[endOffset + 2] - sourcePoints[startOffset + 2]));
        int pointIndex = points.size() / 3;
        points.add(x, y, z);

        int startUv = start.texCoordIndex() * 2;
        int endUv = end.texCoordIndex() * 2;
        float u = 0.0f;
        float v = 0.0f;
        if (startUv + 1 < sourceTexCoords.length && endUv + 1 < sourceTexCoords.length) {
            u = (float) (sourceTexCoords[startUv]
                    + t * (sourceTexCoords[endUv] - sourceTexCoords[startUv]));
            v = (float) (sourceTexCoords[startUv + 1]
                    + t * (sourceTexCoords[endUv + 1] - sourceTexCoords[startUv + 1]));
        }
        int texCoordIndex = texCoords.size() / 2;
        texCoords.add(u, v);
        return new Vertex(pointIndex, texCoordIndex);
    }

    // Fallback for non-POINT_TEXCOORD formats: retain only triangles fully on the visible side.
    private TriangleMesh buildWholeTriangles(TriangleMesh source, ClipAxis axis,
                                             double plane, boolean reversed) {
        float[] points = toArray(source.getPoints());
        float[] normals = toArray(source.getNormals());
        float[] texCoords = toArray(source.getTexCoords());
        int[] sourceFaces = toArray(source.getFaces());
        int faceElementSize = source.getFaceElementSize();
        if (faceElementSize <= 0 || sourceFaces.length % faceElementSize != 0) {
            return createMesh(source.getVertexFormat(), points, texCoords, normals,
                    new int[0], new int[0]);
        }

        int vertexStride = source.getVertexFormat() == VertexFormat.POINT_TEXCOORD
                ? 2 : Math.max(1, faceElementSize / 3);
        List<Integer> keptFaces = new ArrayList<>();
        List<Integer> keptSmoothing = new ArrayList<>();
        int[] smoothing = toArray(source.getFaceSmoothingGroups());
        int faceCount = sourceFaces.length / faceElementSize;
        for (int face = 0; face < faceCount; face++) {
            int offset = face * faceElementSize;
            boolean keep = true;
            for (int vertex = 0; vertex < 3; vertex++) {
                int pointIndex = sourceFaces[offset + vertex * vertexStride];
                int pointOffset = pointIndex * 3;
                if (pointIndex < 0 || pointOffset + 2 >= points.length) {
                    keep = false;
                    break;
                }
                double distance = axis.coordinate(points[pointOffset],
                        points[pointOffset + 1], points[pointOffset + 2]) - plane;
                if (!isVisible(distance, reversed)) {
                    keep = false;
                    break;
                }
            }
            if (keep) {
                for (int i = 0; i < faceElementSize; i++) {
                    keptFaces.add(sourceFaces[offset + i]);
                }
                if (face < smoothing.length) {
                    keptSmoothing.add(smoothing[face]);
                }
            }
        }

        int[] faces = keptFaces.stream().mapToInt(Integer::intValue).toArray();
        int[] smooth = keptSmoothing.stream().mapToInt(Integer::intValue).toArray();
        return createMesh(source.getVertexFormat(), points, texCoords, normals, faces, smooth);
    }

    // Creates a TriangleMesh from raw arrays.
    private TriangleMesh createMesh(VertexFormat format, float[] points, float[] texCoords,
                                    float[] normals, int[] faces, int[] smoothing) {
        TriangleMesh mesh = new TriangleMesh(format);
        mesh.getPoints().setAll(points);
        if (normals.length > 0) {
            mesh.getNormals().setAll(normals);
        }
        mesh.getTexCoords().setAll(texCoords);
        mesh.getFaces().setAll(faces);
        if (smoothing.length > 0) {
            mesh.getFaceSmoothingGroups().setAll(smoothing);
        }
        return mesh;
    }

    private record Vertex(int pointIndex, int texCoordIndex) {
    }

    // Growable float array used while rebuilding clipped geometry.
    private static final class FloatArrayBuilder {

        private float[] data;

        private int size;

        private FloatArrayBuilder(int initialCapacity) {
            data = new float[Math.max(1, initialCapacity)];
        }

        private int size() {
            return size;
        }

        private void add(float... values) {
            ensureCapacity(values.length);
            System.arraycopy(values, 0, data, size, values.length);
            size += values.length;
        }

        private void addAll(float[] values) {
            add(values);
        }

        private void ensureCapacity(int extra) {
            int required = size + extra;
            if (required > data.length) {
                int capacity = Math.max(required, data.length * 2);
                data = Arrays.copyOf(data, capacity);
            }
        }

        private float[] toArray() {
            return Arrays.copyOf(data, size);
        }
    }

    // Growable int array used while rebuilding clipped geometry.
    private static final class IntArrayBuilder {

        private int[] data;

        private int size;

        private IntArrayBuilder(int initialCapacity) {
            data = new int[Math.max(1, initialCapacity)];
        }

        private void add(int... values) {
            int required = size + values.length;
            if (required > data.length) {
                int capacity = Math.max(required, data.length * 2);
                data = Arrays.copyOf(data, capacity);
            }
            System.arraycopy(values, 0, data, size, values.length);
            size += values.length;
        }

        private int[] toArray() {
            return Arrays.copyOf(data, size);
        }
    }
}
