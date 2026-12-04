# Model Workspace Tools Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver a document-centered OBJ workspace with a model tree, measurements, single-axis clipping, and large-model safeguards.

**Architecture:** `ModelDocument` owns parsed OBJ metadata and mesh records, while `SceneModelAdapter` owns all JavaFX node creation and maps document mesh IDs to nodes. `ModelWorkspace` coordinates document presentation state, UI panels, picking, overlays, and multi-viewport refreshes without adding a generic plugin layer.

**Tech Stack:** Java 25, JavaFX 25, Maven, SLF4J, existing JavaFX 3D scene graph.

---

### Task 1: Add document, preflight, and workspace domain state

**Files:**
- Create: `src/main/java/com/bingbaihanji/workspace/ModelDocument.java`
- Create: `src/main/java/com/bingbaihanji/workspace/ModelMesh.java`
- Create: `src/main/java/com/bingbaihanji/workspace/ModelPreflight.java`
- Create: `src/main/java/com/bingbaihanji/workspace/ModelCapability.java`
- Create: `src/main/java/com/bingbaihanji/workspace/ModelWorkspace.java`
- Modify: `src/main/java/com/bingbaihanji/loading/Model3D.java`
- Modify: `src/main/java/com/bingbaihanji/loading/ObjImporter.java`
- Modify: `src/main/java/com/bingbaihanji/loading/ModelLoadService.java`

- [ ] **Step 1: Represent OBJ entities separately from JavaFX nodes.**

```java
public final class ModelDocument {
    private final Path sourcePath;
    private final ModelPreflight preflight;
    private final List<ModelMesh> meshes;
    private final Map<String, ModelMesh> meshesById;
}

public final class ModelMesh {
    private final String id;
    private final String objectName;
    private final String groupName;
    private final String materialName;
    private final TriangleMesh mesh;
    private final Material material;
    private boolean visible = true;
}
```

Assign stable unique mesh IDs while parsing OBJ boundaries. Preserve the current `Group` key as the group display name and assign a default object name when OBJ contains no `o` declaration. Extend `Model3D` with ordered mesh descriptors rather than scanning `MeshView` IDs later.

- [ ] **Step 2: Add background preflight scanning.**

```java
public record ModelPreflight(long fileSizeBytes, int vertices, int faces,
                             int objects, int groups, int materials,
                             ModelCapability capability) { }
```

Implement a line-oriented OBJ scan in `ModelLoadService` before full import. Count `v `, `f `, `o `, `g `, and `usemtl ` lines; never construct JavaFX nodes in this phase. Select `NORMAL`, `LARGE`, or `EXTREME` capability from named thresholds: 250,000 faces or 150 MB for large; 1,000,000 faces or 500 MB for extreme.

- [ ] **Step 3: Centralize presentation operations.**

```java
public final class ModelWorkspace {
    public void install(ModelDocument document);
    public void selectMeshes(Collection<String> meshIds);
    public void hideSelected();
    public void isolateSelected();
    public void restoreVisibility();
    public void clear();
}
```

Keep selection, visibility, and the one isolation snapshot in `ModelWorkspace`; expose immutable snapshots to UI consumers. Reset this state before model replacement and clear it on explicit clear-model.

- [ ] **Step 4: Compile and self-check.**

Run: `mvn -q compile`
Expected: `BUILD SUCCESS`.

### Task 2: Render documents through a scene adapter and synchronize multi-viewport state

