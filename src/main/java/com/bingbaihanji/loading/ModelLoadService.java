package com.bingbaihanji.loading;

import com.bingbaihanji.core.Lifecycle;
import com.bingbaihanji.workspace.ModelDocument;
import com.bingbaihanji.workspace.ModelPreflight;
import com.bingbaihanji.workspace.ModelWorkspace;
import com.bingbaihanji.workspace.SceneModelAdapter;
import javafx.concurrent.Task;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.shape.CullFace;
import javafx.scene.shape.MeshView;
import javafx.scene.transform.Rotate;
import lombok.extern.slf4j.Slf4j;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 模型加载协调器.
 * <p>
 * 每个查看器窗口持有一个实例,用于串联菜单导入和拖放导入:
 * 新导入开始时取消旧任务,并用递增版本号保证只有最后一次导入可以更新场景.
 * </p>
 */
@Slf4j
public class ModelLoadService implements Lifecycle {

    private final Group world;

    private final Group moleculeGroup;

    private final ImporterRegistry registry;

    private final Runnable beforeModelInstall;

    private final Runnable onModelLoaded;

    private final Consumer<Task<Group>> onTaskCreated;

    // 加载失败后的用户反馈回调.
    private final BiConsumer<File, Throwable> onLoadFailed;

    private final ModelWorkspace workspace = new ModelWorkspace();

    private final SceneModelAdapter sceneModelAdapter = new SceneModelAdapter();

    private final Map<Task<Group>, PendingModel> pendingModelsByTask = new ConcurrentHashMap<>();

    private final Object pendingModelLock = new Object();

    private final AtomicLong loadSequence = new AtomicLong();

    private volatile Task<Group> currentTask;

    private volatile SceneModelAdapter.AdaptedScene currentScene;

    public ModelLoadService(Group world, Group moleculeGroup,
                            ImporterRegistry registry,
                            Runnable beforeModelInstall,
                            Runnable onModelLoaded,
                            Consumer<Task<Group>> onTaskCreated) {
        this(world, moleculeGroup, registry, beforeModelInstall, onModelLoaded, onTaskCreated, null);
    }

    public ModelLoadService(Group world, Group moleculeGroup,
                            ImporterRegistry registry,
                            Runnable beforeModelInstall,
                            Runnable onModelLoaded,
                            Consumer<Task<Group>> onTaskCreated,
                            BiConsumer<File, Throwable> onLoadFailed) {
        this.world = Objects.requireNonNull(world, "world 不能为空");
        this.moleculeGroup = Objects.requireNonNull(moleculeGroup, "moleculeGroup 不能为空");
        this.registry = Objects.requireNonNull(registry, "registry 不能为空");
        this.beforeModelInstall = beforeModelInstall;
        this.onModelLoaded = onModelLoaded;
        this.onTaskCreated = onTaskCreated;
        this.onLoadFailed = onLoadFailed;
    }

