package com.bingbaihanji.clip;

import com.bingbaihanji.workspace.ModelCapability;
import com.bingbaihanji.workspace.ModelWorkspace;
import com.bingbaihanji.workspace.SceneModelAdapter;
import javafx.animation.PauseTransition;
import javafx.util.Duration;

import java.util.Objects;

/** Coordinates clip state, bounded plane coordinates, and primary-scene updates. */
public final class ClipController {

    private static final Duration LARGE_PREVIEW_DELAY = Duration.millis(120);

    private final ClipMeshBuilder meshBuilder;

    private final PauseTransition previewTimer = new PauseTransition();

    private ModelWorkspace workspace;

    private SceneModelAdapter.AdaptedScene scene;

    private ClipPlaneState state = ClipPlaneState.reset();

    private boolean extremeConfirmed;

    private Runnable onPreviewChanged;

    private Runnable onApplied;

    public ClipController() {
        this(new ClipMeshBuilder());
    }

    public ClipController(ClipMeshBuilder meshBuilder) {
        this.meshBuilder = Objects.requireNonNull(meshBuilder, "Mesh builder cannot be null");
        previewTimer.setOnFinished(event -> applyState(false));
    }

    public ClipController(ModelWorkspace workspace, SceneModelAdapter.AdaptedScene scene) {
        this();
        install(workspace, scene);
    }

    public ClipController(ModelWorkspace workspace, SceneModelAdapter.AdaptedScene scene,
                          ClipMeshBuilder meshBuilder) {
        this(meshBuilder);
        install(workspace, scene);
    }

    public void install(ModelWorkspace workspace, SceneModelAdapter.AdaptedScene scene) {
        this.workspace = Objects.requireNonNull(workspace, "Workspace cannot be null");
        this.scene = Objects.requireNonNull(scene, "Scene cannot be null");
        this.state = ClipPlaneState.reset();
        this.extremeConfirmed = false;
        previewTimer.stop();
        scene.clearClipCache();
        scene.applyClip(state, meshBuilder);
    }

    public void clear() {
        previewTimer.stop();
        if (scene != null) {
            scene.applyClip(ClipPlaneState.reset(), meshBuilder);
            scene.clearClipCache();
        }
        workspace = null;
        scene = null;
        state = ClipPlaneState.reset();
        extremeConfirmed = false;
    }

    public ClipPlaneState getState() {
        return state;
    }

    public void setOnPreviewChanged(Runnable callback) {
        onPreviewChanged = callback;
    }

    public void setOnApplied(Runnable callback) {
        onApplied = callback;
    }

    public boolean isExtremeModel() {
        return workspace != null && workspace.getDocument()
                .map(document -> document.getPreflight().capability() == ModelCapability.EXTREME)
                .orElse(false);
    }

    public boolean isControlsAllowed() {
        return !isExtremeModel() || extremeConfirmed;
    }

    public void setExtremeConfirmed(boolean confirmed) {
        extremeConfirmed = confirmed;
        if (!confirmed && isExtremeModel()) {
            state = new ClipPlaneState(false, state.axis(), state.normalizedPosition(), state.reversed());
        }
        // 取消确认时也必须应用一次关闭状态，否则画面会停留在旧剖切网格上。
        applyState(true);
    }

    public void setEnabled(boolean enabled) {
        state = new ClipPlaneState(enabled, state.axis(), state.normalizedPosition(), state.reversed());
        applyState(true);
    }

    public void setAxis(ClipAxis axis) {
        state = new ClipPlaneState(state.enabled(), axis, state.normalizedPosition(), state.reversed());
        applyState(true);
    }

    public void setPositionPreview(double normalizedPosition) {
        state = new ClipPlaneState(state.enabled(), state.axis(), normalizedPosition, state.reversed());
        previewTimer.stop();
        if (scene == null || !isControlsAllowed()) {
            return;
        }
        Duration delay = isLargeModel() ? LARGE_PREVIEW_DELAY : Duration.millis(35);
        previewTimer.setDuration(delay);
        previewTimer.playFromStart();
        if (onPreviewChanged != null) {
            onPreviewChanged.run();
        }
    }

    public void applyPositionNow() {
        previewTimer.stop();
        applyState(true);
    }

    public void setReversed(boolean reversed) {
        state = new ClipPlaneState(state.enabled(), state.axis(), state.normalizedPosition(), reversed);
        applyState(true);
    }

    public void reset() {
        previewTimer.stop();
        state = ClipPlaneState.reset();
        applyState(true);
    }

    private void applyState(boolean finalApply) {
        if (scene == null) {
            return;
        }
        // 关闭/重置状态始终恢复原网格；只有“启用且未确认”时才拒绝。
        if (state.enabled() && !isControlsAllowed()) {
            return;
        }
        scene.applyClip(state, meshBuilder);
        if (onPreviewChanged != null) {
            onPreviewChanged.run();
        }
        if (finalApply && onApplied != null) {
            onApplied.run();
        }
    }

    private boolean isLargeModel() {
        return workspace != null && workspace.getDocument()
                .map(document -> document.getPreflight().capability() == ModelCapability.LARGE)
                .orElse(false);
    }
}
