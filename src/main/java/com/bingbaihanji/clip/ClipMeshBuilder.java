package com.bingbaihanji.clip;

import javafx.collections.ObservableFloatArray;
import javafx.collections.ObservableIntegerArray;
import javafx.scene.shape.TriangleMesh;
import javafx.scene.shape.VertexFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Builds a derived mesh by retaining complete source triangles on one side of a plane. */
public final class ClipMeshBuilder {

    /**
     * Retain triangles whose three vertices are on the visible side of the plane.
     * Intersecting triangles are deliberately dropped rather than partially rebuilt;
     * this keeps UVs and source vertex references consistent and makes the result
     * deterministic for preview updates.
     */
    public TriangleMesh build(TriangleMesh source, ClipAxis axis, double plane, boolean reversed) {
        Objects.requireNonNull(source, "Source mesh cannot be null");
        Objects.requireNonNull(axis, "Axis cannot be null");
        if (!Double.isFinite(plane)) {
            throw new IllegalArgumentException("Plane must be finite");
        }

        float[] points = toArray(source.getPoints());
        float[] normals = toArray(source.getNormals());
        float[] texCoords = toArray(source.getTexCoords());
        int[] sourceFaces = toArray(source.getFaces());
        int faceElementSize = source.getFaceElementSize();
        if (faceElementSize <= 0 || sourceFaces.length % faceElementSize != 0) {
            return copyMesh(source, points, normals, texCoords, sourceFaces, new int[0]);
        }

        int vertexStride = vertexStride(source.getVertexFormat(), faceElementSize);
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
                if (pointOffset < 0 || pointOffset + 2 >= points.length) {
                    keep = false;
                    break;
                }
                double coordinate = axis.coordinate(points[pointOffset], points[pointOffset + 1], points[pointOffset + 2]);
                boolean onVisibleSide = reversed ? coordinate <= plane : coordinate >= plane;
                if (!onVisibleSide) {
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
        return copyMesh(source, points, normals, texCoords, faces, smooth);
    }

    private TriangleMesh copyMesh(TriangleMesh source, float[] points, float[] normals, float[] texCoords,
                                  int[] faces, int[] smoothing) {
        VertexFormat format = source.getVertexFormat();
        TriangleMesh clipped = new TriangleMesh(format);
        clipped.getPoints().setAll(points);
        if (normals.length > 0) {
            clipped.getNormals().setAll(normals);
        }
        clipped.getTexCoords().setAll(texCoords);
        clipped.getFaces().setAll(faces);
        if (smoothing.length > 0) {
            clipped.getFaceSmoothingGroups().setAll(smoothing);
        }
        return clipped;
    }

    private int vertexStride(VertexFormat format, int faceElementSize) {
        // JavaFX's POINT_TEXCOORD format stores (point, texCoord) pairs. For
        // other formats, derive the pair stride from the triangle's three vertices.
        if (format == VertexFormat.POINT_TEXCOORD) {
            return 2;
        }
        return Math.max(1, faceElementSize / 3);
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
}
