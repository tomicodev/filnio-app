package local.filehub.android;

import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.filament.Colors;
import com.google.android.filament.Engine;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;
import com.google.android.filament.Skybox;
import com.google.android.filament.android.UiHelper;
import com.google.android.filament.gltfio.FilamentAsset;
import com.google.android.filament.utils.Float3;
import com.google.android.filament.utils.Manipulator;
import com.google.android.filament.utils.ModelViewer;
import com.google.android.filament.utils.Utils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * FILNIO内でglTF/GLBを端末上に描画するビューア。
 *
 * ファイル一覧から受け取ったモデルを描画し、前回のモデルをオフラインでも再表示する。
 * 一度開いたモデルは端末内にキャッシュするので、オフライン（外出先）でも再表示できる。
 */
public class ModelViewerActivity extends android.app.Activity {

    static { Utils.INSTANCE.init(); }

    private static final String LAST_MODEL = "last-model.glb";
    private static final String LAST_NAME = "last-model-name.txt";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private SurfaceView surfaceView;
    private ModelViewer modelViewer;
    private Manipulator cameraManipulator;
    private Choreographer choreographer;
    private Choreographer.FrameCallback frameCallback;
    private IndirectLight indirectLight;
    private Skybox skybox;
    private boolean destroyed;

    private TextView titleText;
    private TextView statusText;
    private Button animButton;

    private int sunLight = 0;
    private boolean animating = false;
    private long animationStart = 0L;
    private String currentName = "";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(buildUi());