**Files:**
- Create: `src/main/java/com/bingbaihanji/workspace/SceneModelAdapter.java`
- Modify: `src/main/java/com/bingbaihanji/scene/Scene3DManager.java`
- Modify: `src/main/java/com/bingbaihanji/ui/MultiViewportLayout.java`
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java`

- [ ] **Step 1: Create all document render nodes in one adapter.**

```java
public final class SceneModelAdapter {
    public Group buildPrimaryScene(ModelDocument document);
    public Group buildCloneScene(ModelDocument document);
    public void applyWorkspaceState(ModelWorkspace workspace);
    public Optional<String> findMeshId(Node node);
    public void clear();
}
```

Create each `MeshView` with the stable mesh ID in `userData`, preserve material and cull configuration, and keep a `Map<String, List<MeshView>>` for every active scene. Do not use visible labels as identifiers.

- [ ] **Step 2: Replace direct molecule children installation.**

Have `ModelLoadService` return the parsed document payload. On the FX thread, `Fx3DViewerApp` installs it through the workspace and adapter, then asks `Scene3DManager` to replace only the model render group. Existing normal and bounds features receive the primary rendered group.

- [ ] **Step 3: Use the adapter for multi-viewport cloning.**

Make `MultiViewportLayout.populateFromModel()` request clones from the adapter and call `applyWorkspaceState` after every clone refresh. Retain shared immutable `TriangleMesh` geometry, but create distinct `MeshView` nodes.

- [ ] **Step 4: Compile and manually verify model replacement.**

Run: `mvn -q compile`
Expected: `BUILD SUCCESS`.
Also load one OBJ, enter and leave multi-viewport mode, then load a second OBJ; no nodes from the first document may remain.

### Task 3: Replace the right panel with the workspace work surface

**Files:**
- Create: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java`
- Modify: `src/main/java/com/bingbaihanji/ui/MainLayout.java`
- Modify: `src/main/java/com/bingbaihanji/app/ViewerComponents.java`
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java`

- [ ] **Step 1: Build a compact, tabbed right work surface.**

```java
public final class ModelWorkspacePanel extends TabPane {
    public void showDocument(ModelDocument document);
    public void refreshWorkspace(ModelWorkspace workspace);
    public void applyTheme(boolean dark);
}
```

Use four tabs: Model, Measure, Clip, and Performance. Set a stable 320-pixel preferred width with a 260-pixel minimum. Model tab contains source metadata, a `TreeView` of `Object -> Group -> Material -> Mesh`, and buttons for hide, isolate, restore, and fit selection. Keep the panel unframed within the existing `BorderPane` right region.

- [ ] **Step 2: Synchronize tree and viewport selection.**

Tree selection updates workspace IDs then applies adapter state. Picking updates workspace selection and selects the matching tree item. Visibility controls always apply through `ModelWorkspace` and the adapter.

- [ ] **Step 3: Retire direct model-info scans.**

Replace `ModelInfoPanel.updateFromModel(Group, String)` traversal with document metadata. Keep the existing menu visibility toggle wired to the new workspace panel.

- [ ] **Step 4: Compile and manually verify UI state.**

Run: `mvn -q compile`
Expected: `BUILD SUCCESS`.
Also verify a deep model tree scrolls, text wraps, and the main viewport continues to resize correctly.

### Task 4: Add measurement state, overlays, and picking integration

**Files:**
- Create: `src/main/java/com/bingbaihanji/measurement/MeasurementTool.java`
- Create: `src/main/java/com/bingbaihanji/measurement/MeasurementRecord.java`
- Create: `src/main/java/com/bingbaihanji/measurement/MeasurementController.java`
- Create: `src/main/java/com/bingbaihanji/measurement/MeasurementOverlay.java`
- Modify: `src/main/java/com/bingbaihanji/interaction/PickingController.java`
- Modify: `src/main/java/com/bingbaihanji/interaction/MouseInteraction.java`
- Modify: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java`

- [ ] **Step 1: Define tools and immutable records.**

```java
public enum MeasurementTool { NONE, COORDINATE, DISTANCE, ANGLE, TRIANGLE_AREA }

public record MeasurementRecord(String label, MeasurementTool tool,
                                List<Point3D> points, double value) { }
```

`MeasurementController` accepts `PickResult`, converts intersection coordinates to world space, tracks pending picks, and emits a completed record only when the selected tool has all required points.

- [ ] **Step 2: Render only lightweight primary-viewport overlays.**

