# Model Workspace Tools Design

## Goal

Add a document-centered model workspace to the JavaFX viewer. The first release provides an OBJ object tree, selection and visibility operations, measurement tools, a single clipping plane, and large-model safeguards without adding support for new model formats.

## Scope

This release covers:

- An OBJ document model that represents objects, groups, materials, meshes, and source metadata.
- A scene adapter that renders document meshes into the primary viewport and multi-viewport clones.
- A right-side workspace with Model, Measure, Clip, and Performance tabs.
- Coordinate, distance, angle, and triangle-area measurement.
- One axis-aligned clipping plane with reverse and reset operations.
- Background preflight metadata scanning and large-model feature restrictions.

This release does not cover model editing, arbitrary clipping-plane rotation, model export, measurement persistence, or new file formats.

## Architecture

### Document and scene boundary

`ModelDocument` is the source of truth for the loaded model. It contains the source path, preflight metadata, hierarchical OBJ entities, stable mesh identifiers, original mesh geometry, material references, and mutable presentation state.

`SceneModelAdapter` is the only component that creates JavaFX `Group` and `MeshView` nodes from a document. It owns the mapping between a mesh identifier and nodes in the primary and multi-viewport scenes. Existing UI and interaction code request operations through a workspace facade rather than changing `MeshView` state directly.

```text
OBJ / MTL -> ModelDocument -> SceneModelAdapter -> JavaFX scene nodes
                    |                 |
                    |                 +-> main and multi-viewport node mappings
                    +-> ModelWorkspace state and right-side panels
```

OBJ has flat `o`, `g`, and `usemtl` declarations rather than a true nested hierarchy. The tree presents the stable, explicit structure `Object -> Group -> Material -> Mesh`; missing source declarations use named default entities. The tree must never invent relationships beyond the OBJ declarations.

### Workspace state

`ModelWorkspace` owns the active document and its presentation state:

- selected mesh identifiers;
- per-mesh visibility;
- one isolation snapshot for restoration;
- measurement records and the incomplete measurement operation;
- clipping-plane configuration;
- large-model capability flags.

The model tree, picking controller, menu actions, and scene adapter use this state. A model replacement clears all document-specific state before installing the next document.

## Right-side workspace

The existing model information region becomes a compact `TabPane` work surface with a preferred width of approximately 320 pixels.

### Model tab

The tab shows source metadata, an expandable object tree, and commands for hiding the selection, isolating the selection, restoring all visibility, and fitting the selection. Tree selection and viewport picking update the same selection state. Visibility changes update every active viewport through the adapter.

### Measure tab

The tab provides mutually exclusive coordinate, distance, angle, and triangle-area tools. It displays an operation hint, a list of completed measurements, individual deletion, and clear-all.

Viewport input is interpreted as a measurement point only while a measurement tool is active. Otherwise, current rotation and picking behavior remains unchanged. `Esc` cancels an incomplete operation.

Measurement semantics:

- Coordinate: one surface pick produces a world-space coordinate record.
- Distance: two surface picks produce a world-space segment and Euclidean distance.
- Angle: three surface picks use the second point as the vertex and produce two segments plus the angle.
- Triangle area: one triangle-face pick transforms its three vertices to world space and computes the cross-product area.

Measurements render as a lightweight overlay only in the primary viewport. They are not copied into multi-viewport scenes.

### Clip tab

The tab provides an enable toggle, X/Y/Z axis selector, normalized position slider, reverse toggle, and reset command. The position is mapped to the current model bounds.

JavaFX has no general hardware clipping-plane API for this viewer. The adapter therefore derives a clipped render mesh from original triangle data. It retains the original mesh unchanged, throttles updates while the slider changes, and performs the final precise rebuild after slider release. Reset or disabling clipping restores original mesh instances.

### Performance tab

The tab displays preflight and loaded statistics, active rendering mode, and disabled feature reasons. It does not provide a generic quality-settings framework.

## Large-model policy

After file selection, background preflight scanning counts OBJ `v` and `f` records and records the source file size plus object, group, and material declaration counts. The result is shown before full parse begins.

The first release uses these capability levels:

| Level | Trigger | Policy |
| --- | --- | --- |
| Normal | below both thresholds | All workspace tools available. |
| Large | at least 250,000 faces or 150 MB | Build normals lazily, disable point cloud, throttle clip preview. |
| Extreme | at least 1,000,000 faces or 500 MB | Keep tree, visibility, selection, coordinate, distance, and angle. Area and clipping require explicit user confirmation. |

Thresholds are named constants in the loading/workspace configuration, not UI literals.

## Error handling and lifecycle

Preflight and full load failures preserve the currently installed document and show an actionable status message. A cancelled request clears its pending workspace status without changing the displayed document. Replacement, clear-model, and application disposal remove overlay nodes and mappings before their source nodes are discarded.

## Multi-viewport behavior

Multi-viewport rendering continues to clone render nodes while sharing immutable mesh geometry where possible. It consumes document visibility, material, and clipping state through `SceneModelAdapter`. Dynamic measurement overlays and clipping interaction controls remain in the primary viewport to avoid multiplying high-frequency work.

## Manual verification

1. Load an OBJ containing multiple `o`, `g`, and `usemtl` declarations; verify the right-side tree and material grouping match the file declarations.
2. Select from both the tree and viewport; hide, isolate, and restore meshes; verify state matches after entering and leaving multi-viewport mode.
3. Create coordinate, distance, angle, and area measurements; verify values update from picked world points and clearing removes overlays.
4. Move each clipping axis and reverse it; verify geometry restores exactly after reset.
5. Load ordinary, large, and extreme fixture models; verify the performance tab reports the intended capabilities and restrictions.