        choreographer = Choreographer.getInstance();
        // ModelViewer はKotlinのデフォルト引数を持つためJavaからは全引数を渡す必要がある
        cameraManipulator = new Manipulator.Builder()
                .targetPosition(0.0f, 0.0f, 0.0f)
                .orbitHomePosition(0.0f, 0.0f, 8.0f)
                .build(Manipulator.Mode.ORBIT);
        modelViewer = new ModelViewer(
                surfaceView,
                Engine.create(),
                new UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK),
                cameraManipulator);
        surfaceView.setOnTouchListener((view, event) -> {
            modelViewer.onTouchEvent(event);
            return true;
        });

        setupEnvironment();

        frameCallback = new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long frameTimeNanos) {
                choreographer.postFrameCallback(this);
                stepAnimation(frameTimeNanos);
                modelViewer.render(frameTimeNanos);
            }
        };

        handleIntent(getIntent());
    }

    /** 画面はSurfaceView＋最小限のオーバーレイ（タイトル/状態/操作ボタン）。 */
    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#101214"));
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(0, bars.top, 0, bars.bottom);
            return windowInsets;
        });

        surfaceView = new SurfaceView(this);
        root.addView(surfaceView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(16), dp(20), dp(16), dp(12));
        titleText = new TextView(this);
        titleText.setTextColor(Color.WHITE);
        titleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        titleText.setSingleLine(true);
        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#9AA0A6"));
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        top.addView(titleText);
        top.addView(statusText);
        root.addView(top, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(dp(12), dp(12), dp(12), dp(24));
        Button reset = new Button(this);
        reset.setText(getString(R.string.model_action_reset));
        reset.setOnClickListener(v -> frameModel());
        animButton = new Button(this);
        animButton.setText(getString(R.string.model_action_play));
        animButton.setOnClickListener(v -> toggleAnimation());
        animButton.setVisibility(View.GONE);
        bottom.addView(reset);
        bottom.addView(animButton);
        root.addView(bottom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        return root;
    }

    /**
     * 照明。KTX等の外部アセットを持たずに済むよう、球面調和(SH)による一様な環境光と
     * 太陽光1灯だけで構成する（オフライン前提のため同梱物を増やさない）。
     */
    private void setupEnvironment() {
        Engine engine = modelViewer.getEngine();

        float ambient = 0.9f;
        float[] sh = new float[27];
        sh[0] = ambient; sh[1] = ambient; sh[2] = ambient; // L0 = 一様な明るさ
        indirectLight = new IndirectLight.Builder()
                .irradiance(3, sh)
                .intensity(35_000.0f)
                .build(engine);
        modelViewer.getScene().setIndirectLight(indirectLight);

        skybox = new Skybox.Builder()
                .color(0.063f, 0.070f, 0.078f, 1.0f)
                .build(engine);
        modelViewer.getScene().setSkybox(skybox);

        float[] sunColor = Colors.cct(6500.0f);
        sunLight = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.SUN)
                .color(sunColor[0], sunColor[1], sunColor[2])
                .intensity(80_000.0f)
                .direction(0.4f, -1.0f, -0.6f)
                .castShadows(true)
                .build(engine, sunLight);
        modelViewer.getScene().addEntity(sunLight);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(@Nullable Intent intent) {
        Uri uri = null;
        if (intent != null) {
            if (Intent.ACTION_SEND.equals(intent.getAction())) {
                uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            } else {
                uri = intent.getData();
            }
        }
        if (uri != null) {
            String name = intent.getStringExtra("filnio.name");
            loadFromUri(uri, name);
            return;
        }
        // 引数なし（ランチャー起動）は最後に見たモデルを復元する＝オフラインでも見られる
        File cached = new File(getFilesDir(), LAST_MODEL);
        if (cached.isFile()) {
            String name = readCachedName();
            statusText.setText(getString(R.string.model_status_restored));
            loadFromFile(cached, name.isEmpty() ? cached.getName() : name);
        } else {
            titleText.setText(getString(R.string.app_name));
            statusText.setText(getString(R.string.model_status_empty));
        }
    }

    private void loadFromUri(Uri uri, @Nullable String displayName) {
        String name = displayName != null && !displayName.isEmpty() ? displayName : guessName(uri);
        titleText.setText(name);
        statusText.setText(getString(R.string.model_status_loading));
        io.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IllegalStateException("開けませんでした");
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] chunk = new byte[256 * 1024];
                int read;
                while ((read = input.read(chunk)) > 0) out.write(chunk, 0, read);
                byte[] bytes = out.toByteArray();
                main.post(() -> { if (!destroyed) loadModelBytes(bytes, name, true); });
            } catch (Exception ex) {
                main.post(() -> { if (!destroyed) fail(ex); });
            }
        });
    }

    private void loadFromFile(File file, String name) {
        titleText.setText(name);
        io.execute(() -> {
            try {
                byte[] bytes = new byte[(int) file.length()];
                try (java.io.FileInputStream input = new java.io.FileInputStream(file)) {
                    int offset = 0;
                    while (offset < bytes.length) {
                        int read = input.read(bytes, offset, bytes.length - offset);
                        if (read <= 0) break;
                        offset += read;
                    }
                }
                main.post(() -> { if (!destroyed) loadModelBytes(bytes, name, false); });
            } catch (Exception ex) {
                main.post(() -> { if (!destroyed) fail(ex); });
            }
        });
    }

    /** Filamentへの読み込みはエンジンを持つメインスレッドで行う。 */
    private void loadModelBytes(byte[] bytes, String name, boolean saveToCache) {
        try {
            if (bytes.length == 0) throw new java.io.IOException(getString(R.string.model_error_empty));
            currentName = name;
            ByteBuffer buffer = ByteBuffer.allocateDirect(bytes.length);
            buffer.put(bytes);
            buffer.rewind();
            if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".gltf")) {
                modelViewer.loadModelGltf(buffer, path -> null);
            } else {
                modelViewer.loadModelGlb(buffer);
            }
            FilamentAsset asset = modelViewer.getAsset();
            if (asset == null) throw new java.io.IOException(getString(R.string.model_error_format));
            frameModel();
            int entities = asset.getEntities().length;
            int animations = modelViewer.getAnimator() == null ? 0 : modelViewer.getAnimator().getAnimationCount();
            animButton.setVisibility(animations > 0 ? View.VISIBLE : View.GONE);
            animating = false;
            animButton.setText(getString(R.string.model_action_play));
            statusText.setText(getString(R.string.model_status_ready, entities, animations, bytes.length / (1024f * 1024f)));
            if (saveToCache) io.execute(() -> cacheModel(bytes, name));
        } catch (Exception ex) {
            fail(ex);
        }
    }

    private void frameModel() {
        modelViewer.transformToUnitCube(new Float3(0.0f, 0.0f, 0.0f));
        cameraManipulator.jumpToBookmark(cameraManipulator.getHomeBookmark());
    }

    private void toggleAnimation() {
        animating = !animating;
        animationStart = 0L;
        animButton.setText(getString(animating ? R.string.model_action_pause : R.string.model_action_play));
    }

    private void stepAnimation(long frameTimeNanos) {
        com.google.android.filament.gltfio.Animator animator = modelViewer.getAnimator();
        if (animator == null || animator.getAnimationCount() <= 0) return;
        if (!animating) return;
        if (animationStart == 0L) animationStart = frameTimeNanos;
        float seconds = (frameTimeNanos - animationStart) / 1_000_000_000.0f;
        float duration = animator.getAnimationDuration(0);
        if (duration > 0) animator.applyAnimation(0, seconds % duration);
        animator.updateBoneMatrices();
    }

    private void cacheModel(byte[] bytes, String name) {
        try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), LAST_MODEL))) {
            out.write(bytes);
        } catch (Exception ignored) {
            // キャッシュ失敗は表示に影響しない
        }
        try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), LAST_NAME))) {
            out.write(name.getBytes("UTF-8"));
        } catch (Exception ignored) {
        }
    }

    private String readCachedName() {
        File file = new File(getFilesDir(), LAST_NAME);
        if (!file.isFile()) return "";
        try (java.io.FileInputStream input = new java.io.FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int read = input.read(bytes);
            return read > 0 ? new String(bytes, 0, read, "UTF-8") : "";
        } catch (Exception ex) {
            return "";
        }
    }

    private String guessName(Uri uri) {
        String path = uri.getLastPathSegment();
        if (path == null || path.isEmpty()) return "model.glb";
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private void fail(Exception ex) {
        String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        statusText.setText(getString(R.string.model_status_error, message));
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onResume() {
        super.onResume();
        choreographer.postFrameCallback(frameCallback);
    }

    @Override
    protected void onPause() {
        super.onPause();
        choreographer.removeFrameCallback(frameCallback);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        if (choreographer != null && frameCallback != null) {
            choreographer.removeFrameCallback(frameCallback);
        }
        io.shutdownNow();
        if (modelViewer != null) {
            Engine engine = modelViewer.getEngine();
            if (sunLight != 0) {
                modelViewer.getScene().remove(sunLight);
                engine.destroyEntity(sunLight);
                EntityManager.get().destroy(sunLight);
                sunLight = 0;
            }
            if (indirectLight != null) {
                modelViewer.getScene().setIndirectLight(null);
                engine.destroyIndirectLight(indirectLight);
                indirectLight = null;
            }
            if (skybox != null) {
                modelViewer.getScene().setSkybox(null);
                engine.destroySkybox(skybox);
                skybox = null;
            }
            // ModelViewer destroys its engine when SurfaceView is detached.
            // An explicit destroy here would race with that detach callback.
            modelViewer = null;
        }
        super.onDestroy();
    }
}