Use a dedicated overlay `Group` under the primary scene root. Render points, line segments, and text labels there. Do not include it in `MultiViewportLayout` clones. Clear it when a record is deleted, all records are cleared, the model is replaced, or the viewer is disposed.

- [ ] **Step 3: Route picks before legacy mesh highlighting.**

When the active measurement tool is not `NONE`, consume primary clicks after passing their `PickResult` to `MeasurementController`; otherwise retain the current mesh selection behavior. Add `Esc` handling to cancel only the pending measure operation.

- [ ] **Step 4: Compile and manually verify each tool.**

Run: `mvn -q compile`
Expected: `BUILD SUCCESS`.
Also verify two-point distance, three-point angle, and selected triangle area against a simple known mesh.

### Task 5: Add single-axis clipping with original-mesh restoration

**Files:**
- Create: `src/main/java/com/bingbaihanji/clip/ClipAxis.java`
- Create: `src/main/java/com/bingbaihanji/clip/ClipPlaneState.java`
- Create: `src/main/java/com/bingbaihanji/clip/ClipMeshBuilder.java`
- Create: `src/main/java/com/bingbaihanji/clip/ClipController.java`
- Modify: `src/main/java/com/bingbaihanji/workspace/SceneModelAdapter.java`
- Modify: `src/main/java/com/bingbaihanji/ui/ModelWorkspacePanel.java`

- [ ] **Step 1: Model the clip plane and UI binding.**

```java
public record ClipPlaneState(boolean enabled, ClipAxis axis, double normalizedPosition,
                             boolean reversed) { }
```

Map normalized position into the active document bounds. The Clip tab contains enable, axis choice, slider, reverse, and reset controls. Slider drag schedules a throttled preview; slider release requests an immediate rebuild.

- [ ] **Step 2: Build clipped triangle meshes without mutating originals.**

`ClipMeshBuilder` receives source `TriangleMesh` arrays and produces triangles on the visible side of the plane. Preserve source meshes in `ModelMesh`; cache the most recently produced clipped mesh by document mesh ID. Disabling or resetting clipping restores the exact original mesh reference.

- [ ] **Step 3: Restrict expensive clipping by capability.**

For `LARGE`, use a 120 ms preview throttle. For `EXTREME`, disable the controls until the user confirms the warning shown in the Clip tab. Do not create a generic asynchronous render framework.

- [ ] **Step 4: Compile and manually verify restoration.**

Run: `mvn -q compile`
Expected: `BUILD SUCCESS`.
Also move every axis past a known cube, reverse it, reset, and verify original triangle counts return.

### Task 6: Wire large-model policy, lifecycle, and existing commands

**Files:**
- Modify: `src/main/java/com/bingbaihanji/loading/ModelLoadService.java`
- Modify: `src/main/java/com/bingbaihanji/menu/PointCloudHandler.java`
- Modify: `src/main/java/com/bingbaihanji/scene/Scene3DManager.java`
- Modify: `src/main/java/com/bingbaihanji/ui/StatusBar.java`
- Modify: `src/main/java/com/bingbaihanji/app/Fx3DViewerApp.java`

- [ ] **Step 1: Apply capability restrictions at the existing command boundaries.**

Disable point cloud in `LARGE` and `EXTREME`. Delay normal construction until its visibility command is requested. Show preflight capability and restrictions in the status bar and Performance tab.

- [ ] **Step 2: Preserve document safety on failure and cancellation.**

Keep the installed document untouched until full parse succeeds. Ignore stale preflight/load callbacks using the existing load sequence. Clear workspace, adapter mappings, overlays, and clipping cache as one lifecycle operation.

- [ ] **Step 3: Build and self-check.**

Run: `mvn test` with the documented constrained JVM settings when needed.
Expected: `BUILD SUCCESS`; note that the current project has no executable JUnit tests. Review changed Java code for UTF-8, 4-space indentation, line length, direct `System.out`, and incomplete placeholder comments.

