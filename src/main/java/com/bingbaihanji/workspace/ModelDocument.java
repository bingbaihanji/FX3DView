package com.bingbaihanji.workspace;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Immutable structural metadata for a loaded model.
 */
public final class ModelDocument {

    private final URL sourceUrl;

    private final URI sourceUri;

    private final Path sourcePath;

    private final ModelPreflight preflight;

    private final List<ModelMesh> meshes;

    private final Map<String, ModelMesh> meshesById;

    private final Map<String, List<ModelMesh>> meshesByObjectName;

    private final Map<String, List<ModelMesh>> meshesByGroupName;

    private final Map<String, List<ModelMesh>> meshesByMaterialName;

    /**
     * Creates a document for a local file source.
     *
     * @param sourcePath local source path
     * @param preflight source preflight data
     * @param meshes parsed mesh metadata
     */
    public ModelDocument(Path sourcePath, ModelPreflight preflight, List<ModelMesh> meshes) {
        this(null, Objects.requireNonNull(sourcePath, "Source path cannot be null").toAbsolutePath().normalize()
                        .toUri(),
                sourcePath, preflight, meshes);
    }

    /**
     * Creates a document for a URI source.
     *
     * @param sourceUri source URI
     * @param preflight source preflight data
     * @param meshes parsed mesh metadata
     */
    public ModelDocument(URI sourceUri, ModelPreflight preflight, List<ModelMesh> meshes) {
        this(null, Objects.requireNonNull(sourceUri, "Source URI cannot be null"), toLocalPath(sourceUri), preflight,
                meshes);
    }

    /**
     * Creates a document for any URL accepted by the legacy importer.
     *
     * @param sourceUrl source URL
     * @param preflight source preflight data
     * @param meshes parsed mesh metadata
     */
    public ModelDocument(URL sourceUrl, ModelPreflight preflight, List<ModelMesh> meshes) {
        this(Objects.requireNonNull(sourceUrl, "Source URL cannot be null"), toUri(sourceUrl), null, preflight, meshes);
    }

    private ModelDocument(URL sourceUrl, URI sourceUri, Path sourcePath, ModelPreflight preflight,
                          List<ModelMesh> meshes) {
        this.sourceUrl = sourceUrl;
        this.sourceUri = sourceUri == null ? null : sourceUri.normalize();
        this.sourcePath = sourcePath == null ? toLocalPath(this.sourceUri) : sourcePath.toAbsolutePath().normalize();
        this.preflight = Objects.requireNonNull(preflight, "Preflight cannot be null");
        this.meshes = List.copyOf(Objects.requireNonNull(meshes, "Meshes cannot be null"));
        this.meshesById = indexById(this.meshes);
        this.meshesByObjectName = indexByName(this.meshes, ModelMesh::getObjectName);
        this.meshesByGroupName = indexByName(this.meshes, ModelMesh::getGroupName);
        this.meshesByMaterialName = indexByName(this.meshes, ModelMesh::getMaterialName);
    }

    private static URI toUri(URL sourceUrl) {
        try {
            return sourceUrl.toURI();
        } catch (URISyntaxException ex) {
            return null;
        }
    }

    private static Path toLocalPath(URI sourceUri) {
        if (sourceUri == null || !"file".equalsIgnoreCase(sourceUri.getScheme())) {
            return null;
        }
        try {
            return Path.of(sourceUri);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static Map<String, ModelMesh> indexById(List<ModelMesh> meshes) {
        Map<String, ModelMesh> byId = new LinkedHashMap<>();
        for (ModelMesh mesh : meshes) {
            ModelMesh previous = byId.putIfAbsent(mesh.getId(), mesh);
            if (previous != null) {
                throw new IllegalArgumentException("Duplicate mesh id: " + mesh.getId());
            }
        }
        return Collections.unmodifiableMap(byId);
    }

    private static Map<String, List<ModelMesh>> indexByName(List<ModelMesh> meshes,
                                                            Function<ModelMesh, String> keyMapper) {
        Map<String, List<ModelMesh>> grouped = new LinkedHashMap<>();
        for (ModelMesh mesh : meshes) {
            grouped.computeIfAbsent(keyMapper.apply(mesh), ignored -> new ArrayList<>()).add(mesh);
        }
        Map<String, List<ModelMesh>> immutable = new LinkedHashMap<>();
        grouped.forEach((name, groupedMeshes) -> immutable.put(name, List.copyOf(groupedMeshes)));
        return Collections.unmodifiableMap(immutable);
    }

    /**
     * Returns the original URL when the model was loaded through a URL.
     *
     * @return original source URL
     */
    public Optional<URL> getSourceUrl() {
        return Optional.ofNullable(sourceUrl);
    }

    /**
     * Returns a URI only when the source URL has valid URI syntax.
     *
     * @return source URI when available
     */
    public Optional<URI> getSourceUri() {
        return Optional.ofNullable(sourceUri);
    }

    /**
     * Returns the local path for file-backed sources.
     *
     * @return local source path when available
     */
    public Optional<Path> getSourcePath() {
        return Optional.ofNullable(sourcePath);
    }

    public ModelPreflight getPreflight() {
        return preflight;
    }

    public List<ModelMesh> getMeshes() {
        return meshes;
    }

    public Map<String, ModelMesh> getMeshesById() {
        return meshesById;
    }

    public Optional<ModelMesh> findMesh(String meshId) {
        return Optional.ofNullable(meshesById.get(Objects.requireNonNull(meshId, "Mesh id cannot be null")));
    }

    public Map<String, List<ModelMesh>> getMeshesByObjectName() {
        return meshesByObjectName;
    }

    public Map<String, List<ModelMesh>> getMeshesByGroupName() {
        return meshesByGroupName;
    }

    public Map<String, List<ModelMesh>> getMeshesByMaterialName() {
        return meshesByMaterialName;
    }
}