    private static String getExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 && dot < fileName.length() - 1
                ? fileName.substring(dot + 1).toLowerCase()
                : "";
    }

    /**
     * ��ȡ��ǰ���ڰ�װ��ģ�͹�����.
     *
     * @return ���ڼ��سɹ���ʱ���µ�ģ�͹�����
     */
    public ModelWorkspace getWorkspace() {
        return workspace;
    }

    /**
     * ��ȡ���һ���ɹ���װ��ģ�͵�����ڵ�ӳ��.
     *
     * @return ������������ʱ���ؽڵ�ӳ��
     */
    public Optional<SceneModelAdapter.AdaptedScene> getCurrentScene() {
        return Optional.ofNullable(currentScene);
    }

    /**
     * 清除当前场景映射,避免清空模型后保留旧节点引用.
     */
    public void clearCurrentScene() {
        currentScene = null;
    }

    /**
     * 兼容旧调用点的一次性加载入口.新代码优先使用每个窗口独立的实例方法.
     */
    public static Task<Group> loadModelFile(File file, Group world, Group moleculeGroup,
                                            Runnable onLoaded, Consumer<Task<Group>> onTaskCreated,
                                            ImporterRegistry registry) {
        ModelLoadService service = new ModelLoadService(
                world, moleculeGroup, registry, null, onLoaded, onTaskCreated);
        return service.load(file);
    }

    /**
     * 启动一次模型加载.
     *
     * @param file 模型文件
     * @return 后台加载任务
     */
    public Task<Group> load(File file) {
        Objects.requireNonNull(file, "file 不能为空");

        Task<Group> previous = currentTask;
        if (previous != null && previous.isRunning()) {
            previous.cancel();
        }

        long loadId = loadSequence.incrementAndGet();
        Task<Group> loadTask = createLoadTask(file);
        currentTask = loadTask;

        loadTask.setOnSucceeded(event -> {
            PendingModel pendingModel = pendingModelsByTask.remove(loadTask);
            if (!isCurrent(loadId, loadTask)) {
                log.debug("忽略过期模型加载结果: {}", file);
                return;
            }

            Group model = loadTask.getValue();
            if (model == null) {
                currentTask = null;
                return;
            }

            try {
                installModel(model);
                if (pendingModel != null) {
                    workspace.install(pendingModel.document());
                    currentScene = pendingModel.scene();
                }
                currentTask = null;
            } catch (RuntimeException ex) {
                if (isCurrent(loadId, loadTask)) {
                    currentTask = null;
                }
                log.error("Model installation failed: {}", file, ex);
                return;
            }

            try {
                if (onModelLoaded != null) {
                    onModelLoaded.run();
                }
            } catch (RuntimeException ex) {
                log.error("Model loaded callback failed: {}", file, ex);
            }
        });

        loadTask.setOnFailed(event -> {
            pendingModelsByTask.remove(loadTask);
            if (!isCurrent(loadId, loadTask)) {
                return;
            }
            currentTask = null;
            Throwable ex = loadTask.getException();
            if (loadTask.isCancelled()) {
                log.info("模型加载已被用户取消: {}", file);
            } else {
                log.error("加载模型失败: {}", file, ex);
                if (onLoadFailed != null) {
                    onLoadFailed.accept(file, ex);
                }
            }
        });

        loadTask.setOnCancelled(event -> {
            pendingModelsByTask.remove(loadTask);
            if (isCurrent(loadId, loadTask)) {
                currentTask = null;
                log.info("模型加载已取消: {}", file);
            }
        });

        if (onTaskCreated != null) {
            onTaskCreated.accept(loadTask);
        }

        Thread thread = new Thread(loadTask, "Load Model Thread");
        thread.setDaemon(true);
        thread.start();
        return loadTask;
    }

    private Task<Group> createLoadTask(File file) {
        return new Task<>() {

            @Override
            protected Group call() throws Exception {
                String ext = getExtension(file.getName());
                Importer importer = registry.getImporter(ext);
                if (importer == null) {
                    throw new IllegalArgumentException("不支持的文件格式: " + ext);
                }

                if (ObjImporter.SUPPORTED_EXT.equalsIgnoreCase(ext) && importer instanceof ObjImporter objImporter) {
                    updateProgress(-1, 1.0);
                    updateMessage("Scanning OBJ file...");
                    ModelPreflight preflight = scanObjPreflight(file, this);
                    checkCancelled(this);

                    ModelDocument document = objImporter.loadDocument(file.toURI().toURL(), preflight,
                            (progress, status) -> {
                                updateProgress(progress, 1.0);
                                updateMessage(status);
                            });
                    SceneModelAdapter.AdaptedScene scene = adaptCurrentDocument(this, document);
                    return scene.getRoot();
                }

                Model3D loaded = importer.load(file.toURI().toURL(), (progress, status) -> {
                    updateProgress(progress, 1.0);
                    updateMessage(status);
                });

                Group model = new Group();
                model.getTransforms().add(new Rotate(-180, Rotate.Z_AXIS));

                for (Node node : loaded.getMeshViews()) {
                    if (node instanceof MeshView mesh) {
                        mesh.setCullFace(CullFace.NONE);
                    }
                    model.getChildren().add(node);
                }
                return model;
            }
        };
    }

    // Scans source declarations before parsing so capability decisions use the original OBJ structure.
    private static ModelPreflight scanObjPreflight(File file, Task<?> task) throws IOException, InterruptedException {
        long fileSizeBytes = Files.size(file.toPath());
        int vertices = 0;
        int faces = 0;
        int objects = 0;
        int groups = 0;
        int materials = 0;

        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (task.isCancelled() || Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("OBJ preflight scan was cancelled");
                }

                String declaration = line.trim();
                if (declaration.startsWith("v ")) {
                    vertices++;
                } else if (declaration.startsWith("f ")) {
                    faces++;
                } else if (declaration.startsWith("o ")) {
                    objects++;
                } else if (declaration.equals("g") || declaration.startsWith("g ")) {
                    groups++;
                } else if (declaration.startsWith("usemtl ")) {
                    materials++;
                }
            }
        }
        return new ModelPreflight(fileSizeBytes, vertices, faces, objects, groups, materials,
                ModelPreflight.determineCapability(fileSizeBytes, faces));
    }

    // Stops a cancelled task before parsing or adapting results that must be ignored.
    private static void checkCancelled(Task<?> task) throws InterruptedException {
        if (task.isCancelled() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Model load was cancelled");
        }
    }

    // Adapts and retains a result only while its task is the active, uncancelled load.
    private SceneModelAdapter.AdaptedScene adaptCurrentDocument(Task<Group> task, ModelDocument document)
            throws InterruptedException {
        synchronized (pendingModelLock) {
            checkCurrentTask(task);
            SceneModelAdapter.AdaptedScene scene = sceneModelAdapter.adapt(document);
            checkCurrentTask(task);
            PendingModel pendingModel = new PendingModel(document, scene);
            pendingModelsByTask.put(task, pendingModel);
            if (currentTask != task || task.isCancelled()) {
                pendingModelsByTask.remove(task, pendingModel);
                throw new InterruptedException("Model load was cancelled");
            }
            return scene;
        }
    }

    // Confirms the task can still publish a model result.
    private void checkCurrentTask(Task<Group> task) throws InterruptedException {
        if (currentTask != task || task.isCancelled() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Model load was cancelled");
        }
    }

    private record PendingModel(ModelDocument document, SceneModelAdapter.AdaptedScene scene) {
    }

    private void installModel(Group model) {
        if (beforeModelInstall != null) {
            beforeModelInstall.run();
        }

        moleculeGroup.getChildren().clear();
        moleculeGroup.getChildren().add(model);

        var bounds = model.getBoundsInParent();
        double centerX = (bounds.getMinX() + bounds.getMaxX()) / 2;
        double centerY = (bounds.getMinY() + bounds.getMaxY()) / 2;
        double centerZ = (bounds.getMinZ() + bounds.getMaxZ()) / 2;
        moleculeGroup.setTranslateX(-centerX);
        moleculeGroup.setTranslateY(-centerY);
        moleculeGroup.setTranslateZ(-centerZ);

        if (!world.getChildren().contains(moleculeGroup)) {
            world.getChildren().add(moleculeGroup);
        }
    }

    private boolean isCurrent(long loadId, Task<Group> task) {
        return loadSequence.get() == loadId && currentTask == task;
    }

    @Override
    public void dispose() {
        cancelCurrentLoad();
    }

    /**
     * 取消当前加载任务,并阻止其后续结果落到场景中.
     */
    public void cancelCurrentLoad() {
        Task<Group> task = currentTask;
        if (task != null && task.isRunning()) {
            task.cancel();
        }
        currentTask = null;
    }
}
