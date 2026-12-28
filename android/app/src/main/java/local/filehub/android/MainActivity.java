package local.filehub.android;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.graphics.Typeface;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.LruCache;
import android.util.TypedValue;
import android.media.MediaMetadata;
import android.media.MediaDataSource;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.LinkProperties;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.content.ContentUris;
import android.provider.MediaStore.Images;
import android.provider.OpenableColumns;
import android.provider.MediaStore.Video;
import android.provider.Settings;
import android.text.InputType;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.exifinterface.media.ExifInterface;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.io.BufferedReader;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.DigestInputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Enumeration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.zip.ZipFile;

import org.json.JSONArray;
import org.json.JSONObject;

// UI text is built programmatically and routed through t(), which follows the
// current device language without Android XML string resources.
@SuppressLint("SetTextI18n")
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class MainActivity extends Activity {
    private static final String TAG = "FILNIO";
    private static final String PREFS = "filehub";
    private static final String SECURE_CONNECTION_PREFS = "filehub_secure_connections";
    private static final String AUDIO_CHANNEL_ID = "filehub_media_playback_v2";
    private static final int AUDIO_NOTIFICATION_ID = 4107;
    private static final long PLAYBACK_WAKE_LOCK_TIMEOUT_MS = 6L * 60L * 60L * 1000L;
    private static final String PREF_FAVORITES = "favorites";
    private static final String PREF_RECENTS = "recents";
    private static final String PREF_RECENTS_CLEARED_AT = "recents_cleared_at";
    private static final String PREF_RECENT_EXCLUDES = "recent_excludes";
    private static final String PREF_CONNECTIONS = "connections";
    private static final String PREF_AUDIO_SNAP_NAME = "audio_snap_name";
    private static final String PREF_AUDIO_SNAP_PATH = "audio_snap_path";
    private static final String PREF_AUDIO_SNAP_URI = "audio_snap_uri";
    private static final String PREF_AUDIO_SNAP_META = "audio_snap_meta";
    private static final String PREF_AUDIO_SNAP_KEY = "audio_snap_key";
    private static final String PREF_SORT_MODE = "sort_mode";
    private static final String PREF_SORT_ASC = "sort_asc";
    private static final String PREF_VIEW_MODE = "view_mode";
    private static final String PREF_SHOW_HIDDEN = "show_hidden";
    private static final String PREF_TYPE_FILTER = "type_filter";
    private static final String PREF_CLIPBOARD_ITEMS = "clipboard_items";
    private static final String PREF_CLIPBOARD_MOVE = "clipboard_move";
    private static final String PREF_CLIPBOARD_REMOTE = "clipboard_remote";
    private static final String PREF_LAST_LOCATION = "last_location";
    private static final String PREF_LAST_LABEL = "last_label";
    private static final String PREF_LAST_SFTP = "last_sftp";
    private static final String PREF_DEFAULT_SERVERS_SEEDED = "default_servers_seeded_v3";
    private static final String PREF_LAST_LIFEOS_SYNC = "last_lifeos_sync";
    private static final String PREF_LAST_DOCUMENT_ROOT = "last_document_root";
    private static final String PREF_DOCUMENT_ROOT = "document_root";
    private static final String PREF_DOCUMENT_ROOTS = "document_roots";
    private static final int REQ_OPEN_DOCUMENT_TREE = 7201;
    private static final int REQ_SAVE_REMOTE_DOCUMENT = 7202;
    private static final int REQ_OPEN_CLOUD_FILE = 7203;
    private static final int REQ_RENEW_DOCUMENT_PERMISSION = 7204;
    private static final String PREF_MEDIA_POS_PREFIX = "media_pos:";
    private static final String PREF_IMAGE_RTL = "image_viewer_rtl";
    private static final String PREF_PDF_RTL = "pdf_viewer_rtl";
    private static final String PREF_EPUB_TEXT_SIZE = "epub_text_size";
    private static final String PREF_EPUB_READER_THEME = "epub_reader_theme";
    private static final String PREF_IMAGE_AUTO_NEXT_FOLDER = "image_viewer_auto_next_folder";
    private static final String PREF_IMAGE_SLIDESHOW_SECS = "image_viewer_slideshow_secs";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService remoteWorker = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbnailWorker = new java.util.concurrent.ThreadPoolExecutor(4, 4, 0L,
        java.util.concurrent.TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(64));
    private final ExecutorService readerWorker = new java.util.concurrent.ThreadPoolExecutor(2, 2, 0L,
        java.util.concurrent.TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(8));
    private final ExecutorService readerPrefetchWorker = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0L,
        java.util.concurrent.TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(8));
    private final ExecutorService coverWorker = new java.util.concurrent.ThreadPoolExecutor(2, 2, 0L,
        java.util.concurrent.TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(16));
    private final ExecutorService browseWorker = new java.util.concurrent.ThreadPoolExecutor(3, 3, 0L,
        java.util.concurrent.TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(32));
    private ReadScope browserReads = new ReadScope();
    private ReadScope thumbnailReads = new ReadScope();
    private ReadScope previewReads = new ReadScope();
    private ReadScope secondaryReads = new ReadScope();
    private final java.util.Map<ImageView, ReadScope> thumbnailTargets = new java.util.WeakHashMap<>();
    private final Set<ImageView> observedThumbnailTargets = Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private ImagePagerSession activeImageSession;
    private RecyclerView activeImagePager;
    private PdfViewerSession activePdfSession;
    private RecyclerView activePdfPager;
    private final ExecutorService playbackWorker = Executors.newSingleThreadExecutor();
    private final Semaphore remoteThumbnailSlot = new Semaphore(1);
    private final Semaphore remoteVideoPreviewSlot = new Semaphore(2);
    private final ArrayBlockingQueue<RemoteClient> remoteThumbnailClients = new ArrayBlockingQueue<>(2);
    private volatile long remoteConnectionGeneration;
    private final Handler main = new Handler(Looper.getMainLooper());
    private RemoteClient sftp = new SmbClient();
    private RemoteClient streamRemoteClient;
    private RemoteStreamServer remoteStreamServer;
    private String activeRemoteProtocol = "smb";
    private volatile String activeSmbShare = "";
    private String activeRemoteHostSpec = "";
    private String activeRemoteHost = "";
    private int activeRemotePort = 445;
    private String activeRemoteUser = "";
    private String activeRemotePassword = "";
    private String activeRemotePrivateKey = "";

    private LinearLayout root;
    private LinearLayout sidebar;
    private LinearLayout listArea;
    private RecyclerView list;
    private RecyclerView secondaryList;
    private FileListAdapter primaryAdapter;
    private FileListAdapter secondaryAdapter;
    private View secondaryPane;
    private TextView secondaryPaneTitle;
    private View headerRow;
    private TextView headerName;
    private TextView headerSize;
    private TextView headerModified;
    private TextView title;
    private TextView subtitle;
    private TextView bottomStatus;
    private Button bottomViewChip;
    private Button bottomSortChip;
    private LinearLayout bottomBar;
    private LinearLayout miniPlayerBar;
    private TextView miniPlayerTitle;
    private TextView miniPlayerMeta;
    private ImageButton miniPlayerPlay;
    private ImageButton miniPlayerClose;
    private boolean enteringSelection;
    private Button selectChip;
    private Button headerSelectAll;
    private TextView traySummary;
    private Bitmap trayThumbnail;
    private String traySource = "";
    private String trayConnection = "";
    private String trayError = "";
    private LinearLayout selectionActions;
    private LinearLayout clipboardActions;
    private Button clipboardPasteButton;
    private Button clipboardChooseButton;
    private Button clipboardClearButton;
    private EditText pathInput;
    private LinearLayout pathBar;
    private HorizontalScrollView pathChipScroller;
    private LinearLayout pathChipRow;
    private Button disconnectButton;
    private Button dualButton;
    private ImageButton upButton;
    private ImageButton homeButton;
    private ImageButton refreshButton;
    private ImageButton viewButton;
    private ImageButton moreButton;

    private boolean remote = false;
    private String currentPath = "";
    private String parentPath = "";
    private String remoteLabel = "";
    private String sortMode = "name";
    private boolean sortAscending = true;
    private boolean thumbnailMode = false;
    private boolean gridMode = false;
    private boolean bookshelfMode = false;
    private int globalViewMode = 1;
    private final Set<String> shelfNavigationFolders = new LinkedHashSet<>();
    private BookProgressStore shelfProgress;
    private final Map<String,String> shelfParents = new HashMap<>();
    private BookshelfAdapter bookshelfAdapter;
    private String shelfFilter = "all";
    private Player.Listener audioUiObserver;
    private com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController> audioControllerFuture;
    private boolean showHidden = false;
    private String filterQuery = "";
    private EditText inlineSearch;
    private Button inlineClear;
    private Button inlineType;
    private Button inlineDeep;
    private LinearLayout toolbarSearchBox;
    private LinearLayout toolbarTitleBox;
    private LinearLayout searchOptions;
    private boolean syncingSearch;
    private String filterLocation = "";
    private String typeFilter = "all";
    private boolean clipboardMove = false;
    private boolean clipboardRemote = false;
    private String leftPanePath = "";
    private String rightPanePath = "";
    private boolean rightPaneActive = false;
    private boolean dualMode = false;
    private String secondaryPath = "";
    private String loadedSecondaryPath = "";
    private boolean resultView = false;
    private boolean browseHome = false;
    private volatile long documentLoadToken = 0L;
    private Uri documentPermissionFolder;
    private String documentPermissionLabel = "";
    private Uri pendingDocumentPermissionFolder;
    private String pendingDocumentPermissionLabel = "";
    private String resultBasePath = "";
    private String resultBaseLabel = "";
    private final List<FileItem> lastEntries = new ArrayList<>();
    private final List<FileItem> secondaryEntries = new ArrayList<>();
    private final List<FileItem> clipboardItems = new ArrayList<>();
    private final List<FileItem> activeAudioQueue = new ArrayList<>();
    private final List<String> transferLog = new ArrayList<>();
    private final List<NavEntry> backHistory = new ArrayList<>();
    private final List<NavEntry> forwardHistory = new ArrayList<>();
    private final Set<String> selectedPaths = new HashSet<>();
    private final LruCache<String, Bitmap> thumbnailCache = new LruCache<String, Bitmap>((int) Math.min(Runtime.getRuntime().maxMemory() / 8, 64L * 1024L * 1024L)) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };
    private final java.util.Map<String, StreamItem> remoteStreamItems = new ConcurrentHashMap<>();
    private final java.util.Map<String, List<FileItem>> remoteDirectoryMemoryCache = new ConcurrentHashMap<>();
    private final Object remoteConnectionLock = new Object();
    private final Object browserRemoteOperationLock = new Object();
    private final Object browserRemoteClientLock = new Object();
    private final Object streamRemoteClientLock = new Object();
    private final Object remoteStreamServerLock = new Object();
    private final java.util.Map<String, Long> thumbnailSkipTimes = new ConcurrentHashMap<>();
    private final Set<String> thumbnailSkips = Collections.synchronizedSet(new HashSet<>());
    private volatile long remoteThumbnailPausedUntil;
    private final Set<String> thumbnailLoading = Collections.synchronizedSet(new HashSet<>());
    private boolean thumbnailRefreshQueued = false;
    private PowerManager.WakeLock playbackWakeLock;
    private WifiManager.WifiLock playbackWifiLock;
    private int playbackLockHolders = 0;
    private ExoPlayer activeAudioPlayer;
    private Dialog activeAudioDialog;
    private FileItem activeAudioItem;
    private Uri activeAudioUri;
    private String activeAudioPositionKey = "";
    private String activeAudioMetadata = "";
    private boolean activeAudioDetached = false;
    private boolean activeAudioStopping = false;
    private boolean playbackServiceStarted = false;
    private boolean promptedPlaybackNotificationSettings = false;
    private Player.Listener activeAudioListener;
    private ExoPlayer activeVideoPlayer;
    private Player.Listener activeVideoListener;
    private Dialog activeVideoDialog;
    private FileItem activeVideoItem;
    private String activeVideoPositionKey = "";
    private boolean activeVideoStopping = false;
    private boolean networkReceiverRegistered = false;
    private boolean remotePlaybackNetworkLossPending = false;
    private long remotePlaybackOpenToken;
    private String lastRemoteNetworkKey = "";
    private long remoteNetworkChangeToken;
    private long lastStoppedAt;
    private final BroadcastReceiver playbackNetworkReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            handleRemoteNetworkBroadcast();
            if (!hasActiveRemotePlayback()) return;
            if (isNetworkConnected()) {
                remotePlaybackNetworkLossPending = false;
                return;
            }
            if (remotePlaybackNetworkLossPending) return;
            remotePlaybackNetworkLossPending = true;
            main.postDelayed(() -> {
                remotePlaybackNetworkLossPending = false;
                if (!hasActiveRemotePlayback() || isNetworkConnected()) return;
                FileItem item = activeAudioItem != null ? activeAudioItem : activeVideoItem;
                handleRemoteStreamFailure(item, new IOException("Network unavailable during remote playback"));
            }, 2500);
        }
    };
    private boolean playbackCommandReceiverRegistered = false;
    private final BroadcastReceiver playbackCommandReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && PlaybackKeepAliveService.ACTION_STOP_PLAYBACK.equals(intent.getAction())) {
                stopAllPlayback();
            }
        }
    };
    private boolean navigatingHistory = false;
    private final LruCache<String, Bitmap> viewerBitmapCache = new LruCache<String, Bitmap>((int) Math.min(Runtime.getRuntime().maxMemory() / 4, 128L * 1024L * 1024L)) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private final Set<String> viewerPageLoading = Collections.synchronizedSet(new HashSet<>());
    private int audioRepeatMode = 0;
    private int audioSpeedIndex = 1;
    private final float[] audioSpeeds = new float[] {0.5f, 1.0f, 1.25f, 1.5f, 2.0f};
    private int videoRepeatMode = 0;
    private int videoSpeedIndex = 1;
    private final float[] videoSpeeds = new float[] {0.5f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f};
    private SharedPreferences secureConnectionPrefs;
    private final Object cacheTrimLock = new Object();
    private boolean cacheTrimQueued = false;
    private FileItem pendingRemoteSaveAsItem;
    private boolean lastAllFilesAccess;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Android 16 no longer delivers legacy Back key callbacks for target SDK 36.
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::onBackPressed);
        }
        if (savedInstanceState != null) {
            String pending = savedInstanceState.getString("renewDocumentFolder", "");
            if (!pending.isEmpty()) pendingDocumentPermissionFolder = Uri.parse(pending);
            pendingDocumentPermissionLabel = savedInstanceState.getString("renewDocumentLabel", "");
        }
        lastAllFilesAccess = hasSharedFileAccess();
        Ui.applySystemBars(this);
        createAudioNotificationChannel();
        loadSettings();
        migrateLegacyConnectionsToEncryptedPrefs();
        queueCacheTrim();
        seedDefaultConnections();
        normalizeSavedConnections();
        loadFileClipboard();
        if (Build.VERSION.SDK_INT >= 30 || !prefs().getBoolean("legacyStorageRequested", false)) {
            if (Build.VERSION.SDK_INT < 30) prefs().edit().putBoolean("legacyStorageRequested", true).apply();
            requestMediaPermissions();
        }
        buildUi();
        registerPlaybackNetworkReceiver();
        lastRemoteNetworkKey = currentRemoteNetworkKey();
        registerPlaybackCommandReceiver();
        // サービスで鳴り続けている音声があればUIを繋ぎ直す（再生し直さない）
        restoreAudioUiFromService();
        if (!handleInboundIntent(getIntent())) openInitialLocation();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleInboundIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Ui.applySystemBars(this);
        restoreAudioUiFromService();
        if (thumbnailReads.isCancelled()) thumbnailReads = new ReadScope();
        if (activeImageSession != null && activeImageSession.reads.isCancelled()) {
            activeImageSession.reads = new ReadScope();
            activeImageSession.nextFolderSearching = false;
            resumeImagePipeline();
            if (activeImagePager != null && activeImagePager.getAdapter() != null)
                activeImagePager.getAdapter().notifyDataSetChanged();
        }
        if (activePdfSession != null && activePdfSession.reads.isCancelled()) {
            activePdfSession.reads = new ReadScope();
            int page = ((LinearLayoutManager)activePdfPager.getLayoutManager()).findFirstVisibleItemPosition();
            pdfPipeline(activePdfSession).moveTo(Math.max(0, page));
            activePdfPager.getAdapter().notifyDataSetChanged();
        }
        if (bookshelfMode && activeImageSession == null && activePdfSession == null
                && list != null && list.getAdapter() instanceof BookshelfAdapter) list.getAdapter().notifyDataSetChanged();
        if (remote && !lastRemoteNetworkKey.equals(currentRemoteNetworkKey())) {
            handleRemoteNetworkBroadcast();
        } else if (remote && lastStoppedAt > 0L
            && android.os.SystemClock.elapsedRealtime() - lastStoppedAt > 1_000L) {
            if (isNetworkConnected()) refreshCurrentLocation();
            else subtitle.setText(japaneseUi() ? "オフライン・再接続待ち" : "Offline · waiting for network");
        }
        if (browseHome && title != null && "filehub://start".equals(currentPath)) {
            showStartPage();
        }
        boolean allFilesAccess = hasSharedFileAccess();
        if (allFilesAccess != lastAllFilesAccess) {
            lastAllFilesAccess = allFilesAccess;
            if (!browseHome && !remote && currentPath != null && !currentPath.isEmpty()) {
                refreshCurrentLocation();
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (pendingDocumentPermissionFolder != null) {
            state.putString("renewDocumentFolder", pendingDocumentPermissionFolder.toString());
            state.putString("renewDocumentLabel", pendingDocumentPermissionLabel);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_RENEW_DOCUMENT_PERMISSION) {
            finishDocumentPermissionRenewal(resultCode, data);
            return;
        }
        if (requestCode == REQ_OPEN_DOCUMENT_TREE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri treeUri = data.getData();
            int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if ((flags & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) flags |= Intent.FLAG_GRANT_READ_URI_PERMISSION;
            try {
                getContentResolver().takePersistableUriPermission(treeUri, flags);
            } catch (Exception ignored) {
            }
            Uri root = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri));
            String label = documentFolderLabel(root, t("Google Drive") + " " + (documentRoots().size() + 1));
            saveDocumentRoot(label, root.toString());
            openDocumentFolder(root, label);
        } else if (requestCode == REQ_OPEN_CLOUD_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if ((data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0) flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            try { getContentResolver().takePersistableUriPermission(uri, flags); } catch (SecurityException ignored) { }
            worker.execute(() -> {
                String name = displayName(uri);
                long size = 0, modified = 0;
                try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                        int modifiedColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                        if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn);
                        if (modifiedColumn >= 0 && !cursor.isNull(modifiedColumn)) modified = cursor.getLong(modifiedColumn);
                    }
                } catch (Exception ignored) { }
                FileItem item = new FileItem(name, uri.toString(), false, size, modified);
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) openDocumentFile(item); });
            });
        } else if (requestCode == REQ_SAVE_REMOTE_DOCUMENT) {
            FileItem item = pendingRemoteSaveAsItem;
            pendingRemoteSaveAsItem = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && item != null) {
                downloadRemoteToDocument(item, data.getData());
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (activeVideoDialog != null && activeVideoDialog.isShowing()) {
            applyViewerWindow(activeVideoDialog, Ui.dark(this) ? Color.rgb(24, 28, 30) : Color.rgb(72, 82, 76));
        }
    }

    @Override
    protected void onDestroy() {
        stopActiveVideo();
        // 音声は止めない。プレーヤーは PlaybackService が持っており、Activityが壊れても
        // 再生を続けるのが音楽アプリとして正しい挙動（従来はここで停止していたため、
        // ダークモード自動切替やタスクスワイプで音楽が切れ、開くと再開して見えていた）。
        detachAudioUiFromService();
        forceReleasePlaybackLocks();
        ReadScope.closeLater(this::closeStreamRemoteClient);
        browserReads.cancel();
        thumbnailReads.cancel();
        previewReads.cancel();
        if (activeImageSession != null) activeImageSession.reads.cancel();
        browseWorker.shutdownNow();
        unregisterPlaybackNetworkReceiver();
        unregisterPlaybackCommandReceiver();
        closeRemoteStreamServer();
        RemoteClient destroyedBrowser = sftp;
        sftp = null;
        if (destroyedBrowser != null) ReadScope.closeLater(destroyedBrowser::abort);
        closeThumbnailRemoteClients();
        thumbnailWorker.shutdownNow();
        readerWorker.shutdownNow();
        readerPrefetchWorker.shutdownNow();
        coverWorker.shutdownNow();
        playbackWorker.shutdownNow();
        remoteWorker.shutdownNow();
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onStop() {
        PlaybackEngine.save();
        lastStoppedAt = android.os.SystemClock.elapsedRealtime();
        browserReads.cancel();
        thumbnailReads.cancel();
        previewReads.cancel();
        if (activeImageSession != null) activeImageSession.reads.cancel();
        if (activePdfSession != null) activePdfSession.reads.cancel();
        pauseActiveVideoForBackground();
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (goBack()) return;
        super.onBackPressed();
    }

    private boolean goBack() {
        if (enteringSelection || !selectedPaths.isEmpty()) {
            clearSelection();
            return true;
        }
        if (activeAudioDialog != null && activeAudioDialog.isShowing()) {
            detachAudioPlayerDialog();
            return true;
        }
        if (!backHistory.isEmpty()) {
            navigateHistory(-1);
            return true;
        }
        if (resultView && resultBasePath != null && !resultBasePath.isEmpty()) {
            openLocal(resultBasePath, resultBaseLabel == null || resultBaseLabel.isEmpty() ? new File(resultBasePath).getName() : resultBaseLabel);
            return true;
        }
        if (currentPath != null && !currentPath.isEmpty() && !"filehub://start".equals(currentPath)) {
            goHome();
            return true;
        }
        return false;
    }

    private void goHome() {
        resetFileSelection();
        shelfNavigationFolders.clear();
        backHistory.clear();
        forwardHistory.clear();
        showStartPage();
    }

    private void goUpOneFolder() {
        resetFileSelection();
        if (currentPath == null || currentPath.isEmpty() || "filehub://start".equals(currentPath)) {
            goHome();
            return;
        }
        if (currentPath.startsWith("media://") || currentPath.startsWith("sftp://")) {
            goHome();
            return;
        }
        if (currentPath.startsWith("content://")) {
            Uri parent = documentParentUri(Uri.parse(currentPath));
            if (parent != null) openDocumentFolder(parent, documentFolderLabel(parent, t("Google Drive")));
            else if (!backHistory.isEmpty()) navigateHistory(-1);
            else openCloudFolder();
            return;
        }
        if (remote && "/".equals(currentPath)) {
            showRemoteLocations();
            return;
        }
        String parent = remote ? remoteParent(currentPath) : parentPath;
        if (remote && "smb".equals(normalizeRemoteProtocol(activeRemoteProtocol)) && "/".equals(parent)) {
            showRemoteLocations();
            return;
        }
        if (!remote && shouldReturnHomeForLocal(parent)) {
            goHome();
            return;
        }
        if (parent != null && !parent.isEmpty() && !parent.equals(currentPath)) {
            openPath(parent, remote ? remoteTitle(parent) : localTitle(new File(parent), ""));
        } else {
            goHome();
        }
    }

    private boolean handleInboundIntent(Intent intent) {
        if (intent == null) return false;
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action)) return handleSendIntent(intent);
        if (!Intent.ACTION_VIEW.equals(action) || intent.getData() == null) return false;
        Uri uri = intent.getData();
        if ("filnio".equalsIgnoreCase(uri.getScheme()) || "filehub".equalsIgnoreCase(uri.getScheme())) return handleFILNIOUri(uri);
        if ("file".equalsIgnoreCase(uri.getScheme()) && uri.getPath() != null) {
            File file = sharedStorageTarget(uri.getPath());
            if (file == null) return showInvalidSharedFile();
            if (file.isDirectory() || looksLikeFolderIntentPath(uri.getPath())) {
                openLocal(file.getAbsolutePath(), localTitle(file, ""));
                return true;
            }
            prepareForInboundViewerOpen();
            openLocalFile(new FileItem(file.getName(), file.getAbsolutePath(), false, file.length(), file.lastModified()));
            return true;
        }
        if (!"content".equalsIgnoreCase(uri.getScheme())) return false;
        if (!canReadSharedUri(uri)) return showInvalidSharedFile();
        showStartPage();
        Toast.makeText(this, t("Opening in FILNIO..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            File target = null;
            String error = null;
            try {
                File folder = new File(getCacheDir(), "inbound-view");
                if (!folder.exists() && !folder.mkdirs()) throw new Exception("Cannot create cache");
                target = safeInboundTarget(folder, displayName(uri), "inbound-file");
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(target)) {
                    if (in == null) throw new Exception("Cannot read shared file");
                    byte[] buffer = new byte[128 * 1024];
                    int read;
                    while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
                }
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            File finalTarget = target;
            String finalError = error;
            main.post(() -> {
                if (finalError != null || finalTarget == null) {
                    Toast.makeText(this, finalError == null ? t("Cannot open shared file") : finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                addTransferLog("Opened inbound file: " + finalTarget.getName());
                prepareForInboundViewerOpen();
                openLocalFile(new FileItem(finalTarget.getName(), finalTarget.getAbsolutePath(), false, finalTarget.length(), finalTarget.lastModified()));
            });
        });
        return true;
    }

    private void prepareForInboundViewerOpen() {
        if (activeVideoPlayer != null || (activeVideoDialog != null && activeVideoDialog.isShowing())) stopActiveVideo();
        if (activeAudioDialog != null && activeAudioDialog.isShowing()) detachAudioPlayerDialog();
    }

    private boolean looksLikeFolderIntentPath(String path) {
        String clean = safe(path);
        if (clean.isEmpty()) return false;
        if (clean.endsWith("/") || clean.endsWith("\\")) return true;
        int slash = Math.max(clean.lastIndexOf('/'), clean.lastIndexOf('\\'));
        String name = slash >= 0 ? clean.substring(slash + 1) : clean;
        if (name.isEmpty()) return true;
        return !name.contains(".");
    }

    private boolean handleSendIntent(Intent intent) {
        List<Uri> uris = inboundUris(intent);
        if (uris.isEmpty()) return handleSharedText(intent);
        for (Uri uri : uris) {
            if (!canReadSharedUri(uri)) return showInvalidSharedFile();
        }
        showStartPage();
        Toast.makeText(this, t("Importing to FILNIO Inbox..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            File inbox = fileHubInbox();
            if (!inbox.exists() && !inbox.mkdirs()) inbox = new File(getCacheDir(), "FILNIO Inbox");
            if (!inbox.exists()) inbox.mkdirs();
            ArrayList<File> imported = new ArrayList<>();
            String error = null;
            for (Uri uri : uris) {
                try {
                    imported.add(importUriToFolder(uri, inbox));
                } catch (Exception ex) {
                    error = ex.getMessage();
                    break;
                }
            }
            File finalInbox = inbox;
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                addTransferLog("Imported shared file(s): " + imported.size());
                if (imported.size() == 1) {
                    File file = imported.get(0);
                    openLocalFile(new FileItem(file.getName(), file.getAbsolutePath(), false, file.length(), file.lastModified()));
                } else {
                    openLocal(finalInbox.getAbsolutePath(), "FILNIO Inbox");
                }
            });
        });
        return true;
    }

    private List<Uri> inboundUris(Intent intent) {
        ArrayList<Uri> uris = new ArrayList<>();
        Uri data = intent.getData();
        if (data != null) uris.add(data);
        Bundle extras = intent.getExtras();
        Object stream = extras == null ? null : extras.get(Intent.EXTRA_STREAM);
        if (stream instanceof List<?>) {
            for (Object item : (List<?>) stream) addSharedStream(uris, item);
        } else {
            addSharedStream(uris, stream);
        }
        ClipData clip = intent.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null && !uris.contains(uri)) uris.add(uri);
            }
        }
        return uris;
    }

    private void addSharedStream(List<Uri> uris, Object value) {
        if (value instanceof Uri) {
            Uri uri = (Uri) value;
            if (!uris.contains(uri)) uris.add(uri);
        } else if (value instanceof String) {
            addUriString(uris, (String) value);
        }
    }

    private void addUriString(List<Uri> uris, String value) {
        if (value == null || value.trim().isEmpty()) return;
        try {
            Uri uri = Uri.parse(value.trim());
            if (uri.getScheme() != null && !uris.contains(uri)) uris.add(uri);
        } catch (Exception ignored) {
        }
    }

    private boolean handleSharedText(Intent intent) {
        CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (text == null || text.toString().trim().isEmpty()) return false;
        showStartPage();
        worker.execute(() -> {
            File inbox = fileHubInbox();
            if (!inbox.exists() && !inbox.mkdirs()) inbox = new File(getCacheDir(), "FILNIO Inbox");
            if (!inbox.exists()) inbox.mkdirs();
            File target = uniqueTarget(new File(inbox, "Shared Text.txt"));
            String error = null;
            try (FileOutputStream out = new FileOutputStream(target, false)) {
                out.write(text.toString().getBytes(StandardCharsets.UTF_8));
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            File finalTarget = target;
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                addTransferLog("Imported shared text: " + finalTarget.getName());
                openLocalFile(new FileItem(finalTarget.getName(), finalTarget.getAbsolutePath(), false, finalTarget.length(), finalTarget.lastModified()));
            });
        });
        return true;
    }

    private File sharedStorageTarget(String path) {
        File supplied = new File(path);
        if (!supplied.isAbsolute()) return null;
        try {
            File canonical = supplied.getCanonicalFile();
            for (File appDir : getExternalFilesDirs(null)) {
                if (appDir == null) continue;
                // Android supplies <volume>/Android/data/<package>/files for each mounted volume.
                File root = appDir;
                for (int i = 0; i < 4 && root != null; i++) root = root.getParentFile();
                if (root == null) continue;
                java.nio.file.Path volume = root.getCanonicalFile().toPath();
                java.nio.file.Path target = canonical.toPath();
                if (!target.startsWith(volume)) continue;
                String relative = volume.relativize(target).toString().toLowerCase(Locale.ROOT);
                if (relative.equals("android/data") || relative.startsWith("android/data/")
                        || relative.equals("android/obb") || relative.startsWith("android/obb/")) return null;
                return canonical;
            }
        } catch (IOException ignored) {}
        return null;
    }

    private boolean showInvalidSharedFile() {
        Toast.makeText(this, t("Cannot read shared file"), Toast.LENGTH_LONG).show();
        return true;
    }

    private boolean canReadSharedUri(Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())) return false;
        String authority = uri.getAuthority();
        if (authority == null || authority.isEmpty()) return false;
        String provider = authority.substring(authority.lastIndexOf('@') + 1);
        if (provider.equals(getPackageName()) || provider.startsWith(getPackageName() + ".")) return false;
        return checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    private File importUriToFolder(Uri uri, File folder) throws Exception {
        if (!canReadSharedUri(uri)) throw new IOException("Cannot read shared file");
        File target = safeInboundTarget(folder, displayName(uri), "shared-file");
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new Exception("Cannot read shared file");
            byte[] buffer = new byte[128 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
        return target;
    }

    private File fileHubInbox() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FILNIO Inbox");
    }

    private File safeInboundTarget(File folder, String displayName, String fallback) throws IOException {
        String name = safe(displayName).trim().replace('/', '_').replace('\\', '_');
        name = name.replaceAll("[\\p{Cntrl}]", "_");
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) name = fallback;
        if (name.length() > 160) name = name.substring(name.length() - 160);
        File root = folder.getCanonicalFile();
        File target = uniqueTarget(new File(root, name));
        if (!root.equals(target.getCanonicalFile().getParentFile())) throw new IOException("Unsafe inbound filename");
        return target;
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
        } catch (Exception ignored) {
        }
        String segment = uri.getLastPathSegment();
        if (segment == null || segment.trim().isEmpty()) return "inbound-file";
        int slash = Math.max(segment.lastIndexOf('/'), segment.lastIndexOf('\\'));
        return slash >= 0 ? segment.substring(slash + 1) : segment;
    }

    private void buildUi() {
        bookshelfAdapter = null;
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.color(this, Ui.BACKGROUND));
        root.setPadding(0, statusBarHeight(), 0, 0);
        setContentView(root);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            androidx.core.graphics.Insets ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(root);

        LinearLayout brandBar = new LinearLayout(this);
        brandBar.setOrientation(LinearLayout.HORIZONTAL);
        brandBar.setGravity(Gravity.CENTER_VERTICAL);
        brandBar.setPadding(dp(14), shortScreen() ? dp(3) : phoneCompact() ? dp(5) : dp(8), dp(14), shortScreen() ? dp(3) : phoneCompact() ? dp(5) : dp(8));
        brandBar.setBackgroundColor(Ui.color(this, Ui.BACKGROUND));
        TextView appName = label(t("Files"), phoneCompact() ? 20 : 22, true);
        brandBar.addView(appName, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        disconnectButton = toolbarButton("Offline");
        disconnectButton.setEnabled(false);
        disconnectButton.setOnClickListener(v -> disconnect());
        brandBar.addView(disconnectButton, new LinearLayout.LayoutParams(dp(phoneCompact() ? 72 : 96), dp(shortScreen() ? 28 : phoneCompact() ? 34 : 40)));
        brandBar.setVisibility(View.GONE);
        root.addView(brandBar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0));

        HorizontalScrollView locationScroller = new HorizontalScrollView(this);
        locationScroller.setHorizontalScrollBarEnabled(false);
        sidebar = new LinearLayout(this);
        sidebar.setOrientation(LinearLayout.HORIZONTAL);
        sidebar.setPadding(dp(10), dp(shortScreen() ? 2 : 4), dp(10), dp(shortScreen() ? 2 : 4));
        sidebar.setBackgroundColor(Ui.color(this, Ui.BACKGROUND));
        locationScroller.addView(sidebar);
        locationScroller.setVisibility(View.GONE);
        root.addView(locationScroller, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0));

        LinearLayout mainPanel = new LinearLayout(this);
        mainPanel.setOrientation(LinearLayout.VERTICAL);
        mainPanel.setBackgroundColor(Ui.color(this, Ui.SURFACE));
        root.addView(mainPanel, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        buildSidebar();
        buildToolbar(mainPanel);
        buildPathBar(mainPanel);
        buildSearchOptions(mainPanel);
        buildList(mainPanel);
    }

    private void buildSidebar() {
        addLocation("Home", Environment.getExternalStorageDirectory().getAbsolutePath());
        addLocation("Inbox", fileHubInbox().getAbsolutePath());
        Button places = sideButton("Browse");
        places.setOnClickListener(v -> showStartPage());
        sidebar.addView(places, new LinearLayout.LayoutParams(dp(118), dp(48)));
        Button favorites = sideButton("Starred");
        favorites.setOnClickListener(v -> showFavorites());
        sidebar.addView(favorites, new LinearLayout.LayoutParams(dp(132), dp(48)));
        Button transfers = sideButton("Transfers");
        transfers.setOnClickListener(v -> showTransfers());
        sidebar.addView(transfers, new LinearLayout.LayoutParams(dp(132), dp(48)));
        Button recents = sideButton("Recent");
        recents.setOnClickListener(v -> showRecents());
        sidebar.addView(recents, new LinearLayout.LayoutParams(dp(118), dp(48)));
        addMediaLibrary();
        addLocation("Downloads", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath());
        addLocation("Pictures", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).getAbsolutePath());
        addLocation("Videos", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).getAbsolutePath());
        addLocation("Music", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).getAbsolutePath());
        addLocation("DCIM", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).getAbsolutePath());
        addAndroidMedia();
        addSavedRemotes();
        Button connect = sideButton("+ Remote");
        connect.setOnClickListener(v -> showConnectDialog("", "", ""));
        sidebar.addView(connect, new LinearLayout.LayoutParams(dp(150), dp(48)));
    }

    // Use the platform's nonlinear sp conversion, including the 200% font setting.
    private int scaledLabel(float sp) {
        return (int) Math.ceil(android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
    }

    private boolean compactLabels() {
        return getResources().getConfiguration().screenWidthDp < 380 || scaledLabel(14) > dp(17);
    }

    private void buildToolbar(LinearLayout mainPanel) {
        LinearLayout toolbarArea = new LinearLayout(this);
        toolbarArea.setOrientation(LinearLayout.VERTICAL);
        toolbarArea.setPadding(dp(12), dp(7), dp(12), dp(7));
        toolbarArea.setBackgroundColor(Ui.color(this, Ui.BACKGROUND));
        mainPanel.addView(toolbarArea, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(phoneCompact() ? 66 : 70)));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setBaselineAligned(false);
        topRow.setPadding(dp(6), 0, dp(6), 0);
        topRow.setBackground(roundedBg(Ui.color(this, Ui.SURFACE), Ui.color(this, Ui.SURFACE), Ui.radiusPill(this)));
        toolbarArea.addView(topRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

        int toolbarButtonSize = dp(48);
        upButton = iconButton("‹");
        upButton.setOnClickListener(v -> goUpOneFolder());
        upButton.setOnLongClickListener(v -> {
            if (!goBack()) goHome();
            return true;
        });
        topRow.addView(upButton, toolbarIconParams(toolbarButtonSize));

        homeButton = iconButton("⌂");
        homeButton.setOnClickListener(v -> goHome());
        topRow.addView(homeButton, toolbarIconParams(toolbarButtonSize));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setGravity(Gravity.CENTER_VERTICAL);
        titleBox.setBaselineAligned(false);
        titleBox.setPadding(dp(8), 0, dp(4), 0);
        title = label(t("Device"), phoneCompact() ? 15 : 17, false);
        subtitle = label("", 11, false);
        title.setIncludeFontPadding(false);
        subtitle.setIncludeFontPadding(false);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        subtitle.setVisibility(View.GONE);
        titleBox.addView(title, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));
        titleBox.addView(subtitle, new LinearLayout.LayoutParams(0, 0));
        titleBox.setOnClickListener(v -> showLocationActions());
        titleBox.setContentDescription(t("Location"));
        toolbarTitleBox = titleBox;
        topRow.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        titleBox.setVisibility(View.GONE);

        toolbarSearchBox = new LinearLayout(this);
        toolbarSearchBox.setOrientation(LinearLayout.HORIZONTAL);
        toolbarSearchBox.setGravity(Gravity.CENTER_VERTICAL);
        toolbarSearchBox.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), Ui.radiusPill(this)));
        inlineSearch = new EditText(this);
        inlineSearch.setSingleLine(true);
        inlineSearch.setTextSize(16);
        inlineSearch.setPadding(dp(14), 0, dp(6), 0);
        inlineSearch.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        inlineSearch.setHintTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        inlineSearch.setBackgroundColor(Color.TRANSPARENT);
        inlineSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        inlineSearch.setContentDescription(japaneseUi() ? "ファイル名を検索" : "Search file names");
        toolbarSearchBox.addView(inlineSearch, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        inlineClear = toolbarButton("Clear filters");
        inlineClear.setText("×");
        inlineClear.setContentDescription(japaneseUi() ? "検索と絞り込みを解除" : "Clear search and filters");
        inlineClear.setBackgroundColor(Color.TRANSPARENT);
        inlineClear.setOnClickListener(v -> clearFilters());
        toolbarSearchBox.addView(inlineClear, new LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.MATCH_PARENT));
        topRow.addView(toolbarSearchBox, new LinearLayout.LayoutParams(0, dp(48), 1));

        refreshButton = iconButton("↻");
        refreshButton.setOnClickListener(v -> refreshByUser());
        topRow.addView(refreshButton, toolbarIconParams(toolbarButtonSize));

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        actionRow.setVisibility(View.GONE);
        toolbarArea.addView(actionRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0));

        Button create = toolbarButton("New");
        create.setOnClickListener(v -> showCreateMenu());
        actionRow.addView(create, new LinearLayout.LayoutParams(0, dp(48), 1));

        Button sort = toolbarButton("Sort");
        sort.setOnClickListener(v -> cycleSort());
        actionRow.addView(sort, new LinearLayout.LayoutParams(0, dp(48), 1));

        viewButton = iconButton("▦");
        viewButton.setOnClickListener(v -> toggleViewMode());
        viewButton.setOnLongClickListener(v -> {
            showViewModeChooser();
            return true;
        });
        topRow.addView(viewButton, toolbarIconParams(toolbarButtonSize));

        Button select = toolbarButton("Select");
        select.setOnClickListener(v -> toggleSelectAll());
        actionRow.addView(select, new LinearLayout.LayoutParams(0, dp(48), 1));

        moreButton = iconButton("⋮");
        moreButton.setOnClickListener(v -> showMoreActions());
        headerSelectAll = bottomStatusChip("Select all", this::selectAllVisible);
        headerSelectAll.setTextColor(Ui.color(this, Ui.PRIMARY));
        headerSelectAll.setVisibility(View.GONE);
        topRow.addView(headerSelectAll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)));
        topRow.addView(moreButton, toolbarIconParams(toolbarButtonSize));

        dualButton = toolbarButton("Dual pane");
        dualButton.setOnClickListener(v -> toggleDualMode());
        actionRow.addView(dualButton, new LinearLayout.LayoutParams(0, dp(48), 1));
    }

    private LinearLayout.LayoutParams toolbarIconParams(int size) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.gravity = Gravity.CENTER_VERTICAL;
        return params;
    }

    private void buildPathBar(LinearLayout mainPanel) {
        LinearLayout bar = new LinearLayout(this);
        pathBar = bar;
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(2), dp(14), dp(2));
        mainPanel.addView(bar);
        pathChipScroller = new HorizontalScrollView(this);
        pathChipScroller.setHorizontalScrollBarEnabled(false);
        pathChipScroller.setFillViewport(false);
        pathChipRow = new LinearLayout(this);
        pathChipRow.setOrientation(LinearLayout.HORIZONTAL);
        pathChipRow.setGravity(Gravity.CENTER_VERTICAL);
        pathChipRow.setPadding(0, 0, 0, 0);
        pathChipScroller.addView(pathChipRow, new HorizontalScrollView.LayoutParams(HorizontalScrollView.LayoutParams.WRAP_CONTENT, HorizontalScrollView.LayoutParams.MATCH_PARENT));
        pathChipScroller.setOnClickListener(v -> showLocationActions());
        bar.addView(pathChipScroller, new LinearLayout.LayoutParams(0, dp(48), 1));
        pathInput = new EditText(this);
        pathInput.setSingleLine(true);
        pathInput.setTextSize(phoneCompact() ? 15 : 16);
        pathInput.setHint("Internal storage");
        pathInput.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        pathInput.setHintTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        pathInput.setPadding(0, 0, 0, 0);
        pathInput.setBackgroundColor(Color.TRANSPARENT);
        pathInput.setSelectAllOnFocus(true);
        pathInput.setFocusable(false);
        pathInput.setCursorVisible(false);
        pathInput.setOnClickListener(v -> showLocationActions());
        pathInput.setOnLongClickListener(v -> {
            editCurrentPath();
            return true;
        });
        pathInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updatePathChips();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        pathInput.setVisibility(View.GONE);
        bar.addView(pathInput, new LinearLayout.LayoutParams(0, 0));
        Button home = toolbarButton("Home");
        home.setOnClickListener(v -> openLocal(Environment.getExternalStorageDirectory().getAbsolutePath(), "Home"));
        home.setVisibility(View.GONE);
        bar.addView(home, new LinearLayout.LayoutParams(0, 0));
        Button go = toolbarButton("Go");
        go.setOnClickListener(v -> openPath(pathInput.getText().toString(), title.getText().toString()));
        go.setVisibility(View.GONE);
        bar.addView(go, new LinearLayout.LayoutParams(0, 0));
        updatePathChips();
    }

    private void updatePathChips() {
        if (pathChipRow == null) return;
        if (pathBar != null) {
            pathBar.setVisibility(browseHome || bookshelfMode ? View.GONE : View.VISIBLE);
        }
        pathChipRow.removeAllViews();
        List<MoreAction> actions = breadcrumbActionsForCurrentPath();
        if (actions.isEmpty()) {
            String fallback = pathInput == null ? "" : safe(pathInput.getText().toString());
            if (fallback.isEmpty()) fallback = title == null ? t("Home") : safe(title.getText().toString());
            addPathChip(fallback.isEmpty() ? t("Home") : fallback, "", () -> showLocationActions(), true);
        } else {
            int total = actions.size();
            for (int i = 0; i < total; i++) {
                if (total > 7 && i > 0 && i < total - 5) {
                    if (i == 1) addPathChip("...", "", () -> showBreadcrumbs(), false);
                    continue;
                }
                MoreAction action = actions.get(i);
                addPathChip(action.label, action.subtitle, action.action, i == total - 1);
                if (i < total - 1 && !(total > 7 && i == 0)) addPathSeparator();
            }
        }
        if (pathChipScroller != null) {
            pathChipScroller.postDelayed(() -> pathChipScroller.fullScroll(View.FOCUS_RIGHT), 50);
        }
    }

    private void addPathChip(String label, String subtitle, Runnable action, boolean current) {
        TextView chip = new TextView(this);
        chip.setSingleLine(true);
        chip.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        chip.setGravity(Gravity.CENTER);
        chip.setText(t(label == null || label.trim().isEmpty() ? "Home" : label));
        chip.setTextSize(current ? 14 : 13);
        chip.setTypeface(Typeface.DEFAULT, current ? Typeface.BOLD : Typeface.NORMAL);
        chip.setTextColor(Ui.color(this, current ? Ui.ON_SURFACE : Ui.ON_SURFACE_VARIANT));
        chip.setPadding(dp(12), 0, dp(12), 0);
        chip.setMinHeight(dp(48));
        chip.setMinWidth(dp(48));
        chip.setMaxWidth(dp(phoneCompact() ? 180 : 260));
        chip.setPadding(dp(4), 0, dp(4), 0);
        chip.setForeground(selectableItemBackground());
        chip.setContentDescription((current ? t("Current folder") : t("Open folder")) + ": " + chip.getText());
        chip.setOnClickListener(v -> {
            if (action != null) action.run();
            else showLocationActions();
        });
        chip.setOnLongClickListener(v -> {
            editCurrentPath();
            return true;
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48));
        params.setMargins(dp(2), 0, dp(2), 0);
        pathChipRow.addView(chip, params);
    }

    private void addPathSeparator() {
        TextView separator = new TextView(this);
        separator.setText("›");
        separator.setTextSize(18);
        separator.setGravity(Gravity.CENTER);
        separator.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        pathChipRow.addView(separator, new LinearLayout.LayoutParams(dp(18), dp(34)));
    }

    private void showLocationActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Home", t("Main file manager screen"), "places", () -> goHome()));
        actions.add(new MoreAction("Up one folder", currentPath == null || currentPath.isEmpty() ? "" : displayPath(currentPath), "places", () -> goUpOneFolder()));
        if (!backHistory.isEmpty()) actions.add(new MoreAction("Back history", backHistory.get(backHistory.size() - 1).label, "places", () -> navigateHistory(-1)));
        if (!forwardHistory.isEmpty()) actions.add(new MoreAction("Forward history", forwardHistory.get(forwardHistory.size() - 1).label, "places", () -> navigateHistory(1)));
        if (!isVirtualView(currentPath)) actions.add(new MoreAction("Path breadcrumbs", t("Jump to a parent folder"), "places", () -> showBreadcrumbs()));
        actions.add(new MoreAction("Locations and connections", t("Local, remote, Drive, favorites"), "places remote", () -> showPlacesActions()));
        if (remote && !activeRemoteHost.isEmpty()) actions.add(new MoreAction("Current remote locations", currentPath, "places remote", () -> showRemoteLocations()));
        if (resultView && resultBasePath != null && !resultBasePath.isEmpty()) actions.add(new MoreAction("Return to source folder", resultBasePath, "places", () -> returnToResultSource()));
        actions.add(new MoreAction("Edit path", currentPath == null || currentPath.isEmpty() ? "" : currentPath, "places edit", () -> editCurrentPath()));
        showActionList("Location", actions);
    }

    private void editCurrentPath() {
        String value = currentPath == null || currentPath.isEmpty() || isVirtualView(currentPath) ? "" : currentPath;
        showInputSheet("Edit path", value, "Path", "Open", next -> {
            String path = next.trim();
            if (!path.isEmpty()) openPath(path, title.getText().toString());
        });
    }

    private void buildList(LinearLayout mainPanel) {
        LinearLayout header = new LinearLayout(this);
        headerRow = header;
        header.setPadding(dp(14), 0, dp(14), 0);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(Ui.color(this, Ui.SURFACE));
        header.setVisibility(View.GONE);
        mainPanel.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0));
        headerName = column("Name", 1);
        headerSize = column("Size", 0);
        headerModified = column("Modified", 0);
        header.addView(headerName);
        header.addView(headerSize);
        header.addView(headerModified);

        listArea = new LinearLayout(this);
        listArea.setOrientation(LinearLayout.VERTICAL);
        mainPanel.addView(listArea, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        list = new RecyclerView(this);
        list.setBackgroundColor(Ui.color(this, Ui.SURFACE));
        list.setLayoutManager(new LinearLayoutManager(this));
        tuneRecycler(list);
        primaryAdapter = new FileListAdapter(true);
        list.setAdapter(primaryAdapter);
        primaryAdapter.bindSelectionGestures(list);
        listArea.addView(list, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));

        LinearLayout secondPane = new LinearLayout(this);
        secondPane.setOrientation(LinearLayout.VERTICAL);
        secondPane.setBackgroundColor(Ui.color(this, Ui.BACKGROUND));
        secondaryPane = secondPane;
        secondaryPaneTitle = label(t("Other pane"), 12, true);
        secondaryPaneTitle.setPadding(dp(14), dp(8), dp(14), dp(6));
        secondaryPaneTitle.setBackgroundColor(Ui.color(this, Ui.SURFACE_VARIANT));
        secondPane.addView(secondaryPaneTitle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)));

        secondaryList = new RecyclerView(this);
        secondaryList.setLayoutManager(new LinearLayoutManager(this));
        tuneRecycler(secondaryList);
        secondaryAdapter = new FileListAdapter(false);
        secondaryList.setAdapter(secondaryAdapter);
        secondPane.addView(secondaryList, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        secondPane.setVisibility(View.GONE);
        listArea.addView(secondPane, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        buildMiniPlayerBar(mainPanel);
        buildBottomStatusBar(mainPanel);
    }

    private void tuneRecycler(RecyclerView recycler) {
        recycler.setHasFixedSize(true);
        recycler.setItemViewCacheSize(24);
        recycler.setClipToPadding(false);
        recycler.setPadding(0, 0, 0, dp(6));
        recycler.setItemAnimator(null);
    }

    private void buildMiniPlayerBar(LinearLayout mainPanel) {
        miniPlayerBar = new LinearLayout(this);
        miniPlayerBar.setOrientation(LinearLayout.HORIZONTAL);
        miniPlayerBar.setGravity(Gravity.CENTER_VERTICAL);
        miniPlayerBar.setPadding(dp(14), dp(8), dp(12), dp(8));
        miniPlayerBar.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(26)));
        miniPlayerBar.setVisibility(View.GONE);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_filehub_audio);
        icon.setColorFilter(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        miniPlayerBar.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout textBox = new LinearLayout(this);
        textBox.setOrientation(LinearLayout.VERTICAL);
        textBox.setGravity(Gravity.CENTER_VERTICAL);
        textBox.setPadding(dp(10), 0, dp(8), 0);
        miniPlayerTitle = label("", 14, true);
        miniPlayerTitle.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        miniPlayerTitle.setSingleLine(true);
        miniPlayerTitle.setEllipsize(TextUtils.TruncateAt.END);
        miniPlayerMeta = label("", 11, false);
        miniPlayerMeta.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        miniPlayerMeta.setSingleLine(true);
        miniPlayerMeta.setEllipsize(TextUtils.TruncateAt.END);
        textBox.addView(miniPlayerTitle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        textBox.addView(miniPlayerMeta, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        miniPlayerBar.addView(textBox, new LinearLayout.LayoutParams(0, dp(46), 1));
        Button editQueue = bottomStatusChip(japaneseUi() ? "キュー" : "Queue", this::showAudioQueueEditor);
        miniPlayerBar.addView(editQueue, new LinearLayout.LayoutParams(dp(68), dp(48)));
        miniPlayerPlay = mediaIconButton(R.drawable.ic_filehub_pause, "Pause", false);
        miniPlayerBar.addView(miniPlayerPlay, new LinearLayout.LayoutParams(dp(52), dp(52)));
        miniPlayerClose = mediaIconButton(R.drawable.ic_filehub_close, "Stop and close", false);
        miniPlayerBar.addView(miniPlayerClose, new LinearLayout.LayoutParams(dp(52), dp(52)));
        miniPlayerBar.setOnClickListener(v -> reopenActiveAudioPlayer());
        miniPlayerPlay.setOnClickListener(v -> {
            toggleActiveAudioPlayback();
            v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        });
        miniPlayerClose.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            stopActiveAudio();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(66));
        params.setMargins(dp(12), dp(4), dp(12), dp(8));
        mainPanel.addView(miniPlayerBar, params);
    }

    private void buildBottomStatusBar(LinearLayout mainPanel) {
        LinearLayout bar = new LinearLayout(this);
        bottomBar = bar;
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(4), dp(16), dp(4));
        bar.setBackgroundColor(Ui.color(this, Ui.BACKGROUND));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(0, 0, 0, 0);

        bottomStatus = label("", 12, false);
        bottomStatus.setSingleLine(true);
        bottomStatus.setEllipsize(TextUtils.TruncateAt.END);
        bottomStatus.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        bottomStatus.setGravity(Gravity.CENTER_VERTICAL);
        bottomStatus.setPadding(dp(12), 0, dp(12), 0);
        bottomStatus.setBackgroundColor(Color.TRANSPARENT);
        statusRow.addView(bottomStatus, new LinearLayout.LayoutParams(0, dp(48), 1));

        bottomViewChip = bottomStatusChip("View mode", () -> showViewModeChooser());
        LinearLayout.LayoutParams viewParams = compactLabels()
            ? new LinearLayout.LayoutParams(0, dp(48), 1)
            : new LinearLayout.LayoutParams(dp(shortScreen() ? 80 : 92), dp(48));
        viewParams.setMargins(dp(8), 0, 0, 0);
        statusRow.addView(bottomViewChip, viewParams);

        bottomSortChip = bottomStatusChip("Sort", () -> showSortChooser());
        LinearLayout.LayoutParams sortParams = compactLabels()
            ? new LinearLayout.LayoutParams(0, dp(48), 1)
            : new LinearLayout.LayoutParams(dp(shortScreen() ? 86 : 102), dp(48));
        sortParams.setMargins(dp(6), 0, 0, 0);
        statusRow.addView(bottomSortChip, sortParams);

        bar.addView(statusRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));

        selectChip = bottomStatusChip("Select", () -> {
            if (!selectedPaths.isEmpty() || enteringSelection) selectAllVisible();
            else {
                enteringSelection = true;
                refreshListAdapters();
            }
        });
        selectChip.setMinWidth(dp(48));
        selectChip.setMinimumWidth(dp(48));
        if (compactLabels()) {
            viewParams.leftMargin = sortParams.leftMargin = 0;
            for (TextView control : new TextView[]{bottomStatus, bottomViewChip, bottomSortChip, selectChip}) {
                control.setPadding(0, 0, 0, 0);
                control.setGravity(Gravity.CENTER);
            }
        }
        statusRow.addView(selectChip, compactLabels()
            ? new LinearLayout.LayoutParams(0, dp(48), 1)
            : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)));
        selectionActions = new LinearLayout(this);
        selectionActions.setOrientation(LinearLayout.HORIZONTAL);
        selectionActions.setGravity(Gravity.CENTER_VERTICAL);
        selectionActions.setBackground(filledRoundedBg(Ui.dark(this) ? Color.rgb(42, 53, 67) : Color.rgb(30, 45, 65), dp(16)));
        addSelectionAction("Move", "Move selected", () -> copySelection(true));
        addSelectionAction("Copy", "Copy selected", () -> copySelection(false));
        addSelectionAction("Share", "Share", () -> {
            List<FileItem> items = selectedItems();
            if (items.size() == 1 && !items.get(0).directory) shareFile(items.get(0));
            else shareSelectionZip();
        });
        addSelectionAction("Actions", "Actions", () -> {
            List<FileItem> items = selectedItems();
            if (items.size() == 1) showFileActions(items.get(0));
            else showActionList(t("Actions"), Arrays.asList(
                new MoreAction("Batch rename", "", "operate", this::showBatchRenameActions),
                new MoreAction("Create ZIP from selection", "", "operate", this::zipSelection),
                new MoreAction("Selected info", "", "view", this::showSelectedInfo),
                new MoreAction("More selection actions", "", "select", () -> showMoreActionGroup("Selection", moreActions(), "select")),
                new MoreAction("Move to Trash", "", "operate", this::moveSelectionToTrash)));
        });
        selectionActions.setVisibility(View.GONE);
        LinearLayout.LayoutParams selectionRowParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(dp(60), dp(38) + scaledLabel(16)));
        selectionRowParams.topMargin = dp(8);
        bar.addView(selectionActions, selectionRowParams);
        traySummary = label("", 13, false);
        traySummary.setMaxLines(3);
        traySummary.setEllipsize(TextUtils.TruncateAt.END);
        traySummary.setVisibility(View.GONE);
        bar.addView(traySummary);

        clipboardActions = new LinearLayout(this);
        clipboardActions.setOrientation(LinearLayout.HORIZONTAL);
        clipboardActions.setGravity(Gravity.CENTER_VERTICAL);
        clipboardActions.setVisibility(View.GONE);
        clipboardPasteButton = toolbarButton("Paste here");
        clipboardPasteButton.setTextSize(12);
        clipboardPasteButton.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        clipboardPasteButton.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(20)));
        clipboardPasteButton.setOnClickListener(v -> pasteClipboard());
        clipboardChooseButton = toolbarButton("Choose destination");
        clipboardChooseButton.setTextSize(12);
        clipboardChooseButton.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        clipboardChooseButton.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(20)));
        clipboardChooseButton.setOnClickListener(v -> showPlacesActions());
        clipboardClearButton = toolbarButton("Clear clipboard");
        clipboardClearButton.setTextSize(12);
        clipboardClearButton.setTextColor(Ui.color(this, Ui.ERROR));
        clipboardClearButton.setBackground(roundedBg(Ui.dark(this) ? Color.rgb(52, 35, 35) : Color.rgb(254, 242, 242), Ui.color(this, Ui.OUTLINE), dp(20)));
        clipboardClearButton.setOnClickListener(v -> clearFileClipboard());
        clipboardClearButton.setText(japaneseUi() ? "解除" : "Clear");
        clipboardClearButton.setContentDescription(t("Clear clipboard"));
        for (Button button : new Button[]{clipboardPasteButton, clipboardChooseButton, clipboardClearButton}) {
            button.setSingleLine(true);
            button.setEllipsize(TextUtils.TruncateAt.END);
            button.setStateListAnimator(null);
            button.setBackground(selectableItemBackground());
            button.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
            button.setPadding(dp(8), 0, dp(8), 0);
        }
        clipboardPasteButton.setBackground(filledRoundedBg(Ui.color(this, Ui.PRIMARY), dp(10)));
        clipboardPasteButton.setTextColor(Ui.dark(this) ? Color.BLACK : Color.WHITE);
        clipboardActions.addView(clipboardPasteButton, new LinearLayout.LayoutParams(0, dp(48), 1.2f));
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(0, dp(48), 1.2f);
        chooseParams.setMargins(dp(8), 0, 0, 0);
        clipboardActions.addView(clipboardChooseButton, chooseParams);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(0, dp(48), 0.9f);
        clearParams.setMargins(dp(8), 0, 0, 0);
        clipboardActions.addView(clipboardClearButton, clearParams);
        LinearLayout.LayoutParams clipboardRowParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        clipboardRowParams.topMargin = dp(8);
        bar.addView(clipboardActions, clipboardRowParams);
        mainPanel.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private Button bottomStatusChip(String label, Runnable action) {
        Button button = toolbarButton(label);
        button.setTextSize(shortScreen() ? 11 : 12);
        button.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setStateListAnimator(null);
        button.setBackground(selectableItemBackground());
        button.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            action.run();
        });
        return button;
    }

    private void setBottomBarMode(boolean clipboardReady) {
        if (bottomBar == null) return;
        ViewGroup.LayoutParams params = bottomBar.getLayoutParams();
        if (params != null) {
            params.height = LinearLayout.LayoutParams.WRAP_CONTENT;
            bottomBar.setLayoutParams(params);
        }
        bottomBar.setPadding(dp(16), dp(8), dp(16), dp(8));
        bottomBar.setVisibility((browseHome || bookshelfMode && selectedPaths.isEmpty() && !enteringSelection) && !clipboardReady ? View.GONE : View.VISIBLE);
    }

    private void addSelectionAction(String label, String description, Runnable action) {
        Button button = toolbarButton(label);
        button.setTextSize(shortScreen() ? 11 : 12);
        button.setTextColor(Color.WHITE);
        button.setStateListAnimator(null);
        button.setBackground(selectableItemBackground());
        int icon = "Move".equals(label) ? R.drawable.ic_filehub_move : "Copy".equals(label) ? R.drawable.ic_filehub_copy :
            "Share".equals(label) ? R.drawable.ic_filehub_share : R.drawable.ic_filehub_more_vert;
        android.graphics.drawable.Drawable symbol = getDrawable(icon).mutate();
        symbol.setTint(Color.WHITE);
        symbol.setBounds(0, 0, dp(19), dp(19));
        button.setCompoundDrawables(null, symbol, null, null);
        button.setGravity(Gravity.CENTER);
        button.setPadding(0, dp(4), 0, dp(2));
        button.setCompoundDrawablePadding(dp(3));
        button.setContentDescription(t(description));
        button.setOnClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            action.run();
        });
        button.setSingleLine(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
        params.setMargins(dp(2), 0, dp(2), 0);
        selectionActions.addView(button, params);
    }

    private void addLocation(String label, String path) {
        File file = new File(path);
        if (!file.exists()) return;
        Button button = sideButton(label);
        button.setOnClickListener(v -> openLocal(path, label));
        sidebar.addView(button, new LinearLayout.LayoutParams(dp(118), dp(48)));
    }

    private void addMediaLibrary() {
        Button button = sideButton("Media");
        button.setOnClickListener(v -> openMediaLibrary("all"));
        sidebar.addView(button, new LinearLayout.LayoutParams(dp(118), dp(48)));
        Button images = sideButton("Images");
        images.setOnClickListener(v -> openMediaLibrary("images"));
        sidebar.addView(images, new LinearLayout.LayoutParams(dp(118), dp(48)));
        Button videos = sideButton("Videos");
        videos.setOnClickListener(v -> openMediaLibrary("videos"));
        sidebar.addView(videos, new LinearLayout.LayoutParams(dp(118), dp(48)));
        Button audio = sideButton("Audio");
        audio.setOnClickListener(v -> openMediaLibrary("audio"));
        sidebar.addView(audio, new LinearLayout.LayoutParams(dp(118), dp(48)));
    }

    private void addAndroidMedia() {
        File file = new File(Environment.getExternalStorageDirectory(), "Android/media");
        if (!file.exists()) return;
        Button button = sideButton("Android/media");
        button.setOnClickListener(v -> openLocal(file.getAbsolutePath(), "Android/media"));
        sidebar.addView(button, new LinearLayout.LayoutParams(dp(156), dp(48)));
    }

    private void addRemote(String label, String host, String user) {
        Button button = sideButton(label);
        button.setOnClickListener(v -> showConnectDialog(host, user, label));
        sidebar.addView(button, new LinearLayout.LayoutParams(dp(118), dp(48)));
    }

    private void addSavedRemotes() {
        for (String encoded : savedConnections()) {
            String[] parts = parseConnection(encoded);
            if (parts == null) continue;
            Button button = sideButton(parts[0]);
            button.setOnClickListener(v -> connectSavedConnection(parts));
            sidebar.addView(button, new LinearLayout.LayoutParams(dp(128), dp(48)));
        }
    }

    private void seedDefaultConnections() {
        prefs().edit().putBoolean(PREF_DEFAULT_SERVERS_SEEDED, true).apply();
    }

    private void showConnectDialog(String hostValue, String userValue, String labelValue) {
        showConnectDialog(hostValue, userValue, labelValue, "", "");
    }

    private void showConnectDialog(String hostValue, String userValue, String labelValue, String portValue) {
        showConnectDialog(hostValue, userValue, labelValue, portValue, "", "");
    }

    private void showConnectDialog(String hostValue, String userValue, String labelValue, String portValue, String passwordValue) {
        showConnectDialog(hostValue, userValue, labelValue, portValue, passwordValue, "");
    }

    private void showConnectDialog(String hostValue, String userValue, String labelValue, String portValue, String passwordValue, String startPathValue) {
        showConnectDialog("smb", hostValue, userValue, labelValue, portValue, passwordValue, startPathValue);
    }

    private void showConnectDialog(String protocolValue, String hostValue, String userValue, String labelValue, String portValue, String passwordValue, String startPathValue) {
        showConnectDialog(protocolValue, hostValue, userValue, labelValue, portValue, passwordValue, startPathValue, "");
    }

    private void showConnectDialog(String protocolValue, String hostValue, String userValue, String labelValue, String portValue, String passwordValue, String startPathValue, String privateKeyValue) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = new FrameLayout(this);
        root.setVisibility(View.INVISIBLE);
        root.setBackgroundColor(Ui.color(this, Ui.SCRIM));
        root.setOnClickListener(v -> dialog.dismiss());
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(8), dp(18), dp(14) + navigationBarHeight());
        panel.setBackground(topRoundedBg(Ui.color(this, Ui.SURFACE), Ui.radiusSheet(this)));
        panel.setClickable(true);
        panel.setOnClickListener(v -> {});

        TextView handle = new TextView(this);
        handle.setBackground(roundedBg(Ui.color(this, Ui.OUTLINE), Ui.color(this, Ui.OUTLINE), dp(3)));
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(10));
        panel.addView(handle, handleParams);

        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setOrientation(LinearLayout.HORIZONTAL);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label(t("Remote connection"), 18, true);
        heading.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        headingRow.addView(heading, new LinearLayout.LayoutParams(0, dp(48), 1));
        ImageButton close = mediaIconButton(R.drawable.ic_filehub_close, "Close", false);
        close.setOnClickListener(v -> dialog.dismiss());
        headingRow.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(headingRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));

        TextView formError = label("", 12, true);
        formError.setTextColor(Ui.color(this, Ui.ERROR));
        formError.setPadding(dp(4), 0, dp(4), dp(6));
        formError.setVisibility(View.GONE);
        panel.addView(formError, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28)));

        ScrollView scroller = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(2), dp(8), dp(2), dp(6));
        EditText protocolField = input(normalizeRemoteProtocol(protocolValue));
        protocolField.setSingleLine(true);
        protocolField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        protocolField.setHint("smb");
        protocolField.setVisibility(View.GONE);
        LinearLayout protocolRow = new LinearLayout(this);
        protocolRow.setOrientation(LinearLayout.HORIZONTAL);
        protocolRow.setGravity(Gravity.CENTER_VERTICAL);
        Button smbButton = toolbarButton("SMB");
        Button sftpButton = toolbarButton("SFTP");
        protocolRow.addView(smbButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        protocolRow.addView(sftpButton, new LinearLayout.LayoutParams(0, dp(48), 1));
        EditText labelField = input(labelValue.isEmpty() ? "Remote" : labelValue);
        labelField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText hostField = input(hostValue);
        hostField.setSingleLine(true);
        hostField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hostField.setHint(t("Remote URL, host, or IP"));
        EditText portField = input(portValue == null || portValue.isEmpty() ? String.valueOf(defaultRemotePort(protocolField.getText().toString())) : portValue);
        portField.setSingleLine(true);
        portField.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText userField = input(userValue);
        userField.setSingleLine(true);
        userField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText passwordField = input(passwordValue);
        passwordField.setSingleLine(true);
        passwordField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passwordField.setHint(t("Password, optional"));
        EditText keyField = input(privateKeyValue == null ? "" : privateKeyValue);
        keyField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        keyField.setHint(t("Private key paste, SFTP only"));
        keyField.setMinLines(4);
        TextView keyLabel = label(t("Private Key"), 12, true);
        EditText startPathField = input(startPathValue);
        startPathField.setSingleLine(true);
        startPathField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        startPathField.setHint(t("Start folder, optional"));
        Runnable refreshProtocolUi = () -> {
            String protocol = normalizeRemoteProtocol(protocolField.getText().toString());
            styleProtocolChoice(smbButton, "smb".equals(protocol));
            styleProtocolChoice(sftpButton, "sftp".equals(protocol));
            boolean sftpSelected = "sftp".equals(protocol);
            keyLabel.setVisibility(sftpSelected ? View.VISIBLE : View.GONE);
            keyField.setVisibility(sftpSelected ? View.VISIBLE : View.GONE);
        };
        View.OnClickListener protocolClick = v -> {
            String before = normalizeRemoteProtocol(protocolField.getText().toString());
            String after = v == sftpButton ? "sftp" : "smb";
            protocolField.setText(after);
            if (safe(portField.getText().toString()).trim().isEmpty() || parsePort(portField.getText().toString()) == defaultRemotePort(before)) {
                portField.setText(String.valueOf(defaultRemotePort(after)));
            }
            refreshProtocolUi.run();
        };
        smbButton.setOnClickListener(protocolClick);
        sftpButton.setOnClickListener(protocolClick);
        refreshProtocolUi.run();
        form.addView(label(t("Protocol"), 12, true));
        form.addView(protocolRow);
        addFormField(form, t("Name"), labelField);
        addFormField(form, t("Host"), hostField);
        addFormField(form, t("Port"), portField);
        addFormField(form, t("User"), userField);
        addFormField(form, t("Password"), passwordField);
        keyLabel.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        keyLabel.setPadding(dp(4), dp(10), dp(4), dp(2));
        keyField.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        keyField.setHintTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        keyField.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), Ui.radiusCard(this)));
        keyField.setPadding(dp(12), dp(8), dp(12), dp(8));
        form.addView(keyLabel);
        LinearLayout.LayoutParams keyParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(118));
        keyParams.setMargins(0, 0, 0, dp(2));
        form.addView(keyField, keyParams);
        addFormField(form, t("Start Folder"), startPathField);
        scroller.addView(form);
        panel.addView(scroller, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        Button cancel = toolbarButton("Cancel");
        Button test = toolbarButton("Test");
        Button save = toolbarButton("Save");
        Button connect = toolbarButton("Save & Connect");
        save.setBackground(filledRoundedBg(Ui.color(this, Ui.SURFACE_VARIANT), dp(20)));
        connect.setTextColor(Color.WHITE);
        connect.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        connect.setBackground(filledRoundedBg(Ui.color(this, Ui.PRIMARY), dp(20)));
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(48), 0.9f));
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(0, dp(48), 0.9f);
        testParams.setMargins(dp(8), 0, 0, 0);
        buttons.addView(test, testParams);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(0, dp(48), 1);
        saveParams.setMargins(dp(8), 0, 0, 0);
        buttons.addView(save, saveParams);
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(0, dp(48), 1.15f);
        connectParams.setMargins(dp(8), 0, 0, 0);
        buttons.addView(connect, connectParams);
        LinearLayout.LayoutParams buttonRowParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        buttonRowParams.setMargins(0, dp(8), 0, 0);
        panel.addView(buttons, buttonRowParams);

        cancel.setOnClickListener(v -> dialog.dismiss());
        test.setOnClickListener(v -> {
            if (!validateRemoteHostField(hostField, formError, scroller)) return;
            testRemoteFormConnection(
                normalizeRemoteProtocol(protocolField.getText().toString()),
                hostField.getText().toString(),
                effectiveRemotePort(protocolField.getText().toString(), hostField.getText().toString(), portField.getText().toString()),
                effectiveRemoteUser(hostField.getText().toString(), userField.getText().toString()),
                effectiveRemotePassword(hostField.getText().toString(), passwordField.getText().toString()),
                keyField.getText().toString(),
                effectiveRemoteStartPath(hostField.getText().toString(), startPathField.getText().toString()),
                test,
                formError
            );
        });
        save.setOnClickListener(v -> {
            if (!validateRemoteHostField(hostField, formError, scroller)) return;
            saveConnection(
                normalizeRemoteProtocol(protocolField.getText().toString()),
                labelField.getText().toString(),
                hostField.getText().toString(),
                effectiveRemotePort(protocolField.getText().toString(), hostField.getText().toString(), portField.getText().toString()),
                effectiveRemoteUser(hostField.getText().toString(), userField.getText().toString()),
                effectiveRemotePassword(hostField.getText().toString(), passwordField.getText().toString()),
                effectiveRemoteStartPath(hostField.getText().toString(), startPathField.getText().toString()),
                keyField.getText().toString()
            );
            dialog.dismiss();
        });
        connect.setOnClickListener(v -> {
            if (!validateRemoteHostField(hostField, formError, scroller)) return;
            saveConnection(
                normalizeRemoteProtocol(protocolField.getText().toString()),
                labelField.getText().toString(),
                hostField.getText().toString(),
                effectiveRemotePort(protocolField.getText().toString(), hostField.getText().toString(), portField.getText().toString()),
                effectiveRemoteUser(hostField.getText().toString(), userField.getText().toString()),
                effectiveRemotePassword(hostField.getText().toString(), passwordField.getText().toString()),
                effectiveRemoteStartPath(hostField.getText().toString(), startPathField.getText().toString()),
                keyField.getText().toString()
            );
            connectRemote(
                normalizeRemoteProtocol(protocolField.getText().toString()),
                labelField.getText().toString(),
                hostField.getText().toString(),
                effectiveRemotePort(protocolField.getText().toString(), hostField.getText().toString(), portField.getText().toString()),
                effectiveRemoteUser(hostField.getText().toString(), userField.getText().toString()),
                effectiveRemotePassword(hostField.getText().toString(), passwordField.getText().toString()),
                keyField.getText().toString(),
                effectiveRemoteStartPath(hostField.getText().toString(), startPathField.getText().toString())
            );
            dialog.dismiss();
        });
        attachActionSheetDrag(dialog, panel, handle, headingRow);
        int width = getResources().getDisplayMetrics().widthPixels >= dp(720) ? dp(640) : FrameLayout.LayoutParams.MATCH_PARENT;
        int height = Math.min(getResources().getDisplayMetrics().heightPixels - statusBarHeight(), dp(690) + navigationBarHeight());
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(width, height, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(panel, panelParams);
        showActionSheetDialog(dialog, root, 8, null);
    }

    private void testRemoteFormConnection(String protocol, String host, int port, String user, String password, String privateKey, String startPath, Button testButton, TextView formError) {
        if (testButton != null) {
            testButton.setEnabled(false);
            testButton.setText(t("Testing..."));
        }
        if (formError != null) {
            formError.setText(t("Testing connection..."));
            formError.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
            formError.setVisibility(View.VISIBLE);
        }
        worker.execute(() -> {
            RemoteClient client = null;
            RemoteEndpoint connectedEndpoint = null;
            int itemCount = -1;
            String targetPath = "";
            Exception failure = null;
            try {
                List<RemoteEndpoint> endpoints = prioritizedRemoteEndpoints(remoteEndpointCandidates(protocol, host, port));
                if (endpoints.isEmpty()) throw new IllegalArgumentException(t("Host is required"));
                Exception connectFailure = null;
                for (RemoteEndpoint endpoint : endpoints) {
                    try {
                        client = remoteClientFor(endpoint.protocol);
                        client.connect(endpoint.host, endpoint.port, user, password, privateKey, "");
                        connectedEndpoint = endpoint;
                        break;
                    } catch (Exception ex) {
                        connectFailure = ex;
                        if (client != null) {
                            try {
                                client.close();
                            } catch (Exception ignored) {
                            }
                            client = null;
                        }
                    }
                }
                if (client == null || connectedEndpoint == null) throw connectFailure == null ? new IOException("Remote connect failed") : connectFailure;
                targetPath = safe(startPath).trim();
                if (targetPath.isEmpty()) targetPath = client.pwd();
                List<FileItem> entries;
                try {
                    entries = client.list(targetPath);
                } catch (Exception first) {
                    if (targetPath.startsWith("/")) throw first;
                    targetPath = "/" + targetPath;
                    entries = client.list(targetPath);
                }
                itemCount = entries.size();
            } catch (Exception ex) {
                failure = ex;
            } finally {
                if (client != null) {
                    try {
                        client.close();
                    } catch (Exception ignored) {
                    }
                }
            }
            RemoteEndpoint finalEndpoint = connectedEndpoint;
            int finalItemCount = itemCount;
            String finalTargetPath = targetPath;
            Exception finalFailure = failure;
            main.post(() -> {
                if (testButton != null) {
                    testButton.setEnabled(true);
                    testButton.setText(t("Test"));
                }
                if (formError == null) return;
                formError.setVisibility(View.VISIBLE);
                if (finalFailure == null && finalEndpoint != null) {
                    formError.setTextColor(Ui.color(this, Ui.SECONDARY));
                    formError.setText(t("Connection test succeeded") + ": " + finalEndpoint.host + ":" + finalEndpoint.port + "  " + finalTargetPath + "  " + finalItemCount + " " + t("items"));
                } else {
                    formError.setTextColor(Ui.color(this, Ui.ERROR));
                    formError.setText(t("Connection test failed") + ": " + (finalFailure == null || finalFailure.getMessage() == null ? t("Unknown error") : finalFailure.getMessage()));
                }
            });
        });
    }

    private int parsePort(String value) {
        try {
            int port = Integer.parseInt(value.trim());
            return port > 0 && port <= 65535 ? port : 22;
        } catch (Exception ex) {
            return 22;
        }
    }

    private int parsePositiveInt(String value, int fallback) {
        try {
            int parsed = Integer.parseInt(safe(value).trim());
            return parsed > 0 ? parsed : fallback;
        } catch (Exception ex) {
            return fallback;
        }
    }

    private boolean validateRemoteHostField(EditText hostField, TextView formError, ScrollView scroller) {
        String hostText = hostField == null ? "" : hostField.getText().toString();
        if (!firstRemoteEndpointHost(hostText).trim().isEmpty()) {
            if (formError != null) formError.setVisibility(View.GONE);
            if (hostField != null) hostField.setError(null);
            return true;
        }
        if (formError != null) {
            formError.setText(t("Host is required"));
            formError.setVisibility(View.VISIBLE);
        }
        if (hostField != null) {
            hostField.setError(t("Host is required"));
            hostField.requestFocus();
        }
        if (scroller != null && hostField != null) scroller.post(() -> scroller.smoothScrollTo(0, Math.max(0, hostField.getTop() - dp(56))));
        return false;
    }

    private void connectRemote(String label, String host, int port, String user, String password, String privateKey, String startPath) {
        connectRemote("smb", label, host, port, user, password, privateKey, startPath);
    }

    private void connectRemote(String protocol, String label, String host, int port, String user, String password, String privateKey, String startPath) {
        long loadToken = nextDocumentLoad();
        ReadScope reads = browserReads;
        if (bottomStatus != null) bottomStatus.setText(t("Connecting..."));
        subtitle.setText(t("Connecting..."));
        executeBrowserRead(loadToken, () -> {
            Exception failure = null;
            try {
                List<RemoteEndpoint> endpoints = prioritizedRemoteEndpoints(remoteEndpointCandidates(protocol, host, port));
                String cleanUser = effectiveRemoteUser(host, user);
                String cleanPassword = effectiveRemotePassword(host, password);
                String requested = effectiveRemoteStartPath(host, startPath);
                for (RemoteEndpoint endpoint : endpoints) {
                    ReadScope.checkCurrent();
                    RemoteClient candidate = remoteClientFor(endpoint.protocol);
                    try (ReadScope.Resource resource = reads.track(candidate::abort)) {
                        candidate.connect(endpoint.host, endpoint.port, cleanUser, cleanPassword, privateKey, "");
                        ReadScope.checkCurrent();
                        String pwd = requested.isEmpty() ? candidate.pwd() : normalizeRemoteFolderPath(requested);
                        List<FileItem> entries = requested.isEmpty() && !"smb".equals(endpoint.protocol)
                            ? remoteLocationEntries(pwd) : candidate.list(requested.isEmpty() ? "/" : pwd);
                        ReadScope.checkCurrent();
                        postRead(reads, () -> {
                            if (loadToken != documentLoadToken) return;
                            RemoteClient oldBrowser = sftp;
                            sftp = null;
                            if (oldBrowser != null) remoteWorker.execute(oldBrowser::close);
                            activeRemoteHostSpec = normalizeEndpointSpec(host);
                            rememberActiveRemote(endpoint.protocol, endpoint.host, endpoint.port, cleanUser, cleanPassword, privateKey);
                            rememberSmbShare(requested);
                            remote = true;
                            remoteLabel = label == null || label.isEmpty() ? endpoint.host : label;
                            browseHome = false;
                            currentPath = requested.isEmpty() ? "sftp://locations" : pwd;
                            prepareFolderView();
                            parentPath = requested.isEmpty() ? "" : remoteParent(pwd);
                            loadedSecondaryPath = "";
                            title.setText(remoteLabel);
                            subtitle.setText(requested.isEmpty() ? t("Remote locations") : pwd);
                            pathInput.setText(displayPath(currentPath));
                            disconnectButton.setText(t("Disconnect"));
                            disconnectButton.setEnabled(true);
                            applyContentPreferredView(entries);
                            render(entries);
                            if (!requested.isEmpty()) {
                                String identity = remoteDirectoryCacheKey(pwd);
                                reads.execute(browseWorker, () -> {
                                    if (identity.equals(remoteDirectoryCacheKey(pwd))) writeRemoteDirectorySnapshot(pwd, entries);
                                });
                            }
                            addTransferLog(t("Connected") + ": " + remoteProtocolLabel() + " " + remoteLabel);
                        });
                        return;
                    } catch (Exception error) {
                        ReadScope.checkCurrent();
                        if (!isTransientRemoteFailure(error)) throw error;
                        failure = error;
                    } finally { candidate.abort(); }
                }
                throw failure == null ? new IOException(t("Remote connect failed")) : failure;
            } catch (Exception error) {
                postRead(reads, () -> {
                    if (loadToken != documentLoadToken) return;
                    subtitle.setText(t("Cannot open"));
                    render(errorRows(userFacingRemoteError(error.getMessage())));
                });
            }
        });
    }

    private String normalizeRemoteFolderPath(String path) {
        String clean = normalizeConnectionStartPath(path);
        if (clean.isEmpty()) return "/";
        return clean.startsWith("/") ? clean : "/" + clean;
    }

    private RemoteClient remoteClientFor(String protocol) {
        String clean = normalizeRemoteProtocol(protocol);
        if ("smb".equals(clean)) return new SmbClient();
        if ("ftp".equals(clean)) return new FtpClient(false);
        if ("ftps".equals(clean)) return new FtpClient(true);
        return new SftpClient(this::verifySftpHost);
    }

    private final Object sftpTrustLock = new Object();

    private boolean verifySftpHost(String host, int port, String fingerprint) throws InterruptedException {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return false;
        synchronized (sftpTrustLock) {
            String endpoint = "[" + host.toLowerCase(java.util.Locale.ROOT) + "]:" + port;
            android.content.SharedPreferences pins = getSharedPreferences("sftp-host-keys", MODE_PRIVATE);
            String saved = pins.getString(endpoint, null);
            if (saved != null) return saved.equals(fingerprint);
            java.util.concurrent.CountDownLatch answer = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.atomic.AtomicBoolean approved = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.concurrent.atomic.AtomicReference<AlertDialog> dialog = new java.util.concurrent.atomic.AtomicReference<>();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || answer.getCount() == 0) { answer.countDown(); return; }
                AlertDialog prompt = new AlertDialog.Builder(this)
                        .setTitle("SFTPサーバーの本人確認")
                        .setMessage(endpoint + "\n" + fingerprint + "\n管理者から受け取った指紋と一致しますか？")
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton("一致する・保存して接続", (d, which) -> approved.set(true))
                        .setOnDismissListener(d -> answer.countDown()).create();
                dialog.set(prompt);
                prompt.show();
            });
            try {
                return answer.await(60, java.util.concurrent.TimeUnit.SECONDS) && approved.get()
                        && pins.edit().putString(endpoint, fingerprint).commit();
            } finally {
                answer.countDown();
                runOnUiThread(() -> { if (dialog.get() != null) dialog.get().dismiss(); });
            }
        }
    }

    private void rememberActiveRemote(String protocol, String host, int port, String user, String password, String privateKey) {
        remoteConnectionGeneration++;
        closeThumbnailRemoteClients();
        activeRemoteProtocol = normalizeRemoteProtocol(protocol);
        activeSmbShare = "";
        activeRemoteHost = safe(host).trim();
        activeRemotePort = port > 0 ? port : defaultRemotePort(activeRemoteProtocol);
        activeRemoteUser = safe(user).trim();
        activeRemotePassword = password == null ? "" : password;
        activeRemotePrivateKey = privateKey == null ? "" : privateKey;
    }

    private void clearActiveRemote() {
        remoteConnectionGeneration++;
        closeThumbnailRemoteClients();
        activeRemoteProtocol = "smb";
        activeSmbShare = "";
        activeRemoteHostSpec = "";
        activeRemoteHost = "";
        activeRemotePort = 445;
        activeRemoteUser = "";
        activeRemotePassword = "";
        activeRemotePrivateKey = "";
    }

    private RemoteClient streamRemoteClient() throws Exception {
        synchronized (streamRemoteClientLock) {
            if (streamRemoteClient != null && streamRemoteClient.isConnected()) return streamRemoteClient;
            closeStreamRemoteClientLocked();
            if (activeRemoteHost.isEmpty()) throw new IllegalStateException("Remote stream is not connected.");
            RemoteClient client = connectActiveRemoteClient();
            streamRemoteClient = client;
            return streamRemoteClient;
        }
    }

    private void closeStreamRemoteClient() {
        synchronized (streamRemoteClientLock) {
            closeStreamRemoteClientLocked();
        }
    }

    private void closeStreamRemoteClientLocked() {
        if (streamRemoteClient == null) return;
        try {
            streamRemoteClient.close();
        } catch (Exception ignored) {
        }
        streamRemoteClient = null;
    }

    private void registerPlaybackNetworkReceiver() {
        if (networkReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
            filter.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(playbackNetworkReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(playbackNetworkReceiver, filter);
            }
            networkReceiverRegistered = true;
        } catch (Exception ignored) {
            networkReceiverRegistered = false;
        }
    }

    private void unregisterPlaybackNetworkReceiver() {
        if (!networkReceiverRegistered) return;
        try {
            unregisterReceiver(playbackNetworkReceiver);
        } catch (Exception ignored) {
        }
        networkReceiverRegistered = false;
    }

    private void registerPlaybackCommandReceiver() {
        if (playbackCommandReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(PlaybackKeepAliveService.ACTION_STOP_PLAYBACK);
            ContextCompat.registerReceiver(this, playbackCommandReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
            playbackCommandReceiverRegistered = true;
        } catch (Exception ignored) {
            playbackCommandReceiverRegistered = false;
        }
    }

    private void unregisterPlaybackCommandReceiver() {
        if (!playbackCommandReceiverRegistered) return;
        try {
            unregisterReceiver(playbackCommandReceiver);
        } catch (Exception ignored) {
        }
        playbackCommandReceiverRegistered = false;
    }

    private boolean isNetworkConnected() {
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager == null) return true;
            NetworkInfo info = manager.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception ignored) {
            return true;
        }
    }

    private String currentRemoteNetworkKey() {
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager == null) return "unknown";
            Network network = manager.getActiveNetwork();
            if (network == null) return "offline";
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            LinkProperties links = manager.getLinkProperties(network);
            String transport = capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "vpn"
                : capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "wifi"
                : capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "cellular" : "other";
            String iface = links == null || links.getInterfaceName() == null ? "" : links.getInterfaceName();
            Network vpn = activeVpnNetwork(manager);
            // A VPN can stay up while Wi-Fi changes to cellular, and may remain
            // the default network throughout. Include the underlying transports.
            List<String> underlying = new ArrayList<>();
            for (Network candidate : manager.getAllNetworks()) {
                NetworkCapabilities caps = manager.getNetworkCapabilities(candidate);
                if (caps == null || (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))) continue;
                LinkProperties candidateLinks = manager.getLinkProperties(candidate);
                underlying.add(candidate + ":" + (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "wifi" : "cellular")
                    + ":" + (candidateLinks == null ? "" : safe(candidateLinks.getInterfaceName())));
            }
            Collections.sort(underlying);
            return network + "|" + transport + "|" + iface + "|vpn=" + (vpn == null ? "" : vpn)
                + "|underlying=" + TextUtils.join(",", underlying);
        } catch (Exception ignored) {
            return "unknown";
        }
    }

    private Network activeVpnNetwork(ConnectivityManager manager) {
        if (manager == null) return null;
        try {
            for (Network network : manager.getAllNetworks()) {
                NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
                if (capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return network;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void handleRemoteNetworkBroadcast() {
        String nextKey = currentRemoteNetworkKey();
        if (lastRemoteNetworkKey.isEmpty()) {
            lastRemoteNetworkKey = nextKey;
            return;
        }
        if (lastRemoteNetworkKey.equals(nextKey)) return;
        long token = ++remoteNetworkChangeToken;
        main.postDelayed(() -> {
            if (token != remoteNetworkChangeToken) return;
            String stableKey = currentRemoteNetworkKey();
            if (!nextKey.equals(stableKey) || lastRemoteNetworkKey.equals(stableKey)) return;
            lastRemoteNetworkKey = stableKey;
            browserReads.cancel();
            previewReads.cancel();
            cancelThumbnailReads();
            if (activeImageSession != null) activeImageSession.reads.cancel();
            remoteConnectionGeneration++;
            remoteThumbnailPausedUntil = 0L;
            remoteWorker.execute(() -> {
                closeThumbnailRemoteClients();
                synchronized (browserRemoteOperationLock) {
                    closeBrowserRemoteClient();
                }
                closeStreamRemoteClient();
                Log.d(TAG, "Remote connections invalidated after network route change");
            });
            main.post(() -> {
                    if (!remote || activeRemoteHost.isEmpty()) return;
                    if (!isNetworkConnected()) {
                        subtitle.setText(japaneseUi() ? "オフライン・再接続待ち" : "Offline · waiting for network");
                        return;
                    }
                    if (activeImageSession != null) {
                        activeImageSession.reads = new ReadScope();
                        activeImageSession.nextFolderSearching = false;
                        resumeImagePipeline();
                        if (activeImagePager != null && activeImagePager.getAdapter() != null)
                            activeImagePager.getAdapter().notifyDataSetChanged();
                    }
                    String path = safe(currentPath);
                    if (path.startsWith("/") || "sftp://locations".equals(path)) refreshCurrentLocation();
            });
        }, 700L);
    }

    private RemoteClient browserRemoteClient() throws Exception {
        synchronized (browserRemoteClientLock) {
            if (sftp != null && sftp.isConnected()) return sftp;
            if (activeRemoteHost.isEmpty()) throw new IllegalStateException("Remote is not connected.");
            RemoteClient client = connectActiveRemoteClient();
            sftp = client;
            return sftp;
        }
    }

    private RemoteClient connectActiveRemoteClient() throws Exception {
        String spec = activeRemoteHostSpec == null || activeRemoteHostSpec.trim().isEmpty() ? activeRemoteHost : activeRemoteHostSpec;
        List<RemoteEndpoint> endpoints = prioritizedRemoteEndpoints(remoteEndpointCandidates(activeRemoteProtocol, spec, activeRemotePort));
        if (endpoints.isEmpty() && activeRemoteHost != null && !activeRemoteHost.isEmpty()) {
            endpoints.add(new RemoteEndpoint(activeRemoteProtocol, activeRemoteHost, activeRemotePort));
        }
        Exception failure = null;
        for (RemoteEndpoint endpoint : endpoints) {
            RemoteClient client = remoteClientFor(endpoint.protocol);
            try {
                client.connect(endpoint.host, endpoint.port, activeRemoteUser, activeRemotePassword, activeRemotePrivateKey, "");
                activeRemoteProtocol = endpoint.protocol;
                activeRemoteHost = endpoint.host;
                activeRemotePort = endpoint.port;
                return client;
            } catch (Exception ex) {
                failure = ex;
                try {
                    client.close();
                } catch (Exception ignored) {
                }
            }
        }
        throw failure == null ? new IOException("Remote is not connected.") : failure;
    }

    private List<FileItem> remoteList(String path) throws Exception {
        return withBrowserRemoteRetry(client -> client.list(path));
    }

    private String remotePwd() throws Exception {
        return withBrowserRemoteRetry(RemoteClient::pwd);
    }

    private FileItem remoteStat(String path) throws Exception {
        return withBrowserRemoteRetry(client -> client.stat(path));
    }

    private boolean remoteIsDirectory(String path) throws Exception {
        return withBrowserRemoteRetry(client -> client.isDirectory(path));
    }

    private void remoteDownload(String remotePath, String localPath, RemoteClient.Progress progress, long total) throws Exception {
        withBrowserRemoteRetry(client -> {
            client.download(remotePath, localPath, progress, total);
            return null;
        });
    }

    private void remoteUpload(String localPath, String remotePath, RemoteClient.Progress progress, long total) throws Exception {
        withBrowserRemoteRetry(client -> {
            client.upload(localPath, remotePath, progress, total);
            return null;
        });
    }

    private void remoteMkdir(String path) throws Exception {
        withBrowserRemoteRetry(client -> {
            client.mkdir(path);
            return null;
        });
    }

    private void remoteRename(String from, String to) throws Exception {
        withBrowserRemoteRetry(client -> {
            client.rename(from, to);
            return null;
        });
    }

    private void remoteDelete(String path, boolean directory) throws Exception {
        withBrowserRemoteRetry(client -> {
            client.delete(path, directory);
            return null;
        });
    }

    private void remoteCopyRange(String remotePath, OutputStream output, long start, long length) throws Exception {
        withBrowserRemoteRetry(client -> {
            client.copyRange(remotePath, output, start, length);
            return null;
        });
    }

    private <T> T withBrowserRemoteRetry(RemoteCall<T> call) throws Exception {
        ReadScope.checkCurrent();
        if (ReadScope.current() != null) return scopedRemoteRead(call);
        Exception failure = null;
        synchronized (browserRemoteOperationLock) {
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    return call.run(browserRemoteClient());
                } catch (Exception ex) {
                    failure = ex;
                    if (!isTransientRemoteFailure(ex)) throw ex;
                    pauseRemoteThumbnails();
                    closeBrowserRemoteClient();
                    if (attempt < 2) {
                        try {
                            Thread.sleep(150L * (attempt + 1));
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw interrupted;
                        }
                    }
                }
            }
        }
        throw failure == null ? new IOException("Remote operation failed") : failure;
    }

    private boolean isTransientRemoteFailure(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof java.net.SocketException
                || cursor instanceof java.net.SocketTimeoutException
                || cursor instanceof java.io.EOFException
                || cursor.getClass().getSimpleName().contains("TransportException")) return true;
            String message = cursor.getMessage();
            if (message != null) {
                String clean = message.toLowerCase(Locale.US);
                if (clean.contains("pipe closed")
                    || clean.contains("broken pipe")
                    || clean.contains("socket closed")
                    || clean.contains("connection reset")
                    || clean.contains("connection closed")
                    || clean.contains("connection was closed")
                    || clean.contains("not connected")
                    || clean.contains("transport exception")
                    || clean.contains("network name is no longer available")
                    || clean.contains("network name deleted")
                    || clean.contains("no route to host")
                    || clean.contains("host is unreachable")
                    || clean.contains("failed to connect")
                    || clean.contains("timeout")
                    || clean.contains("timed out")
                    || clean.contains("read timed out")
                    || clean.contains("network is unreachable")
                    || clean.contains("software caused connection abort")) return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private boolean isRemotePathLookupFailure(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            String message = cursor.getMessage();
            if (message != null && message.toLowerCase(Locale.US).contains("the system cannot find the file specified")) return true;
            cursor = cursor.getCause();
        }
        return false;
    }

    private void closeBrowserRemoteClient() {
        synchronized (browserRemoteClientLock) {
            try {
                if (sftp != null) sftp.close();
            } catch (Exception ignored) {
            } finally {
                sftp = null;
            }
        }
    }

    private void closeThumbnailRemoteClients() {
        RemoteClient client;
        while ((client = remoteThumbnailClients.poll()) != null) {
            RemoteClient closing = client;
            ReadScope.closeLater(closing::abort);
        }
    }

    private String normalizeRemoteProtocol(String protocol) {
        String clean = safe(protocol).trim().toLowerCase(Locale.US);
        if (clean.startsWith("smb://") || clean.startsWith("cifs://")) return "smb";
        if (clean.startsWith("ftp://")) return "ftp";
        if (clean.startsWith("ftps://")) return "ftps";
        if (clean.startsWith("sftp://") || clean.startsWith("ssh://")) return "sftp";
        if ("smb".equals(clean) || "cifs".equals(clean) || "ftp".equals(clean) || "ftps".equals(clean) || "sftp".equals(clean)) return "cifs".equals(clean) ? "smb" : clean;
        return "smb";
    }

    private String remoteProtocolFromEndpoint(String protocol, String host) {
        String cleanHost = safe(host).trim().toLowerCase(Locale.US);
        if (cleanHost.startsWith("smb://") || cleanHost.startsWith("cifs://") || cleanHost.startsWith("ftp://") || cleanHost.startsWith("ftps://") || cleanHost.startsWith("sftp://") || cleanHost.startsWith("ssh://")) {
            return normalizeRemoteProtocol(cleanHost);
        }
        return normalizeRemoteProtocol(protocol);
    }

    private List<RemoteEndpoint> remoteEndpointCandidates(String protocol, String hostSpec, int port) {
        List<RemoteEndpoint> endpoints = new ArrayList<>();
        String fallbackProtocol = remoteProtocolFromEndpoint(protocol, hostSpec);
        for (String raw : splitRemoteEndpointSpec(hostSpec)) {
            String endpointProtocol = remoteProtocolFromEndpoint(fallbackProtocol, raw);
            String endpointHost = remoteHostOnly(raw);
            if (endpointHost.isEmpty()) continue;
            int endpointPort = normalizeRemotePort(endpointProtocol, raw, port);
            boolean exists = false;
            for (RemoteEndpoint existing : endpoints) {
                if (existing.protocol.equals(endpointProtocol) && existing.host.equalsIgnoreCase(endpointHost) && existing.port == endpointPort) {
                    exists = true;
                    break;
                }
            }
            if (!exists) endpoints.add(new RemoteEndpoint(endpointProtocol, endpointHost, endpointPort));
        }
        return endpoints;
    }

    private List<RemoteEndpoint> prioritizedRemoteEndpoints(List<RemoteEndpoint> endpoints) {
        if (endpoints == null) return new ArrayList<>();
        if (endpoints.size() < 2) return endpoints;
        List<RemoteEndpoint> ordered = preferredRemoteEndpointOrder(endpoints);
        for (int i = 0; i < ordered.size(); i++) {
            RemoteEndpoint endpoint = ordered.get(i);
            if (!tcpReachable(endpoint, 350)) continue;
            rememberPreferredRemoteEndpoint(ordered, endpoint);
            if (i == 0) return ordered;
            List<RemoteEndpoint> prioritized = new ArrayList<>();
            prioritized.add(endpoint);
            for (int j = 0; j < ordered.size(); j++) {
                if (j != i) prioritized.add(ordered.get(j));
            }
            return prioritized;
        }
        return ordered;
    }

    private List<RemoteEndpoint> preferredRemoteEndpointOrder(List<RemoteEndpoint> endpoints) {
        List<RemoteEndpoint> ordered = new ArrayList<>(endpoints);
        String preferred = prefs().getString(remoteEndpointPreferenceKey(endpoints), "");
        if (preferred == null || preferred.isEmpty()) return ordered;
        for (int i = 0; i < ordered.size(); i++) {
            if (!preferred.equals(remoteEndpointId(ordered.get(i)))) continue;
            if (i > 0) {
                RemoteEndpoint endpoint = ordered.remove(i);
                ordered.add(0, endpoint);
            }
            break;
        }
        return ordered;
    }

    private void rememberPreferredRemoteEndpoint(List<RemoteEndpoint> endpoints, RemoteEndpoint endpoint) {
        if (endpoint == null || endpoints == null || endpoints.isEmpty()) return;
        prefs().edit().putString(remoteEndpointPreferenceKey(endpoints), remoteEndpointId(endpoint)).apply();
    }

    private String remoteEndpointPreferenceKey(List<RemoteEndpoint> endpoints) {
        StringBuilder builder = new StringBuilder("remote_endpoint_pref|");
        NetworkCapabilities capabilities = null;
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager != null) {
                Network network = activeVpnNetwork(manager);
                if (network == null) network = manager.getActiveNetwork();
                capabilities = manager.getNetworkCapabilities(network);
            }
        } catch (Exception ignored) {
        }
        builder.append(capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "vpn" : "direct");
        List<String> endpointIds = new ArrayList<>();
        for (RemoteEndpoint endpoint : endpoints) endpointIds.add(remoteEndpointId(endpoint));
        Collections.sort(endpointIds);
        for (String endpointId : endpointIds) builder.append('|').append(endpointId);
        return builder.toString();
    }

    private String remoteEndpointId(RemoteEndpoint endpoint) {
        return endpoint == null ? "" : endpoint.protocol + "://" + endpoint.host.toLowerCase(Locale.US) + ":" + endpoint.port;
    }

    private boolean tcpReachable(RemoteEndpoint endpoint, int timeoutMs) {
        if (endpoint == null || endpoint.host == null || endpoint.host.trim().isEmpty() || endpoint.port <= 0) return false;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(endpoint.host, endpoint.port), Math.max(250, timeoutMs));
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private List<String> splitRemoteEndpointSpec(String hostSpec) {
        List<String> values = new ArrayList<>();
        String value = safe(hostSpec).trim();
        if (value.isEmpty()) return values;
        for (String part : value.split("[,;\\n]+")) {
            String clean = part.trim();
            if (!clean.isEmpty()) values.add(clean);
        }
        if (values.isEmpty()) values.add(value);
        return values;
    }

    private String normalizeEndpointSpec(String hostSpec) {
        List<String> normalized = new ArrayList<>();
        for (String endpoint : splitRemoteEndpointSpec(hostSpec)) {
            String host = remoteHostOnly(endpoint);
            if (host.isEmpty()) continue;
            int port = remotePortFromEndpoint(endpoint);
            String protocol = remoteProtocolFromEndpoint("smb", endpoint);
            String value = host;
            if (port > 0 && port != defaultRemotePort(protocol)) value += ":" + port;
            if (!normalized.contains(value)) normalized.add(value);
        }
        return TextUtils.join(",", normalized);
    }

    private String firstRemoteEndpointHost(String hostSpec) {
        for (String endpoint : splitRemoteEndpointSpec(hostSpec)) {
            String host = remoteHostOnly(endpoint);
            if (!host.isEmpty()) return host;
        }
        return "";
    }

    private String remoteHostOnly(String host) {
        String value = safe(host).trim();
        if (value.contains("://")) {
            try {
                Uri uri = Uri.parse(value);
                String parsedHost = uri.getHost();
                if (parsedHost != null && !parsedHost.trim().isEmpty()) return parsedHost.trim();
            } catch (Exception ignored) {
            }
        }
        int scheme = value.indexOf("://");
        if (scheme >= 0) value = value.substring(scheme + 3);
        int slash = value.indexOf('/');
        if (slash >= 0) value = value.substring(0, slash);
        int at = value.lastIndexOf('@');
        if (at >= 0) value = value.substring(at + 1);
        if (value.startsWith("[") && value.contains("]:")) {
            return value.substring(0, value.indexOf(']') + 1);
        }
        int colon = value.lastIndexOf(':');
        if (colon > 0 && colon == value.indexOf(':') && colon < value.length() - 1) {
            String maybePort = value.substring(colon + 1);
            if (maybePort.matches("\\d+")) value = value.substring(0, colon);
        }
        return value;
    }

    private int defaultRemotePort(String protocol) {
        String clean = normalizeRemoteProtocol(protocol);
        if ("smb".equals(clean)) return 445;
        if ("ftp".equals(clean) || "ftps".equals(clean)) return 21;
        return 22;
    }

    private int effectiveRemotePort(String protocol, String host, String portText) {
        String cleanProtocol = remoteProtocolFromEndpoint(protocol, host);
        int parsed = parsePort(portText);
        int endpointPort = remotePortFromEndpoint(host);
        if (endpointPort > 0) return endpointPort;
        int originalDefault = defaultRemotePort(protocol);
        if (safe(portText).trim().isEmpty() || parsed == originalDefault) return defaultRemotePort(cleanProtocol);
        return parsed;
    }

    private int normalizeRemotePort(String protocol, String host, int port) {
        int endpointPort = remotePortFromEndpoint(host);
        if (endpointPort > 0) return endpointPort;
        if (port > 0 && port <= 65535) return port;
        return defaultRemotePort(protocol);
    }

    private int remotePortFromEndpoint(String host) {
        String value = safe(host).trim();
        if (value.contains("://")) {
            try {
                int port = Uri.parse(value).getPort();
                if (port > 0 && port <= 65535) return port;
            } catch (Exception ignored) {
            }
        }
        int scheme = value.indexOf("://");
        if (scheme >= 0) value = value.substring(scheme + 3);
        int slash = value.indexOf('/');
        if (slash >= 0) value = value.substring(0, slash);
        int at = value.lastIndexOf('@');
        if (at >= 0 && at < value.length() - 1) value = value.substring(at + 1);
        if (value.startsWith("[") && value.contains("]:")) value = value.substring(value.indexOf(']'));
        int colon = value.lastIndexOf(':');
        if (colon > 0 && colon == value.indexOf(':') && colon < value.length() - 1) {
            try {
                int port = Integer.parseInt(value.substring(colon + 1));
                return port > 0 && port <= 65535 ? port : -1;
            } catch (Exception ignored) {
            }
        }
        return -1;
    }

    private String effectiveRemoteUser(String host, String user) {
        String cleanUser = safe(user).trim();
        if (!cleanUser.isEmpty()) return cleanUser;
        String userInfo = remoteUserInfo(host);
        if (userInfo.isEmpty()) return "";
        int colon = userInfo.indexOf(':');
        String value = colon >= 0 ? userInfo.substring(0, colon) : userInfo;
        return Uri.decode(value == null ? "" : value);
    }

    private String effectiveRemotePassword(String host, String password) {
        String cleanPassword = safe(password);
        if (!cleanPassword.isEmpty()) return cleanPassword;
        String userInfo = remoteUserInfo(host);
        int colon = userInfo.indexOf(':');
        if (colon < 0 || colon >= userInfo.length() - 1) return "";
        String value = userInfo.substring(colon + 1);
        return Uri.decode(value == null ? "" : value);
    }

    private String remoteUserInfo(String host) {
        String value = safe(host).trim();
        if (value.contains("://")) {
            try {
                String userInfo = Uri.parse(value).getEncodedUserInfo();
                return userInfo == null ? "" : userInfo;
            } catch (Exception ignored) {
            }
        }
        int scheme = value.indexOf("://");
        if (scheme >= 0) value = value.substring(scheme + 3);
        int slash = value.indexOf('/');
        if (slash >= 0) value = value.substring(0, slash);
        int at = value.lastIndexOf('@');
        return at > 0 ? value.substring(0, at) : "";
    }

    private String effectiveRemoteStartPath(String host, String startPath) {
        String cleanStartPath = safe(startPath).trim();
        if (!cleanStartPath.isEmpty()) return normalizeConnectionStartPath(cleanStartPath);
        String value = safe(host).trim();
        if (!value.contains("://")) return "";
        try {
            String path = Uri.parse(value).getPath();
            return normalizeConnectionStartPath(path == null ? "" : path);
        } catch (Exception ignored) {
            return "";
        }
    }

    private String remoteProtocolLabel() {
        return sftp == null ? "SMB" : sftp.protocol().toUpperCase(Locale.US);
    }

    private FileItem remoteFileForStartPath(String startPath) {
        String requested = safe(startPath).trim();
        if (requested.isEmpty()) return null;
        FileItem item = remoteFileForExactPath(requested);
        if (item == null && !requested.startsWith("/")) item = remoteFileForExactPath("/" + requested);
        return item != null && !item.directory ? item : null;
    }

    private FileItem remoteFileForExactPath(String path) {
        try {
            return remoteStat(path);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String preferredRemoteStartPath(String startPath) throws Exception {
        String requested = safe(startPath).trim();
        if (!requested.isEmpty()) {
            if (remoteIsDirectory(requested)) return requested;
            if (!requested.startsWith("/") && remoteIsDirectory("/" + requested)) return "/" + requested;
        }
        return remotePwd();
    }

    private List<FileItem> remoteLocationEntries(String pwd) {
        List<FileItem> entries = new ArrayList<>();
        long now = System.currentTimeMillis();
        if ("smb".equals(normalizeRemoteProtocol(activeRemoteProtocol))) {
            if (!activeSmbShare.isEmpty()) addRemoteLocation(entries, remoteTitle(activeSmbShare), activeSmbShare, now);
            addRemoteLocation(entries, t("All shares"), "/", now);
            return entries;
        }
        addRemoteLocation(entries, t("Home folder"), pwd, now);
        return dedupeRemoteLocations(entries);
    }

    private void addRemoteLocation(List<FileItem> entries, String name, String path, long modified) {
        if (path == null || path.trim().isEmpty()) return;
        entries.add(new FileItem(name, path, true, 0, modified));
    }

    private List<FileItem> dedupeRemoteLocations(List<FileItem> entries) {
        List<FileItem> result = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (FileItem item : entries) {
            if (item.path == null || seen.contains(item.path)) continue;
            seen.add(item.path);
            result.add(item);
        }
        return result;
    }

    private void disconnect() {
        nextDocumentLoad();
        stopActiveRemotePlayback();
        ReadScope.closeLater(this::closeBrowserRemoteClient);
        ReadScope.closeLater(this::closeStreamRemoteClient);
        clearActiveRemote();
        disconnectButton.setText(t("Offline"));
        disconnectButton.setEnabled(false);
        openInitialLocation();
    }

    private void stopActiveRemotePlayback() {
        remotePlaybackOpenToken++;
        boolean remoteAudio = hasActiveRemoteAudio();
        if (remoteAudio) stopActiveAudio();
        if (hasActiveRemoteVideo()) stopActiveVideo();
        closeRemoteStreamServer();
        ReadScope.closeLater(this::closeStreamRemoteClient);
    }

    private void handleRemoteStreamFailure(FileItem item, Exception ex) {
        Log.w(TAG, "Stopping remote playback after stream failure: " + ex.getClass().getSimpleName());
        main.post(() -> {
            if (!hasActiveRemotePlayback()) return;
            if (item != null && !isActiveRemotePlaybackItem(item)) return;
            Toast.makeText(this, t("Disconnected") + ": " + (item == null ? t("Remote") : item.name), Toast.LENGTH_LONG).show();
            stopActiveRemotePlayback();
        });
    }

    private boolean hasActiveRemotePlayback() {
        return hasActiveRemoteAudio() || hasActiveRemoteVideo() || !remoteStreamItems.isEmpty();
    }

    private boolean hasActiveRemoteAudio() {
        return activeAudioItem != null && (
            safe(activeAudioPositionKey).startsWith("sftp:")
                || safe(activeAudioUri == null ? "" : activeAudioUri.toString()).contains("/sftp/")
        );
    }

    private boolean hasActiveRemoteVideo() {
        return safe(activeVideoPositionKey).startsWith("sftp:");
    }

    private boolean isActiveRemotePlaybackItem(FileItem item) {
        if (item == null || item.path == null) return true;
        if (activeAudioItem != null && item.path.equals(activeAudioItem.path)) return true;
        if (activeVideoItem != null && item.path.equals(activeVideoItem.path)) return true;
        return false;
    }

    private long nextDocumentLoad() {
        documentLoadToken++;
        browserReads.cancel();
        browserReads = new ReadScope();
        cancelThumbnailReads();
        previewReads.cancel();
        previewReads = new ReadScope();
        remotePlaybackOpenToken++;
        return documentLoadToken;
    }

    private void cancelThumbnailReads() {
        thumbnailReads.cancel();
        thumbnailReads = new ReadScope();
        thumbnailTargets.clear();
        thumbnailLoading.clear();
    }

    private void cancelThumbnail(ImageView target) {
        ReadScope reads = thumbnailTargets.remove(target);
        if (reads != null) reads.cancel();
    }

    private ReadScope beginPreviewRead() {
        browserReads.cancel();
        previewReads.cancel();
        cancelThumbnailReads();
        previewReads = new ReadScope();
        return previewReads;
    }

    private void postRead(ReadScope reads, Runnable action) {
        main.post(() -> { if (!reads.isCancelled() && !isDestroyed() && !isFinishing()) action.run(); });
    }

    private android.os.CancellationSignal currentReadSignal() throws IOException {
        ReadScope.checkCurrent();
        ReadScope reads = ReadScope.current();
        android.os.CancellationSignal signal = new android.os.CancellationSignal();
        if (reads != null) reads.track(signal::cancel);
        return signal;
    }

    private InputStream openReadStream(Uri uri) throws Exception {
        ReadScope.checkCurrent();
        ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(uri, "r", currentReadSignal());
        if (descriptor == null) throw new IOException("Cannot open document");
        InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(descriptor);
        ReadScope reads = ReadScope.current();
        if (reads == null) return input;
        ReadScope.Resource resource = reads.track(input);
        return new java.io.FilterInputStream(input) {
            @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                ReadScope.checkCurrent();
                int result = super.read(bytes, offset, length);
                ReadScope.checkCurrent();
                return result;
            }
            @Override public void close() { resource.close(); }
        };
    }

    private void executeBrowserRead(long token, Runnable action) {
        ReadScope reads = browserReads;
        final boolean[] finished = {false};
        main.postDelayed(() -> {
            if (finished[0] || reads.isCancelled() || token != documentLoadToken) return;
            reads.cancel();
            subtitle.setText(t("Connection timed out"));
            if (!hasRealRows(lastEntries)) render(errorRows(t("Connection timed out")));
        }, 20_000L);
        if (!reads.execute(browseWorker, () -> {
            try { action.run(); }
            finally { main.post(() -> finished[0] = true); }
        })) {
            finished[0] = true;
            render(errorRows(t("Cannot open")));
        }
    }

    private <T> T scopedRemoteRead(RemoteCall<T> call) throws Exception {
        ReadScope reads = ReadScope.current();
        // Capture identity before any blocking call. A cancelled screen cannot switch accounts mid-read.
        String protocol = activeRemoteProtocol, hostSpec = activeRemoteHostSpec, host = activeRemoteHost;
        int port = activeRemotePort;
        String user = activeRemoteUser, password = activeRemotePassword, key = activeRemotePrivateKey;
        List<RemoteEndpoint> endpoints = remoteEndpointCandidates(protocol, hostSpec.isEmpty() ? host : hostSpec, port);
        Exception failure = null;
        for (RemoteEndpoint endpoint : endpoints) {
            ReadScope.checkCurrent();
            RemoteClient client = remoteClientFor(endpoint.protocol);
            try (ReadScope.Resource resource = reads.track(client::abort)) {
                client.connect(endpoint.host, endpoint.port, user, password, key, "");
                ReadScope.checkCurrent();
                T value = call.run(client);
                ReadScope.checkCurrent();
                return value;
            } catch (Exception error) {
                ReadScope.checkCurrent();
                if (!isTransientRemoteFailure(error)) throw error;
                failure = error;
            } finally { client.abort(); }
        }
        throw failure == null ? new IOException("Remote is not connected") : failure;
    }

    private void openInitialLocation() {
        showStartPage();
    }

    private void showStartPage() {
        nextDocumentLoad();
        remote = false;
        browseHome = true;
        currentPath = "filehub://start";
        parentPath = "";
        loadedSecondaryPath = "";
        title.setText("FILNIO");
        subtitle.setText("");
        pathInput.setText(t("Home"));
        resetFileSelection();
        thumbnailMode = true;
        gridMode = true;
        List<FileItem> entries = new ArrayList<>();
        if (!hasSharedFileAccess()) {
            entries.add(new FileItem(t("Allow file access"), "action://grant-all-files", true, 0, 0));
        }
        addHomeSection(entries, t("Recent files"));
        addHomeRecentCarousel(entries);
        addHomeSection(entries, t("This device"));
        addQuickAccess(entries, t("Internal storage"), Environment.getExternalStorageDirectory().getAbsolutePath());
        addQuickAccess(entries, t("Downloads"), Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath());
        addHomeSection(entries, t("File types"));
        entries.add(new FileItem(t("Images"), "media://images", true, 0, System.currentTimeMillis()));
        entries.add(new FileItem(t("Videos"), "media://videos", true, 0, System.currentTimeMillis()));
        entries.add(new FileItem(t("Audio"), "media://audio", true, 0, System.currentTimeMillis()));
        entries.add(new FileItem(t("Documents"), "filter://documents", true, 0, System.currentTimeMillis()));
        entries.add(new FileItem(t("Starred"), "action://favorites", true, 0, System.currentTimeMillis()));
        addHomeSection(entries, t("Connections"));
        entries.add(new FileItem(t("Google Drive"), "action://drive", true, 0, System.currentTimeMillis()));
        entries.add(new FileItem(t("Remote servers"), "action://sftp", true, 0, System.currentTimeMillis()));
        if (!activeRemoteHost.isEmpty()) entries.add(new FileItem((remoteLabel.isEmpty() ? activeRemoteHost : remoteLabel) + (japaneseUi() ? " · 接続中" : " · Connected"), "sftp://locations", true, 0, 0));
        for (String encoded : savedConnections()) {
            String[] parts = parseConnection(encoded);
            if (parts == null) continue;
            entries.add(new FileItem(parts[0], "remote-saved://" + Uri.encode(encoded), true, 0, 0));
        }

        entries.add(new FileItem(t("Transfers"), "action://transfers", true, 0, System.currentTimeMillis()));
        render(entries);
    }

    private void addHomeSection(List<FileItem> entries, String label) {
        entries.add(new FileItem(label, "section://" + encodeToken(label), true, 0, System.currentTimeMillis()));
    }

    private void addHomeRecentCarousel(List<FileItem> entries) {
        entries.add(new FileItem(t("Recent files"), "action://recent-carousel", true, 0, System.currentTimeMillis()));
    }

    private void addHomeRecentEntries(List<FileItem> entries) {
        int added = 0;
        for (String recent : recentList()) {
            String[] parts = recent.split("\\|", 6);
            if (parts.length < 6) continue;
            String location = parts[1];
            String remoteName = decodeToken(parts[2]);
            boolean directory = "dir".equals(parts[3]);
            String name = decodeToken(parts[4]);
            String path = decodeToken(parts[5]);
            if (path.isEmpty()) continue;
            String label = name == null || name.trim().isEmpty() ? new File(path).getName() : name;
            if (label == null || label.trim().isEmpty()) label = path;
            entries.add(new FileItem(label, "recent://" + encodeToken(recent), directory, 0, System.currentTimeMillis())
                .withDetail(recentDisplayPath(location, remoteName, path)));
            added++;
            if (added >= 6) break;
        }
        if (added == 0) entries.add(new FileItem(t("No recent items yet"), "action://recent", true, 0, System.currentTimeMillis()));
    }

    private String recentDisplayPath(String location, String remoteName, String path) {
        if (path == null || path.isEmpty()) return "";
        if (path.startsWith("content://")) return t("Google Drive");
        if ("remote".equals(location)) {
            String label = remoteName == null || remoteName.trim().isEmpty() ? t("Remote") : remoteName.trim();
            return label + "  ›  " + path;
        }
        return displayPath(path);
    }

    private void saveLastLocation(String path, String label) {
        if (path == null || path.isEmpty() || path.startsWith("filehub://")) return;
        if (path.startsWith("remote://") || path.startsWith("remote-saved://") || path.startsWith("action://")) return;
        if (remote) return;
        prefs().edit()
            .putString(PREF_LAST_LOCATION, path)
            .putString(PREF_LAST_LABEL, label == null ? "" : label)
            .apply();
    }

    private void addQuickAccess(List<FileItem> entries, String name, String path) {
        File file = new File(path);
        if (file.exists()) entries.add(new FileItem(name, path, true, 0, file.lastModified()));
    }

    private String displayPath(String path) {
        if (path == null || path.isEmpty()) return "";
        if (path.startsWith("media://")) return t(mediaTitle(path.substring("media://".length())));
        if ("sftp://locations".equals(path)) return (remoteLabel == null || remoteLabel.isEmpty() ? t("Remote") : remoteLabel) + "  ›  " + t("Remote locations");
        if ("remote://servers".equals(path)) return t("Remote servers");
        if (path.startsWith("remote-saved://")) return t("Saved remote");
        if (path.startsWith("content://")) return t("Google Drive");
        File rootDir = Environment.getExternalStorageDirectory();
        String rootPath = rootDir.getAbsolutePath();
        if (path.equals("/sdcard")) return t("Internal storage");
        if (path.startsWith("/sdcard/")) path = rootPath + path.substring("/sdcard".length());
        if (path.equals(rootPath)) return t("Internal storage");
        if (path.startsWith(rootPath + File.separator)) {
            String relative = path.substring(rootPath.length() + 1).replace(File.separatorChar, '›');
            return t("Internal storage") + "  ›  " + relative.replace("›", "  ›  ");
        }
        if (remote) return (remoteLabel == null || remoteLabel.isEmpty() ? t("Remote") : remoteLabel) + "  ›  " + path;
        return path;
    }

    private String localTitle(File dir, String requestedLabel) {
        if (dir == null) return t("Internal storage");
        String rootPath = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (dir.getAbsolutePath().equals(rootPath)) return t("Internal storage");
        if (dir.getAbsolutePath().equals(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath())) return t("Downloads");
        String name = dir.getName();
        if (name != null && !name.isEmpty()) return name;
        if (requestedLabel != null && !requestedLabel.isEmpty()) return requestedLabel;
        return t("Internal storage");
    }

    private void openPath(String path, String label) {
        if (path == null || path.isEmpty()) return;
        if (path.startsWith("section://")) return;
        if (path.startsWith("recent://")) {
            openRecent(decodeToken(path.substring("recent://".length())));
            return;
        }
        recordNavigation(path);
        if ("filehub://start".equals(path)) {
            showStartPage();
            return;
        }
        if ("sftp://locations".equals(path)) {
            showRemoteLocations();
            return;
        }
        if ("media://all".equals(path)) {
            openMediaLibrary("all");
            return;
        }
        if ("media://images".equals(path)) {
            openMediaLibrary("images");
            return;
        }
        if ("media://videos".equals(path)) {
            openMediaLibrary("videos");
            return;
        }
        if ("media://audio".equals(path)) {
            openMediaLibrary("audio");
            return;
        }
        if ("action://images".equals(path)) {
            openMediaLibrary("images");
            return;
        }
        if ("action://videos".equals(path)) {
            openMediaLibrary("videos");
            return;
        }
        if ("action://audio".equals(path)) {
            openMediaLibrary("audio");
            return;
        }
        if ("filter://documents".equals(path)) {
            openDocumentLibrary();
            return;
        }
        if ("action://recent".equals(path)) {
            showRecents();
            return;
        }
        if ("action://favorites".equals(path)) {
            showFavorites();
            return;
        }
        if ("action://sftp".equals(path)) {
            showSftpHub();
            return;
        }
        if ("action://new-remote".equals(path)) {
            showConnectDialog("", "", "");
            return;
        }
        if ("action://test-remotes".equals(path)) {
            testSavedConnections(savedConnections());
            return;
        }
        if ("action://remove-remotes".equals(path)) {
            showRemoveConnections(savedConnections());
            return;
        }
        if (path.startsWith("remote-saved://")) {
            String encoded = Uri.decode(path.substring("remote-saved://".length()));
            String[] parts = parseConnection(encoded);
            if (parts != null) connectSavedConnection(parts);
            return;
        }
        if ("action://server-config".equals(path)) {
            editServersTextFile();
            return;
        }
        if ("action://drive".equals(path)) {
            openLastCloudFolder();
            return;
        }
        if ("action://drive-renew".equals(path)) {
            renewDocumentPermission(documentPermissionFolder, documentPermissionLabel);
            return;
        }
        if ("action://transfers".equals(path)) {
            showTransfers();
            return;
        }
        if ("action://clear-filters".equals(path)) {
            clearFilters();
            return;
        }
        if ("action://refresh-current".equals(path)) {
            refreshByUser();
            return;
        }
        if ("action://grant-all-files".equals(path)) {
            if (Build.VERSION.SDK_INT < 30) showLegacyStorageAccess();
            else openAllFilesSettings();
            return;
        }
        if (path.startsWith("content://")) {
            openDocumentFolder(Uri.parse(path), label);
            return;
        }
        if (isLocalDevicePath(path)) {
            File local = new File(path);
            if (local.isFile()) {
                openLocalFileFromPath(local);
                return;
            }
            openLocal(path, label);
            return;
        }
        if (!remote) {
            File local = new File(path);
            if (local.isFile()) {
                openLocalFileFromPath(local);
                return;
            }
        }
        if (remote) openRemote(path, label);
        else openLocal(path, label);
    }

    private boolean isLocalDevicePath(String path) {
        if (path == null || path.isEmpty()) return false;
        String clean = path.replace('\\', '/');
        String rootPath = Environment.getExternalStorageDirectory().getAbsolutePath().replace('\\', '/');
        return clean.equals("/sdcard")
            || clean.startsWith("/sdcard/")
            || clean.equals(rootPath)
            || clean.startsWith(rootPath + "/")
            || clean.equals("/storage/emulated/0")
            || clean.startsWith("/storage/emulated/0/");
    }

    private void refreshByUser() {
        if (currentDocumentFolder() && !resultView && safe(currentPath).startsWith("content://")) {
            openDocumentFolder(Uri.parse(currentPath), title == null ? "" : title.getText().toString(), true);
        } else {
            refreshCurrentLocation();
        }
    }

    private void refreshCurrentLocation() {
        String path = safe(currentPath);
        String label = title == null ? "" : title.getText().toString();
        resetFileSelection();
        if (resultView && resultBasePath != null && !resultBasePath.isEmpty()) {
            openLocal(resultBasePath, resultBaseLabel);
            return;
        }
        if (path.isEmpty() || "filehub://start".equals(path)) {
            showStartPage();
            return;
        }
        if ("sftp://locations".equals(path)) {
            showRemoteLocations();
            return;
        }
        if ("remote://servers".equals(path)) {
            showSftpHub();
            return;
        }
        if (path.startsWith("media://")) {
            String kind = path.substring("media://".length());
            openMediaLibrary(kind.isEmpty() ? "all" : kind);
            return;
        }
        if (path.startsWith("content://")) {
            openDocumentFolder(Uri.parse(path), label);
            return;
        }
        if (remote) {
            openRemote(path, label);
            return;
        }
        openLocal(path, label);
    }

    private void recordNavigation(String nextPath) {
        if (navigatingHistory || currentPath == null || currentPath.isEmpty() || currentPath.equals(nextPath)) return;
        backHistory.add(new NavEntry(currentPath, title == null ? "" : title.getText().toString(), remote, remoteLabel));
        while (backHistory.size() > 80) backHistory.remove(0);
        forwardHistory.clear();
    }

    private void navigateHistory(int direction) {
        List<NavEntry> source = direction < 0 ? backHistory : forwardHistory;
        List<NavEntry> target = direction < 0 ? forwardHistory : backHistory;
        if (source.isEmpty()) {
            Toast.makeText(this, t(direction < 0 ? "No back history" : "No forward history"), Toast.LENGTH_SHORT).show();
            return;
        }
        NavEntry entry = source.remove(source.size() - 1);
        target.add(new NavEntry(currentPath, title == null ? "" : title.getText().toString(), remote, remoteLabel));
        navigatingHistory = true;
        try {
            openNavEntry(entry);
        } finally {
            navigatingHistory = false;
        }
    }

    private void returnToResultSource() {
        if (!resultView || resultBasePath == null || resultBasePath.isEmpty()) {
            Toast.makeText(this, t("Not in a result list"), Toast.LENGTH_SHORT).show();
            return;
        }
        openLocal(resultBasePath, resultBaseLabel == null || resultBaseLabel.isEmpty() ? new File(resultBasePath).getName() : resultBaseLabel);
    }

    private void openNavEntry(NavEntry entry) {
        if (entry.remote) {
            if (!remote || !safe(remoteLabel).equals(entry.remoteLabel)) {
                Toast.makeText(this, t("Connect remote") + ": " + entry.remoteLabel, Toast.LENGTH_LONG).show();
                showSftpHub();
                return;
            }
            openRemote(entry.path, entry.label);
        } else if (entry.path.startsWith("content://")) {
            openDocumentFolder(Uri.parse(entry.path), entry.label);
        } else if (entry.path.startsWith("media://") || entry.path.startsWith("action://") || "filehub://start".equals(entry.path)) {
            openPath(entry.path, entry.label);
        } else {
            openLocal(entry.path, entry.label);
        }
    }

    private void openLocal(String path, String label) {
        long loadToken = nextDocumentLoad();
        ReadScope reads = browserReads;
        if (shouldReturnHomeForLocal(path)) {
            showStartPage();
            return;
        }
        resultView = false;
        browseHome = false;
        resultBasePath = "";
        resultBaseLabel = "";
        executeBrowserRead(loadToken, () -> {
            File dir = new File(path);
            File[] files = dir.listFiles();
            if (files == null) {
                postRead(reads, () -> {
                    if (loadToken == documentLoadToken) showFolderAccessError(path);
                });
                return;
            }
            List<FileItem> entries = new ArrayList<>();
            for (File file : files) {
                entries.add(new FileItem(file.getName(), file.getAbsolutePath(), file.isDirectory(), file.length(), file.lastModified()));
            }
            Collections.sort(entries, (a, b) -> {
                if (a.directory != b.directory) return a.directory ? -1 : 1;
                return compareItems(a, b);
            });
            postRead(reads, () -> {
                if (loadToken != documentLoadToken) return;
                remote = false;
                currentPath = dir.getAbsolutePath();
                prepareFolderView();
                loadedSecondaryPath = "";
                File parent = dir.getParentFile();
                parentPath = parent == null ? currentPath : parent.getAbsolutePath();
                title.setText(localTitle(dir, label));
                subtitle.setText(currentPath);
                pathInput.setText(displayPath(currentPath));
                resetFileSelection();
                addRecent("Folder", true, title.getText().toString(), currentPath);
                saveLastLocation(currentPath, title.getText().toString());
                applyContentPreferredView(entries);
                render(entries);
            });
        });
    }

    private void applyContentPreferredView(List<FileItem> entries) {
        Integer preferred = folderViewDefault();
        if (preferred != null) { applyViewModeFlags(preferred); return; }
        if (bookshelfMode) return;
        if (entries == null || entries.isEmpty()) return;
        int files = 0;
        int audio = 0;
        int visual = 0;
        for (FileItem entry : entries) {
            if (entry.directory) continue;
            files++;
            if (isAudio(entry.name)) audio++;
            else if (isImage(entry.name) || isVideo(entry.name)) visual++;
        }
        if (files == 0) return;
        if (audio > 0 && audio * 2 >= files) {
            thumbnailMode = true;
            gridMode = false;
            updateViewButtonIcon();
        } else if (visual > 0 && visual * 2 >= files) {
            thumbnailMode = true;
            gridMode = true;
            updateViewButtonIcon();
        }
    }

    private void openMediaLibrary() {
        openMediaLibrary("all");
    }

    private void openDocumentLibrary() {
        long loadToken = nextDocumentLoad();
        remote = false;
        browseHome = false;
        worker.execute(() -> {
            List<FileItem> entries = new ArrayList<>();
            Set<String> seenPaths = new HashSet<>();
            Uri base = MediaStore.Files.getContentUri("external");
            String[] projection = {
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MEDIA_TYPE
            };
            String selection = MediaStore.Files.FileColumns.MEDIA_TYPE + "=?";
            String[] args = {String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_NONE)};
            try (Cursor cursor = getContentResolver().query(
                base,
                projection,
                selection,
                args,
                MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC"
            )) {
                if (cursor != null) {
                    int idIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID);
                    int nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME);
                    int sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE);
                    int modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED);
                    while (cursor.moveToNext() && entries.size() < 2000) {
                        String name = cursor.getString(nameIndex);
                        if (!isDocumentLibraryName(name)) continue;
                        long id = cursor.getLong(idIndex);
                        long size = cursor.getLong(sizeIndex);
                        long modified = cursor.getLong(modifiedIndex) * 1000L;
                        Uri itemUri = ContentUris.withAppendedId(base, id);
                        String uri = itemUri.toString();
                        if (seenPaths.add(documentSignature(name, size, modified))) {
                            seenPaths.add(uri);
                            entries.add(new FileItem(name, uri, false, size, modified));
                        }
                    }
                }
            } catch (Exception error) {
                Log.w(TAG, "Document library query failed: " + error.getClass().getSimpleName());
            }
            scanDocumentTree(Environment.getExternalStorageDirectory(), entries, seenPaths);
            main.post(() -> {
                if (loadToken != documentLoadToken) return;
                currentPath = "media://documents";
                loadedSecondaryPath = "";
                parentPath = "";
                title.setText(t("Documents"));
                subtitle.setText(t("PDF, text, Office"));
                pathInput.setText(t("Documents"));
                resetFileSelection();
                typeFilter = "all";
                if (!bookshelfMode) {
                    thumbnailMode = true;
                    gridMode = false;
                }
                updateViewButtonIcon();
                render(entries);
                if (entries.isEmpty()) {
                    Toast.makeText(this, t("No documents found"), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void scanDocumentTree(File rootFolder, List<FileItem> entries, Set<String> seenPaths) {
        if (rootFolder == null || entries == null || seenPaths == null) return;
        ArrayDeque<File> folders = new ArrayDeque<>();
        folders.add(rootFolder);
        int visited = 0;
        while (!folders.isEmpty() && entries.size() < 5000 && visited < 100000) {
            File folder = folders.removeFirst();
            File[] children;
            try {
                children = folder.listFiles();
            } catch (Exception ignored) {
                continue;
            }
            if (children == null) continue;
            for (File child : children) {
                visited++;
                if (child == null) continue;
                if (child.isDirectory()) {
                    String name = child.getName();
                    if ("data".equalsIgnoreCase(name) || "obb".equalsIgnoreCase(name)) {
                        File parent = child.getParentFile();
                        if (parent != null && "Android".equalsIgnoreCase(parent.getName())) continue;
                    }
                    if (showHidden || !name.startsWith(".")) folders.addLast(child);
                } else if (isDocumentLibraryName(child.getName())) {
                    String path = child.getAbsolutePath();
                    String signature = documentSignature(child.getName(), child.length(), child.lastModified());
                    if (seenPaths.add(signature)) {
                        seenPaths.add(path);
                        entries.add(new FileItem(child.getName(), path, false, child.length(), child.lastModified()));
                    }
                }
                if (entries.size() >= 5000 || visited >= 100000) break;
            }
        }
    }

    private String documentSignature(String name, long size, long modified) {
        return "document:" + safe(name).toLowerCase(Locale.US) + "|" + size + "|" + modified;
    }

    private boolean isDocumentLibraryName(String name) {
        return name != null && (
            isPdf(name)
                || isOfficeDocument(name)
                || isEpub(name)
                || isText(name)
                || isHtml(name)
        );
    }

    private void openMediaLibrary(String kind) {
        long loadToken = nextDocumentLoad();
        remote = false;
        browseHome = false;
        worker.execute(() -> {
            List<FileItem> entries = new ArrayList<>();
            Uri uri = MediaStore.Files.getContentUri("external");
            String[] projection = {
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MEDIA_TYPE
            };
            String selection;
            String[] args;
            if ("images".equals(kind)) {
                selection = MediaStore.Files.FileColumns.MEDIA_TYPE + "=?";
                args = new String[] {String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE)};
            } else if ("videos".equals(kind)) {
                selection = MediaStore.Files.FileColumns.MEDIA_TYPE + "=?";
                args = new String[] {String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)};
            } else if ("audio".equals(kind)) {
                selection = MediaStore.Files.FileColumns.MEDIA_TYPE + "=?";
                args = new String[] {String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO)};
            } else {
                selection = MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (?,?,?)";
                args = new String[] {
                    String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE),
                    String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO),
                    String.valueOf(MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO)
                };
            }
            try (Cursor cursor = getContentResolver().query(uri, projection, selection, args, MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC")) {
                if (cursor != null) {
                    int nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME);
                    int dataIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA);
                    int sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE);
                    int modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED);
                    while (cursor.moveToNext() && entries.size() < 1000) {
                        String name = cursor.getString(nameIndex);
                        String data = cursor.getString(dataIndex);
                        long size = cursor.getLong(sizeIndex);
                        long modified = cursor.getLong(modifiedIndex) * 1000L;
                        if (name == null || name.isEmpty()) name = data == null ? "media" : new File(data).getName();
                        entries.add(new FileItem(name, data == null ? "" : data, false, size, modified));
                    }
                }
                main.post(() -> {
                    if (loadToken != documentLoadToken) return;
                    currentPath = "all".equals(kind) ? "media://all" : "media://" + kind;
                    loadedSecondaryPath = "";
                    parentPath = "";
                    String screenTitle = t(mediaTitle(kind));
                    title.setText(screenTitle);
                    subtitle.setText(t("Media library"));
                    pathInput.setText(mediaBreadcrumb(kind));
                    resetFileSelection();
                    if (!bookshelfMode || "audio".equals(kind)) {
                        thumbnailMode = true;
                        gridMode = !"audio".equals(kind);
                        bookshelfMode = false;
                    }
                    updateViewButtonIcon();
                    saveLastLocation(currentPath, title.getText().toString());
                    render(entries);
                    if (entries.isEmpty()) Toast.makeText(this, t("No media visible. Check media permission."), Toast.LENGTH_LONG).show();
                });
            } catch (Exception ex) {
                main.post(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void openRemote(String path, String label) {
        long loadToken = nextDocumentLoad();
        ReadScope reads = browserReads;
        long openStartedAt = android.os.SystemClock.elapsedRealtime();
        if ("sftp://locations".equals(path)) {
            showRemoteLocations();
            return;
        }
        boolean samePathRefresh = remote && safe(currentPath).equals(path) && hasRealRows(lastEntries);
        rememberSmbShare(path);
        remote = true;
        browseHome = false;
        currentPath = path;
        prepareFolderView();
        loadedSecondaryPath = "";
        parentPath = remoteParent(path);
        title.setText(label == null || label.isEmpty() ? remoteTitle(path) : label);
        subtitle.setText(t("Loading"));
        pathInput.setText(displayPath(path));
        resetFileSelection();
        if (!samePathRefresh) render(loadingRows());
        executeBrowserRead(loadToken, () -> {
            try {
                List<FileItem> cachedEntries = readRemoteDirectorySnapshot(path);
                if (!cachedEntries.isEmpty()) {
                    postRead(reads, () -> {
                        if (loadToken != documentLoadToken || !safe(currentPath).equals(path)) return;
                        subtitle.setText(path);
                        applyContentPreferredView(cachedEntries);
                        render(cachedEntries);
                        Log.d(TAG, "Remote folder snapshot rendered in " + (android.os.SystemClock.elapsedRealtime() - openStartedAt) + "ms; rows=" + cachedEntries.size());
                    });
                }
                List<FileItem> entries = remoteList(path);
                writeRemoteDirectorySnapshot(path, entries);
                postRead(reads, () -> {
                    if (loadToken != documentLoadToken) return;
                    browseHome = false;
                    currentPath = path;
                    loadedSecondaryPath = "";
                    parentPath = remoteParent(path);
                    title.setText(label == null || label.isEmpty() ? remoteLabel : label);
                    subtitle.setText(path);
                    pathInput.setText(displayPath(path));
                    resetFileSelection();
                    addRecent("Folder", true, title.getText().toString(), currentPath);
                    applyContentPreferredView(entries);
                    render(entries);
                    Log.d(TAG, "Remote folder refresh rendered in " + (android.os.SystemClock.elapsedRealtime() - openStartedAt) + "ms; rows=" + entries.size());
                });
            } catch (Exception ex) {
                String message = ex.getMessage();
                String cleanMessage = userFacingRemoteError(message);
                postRead(reads, () -> {
                    if (loadToken != documentLoadToken || !safe(currentPath).equals(path)) return;
                    if (hasRealRows(lastEntries)) {
                        subtitle.setText(path);
                        updateFilterStatus();
                    } else {
                        subtitle.setText(t("Cannot open"));
                        render(errorRows(cleanMessage));
                    }
                    Toast.makeText(this, cleanMessage, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void openCloudFolder() {
        List<String> roots = documentRoots();
        if (roots.isEmpty()) {
            String legacy = prefs().getString(PREF_DOCUMENT_ROOT, "");
            if (legacy != null && legacy.startsWith("content://")) {
                saveDocumentRoot(t("Google Drive"), legacy);
                roots = documentRoots();
            }
        }
        String[] lastRoot = preferredDocumentRoot(roots);
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Open file", "", "places cloud", () -> chooseCloudFile()));
        if (roots.isEmpty()) {
            actions.add(new MoreAction("Add folder", "", "places cloud", () -> addCloudFolder()));
            showActionList("Google Drive", actions);
            return;
        }
        if (lastRoot != null) {
            String subtitleText = hasPersistedDocumentReadPermission(Uri.parse(lastRoot[1])) ? lastRoot[0] : t("Drive permission needs renewal");
            actions.add(new MoreAction("Open last Google Drive folder", subtitleText, "places cloud", () -> openDocumentFolder(Uri.parse(lastRoot[1]), lastRoot[0])));
        }
        for (String encoded : roots) {
            String[] parts = parseDocumentRoot(encoded);
            if (parts == null) continue;
            Uri rootUri = Uri.parse(parts[1]);
            String subtitleText = hasPersistedDocumentReadPermission(rootUri) ? t("Open saved Drive folder") : t("Drive permission needs renewal");
            actions.add(new MoreAction(parts[0], subtitleText, "places cloud", () -> openDocumentFolder(rootUri, parts[0])));
        }
        actions.add(new MoreAction("Add folder", "", "places cloud", () -> addCloudFolder()));
        actions.add(new MoreAction("Remove Google Drive folder", "", "places cloud", () -> showRemoveDocumentRoots()));
        showActionList("Google Drive folders", actions);
    }

    private String documentFolderLabel(Uri root, String fallback) {
        try {
            String documentId = DocumentsContract.getDocumentId(root);
            Uri documentUri = DocumentsContract.buildDocumentUriUsingTree(root, documentId);
            try (Cursor cursor = getContentResolver().query(documentUri, new String[] {DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String name = safe(cursor.getString(0)).trim();
                    if (!name.isEmpty()) return name;
                }
            }
            if (documentId != null && !documentId.trim().isEmpty()) {
                String value = documentId;
                int colon = value.lastIndexOf(':');
                if (colon >= 0 && colon < value.length() - 1) value = value.substring(colon + 1);
                int slash = value.lastIndexOf('/');
                if (slash >= 0 && slash < value.length() - 1) value = value.substring(slash + 1);
                value = Uri.decode(value);
                if (value != null && !value.trim().isEmpty()) return value.trim();
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private String[] preferredDocumentRoot(List<String> roots) {
        String last = prefs().getString(PREF_LAST_DOCUMENT_ROOT, "");
        if (last == null || last.isEmpty()) return null;
        for (String encoded : roots) {
            String[] parts = parseDocumentRoot(encoded);
            if (parts != null && last.equals(parts[1])) return parts;
        }
        return null;
    }

    private void openLastCloudFolder() {
        List<String> roots = documentRoots();
        String[] preferred = preferredDocumentRoot(roots);
        if (preferred != null) {
            openDocumentFolder(Uri.parse(preferred[1]), preferred[0]);
            return;
        }
        openCloudFolder();
    }

    private String homeDriveSubtitle() {
        List<String> roots = documentRoots();
        String[] preferred = preferredDocumentRoot(roots);
        if (preferred != null) return preferred[0] == null || preferred[0].trim().isEmpty() ? t("Cloud folder") : preferred[0];
        if (!roots.isEmpty()) {
            String[] first = parseDocumentRoot(roots.get(0));
            if (first != null) return first[0] == null || first[0].trim().isEmpty() ? t("Cloud folder") : first[0];
        }
        return t("Add or choose Drive folder");
    }

    private void addCloudFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(intent, REQ_OPEN_DOCUMENT_TREE);
    }

    private Intent documentPermissionRenewalIntent(Uri folderUri) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        Uri root = DocumentsContract.buildDocumentUriUsingTree(folderUri, DocumentsContract.getTreeDocumentId(folderUri));
        intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, root);
        return intent;
    }

    private void renewDocumentPermission(Uri folderUri, String label) {
        if (folderUri == null) return;
        pendingDocumentPermissionFolder = folderUri;
        pendingDocumentPermissionLabel = safe(label);
        try {
            startActivityForResult(documentPermissionRenewalIntent(folderUri), REQ_RENEW_DOCUMENT_PERMISSION);
        } catch (Exception ex) {
            pendingDocumentPermissionFolder = null;
            pendingDocumentPermissionLabel = "";
            Toast.makeText(this, t("Cannot open folder permission settings"), Toast.LENGTH_LONG).show();
        }
    }

    private boolean isDocumentPermissionRenewalTarget(Uri folderUri, Uri selectedTree) {
        try {
            return folderUri != null && selectedTree != null
                && "content".equals(selectedTree.getScheme())
                && safe(folderUri.getAuthority()).equals(selectedTree.getAuthority())
                && DocumentsContract.getTreeDocumentId(folderUri).equals(DocumentsContract.getTreeDocumentId(selectedTree));
        } catch (Exception ex) {
            return false;
        }
    }

    private void finishDocumentPermissionRenewal(int resultCode, Intent data) {
        Uri folderUri = pendingDocumentPermissionFolder;
        String label = pendingDocumentPermissionLabel;
        pendingDocumentPermissionFolder = null;
        pendingDocumentPermissionLabel = "";
        if (folderUri == null) return;
        // Keep the existing registration and the recovery button when the picker is cancelled.
        showDocumentPermissionExpired(folderUri, label);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri selectedTree = data.getData();
        if (!isDocumentPermissionRenewalTarget(folderUri, selectedTree)) {
            Toast.makeText(this, t("Select the same folder to renew access"), Toast.LENGTH_LONG).show();
            return;
        }
        if ((data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) == 0) {
            Toast.makeText(this, t("Folder access could not be renewed"), Toast.LENGTH_LONG).show();
            return;
        }
        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if ((data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0) flags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        try {
            getContentResolver().takePersistableUriPermission(selectedTree, flags);
        } catch (SecurityException ex) {
            try {
                getContentResolver().takePersistableUriPermission(selectedTree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException readFailure) {
                Toast.makeText(this, t("Folder access could not be renewed"), Toast.LENGTH_LONG).show();
                return;
            }
        }
        if (!hasPersistedDocumentReadPermission(folderUri)) {
            Toast.makeText(this, t("Folder access could not be renewed"), Toast.LENGTH_LONG).show();
            return;
        }
        // Renew only the Android grant; never add, remove or rename a saved location.
        openDocumentFolder(folderUri, label);
    }

    private void chooseCloudFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQ_OPEN_CLOUD_FILE);
    }

    private List<String> documentRoots() {
        String raw = prefs().getString(PREF_DOCUMENT_ROOTS, "");
        List<String> result = new ArrayList<>();
        if (raw.trim().isEmpty()) return result;
        for (String line : raw.split("\\n")) {
            if (parseDocumentRoot(line) != null) result.add(line);
        }
        return result;
    }

    private void saveDocumentRoot(String label, String uri) {
        List<String> roots = documentRoots();
        List<String> updated = new ArrayList<>();
        for (String existing : roots) {
            String[] parts = parseDocumentRoot(existing);
            if (parts == null || !parts[1].equals(uri)) updated.add(existing);
        }
        updated.add(0, encodeToken(label) + "|" + encodeToken(uri));
        prefs().edit().putString(PREF_DOCUMENT_ROOTS, joinStoredLines(updated)).apply();
    }

    private String[] parseDocumentRoot(String encoded) {
        if (encoded == null) return null;
        String[] parts = encoded.split("\\|", 2);
        if (parts.length != 2) return null;
        String uri = decodeToken(parts[1]);
        if (!uri.startsWith("content://")) return null;
        return new String[] {decodeToken(parts[0]), uri};
    }

    private void showRemoveDocumentRoots() {
        List<String> roots = documentRoots();
        if (roots.isEmpty()) {
            Toast.makeText(this, t("No Google Drive folders"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<MoreAction> actions = new ArrayList<>();
        for (String encoded : roots) {
            String[] parts = parseDocumentRoot(encoded);
            if (parts == null) continue;
            actions.add(new MoreAction(parts[0], t("Remove saved Drive folder"), "places cloud delete", () -> removeDocumentRoot(encoded)));
        }
        showActionList("Remove Google Drive folder", actions);
    }

    private void removeDocumentRoot(String encoded) {
        String[] removed = parseDocumentRoot(encoded);
        List<String> updated = new ArrayList<>();
        for (String item : documentRoots()) {
            if (!item.equals(encoded)) updated.add(item);
        }
        SharedPreferences.Editor editor = prefs().edit().putString(PREF_DOCUMENT_ROOTS, joinStoredLines(updated));
        if (removed != null && removed[1].equals(prefs().getString(PREF_LAST_DOCUMENT_ROOT, ""))) {
            editor.remove(PREF_LAST_DOCUMENT_ROOT);
        }
        editor.apply();
        if (removed != null && removed[1].equals(currentPath)) {
            showStartPage();
        }
        Toast.makeText(this, t("Removed"), Toast.LENGTH_SHORT).show();
    }

    private void openDocumentFolder(Uri folderUri, String label) {
        openDocumentFolder(folderUri, label, false);
    }

    private void openDocumentFolder(Uri folderUri, String label, boolean refreshProvider) {
        if (!hasPersistedDocumentReadPermission(folderUri)) {
            showDocumentPermissionExpired(folderUri, label);
            return;
        }
        long loadToken = nextDocumentLoad();
        ReadScope reads = browserReads;
        remote = false;
        browseHome = false;
        currentPath = folderUri.toString();
        prepareFolderView();
        loadedSecondaryPath = "";
        parentPath = "";
        title.setText(label == null || label.isEmpty() ? t("Google Drive") : label);
        subtitle.setText(t("Loading"));
        pathInput.setText(displayPath(currentPath));
        resetFileSelection();
        if (folderViewDefault() == null && !bookshelfMode) {
            thumbnailMode = true;
            gridMode = false;
        }
        List<FileItem> loading = new ArrayList<>();
        loading.add(new FileItem(t("Loading"), "action://loading", false, 0, System.currentTimeMillis()));
        render(loading);
        executeBrowserRead(loadToken, () -> {
            List<FileItem> entries = new ArrayList<>();
            String error = null;
            try {
                entries.addAll(DocumentFolderRead.read(getContentResolver(), folderUri, refreshProvider));
                Collections.sort(entries, (a, b) -> {
                    if (a.directory != b.directory) return a.directory ? -1 : 1;
                    return compareItems(a, b);
                });
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            postRead(reads, () -> {
                if (loadToken != documentLoadToken || !safe(currentPath).equals(folderUri.toString())) return;
                if (finalError != null) {
                    subtitle.setText(t("Cannot open"));
                    render(errorRows(documentErrorMessage(finalError)));
                    if (documentPermissionError(finalError)) showDocumentPermissionExpired(folderUri, label);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                currentPath = folderUri.toString();
                loadedSecondaryPath = "";
                parentPath = "";
                title.setText(label == null || label.isEmpty() ? t("Google Drive") : label);
                subtitle.setText(t("Cloud folder"));
                pathInput.setText(displayPath(currentPath));
                resetFileSelection();
                prefs().edit().putString(PREF_LAST_DOCUMENT_ROOT, currentPath).apply();
                saveLastLocation(currentPath, title.getText().toString());
                if (folderViewDefault() == null && !bookshelfMode) {
                    thumbnailMode = true;
                    gridMode = false;
                }
                applyContentPreferredView(entries);
                render(entries);
            });
        });
    }

    private boolean hasPersistedDocumentReadPermission(Uri uri) {
        if (uri == null) return false;
        try {
            String targetTreeId = DocumentsContract.isTreeUri(uri) ? safe(DocumentsContract.getTreeDocumentId(uri)) : "";
            for (UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
                if (!permission.isReadPermission()) continue;
                Uri persisted = permission.getUri();
                if (persisted == null) continue;
                if (!safe(uri.getAuthority()).equals(persisted.getAuthority())) continue;
                if (uri.equals(persisted)) return true;
                if (!DocumentsContract.isTreeUri(persisted)) continue;
                if (uri.toString().startsWith(persisted.toString() + "/")) return true;
                String persistedTreeId = safe(DocumentsContract.getTreeDocumentId(persisted));
                if (!targetTreeId.isEmpty() && targetTreeId.equals(persistedTreeId)) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private boolean isGoogleDriveDocumentUri(Uri uri) {
        return uri != null && "com.google.android.apps.docs.storage".equals(uri.getAuthority());
    }

    private boolean documentPermissionError(String message) {
        String value = safe(message).toLowerCase(Locale.US);
        return value.contains("permission denial") || value.contains("securityexception") || value.contains("requires that you obtain access");
    }

    private String documentErrorMessage(String message) {
        if (documentPermissionError(message)) return t("Drive permission needs renewal");
        return message == null || message.trim().isEmpty() ? t("Cannot open") : message;
    }

    private void showDocumentPermissionExpired(Uri folderUri, String label) {
        nextDocumentLoad();
        remote = false;
        browseHome = false;
        resultView = false;
        documentPermissionFolder = folderUri;
        documentPermissionLabel = safe(label);
        currentPath = folderUri.toString();
        loadedSecondaryPath = "";
        parentPath = "";
        String titleText = label == null || label.isEmpty() ? t("Google Drive") : label;
        title.setText(titleText);
        subtitle.setText(t("Drive permission needs renewal"));
        pathInput.setText(t("Google Drive"));
        resetFileSelection();
        List<FileItem> rows = new ArrayList<>();
        rows.add(new FileItem(t("Cannot access this folder. Renew permission to open it."), "action://drive-permission", false, 0, 0));
        rows.add(new FileItem(t("Renew permission"), "action://drive-renew", false, 0, 0));
        render(rows);
    }

    private void showRemoteLocations() {
        long loadToken = nextDocumentLoad();
        ReadScope reads = browserReads;
        remote = true;
        browseHome = false;
        currentPath = "sftp://locations";
        loadedSecondaryPath = "";
        parentPath = "";
        title.setText(remoteLabel == null || remoteLabel.isEmpty() ? t("Remote") : remoteLabel);
        subtitle.setText(t("Loading"));
        pathInput.setText(displayPath(currentPath));
        resetFileSelection();
        if ("smb".equals(normalizeRemoteProtocol(activeRemoteProtocol))) {
            subtitle.setText(t("Remote locations"));
            render(remoteLocationEntries("/"));
            return;
        }
        render(loadingRows());
        executeBrowserRead(loadToken, () -> {
            try {
                String pwd = remotePwd();
                List<FileItem> entries = remoteLocationEntries(pwd);
                postRead(reads, () -> {
                    if (loadToken != documentLoadToken) return;
                    remote = true;
                    browseHome = false;
                    currentPath = "sftp://locations";
                    loadedSecondaryPath = "";
                    parentPath = "";
                    title.setText(remoteLabel == null || remoteLabel.isEmpty() ? t("Remote") : remoteLabel);
                    subtitle.setText(t("Remote locations"));
                    pathInput.setText(displayPath(currentPath));
                    resetFileSelection();
                    render(entries);
                });
            } catch (Exception ex) {
                String message = ex.getMessage();
                String cleanMessage = userFacingRemoteError(message);
                postRead(reads, () -> {
                    if (loadToken != documentLoadToken) return;
                    subtitle.setText(t("Cannot open"));
                    render(errorRows(cleanMessage));
                    Toast.makeText(this, cleanMessage, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private List<FileItem> loadingRows() {
        List<FileItem> rows = new ArrayList<>();
        long now = System.currentTimeMillis();
        rows.add(new FileItem(t("Loading"), "action://loading/1", false, 0, now));
        rows.add(new FileItem(t("Loading"), "action://loading/2", false, 0, now));
        rows.add(new FileItem(t("Loading"), "action://loading/3", false, 0, now));
        return rows;
    }

    private List<FileItem> errorRows(String message) {
        List<FileItem> rows = new ArrayList<>();
        rows.add(new FileItem(userFacingRemoteError(message), "action://remote-error", false, 0, System.currentTimeMillis()));
        rows.add(new FileItem(t("Reload"), "action://refresh-current", true, 0, System.currentTimeMillis()));
        return rows;
    }

    private String userFacingRemoteError(String message) {
        String clean = safe(message).trim();
        if (clean.isEmpty()) return t("Cannot open");
        String lower = clean.toLowerCase(Locale.US);
        if (lower.contains("pipe closed")
            || lower.contains("socket closed")
            || lower.contains("connection reset")
            || lower.contains("broken pipe")
            || lower.contains("session is down")
            || lower.contains("channel is not opened")
            || lower.contains("timeout")
            || lower.contains("timed out")
            || lower.contains("read timed out")
            || lower.contains("the system cannot find the file specified")) {
            return t("Remote loading is slow. Retry.");
        }
        if (clean.startsWith("java.") || clean.startsWith("com.jcraft.") || clean.contains("Exception:")) return t("Cannot open");
        return clean;
    }

    private void render(List<FileItem> entries) {
        String location = (remote ? "remote:" : "local:") + currentPath;
        if (!location.equals(filterLocation)) {
            filterLocation = location;
            filterQuery = "";
            typeFilter = "all";
            shelfFilter = "all";
        }
        if (bookshelfMode && !browseHome) rememberShelfFolder(currentPath, entries);
        syncSearchBar();
        List<FileItem> source = entries == lastEntries ? new ArrayList<>(entries) : entries;
        lastEntries.clear();
        lastEntries.addAll(source);
        int pageBg = bookshelfMode && !browseHome ? (Ui.dark(this) ? 0xff171b20 : 0xfff6f3ed) : browseHome ? Ui.color(this, Ui.BACKGROUND) : Ui.color(this, Ui.SURFACE);
        if (list != null) list.setBackgroundColor(pageBg);
        if (listArea != null) listArea.setBackgroundColor(pageBg);
        if (root != null) root.setBackgroundColor(pageBg);
        updateHeaderMode();
        updateFilterStatus();
        renderInto(list, source, true);
        renderSecondaryPane();
    }

    private void updateFilterStatus() {
        if (subtitle == null) return;
        CharSequence current = subtitle.getText();
        String base = current == null ? "" : current.toString();
        int marker = base.indexOf("  [");
        if (marker >= 0) base = base.substring(0, marker);
        StringBuilder suffix = new StringBuilder();
        List<FileItem> visibleData = dataRows(filtered(lastEntries));
        List<FileItem> totalData = dataRows(visibleEntries(lastEntries));
        int visibleCount = visibleData.size();
        int totalCount = totalData.size();
        if (japaneseUi()) {
            suffix.append(visibleCount).append("件");
            if (totalCount != visibleCount) suffix.append(" / 全").append(totalCount).append("件");
            if (!selectedPaths.isEmpty()) suffix.append("、").append(selectedPaths.size()).append("件選択");
        } else {
            suffix.append(visibleCount).append(" item");
            if (visibleCount != 1) suffix.append('s');
            if (totalCount != visibleCount) suffix.append(" of ").append(totalCount);
            if (!selectedPaths.isEmpty()) suffix.append(", ").append(selectedPaths.size()).append(" selected");
        }
        if (!"all".equals(typeFilter)) {
            if (suffix.length() > 0) suffix.append(japaneseUi() ? "、" : ", ");
            suffix.append(typeFilterLabel(typeFilter));
        }
        if (bookshelfMode && !browseHome) {
            if (suffix.length() > 0) suffix.append(japaneseUi() ? "、" : ", ");
            suffix.append(t("Books: images, PDF, EPUB, CBZ"));
        }
        if (!filterQuery.trim().isEmpty()) {
            if (suffix.length() > 0) suffix.append(japaneseUi() ? "、" : ", ");
            suffix.append(japaneseUi() ? "検索: " : "search: ").append(filterQuery.trim());
        }
        subtitle.setText(suffix.length() == 0 ? base : base + "  [" + suffix + "]");
        updateBottomStatus(visibleCount, totalCount);
    }

    private void updateBottomStatus(int visibleCount, int totalCount) {
        if (bottomStatus == null) return;
        traySummary.setVisibility(View.GONE);
        boolean selecting = enteringSelection || !selectedPaths.isEmpty();
        ((View) selectChip.getParent()).setVisibility(browseHome || selecting || !clipboardItems.isEmpty() ? View.GONE : View.VISIBLE);
        headerSelectAll.setVisibility(selecting ? View.VISIBLE : View.GONE);
        if (searchOptions != null) searchOptions.setVisibility(browseHome || bookshelfMode || selecting ? View.GONE : View.VISIBLE);
        selectChip.setText(t(selecting ? "Select all" : "Select"));
        selectChip.setContentDescription(selectChip.getText());
        if (browseHome) {
            updateSelectionToolbar(0, 0, 0);
            setBottomBarMode(!clipboardItems.isEmpty());
            bottomStatus.setText("");
            setBottomStatusChipsVisible(false);
            if (selectionActions != null) selectionActions.setVisibility(View.GONE);
            updateClipboardActionBar(!clipboardItems.isEmpty());
            bottomStatus.setVisibility(View.GONE);
            return;
        }
        bottomStatus.setVisibility(View.VISIBLE);
        if (bookshelfMode && !browseHome && selectedPaths.isEmpty() && !enteringSelection && clipboardItems.isEmpty()) {
            updateSelectionToolbar(0, 0, 0);
            setBottomBarMode(false);
            setBottomStatusChipsVisible(false);
            bottomStatus.setVisibility(View.GONE);
            if (selectionActions != null) selectionActions.setVisibility(View.GONE);
            updateClipboardActionBar(false);
            if (bottomBar != null) bottomBar.setVisibility(View.GONE);
            return;
        }
        List<FileItem> selected = selectedItems();
        if (selected.isEmpty() && !enteringSelection) {
            setBottomStatusChipsVisible(true);
            updateBottomStatusChips();
            updateSelectionToolbar(0, 0, 0);
            boolean clipboardReady = !clipboardItems.isEmpty();
            setBottomBarMode(clipboardReady);
            long visibleBytes = 0;
            int folders = 0;
            for (FileItem item : dataRows(filtered(lastEntries))) {
                if (item.directory) folders++;
                else visibleBytes += Math.max(0, item.size);
            }
            String place = currentDocumentFolder() ? t("Google Drive") : remote ? remoteLabel : (japaneseUi() ? "端末" : "Device");
            bottomStatus.setText(compactLabels() ? (japaneseUi() ? "場所" : "Places") : place + " ▾");
            bottomStatus.setContentDescription(t("Locations and connections") + " · " + place + " · " + compactListStatus(visibleCount, totalCount, folders, visibleBytes));
            bottomStatus.setOnClickListener(v -> showPlacesActions());
            if (shouldShowAllFilesWarning()) {
                String warning = Build.VERSION.SDK_INT < 30 ? "  " + t("Storage permission needed") : japaneseUi() ? "  全ファイルアクセス未許可: 一部ファイルが非表示の可能性" : "  All-files access missing: some files may be hidden";
                bottomStatus.append(warning);
            }
            if (selectionActions != null) selectionActions.setVisibility(View.GONE);
            updateClipboardActionBar(clipboardReady);
            return;
        }
        bottomStatus.setOnClickListener(null);
        bottomStatus.setContentDescription(null);
        long selectedBytes = 0;
        int selectedFolders = 0;
        for (FileItem item : selected) {
            if (item.directory) selectedFolders++;
            else selectedBytes += Math.max(0, item.size);
        }
        if (japaneseUi()) {
            bottomStatus.setText(selected.size() + "件選択 · フォルダ" + selectedFolders + " · " + formatBytesOrZero(selectedBytes));
        } else {
            bottomStatus.setText(selected.size() + " selected · " + selectedFolders + " folders · " + formatBytesOrZero(selectedBytes));
        }
        setBottomStatusChipsVisible(false);
        updateSelectionToolbar(selected.size(), selectedFolders, selectedBytes);
        setBottomBarMode(false);
        selectionActions.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        if (clipboardActions != null) clipboardActions.setVisibility(View.GONE);
    }

    private String listStateSummary() {
        List<String> parts = new ArrayList<>();
        parts.add(t(viewModeLabel()));
        parts.add(sortModeLabel());
        if (!"all".equals(typeFilter)) parts.add(typeFilterLabel(typeFilter));
        if (filterQuery != null && !filterQuery.trim().isEmpty()) parts.add((japaneseUi() ? "検索 " : "search ") + filterQuery.trim());
        return TextUtils.join(" · ", parts);
    }

    private String compactListStatus(int visibleCount, int totalCount, int folders, long visibleBytes) {
        String count = japaneseUi()
            ? visibleCount + "件表示 / 全" + totalCount + "件"
            : visibleCount + " shown / " + totalCount + " total";
        if ("remote://servers".equals(currentPath)) {
            String savedPart = japaneseUi() ? "保存済み" + totalCount : totalCount + " saved";
            return count + " · " + savedPart;
        }
        String folderPart = japaneseUi() ? "フォルダ" + folders : folders + " folders";
        return count + " · " + folderPart + " · " + formatBytesOrZero(visibleBytes);
    }

    private void setBottomStatusChipsVisible(boolean visible) {
        int state = visible ? View.VISIBLE : View.GONE;
        if (bottomViewChip != null) bottomViewChip.setVisibility(state);
        if (bottomSortChip != null) bottomSortChip.setVisibility(state);
    }

    private void updateBottomStatusChips() {
        if (bottomViewChip != null) {
            bottomViewChip.setText(compactLabels() ? (japaneseUi() ? "表示" : "View") : t(viewModeLabel()));
            bottomViewChip.setContentDescription(t("View mode") + ": " + t(viewModeLabel()));
        }
        if (bottomSortChip != null) {
            bottomSortChip.setText(compactLabels() ? (japaneseUi() ? "順序" : "Sort") : sortModeLabel());
            bottomSortChip.setContentDescription(t("Sort") + ": " + sortModeLabel());
        }
    }

    private void updateClipboardActionBar(boolean clipboardReady) {
        if (clipboardActions == null) return;
        clipboardActions.setVisibility(clipboardReady ? View.VISIBLE : View.GONE);
        if (!clipboardReady) return;
        String verb = t(clipboardMove ? "Move" : "Copy");
        String first = clipboardItems.get(0).name;
        traySummary.setText(verb + " · " + clipboardItems.size() + (japaneseUi() ? " 件" : " items") + " · " + first
            + "\n" + traySource + " → " + (isVirtualView(currentPath) ? t("Choose destination") :
                currentDocumentFolder() ? documentFolderLabel(Uri.parse(currentPath), t("Current folder")) :
                (remote ? remoteLabel + " " : "") + currentPath));
        android.graphics.drawable.Drawable preview = trayThumbnail == null
            ? getDrawable(placeholderIconRes(clipboardItems.get(0)))
            : new android.graphics.drawable.BitmapDrawable(getResources(), trayThumbnail);
        if (preview != null) preview.setBounds(0, 0, dp(32), dp(32));
        traySummary.setCompoundDrawablesRelative(preview, null, null, null);
        traySummary.setCompoundDrawablePadding(dp(8));
        // Keep the recovery action visible even for a deep path or a large font.
        traySummary.setTextColor(Ui.color(this, trayError.isEmpty() ? Ui.ON_SURFACE : Ui.ERROR));
        if (!trayError.isEmpty()) traySummary.setText(trayError + "\n" + verb + " · " + first);
        traySummary.setVisibility(View.VISIBLE);
        String pasteLabel = japaneseUi() ? "ここへ" + verb : verb + " here";
        clipboardPasteButton.setContentDescription(pasteLabel);
        clipboardPasteButton.setText(compactLabels() ? verb : pasteLabel);
        clipboardChooseButton.setContentDescription(t("Choose destination"));
        clipboardChooseButton.setText(compactLabels() ? (japaneseUi() ? "場所" : "To…") : t("Choose destination"));
        boolean canPasteHere = !browseHome && !isVirtualView(currentPath) && !"remote://servers".equals(currentPath);
        if (clipboardPasteButton != null) clipboardPasteButton.setVisibility(canPasteHere ? View.VISIBLE : View.GONE);
        if (clipboardChooseButton != null) {
            ViewGroup.LayoutParams raw = clipboardChooseButton.getLayoutParams();
            if (raw instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) raw;
                params.weight = canPasteHere ? 1.2f : 1.8f;
                params.leftMargin = canPasteHere ? dp(8) : 0;
                clipboardChooseButton.setLayoutParams(params);
            }
        }
    }

    private void updateSelectionToolbar(int selectedCount, int selectedFolders, long selectedBytes) {
        if (title == null) return;
        boolean selecting = enteringSelection || selectedCount > 0;
        if (selecting) {
            title.setTextSize(scaledLabel(20) > dp(25) ? 16 : 20);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setTextColor(Ui.color(this, Ui.ON_SURFACE));
            title.setText(japaneseUi() ? selectedCount + "件選択" : selectedCount + " selected");
            if (subtitle != null) {
                String detail = selectedFolders + (japaneseUi() ? "フォルダ  " : " folders  ") + formatBytesOrZero(selectedBytes);
                subtitle.setText(detail);
                subtitle.setVisibility(View.VISIBLE);
            }
            if (upButton != null) {
                upButton.setVisibility(View.VISIBLE);
                upButton.setImageResource(R.drawable.ic_filehub_close);
                upButton.setContentDescription(t("Clear selection"));
                upButton.setOnClickListener(v -> clearSelection());
                upButton.setOnLongClickListener(null);
            }
            if (homeButton != null) homeButton.setVisibility(View.GONE);
            if (refreshButton != null) refreshButton.setVisibility(View.GONE);
            if (toolbarSearchBox != null) toolbarSearchBox.setVisibility(View.GONE);
            if (toolbarTitleBox != null) toolbarTitleBox.setVisibility(View.VISIBLE);
            if (viewButton != null) viewButton.setVisibility(View.GONE);
            if (moreButton != null) moreButton.setVisibility(View.GONE);
        } else {
            restoreNormalToolbarText();
            if (upButton != null) {
                upButton.setImageResource(R.drawable.ic_filehub_back);
                upButton.setContentDescription(t("Up one folder"));
                upButton.setOnClickListener(v -> goUpOneFolder());
                upButton.setOnLongClickListener(v -> {
                    if (!goBack()) goHome();
                    return true;
                });
            }
            updateToolbarMode();
        }
    }

    private void restoreNormalToolbarText() {
        if (title == null || subtitle == null) return;
        if (browseHome) {
            title.setText("FILNIO");
            subtitle.setText("");
            subtitle.setVisibility(View.INVISIBLE);
            return;
        }
        String normalTitle;
        String normalSubtitle;
        if (remote) {
            normalTitle = remoteLabel == null || remoteLabel.isEmpty() ? t("Remote") : remoteLabel;
            normalSubtitle = currentPath == null || currentPath.isEmpty() ? t("Remote locations") : currentPath;
        } else if (currentPath != null && currentPath.startsWith("media://")) {
            normalTitle = t(mediaTitle(currentPath.substring("media://".length())));
            normalSubtitle = t("Media library");
        } else if (currentPath != null && currentPath.startsWith("content://")) {
            String currentTitle = title.getText() == null ? "" : title.getText().toString().trim();
            normalTitle = currentTitle.isEmpty() || currentTitle.equals(t("FILNIO")) ? t("Google Drive") : currentTitle;
            normalSubtitle = t("Cloud folder");
        } else if ("remote://servers".equals(currentPath)) {
            normalTitle = t("Remote servers");
            normalSubtitle = t("Saved connections");
        } else if (currentPath != null && currentPath.startsWith("remote-saved://")) {
            normalTitle = t("Saved remote");
            normalSubtitle = t("Remote servers");
        } else {
            File file = new File(currentPath == null ? "" : currentPath);
            normalTitle = localTitle(file, "");
            normalSubtitle = displayPath(currentPath);
        }
        title.setText(normalTitle);
        subtitle.setText(normalSubtitle == null ? "" : normalSubtitle);
        subtitle.setVisibility(normalSubtitle == null || normalSubtitle.isEmpty() ? View.INVISIBLE : View.VISIBLE);
    }

    private String mediaBreadcrumb(String kind) {
        return t("Home") + " > " + t(mediaTitle(kind));
    }

    private boolean shouldShowAllFilesWarning() {
        return !remote
            && !hasSharedFileAccess()
            && currentPath != null
            && currentPath.startsWith(Environment.getExternalStorageDirectory().getAbsolutePath());
    }

    private String typeFilterLabel(String value) {
        if ("folders".equals(value)) return t("Folders");
        if ("images".equals(value)) return t("Images");
        if ("videos".equals(value)) return t("Videos");
        if ("audio".equals(value)) return t("Audio");
        if ("documents".equals(value)) return t("Documents");
        if ("archives".equals(value)) return t("Archives");
        return t("All");
    }

    private void updateHeaderMode() {
        if (headerName == null || headerSize == null || headerModified == null) return;
        if (headerRow != null) headerRow.setVisibility(View.GONE);
        updateViewButtonIcon();
        updateToolbarMode();
        headerName.setText(t(gridMode ? "Grid" : thumbnailMode ? "Name and details" : "Name"));
        headerName.setVisibility(gridMode ? View.GONE : View.VISIBLE);
        headerSize.setVisibility(thumbnailMode || gridMode ? View.GONE : View.VISIBLE);
        headerModified.setVisibility(thumbnailMode || gridMode ? View.GONE : View.VISIBLE);
    }

    private void renderInto(RecyclerView targetList, List<FileItem> entries, boolean primary) {
        if (primary && bookshelfMode && !browseHome) {
            renderBookshelf(targetList, entries);
            return;
        }
        if (primary && targetList.getAdapter() != primaryAdapter) targetList.setAdapter(primaryAdapter);
        List<FileItem> visible = primary ? filtered(entries) : visibleEntries(entries);
        if (primary && visible.isEmpty() && hasActiveFilters() && !visibleEntries(entries).isEmpty()) {
            visible = new ArrayList<>();
            visible.add(new FileItem(t("Clear filters"), "action://clear-filters", true, 0, System.currentTimeMillis()));
        } else if (primary && visible.isEmpty() && !browseHome) {
            visible = new ArrayList<>();
            if (shouldShowAllFilesWarning()) {
                visible.add(new FileItem(t("Allow file access"), "action://grant-all-files", true, 0, System.currentTimeMillis()));
            } else {
                visible.add(new FileItem(t(bookshelfMode ? "No books here" : "No files"), "action://empty-folder", false, 0, System.currentTimeMillis()));
            }
            visible.add(new FileItem(t("Reload"), "action://refresh-current", true, 0, System.currentTimeMillis()));
        }
        if (gridMode) {
            int paneWidth = dualMode && getResources().getDisplayMetrics().widthPixels >= dp(840)
                ? getResources().getDisplayMetrics().widthPixels / 2
                : getResources().getDisplayMetrics().widthPixels;
            int columns = gridColumnCount(paneWidth);
            RecyclerView.LayoutManager manager = targetList.getLayoutManager();
            if (!(manager instanceof GridLayoutManager) || ((GridLayoutManager) manager).getSpanCount() != columns) {
                targetList.setLayoutManager(new GridLayoutManager(this, columns));
            }
            GridLayoutManager grid = (GridLayoutManager) targetList.getLayoutManager();
            if (grid != null) {
                final List<FileItem> spanItems = visible;
                final int spanColumns = columns;
                grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
                    @Override
                    public int getSpanSize(int position) {
                        return position >= 0 && position < spanItems.size() && (isHomeSection(spanItems.get(position)) || isHomeRecentCarousel(spanItems.get(position)) || isStateRow(spanItems.get(position))) ? spanColumns : 1;
                    }
                });
            }
        } else if (targetList.getLayoutManager() instanceof GridLayoutManager || !(targetList.getLayoutManager() instanceof LinearLayoutManager)) {
            targetList.setLayoutManager(new LinearLayoutManager(this));
        }
        RecyclerView.Adapter<?> adapter = targetList.getAdapter();
        if (adapter instanceof FileListAdapter) {
            ((FileListAdapter) adapter).setItems(visible);
        }
    }

    private int gridColumnCount(int paneWidth) {
        if (bookshelfMode && !browseHome) return paneWidth < dp(700) ? prefs().getInt("shelf_columns", 3) : Math.max(3, Math.min(6, paneWidth / dp(160)));
        boolean mediaLibrary = currentPath != null && currentPath.startsWith("media://");
        int maxColumns = paneWidth < dp(700) ? 3 : 4;
        int minTile = mediaLibrary ? dp(120) : bookshelfMode ? dp(160) : dp(154);
        // Reserve room for the icon, gutters and a two-line translated title.
        if (browseHome) return paneWidth >= 2 * (dp(102) + 5 * scaledLabel(14)) ? 2 : 1;
        return Math.max(2, Math.min(maxColumns, paneWidth / Math.max(1, minTile)));
    }

    private int gridCellWidth() {
        int paneWidth = dualMode && getResources().getDisplayMetrics().widthPixels >= dp(840)
            ? getResources().getDisplayMetrics().widthPixels / 2
            : getResources().getDisplayMetrics().widthPixels;
        int columns = gridColumnCount(paneWidth);
        int horizontalGaps = dp(10) * columns;
        return Math.max(dp(116), (paneWidth - horizontalGaps) / Math.max(1, columns));
    }


    private List<FileItem> filtered(List<FileItem> entries) {
        List<FileItem> base = visibleEntries(entries);
        if (browseHome && !filterQuery.trim().isEmpty()) {
            base = new ArrayList<>(base);
            base.removeIf(item -> isHomeSection(item) || isHomeRecentCarousel(item));
            for (String recent : recentList()) {
                String[] parts = recent.split("\\|", 6);
                if (parts.length < 6) continue;
                String name = decodeToken(parts[4]);
                base.add(new FileItem(name, "recent://" + encodeToken(recent), "dir".equals(parts[3]), 0, 0));
            }
        }
        List<FileItem> byType = new ArrayList<>();
        for (FileItem item : base) {
            if (bookshelfMode && !browseHome && !item.directory && !isBookFile(item) && !isVirtualActionItem(item)) continue;
            if (bookshelfMode && !browseHome && !isVirtualActionItem(item) && !matchesShelfFilter(item)) continue;
            if (matchesTypeFilter(item)) byType.add(item);
        }
        if (filterQuery.trim().isEmpty()) return byType;
        String query = filterQuery.toLowerCase(Locale.US);
        List<FileItem> result = new ArrayList<>();
        for (FileItem item : byType) {
            if (item.name.toLowerCase(Locale.US).contains(query) || item.path.toLowerCase(Locale.US).contains(query)) {
                result.add(item);
            }
        }
        return result;
    }

    private boolean matchesTypeFilter(FileItem item) {
        if ("all".equals(typeFilter)) return true;
        if ("folders".equals(typeFilter)) return item.directory;
        if (item.directory) return false;
        if ("images".equals(typeFilter)) return isImage(item.name);
        if ("videos".equals(typeFilter)) return isVideo(item.name);
        if ("audio".equals(typeFilter)) return isAudio(item.name);
        if ("documents".equals(typeFilter)) return isPdf(item.name) || isOfficeDocument(item.name) || isEpub(item.name) || isText(item.name) || isHtml(item.name);
        if ("archives".equals(typeFilter)) return isArchive(item.name);
        return true;
    }

    private boolean isBookFile(FileItem item) {
        return item != null && !item.directory && (isImage(item.name) || isPdf(item.name) || isEpub(item.name) || isCbz(item.name));
    }

    private List<FileItem> visibleEntries(List<FileItem> entries) {
        List<FileItem> result = new ArrayList<>();
        if (showHidden) {
            result.addAll(entries);
        } else {
            for (FileItem item : entries) {
                if (item.name == null || !item.name.startsWith(".")) result.add(item);
            }
        }
        if (browseHome) return result;
        Collections.sort(result, (a, b) -> compareItems(a, b));
        return result;
    }

    private boolean isHomeSection(FileItem item) {
        return item != null && item.path != null && item.path.startsWith("section://");
    }

    private boolean isHomeRecentCarousel(FileItem item) {
        return item != null && "action://recent-carousel".equals(item.path);
    }

    private boolean isStateRow(FileItem item) {
        return item != null && item.path != null && (
            item.path.startsWith("action://loading") ||
            item.path.startsWith("action://remote-error") ||
            item.path.startsWith("action://empty-folder") ||
            item.path.startsWith("action://grant-all-files") ||
            item.path.equals("action://drive-permission") ||
            item.path.equals("action://drive-renew") ||
            item.path.startsWith("action://clear-filters") ||
            item.path.startsWith("action://refresh-current")
        );
    }

    private boolean hasRealRows(List<FileItem> entries) {
        if (entries == null) return false;
        for (FileItem item : entries) {
            if (!isStateRow(item) && !isHomeSection(item) && !isHomeRecentCarousel(item)) return true;
        }
        return false;
    }

    private List<FileItem> dataRows(List<FileItem> entries) {
        List<FileItem> result = new ArrayList<>();
        if (entries == null) return result;
        for (FileItem item : entries) {
            if (!isStateRow(item) && !isHomeSection(item) && !isHomeRecentCarousel(item)) result.add(item);
        }
        return result;
    }

    private final class FileListAdapter extends RecyclerView.Adapter<FileListAdapter.RowHolder> {
        private final boolean primary;
        private final List<FileItem> items = new ArrayList<>();

        FileListAdapter(boolean primary) {
            this.primary = primary;
        }

        // A horizontal start inside the list leaves edge-back and normal vertical scrolling to Android.
        void bindSelectionGestures(RecyclerView view) {
            view.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
                private int start = -1;
                private float downX, downY;
                private boolean range, adding;
                private final Set<String> before = new HashSet<>();

                private int position(MotionEvent e) {
                    View child = view.findChildViewUnder(e.getX(), e.getY());
                    return child == null ? -1 : view.getChildAdapterPosition(child);
                }

                @Override public boolean onInterceptTouchEvent(RecyclerView list, MotionEvent e) {
                    if (list.getAdapter() != FileListAdapter.this) return false;
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        downX = e.getX();
                        downY = e.getY();
                        start = downX > dp(32) && downX < view.getWidth() - dp(32) ? position(e) : -1;
                        range = false;
                    }
                    if (browseHome || start < 0 || start >= items.size() || e.getActionMasked() != MotionEvent.ACTION_MOVE) return false;
                    float dx = Math.abs(e.getX() - downX), dy = Math.abs(e.getY() - downY);
                    if (dy > dp(14) && dy > dx) { start = -1; return false; }
                    if (dx < dp(24) || dx < dy * 1.5f) return false;
                    FileItem first = items.get(start);
                    if (isVirtualActionItem(first) || isHomeSection(first)) return false;
                    range = enteringSelection || !selectedPaths.isEmpty();
                    if (!range && (gridMode || first.directory)) return false;
                    if (range) {
                        before.clear();
                        before.addAll(selectedPaths);
                        adding = !before.contains(first.path);
                    }
                    return true;
                }

                @Override public void onTouchEvent(RecyclerView list, MotionEvent e) {
                    if (start < 0 || start >= items.size()) return;
                    int action = e.getActionMasked();
                    if (action == MotionEvent.ACTION_CANCEL) { start = -1; return; }
                    if (range && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)) {
                        int end = position(e);
                        if (end >= 0 && end < items.size()) {
                            Set<String> next = new HashSet<>(before);
                            for (int i = Math.min(start, end); i <= Math.max(start, end); i++) {
                                FileItem file = items.get(i);
                                if (isVirtualActionItem(file) || isHomeSection(file)) continue;
                                if (adding) next.add(file.path); else next.remove(file.path);
                            }
                            if (!next.equals(selectedPaths)) {
                                selectedPaths.retainAll(next);
                                selectedPaths.addAll(next);
                                enteringSelection = true;
                                refreshListAdapters();
                            }
                        }
                    } else if (!range && action == MotionEvent.ACTION_UP && Math.abs(e.getX() - downX) > dp(56)) {
                        FileItem file = items.get(start);
                        showActionList(file.name, java.util.Collections.singletonList(
                            new MoreAction("Share", "", "operate share", () -> shareFile(file))));
                    }
                    if (action == MotionEvent.ACTION_UP) start = -1;
                }
            });
        }

        void setItems(List<FileItem> next) {
            int oldSize = items.size();
            items.clear();
            items.addAll(next);
            int newSize = items.size();
            int common = Math.min(oldSize, newSize);
            if (common > 0) notifyItemRangeChanged(0, common);
            if (newSize > oldSize) notifyItemRangeInserted(oldSize, newSize - oldSize);
            else if (oldSize > newSize) notifyItemRangeRemoved(newSize, oldSize - newSize);
        }

        void refreshVisibleRows() {
            int count = getItemCount();
            if (count > 0) notifyItemRangeChanged(0, count);
        }

        @Override
        public RowHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(6), dp(12), dp(6));
            row.setClickable(true);
            row.setFocusable(true);
            row.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));

            FrameLayout thumbFrame = new FrameLayout(MainActivity.this);
            ImageView thumb = new ImageView(MainActivity.this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbFrame.addView(thumb, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            TextView overlayName = new TextView(MainActivity.this);
            overlayName.setTextColor(Color.WHITE);
            overlayName.setTextSize(12);
            overlayName.setIncludeFontPadding(false);
            overlayName.setSingleLine(true);
            overlayName.setMaxLines(1);
            overlayName.setEllipsize(TextUtils.TruncateAt.END);
            overlayName.setGravity(Gravity.BOTTOM | Gravity.START);
            overlayName.setPadding(dp(9), dp(12), dp(9), dp(8));
            overlayName.setVisibility(View.GONE);
            thumbFrame.addView(overlayName, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(48), Gravity.BOTTOM));
            ImageView playBadge = new ImageView(MainActivity.this);
            playBadge.setImageResource(R.drawable.ic_filehub_play);
            playBadge.setColorFilter(Color.WHITE);
            playBadge.setPadding(dp(10), dp(10), dp(10), dp(10));
            playBadge.setBackground(translucentBg(132, 32, 37, 34, 24));
            playBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            playBadge.setVisibility(View.GONE);
            thumbFrame.addView(playBadge, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER));
            ImageButton tileMenu = new ImageButton(MainActivity.this);
            tileMenu.setImageResource(R.drawable.ic_filehub_more_vert);
            tileMenu.setScaleType(ImageView.ScaleType.CENTER);
            tileMenu.setPadding(dp(14), dp(14), dp(14), dp(14));
            tileMenu.setColorFilter(Ui.color(MainActivity.this, Ui.ON_SURFACE_VARIANT));
            tileMenu.setBackground(filledRoundedBg(Ui.color(MainActivity.this, Ui.SURFACE), dp(24)));
            tileMenu.setVisibility(View.GONE);
            FrameLayout.LayoutParams tileMenuParams = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END);
            tileMenuParams.setMargins(0, dp(1), dp(1), 0);
            thumbFrame.addView(tileMenu, tileMenuParams);
            row.addView(thumbFrame, new LinearLayout.LayoutParams(dp(72), dp(72)));

            LinearLayout info = new LinearLayout(MainActivity.this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setGravity(Gravity.CENTER_VERTICAL);
            info.setPadding(dp(8), 0, dp(6), 0);
            TextView name = new TextView(MainActivity.this);
            name.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE));
            name.setTextSize(15);
            name.setEllipsize(TextUtils.TruncateAt.END);
            TextView meta = value("");
            meta.setTextSize(11);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            meta.setGravity(Gravity.CENTER_VERTICAL);
            info.addView(name, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
            info.addView(meta, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)));
            row.addView(info, new LinearLayout.LayoutParams(0, dp(84), 1));

            TextView size = value("");
            ImageButton modified = new ImageButton(MainActivity.this);
            modified.setImageResource(R.drawable.ic_filehub_more_vert);
            modified.setScaleType(ImageView.ScaleType.CENTER);
            modified.setPadding(dp(8), dp(8), dp(8), dp(8));
            modified.setColorFilter(Ui.color(MainActivity.this, Ui.ON_SURFACE_VARIANT));
            modified.setBackgroundColor(Color.TRANSPARENT);
            row.addView(size, new LinearLayout.LayoutParams(dp(88), dp(48)));
            row.addView(modified, new LinearLayout.LayoutParams(dp(132), dp(48)));
            return new RowHolder(row, thumbFrame, thumb, overlayName, playBadge, tileMenu, info, name, meta, size, modified);
        }

        @Override
        public void onViewRecycled(RowHolder holder) {
            cancelThumbnail(holder.thumb);
            super.onViewRecycled(holder);
        }

        @Override public void onViewDetachedFromWindow(RowHolder holder) {
            cancelThumbnail(holder.thumb);
            super.onViewDetachedFromWindow(holder);
        }

        @Override public void onViewAttachedToWindow(RowHolder holder) {
            super.onViewAttachedToWindow(holder);
            int position = holder.getBindingAdapterPosition();
            if (position >= 0 && position < items.size() && holder.thumb.getVisibility() == View.VISIBLE
                && thumbnailCacheGet(thumbnailKey(items.get(position))) == null) loadThumbnail(items.get(position), holder.thumb);
        }

        @Override public void onBindViewHolder(RowHolder holder, int position) {
            FileItem item = items.get(position);
            cancelThumbnail(holder.thumb);
            LinearLayout row = holder.row;
            removeHomeRecentCarousel(row);
            row.setSelected(false);
            // RecyclerView can turn a permission action or a file into a section title.
            row.setContentDescription(null);
            row.setLongClickable(false);
            holder.thumbFrame.setSelected(false);
            holder.thumbFrame.setContentDescription(null);
            holder.thumbFrame.setFocusable(false);
            // Touching the icon invokes the same action as the accessible row.
            holder.thumbFrame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (isStateRow(item)) {
                bindStateRow(holder, item);
                return;
            }
            if (isHomeRecentCarousel(item)) {
                bindHomeRecentCarousel(holder);
                return;
            }
            if (isHomeSection(item)) {
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(20), dp(20), dp(20), dp(6));
                row.setBackgroundColor(Color.TRANSPARENT);
                row.setForeground(null);
                holder.thumbFrame.setVisibility(View.GONE);
                holder.info.setVisibility(View.VISIBLE);
                holder.info.setPadding(0, 0, 0, 0);
                holder.name.setText(item.name);
                holder.name.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE));
                holder.name.setTextSize(16);
                holder.name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                holder.name.setSingleLine(true);
                holder.meta.setVisibility(View.GONE);
                holder.size.setVisibility(View.GONE);
                holder.modified.setVisibility(View.GONE);
                holder.tileMenu.setVisibility(View.GONE);
                holder.playBadge.setVisibility(View.GONE);
                holder.overlayName.setVisibility(View.GONE);
                int headingHeight = Math.max(dp(30), holder.name.getLineHeight() + dp(4));
                holder.info.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, headingHeight));
                RecyclerView.LayoutParams params = row.getLayoutParams() instanceof RecyclerView.LayoutParams
                    ? (RecyclerView.LayoutParams) row.getLayoutParams()
                    : new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT);
                params.height = dp(26) + headingHeight;
                params.setMargins(0, 0, 0, 0);
                row.setLayoutParams(params);
                clearRowActions(row);
                return;
            }
            holder.thumbFrame.setVisibility(View.VISIBLE);
            row.setClickable(true);
            row.setFocusable(true);
            boolean selected = selectedPaths.contains(item.path);
            boolean homeCard = browseHome && gridMode;
            boolean mediaThumb = shouldShowThumbnail(item) || isBookFolder(item);
            boolean videoThumb = !item.directory && isVideo(item.name);
            int cellWidth = gridCellWidth();
            int previewHeight = bookshelfMode && !homeCard
                ? Math.max(dp(160), Math.min(dp(260), Math.round(cellWidth * 1.35f)))
                : Math.max(dp(66), Math.min(dp(136), cellWidth * 2 / 3));
            int metaHeight = Math.max(dp(21), holder.meta.getLineHeight() + dp(2));
            int fileInfoHeight = Math.max(dp(48), scaledLabel(18) + metaHeight + dp(5));
            int rowHeight = homeCard
                ? Math.max(dp(64), 2 * scaledLabel(19) + dp(18) + (homeSubtitle(item).isEmpty() ? 0 : metaHeight))
                : gridMode ? previewHeight + fileInfoHeight + dp(4) : Math.max(dp(60), fileInfoHeight + dp(9));
            holder.meta.getLayoutParams().height = metaHeight;
            holder.meta.setSingleLine(true);
            row.setOrientation(homeCard ? LinearLayout.HORIZONTAL : gridMode ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            row.setPadding(
                homeCard ? dp(12) : gridMode ? 0 : dp(8),
                homeCard ? dp(7) : gridMode ? 0 : dp(3),
                homeCard ? dp(12) : gridMode ? 0 : dp(8),
                homeCard ? dp(7) : gridMode ? 0 : dp(3)
            );
            int bg = selected ? selectedBg() : Ui.color(MainActivity.this, Ui.SURFACE);
            int stroke = selected ? Ui.color(MainActivity.this, Ui.PRIMARY) : bg;
            row.setBackground(roundedBg(bg, stroke, dp(10)));
            if (gridMode && !homeCard) row.setPadding(dp(2), dp(2), dp(2), dp(2));
            holder.name.setBackgroundColor(Color.TRANSPARENT);
            holder.meta.setBackgroundColor(Color.TRANSPARENT);
            row.setForeground(selectableItemBackground());
            boolean choosing = (enteringSelection || !selectedPaths.isEmpty()) && !isVirtualActionItem(item);
            row.setSelected(selected);
            holder.thumbFrame.setSelected(selected);
            String actionName = choosing ? (selected ? (japaneseUi() ? "選択を解除" : "Deselect") : t("Select"))
                : isBookFolder(item) ? t("Open collection") : item.directory ? t("Open folder") : t("Open");
            row.setContentDescription(actionName + ": " + item.name);
            holder.thumb.setContentDescription(null);
            holder.thumb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            holder.playBadge.setContentDescription(null);
            holder.playBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            RecyclerView.LayoutParams rowParams = row.getLayoutParams() instanceof RecyclerView.LayoutParams
                ? (RecyclerView.LayoutParams) row.getLayoutParams()
                : new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT);
            int gap = homeCard ? dp(4) : gridMode ? dp(mediaThumb ? 5 : 4) : dp(1);
            rowParams.setMargins(homeCard ? dp(10) : gridMode ? dp(mediaThumb ? 5 : 4) : dp(20), gap, homeCard ? dp(10) : gridMode ? dp(mediaThumb ? 5 : 4) : dp(12), gap);

            if (true) {
                holder.thumb.setVisibility(View.VISIBLE);
                holder.thumb.setTag(item.path);
                holder.thumb.setBackgroundColor(mediaThumb ? Ui.color(MainActivity.this, Ui.SURFACE_VARIANT) : Color.TRANSPARENT);
                if (mediaThumb) {
                    holder.thumb.clearColorFilter();
                    Bitmap cached = thumbnailCacheGet(thumbnailKey(item));
                    if (cached != null) {
                        holder.thumb.setPadding(0, 0, 0, 0);
                        holder.thumb.setScaleType(bookshelfMode && !homeCard ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
                        holder.thumb.setImageBitmap(cached);
                    } else if (isThumbnailSkipped(item.path)) {
                        int placeholderPad = gridMode ? dp(44) : dp(10);
                        holder.thumb.setPadding(placeholderPad, placeholderPad, placeholderPad, placeholderPad);
                        holder.thumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                        holder.thumb.setImageResource(placeholderIconRes(item));
                    } else {
                        int placeholderPad = gridMode ? dp(46) : dp(12);
                        holder.thumb.setPadding(placeholderPad, placeholderPad, placeholderPad, placeholderPad);
                        holder.thumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                        holder.thumb.setImageResource(placeholderIconRes(item));
                        loadThumbnail(item, holder.thumb);
                    }
                } else {
                    int iconPad = homeCard ? dp(11) : gridMode ? dp(14) : dp(4);
                    holder.thumb.setPadding(iconPad, iconPad, iconPad, iconPad);
                    holder.thumb.setScaleType(gridMode ? ImageView.ScaleType.CENTER_INSIDE : ImageView.ScaleType.CENTER);
                    holder.thumb.setImageResource(placeholderIconRes(item));
                    holder.thumb.setColorFilter(Ui.kindColor(MainActivity.this, item.path + " " + item.name));
                }
            }

            holder.name.setSingleLine(!bookshelfMode && !homeCard && (!gridMode || mediaThumb));
            holder.name.setEllipsize(!homeCard && !item.directory && !gridMode ? TextUtils.TruncateAt.MIDDLE : TextUtils.TruncateAt.END);
            holder.name.setMaxLines(homeCard || bookshelfMode ? 2 : gridMode && !mediaThumb ? 2 : 1);
            holder.name.setGravity(homeCard ? Gravity.START | Gravity.CENTER_VERTICAL : gridMode ? Gravity.START : Gravity.CENTER_VERTICAL);
            holder.name.setText(item.name);
            holder.name.setTextSize(homeCard ? 14 : gridMode ? 13 : 14);
            holder.name.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE));
            holder.name.setIncludeFontPadding(false);
            holder.name.setLineSpacing(0, 1f);
            holder.name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            holder.overlayName.setVisibility(View.GONE);
            holder.overlayName.setText("");
            holder.overlayName.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            holder.overlayName.setBackgroundResource(R.drawable.ic_filnio_selected);
            FrameLayout.LayoutParams check = new FrameLayout.LayoutParams(dp(22), dp(22),
                (gridMode ? Gravity.TOP : Gravity.BOTTOM) | Gravity.END);
            if (gridMode) check.setMargins(0, dp(6), dp(6), 0);
            holder.overlayName.setLayoutParams(check);
            holder.overlayName.setVisibility(selected && choosing ? View.VISIBLE : View.GONE);
            holder.playBadge.setVisibility(gridMode && videoThumb ? View.VISIBLE : View.GONE);
            holder.tileMenu.setVisibility(gridMode && !homeCard && isVirtualActionItem(item) ? View.VISIBLE : View.GONE);
            if (gridMode && mediaThumb) {
                holder.tileMenu.setColorFilter(Color.WHITE);
                holder.tileMenu.setBackground(translucentBg(150, 0, 0, 0, 16));
            } else {
                holder.tileMenu.setColorFilter(Ui.color(MainActivity.this, Ui.ON_SURFACE_VARIANT));
                holder.tileMenu.setBackground(filledRoundedBg(Ui.color(MainActivity.this, Ui.SURFACE), dp(24)));
            }
            holder.tileMenu.setContentDescription(t("Actions") + ": " + item.name);
            holder.info.setVisibility(View.VISIBLE);
            holder.meta.setVisibility(View.GONE);
            holder.meta.setText("");
            holder.meta.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE_VARIANT));
            holder.size.setVisibility(View.GONE);
            holder.size.setText("");
            holder.modified.setVisibility(View.GONE);
            holder.modified.setOnClickListener(null);

            if (homeCard) {
                holder.meta.setVisibility(View.VISIBLE);
                holder.meta.setText(homeSubtitle(item));
                holder.meta.setVisibility(homeSubtitle(item).isEmpty() ? View.GONE : View.VISIBLE);
            } else if (gridMode) {
                holder.meta.setVisibility(View.VISIBLE);
                String meta = item.detailOverride != null && !item.detailOverride.isEmpty()
                    ? item.detailOverride
                    : item.directory ? (isBookFolder(item) ? (japaneseUi() ? "シリーズ／巻" : "Series / volume") : folderMeta(item)) : fileKindLabel(item);
                holder.meta.setText(meta);
            } else if (!gridMode) {
                String meta = item.detailOverride != null && !item.detailOverride.isEmpty()
                    ? item.detailOverride
                    : item.directory
                        ? DateFormat.getDateInstance(DateFormat.MEDIUM).format(item.modified)
                        : formatBytes(item.size) + "  " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(item.modified);
                holder.meta.setVisibility(View.VISIBLE);
                holder.meta.setText(meta);
            }

            if (!gridMode && isVirtualActionItem(item)) {
                holder.size.setVisibility(View.GONE);
                holder.modified.setVisibility(View.VISIBLE);
                holder.modified.setColorFilter(Ui.color(MainActivity.this, Ui.ON_SURFACE_VARIANT));
                holder.modified.setClickable(true);
                holder.modified.setFocusable(true);
                holder.modified.setContentDescription(t("Actions") + ": " + item.name);
                holder.modified.setOnClickListener(v -> showFileActions(item));
            }

            rowParams.height = rowHeight;
            row.setLayoutParams(rowParams);
            int thumbBg = bookshelfMode && !homeCard && !Ui.dark(MainActivity.this)
                ? Color.rgb(245, 242, 236)
                : gridMode ? Ui.color(MainActivity.this, Ui.SURFACE_VARIANT) : Color.TRANSPARENT;
            holder.thumbFrame.setBackground(roundedBg(homeCard ? Ui.color(MainActivity.this, Ui.SURFACE_VARIANT) : thumbBg, homeCard ? Ui.color(MainActivity.this, Ui.SURFACE_VARIANT) : thumbBg, dp(gridMode ? 10 : 6)));
            holder.thumbFrame.setClipToOutline(gridMode);
            holder.thumbFrame.setLayoutParams(homeCard
                ? new LinearLayout.LayoutParams(dp(44), dp(44))
                : gridMode
                ? new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, previewHeight)
                : new LinearLayout.LayoutParams(dp(48), dp(48)));
            holder.thumb.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            holder.info.setPadding(homeCard ? dp(14) : gridMode && mediaThumb ? dp(6) : dp(10), homeCard ? dp(2) : gridMode && mediaThumb ? dp(5) : dp(3), homeCard ? 0 : gridMode && mediaThumb ? dp(6) : dp(10), 0);
            holder.info.setLayoutParams(homeCard
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1)
                : gridMode
                ? new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, fileInfoHeight)
                : new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
            holder.size.setLayoutParams(new LinearLayout.LayoutParams(0, rowHeight));
            holder.modified.setLayoutParams(new LinearLayout.LayoutParams(!gridMode ? dp(48) : 0, rowHeight));
            View.OnClickListener openClick = v -> {
                if ((enteringSelection || !selectedPaths.isEmpty()) && !isVirtualActionItem(item)) {
                    toggleSelection(item);
                } else if (item.directory) {
                    if (primary && isBookFolder(item)) openImageBook(item);
                    else if (primary) openPath(item.path, item.name);
                    else openSecondaryPath(item.path);
                } else {
                    if (primary) openFile(item);
                    else {
                        rightPaneActive = true;
                        openFile(item);
                    }
                }
            };
            View.OnLongClickListener openLongClick = v -> {
                if (isVirtualActionItem(item)) {
                    showFileActions(item);
                    return true;
                }
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                toggleSelection(item);
                return true;
            };
            row.setOnClickListener(openClick);
            row.setOnLongClickListener(openLongClick);
            holder.thumbFrame.setOnClickListener(openClick);
            holder.thumbFrame.setOnLongClickListener(openLongClick);
            holder.thumb.setOnClickListener(null);
            holder.thumb.setOnLongClickListener(null);
            holder.thumb.setClickable(false);
            holder.thumb.setLongClickable(false);
            holder.thumb.setFocusable(false);
            holder.info.setOnClickListener(null);
            holder.info.setOnLongClickListener(null);
            holder.info.setClickable(false);
            holder.info.setLongClickable(false);
            holder.info.setFocusable(false);
            holder.name.setOnClickListener(null);
            holder.name.setOnLongClickListener(null);
            holder.name.setClickable(false);
            holder.name.setLongClickable(false);
            holder.name.setFocusable(false);
            holder.meta.setOnClickListener(null);
            holder.meta.setOnLongClickListener(null);
            holder.meta.setClickable(false);
            holder.meta.setLongClickable(false);
            holder.meta.setFocusable(false);
            holder.overlayName.setOnClickListener(null);
            holder.overlayName.setOnLongClickListener(null);
            holder.overlayName.setClickable(false);
            holder.overlayName.setLongClickable(false);
            holder.overlayName.setFocusable(false);
            holder.playBadge.setOnClickListener(null);
            holder.playBadge.setOnLongClickListener(null);
            holder.playBadge.setClickable(false);
            holder.playBadge.setLongClickable(false);
            holder.playBadge.setFocusable(false);
            holder.tileMenu.setOnClickListener(v -> showFileActions(item));
            holder.tileMenu.setOnLongClickListener(v -> {
                if (isVirtualActionItem(item)) {
                    showFileActions(item);
                    return true;
                }
                toggleSelection(item);
                return true;
            });
        }

        private void clearRowActions(LinearLayout row) {
            // Listener setters can mark a view clickable even when passed null.
            row.setOnClickListener(null);
            row.setOnLongClickListener(null);
            row.setClickable(false);
            row.setLongClickable(false);
            row.setFocusable(false);
        }

        private void removeHomeRecentCarousel(LinearLayout row) {
            for (int i = row.getChildCount() - 1; i >= 0; i--) {
                Object tag = row.getChildAt(i).getTag();
                if ("home-recent-carousel".equals(tag)) row.removeViewAt(i);
            }
        }

        private void bindHomeRecentCarousel(RowHolder holder) {
            LinearLayout row = holder.row;
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, 0, 0, dp(6));
            row.setBackgroundColor(Color.TRANSPARENT);
            row.setForeground(null);
            clearRowActions(row);
            holder.thumbFrame.setVisibility(View.GONE);
            holder.info.setVisibility(View.GONE);
            holder.size.setVisibility(View.GONE);
            holder.modified.setVisibility(View.GONE);
            holder.tileMenu.setVisibility(View.GONE);
            holder.playBadge.setVisibility(View.GONE);
            holder.overlayName.setVisibility(View.GONE);

            HorizontalScrollView scroll = new HorizontalScrollView(MainActivity.this);
            scroll.setTag("home-recent-carousel");
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroll.setClipToPadding(false);
            scroll.setPadding(dp(14), 0, dp(14), 0);
            LinearLayout rail = new LinearLayout(MainActivity.this);
            rail.setOrientation(LinearLayout.HORIZONTAL);
            rail.setGravity(Gravity.CENTER_VERTICAL);
            scroll.addView(rail, new HorizontalScrollView.LayoutParams(HorizontalScrollView.LayoutParams.WRAP_CONTENT, HorizontalScrollView.LayoutParams.MATCH_PARENT));

            int added = 0;
            for (String recent : recentList()) {
                String[] parts = recent.split("\\|", 6);
                if (parts.length < 6) continue;
                String location = parts[1];
                String remoteName = decodeToken(parts[2]);
                boolean directory = "dir".equals(parts[3]);
                String name = decodeToken(parts[4]);
                String path = decodeToken(parts[5]);
                if (path == null || path.isEmpty()) continue;
                String label = name == null || name.trim().isEmpty() ? new File(path).getName() : name;
                if (label == null || label.trim().isEmpty()) label = path;
                rail.addView(homeRecentCard(recent, label, recentDisplayPath(location, remoteName, path), directory, path));
                added++;
                if (added >= 10) break;
            }
            int railHeight;
            if (added == 0) {
                TextView hint = label(t("Open files to see them here"), 14, false);
                hint.setTag("home-recent-carousel");
                hint.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE_VARIANT));
                hint.setSingleLine(false);
                hint.setMaxLines(3);
                hint.setPadding(dp(20), 0, dp(20), dp(4));
                railHeight = LinearLayout.LayoutParams.WRAP_CONTENT;
                row.addView(hint, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, railHeight));
            } else {
                railHeight = Math.max(dp(140), dp(88) + scaledLabel(18) + scaledLabel(16));
                row.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, railHeight));
            }
            RecyclerView.LayoutParams params = row.getLayoutParams() instanceof RecyclerView.LayoutParams
                ? (RecyclerView.LayoutParams) row.getLayoutParams()
                : new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT);
            params.height = added == 0 ? RecyclerView.LayoutParams.WRAP_CONTENT : railHeight + dp(6);
            params.setMargins(0, 0, 0, dp(4));
            row.setLayoutParams(params);
        }

        private View homeRecentCard(String recent, String label, String detail, boolean directory, String path) {
            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(10), dp(10), dp(10), dp(10));
            card.setBackground(roundedBg(Ui.color(MainActivity.this, Ui.SURFACE), Ui.color(MainActivity.this, Ui.OUTLINE), Ui.radiusCard(MainActivity.this)));
            card.setForeground(selectableItemBackground());
            card.setClickable(true);
            card.setFocusable(true);
            card.setContentDescription((directory ? t("Open folder") : t("Open")) + ": " + label);
            LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(Math.min(dp(246), Math.max(dp(156), scaledLabel(13) * 11)), LinearLayout.LayoutParams.MATCH_PARENT);
            cardParams.setMargins(dp(5), 0, dp(5), 0);
            card.setLayoutParams(cardParams);

            ImageView thumb = new ImageView(MainActivity.this);
            FileItem recentItem = new FileItem(label, path, directory, 0, 0);
            thumb.setTag(path);
            boolean canShowThumbnail = !directory && (isImage(label) || isVideo(label) || isPdf(label)) && (safe(path).startsWith("content://") || new File(safe(path)).exists());
            Bitmap cachedThumb = canShowThumbnail ? thumbnailCacheGet(thumbnailKey(recentItem)) : null;
            if (cachedThumb != null) {
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumb.setPadding(0, 0, 0, 0);
                thumb.clearColorFilter();
                thumb.setImageBitmap(cachedThumb);
            } else {
                thumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                thumb.setPadding(dp(16), dp(16), dp(16), dp(16));
                thumb.setImageResource(directory ? R.drawable.ic_filehub_folder : placeholderIconRes(recentItem));
                thumb.setColorFilter(Ui.kindColor(MainActivity.this, path + " " + label));
                if (canShowThumbnail && !isThumbnailSkipped(path)) loadThumbnail(recentItem, thumb);
            }
            thumb.setBackground(roundedBg(Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), dp(12)));
            card.addView(thumb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));

            TextView titleText = label(label, 13, true);
            titleText.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE));
            titleText.setSingleLine(true);
            titleText.setEllipsize(TextUtils.TruncateAt.END);
            titleText.setIncludeFontPadding(false);
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(dp(28), scaledLabel(18)));
            titleParams.setMargins(0, dp(8), 0, 0);
            card.addView(titleText, titleParams);

            TextView detailText = label(detail == null || detail.isEmpty() ? " " : detail, 11, false);
            detailText.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE_VARIANT));
            detailText.setSingleLine(true);
            detailText.setEllipsize(TextUtils.TruncateAt.END);
            detailText.setIncludeFontPadding(false);
            card.addView(detailText, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(dp(22), scaledLabel(16))));

            card.setOnClickListener(v -> openRecent(recent));
            return card;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        private void bindStateRow(RowHolder holder, FileItem item) {
            LinearLayout row = holder.row;
            boolean loading = item.path != null && item.path.startsWith("action://loading");
            boolean error = item.path != null && item.path.startsWith("action://remote-error");
            boolean reload = "action://refresh-current".equals(item.path);
            boolean clearFilters = "action://clear-filters".equals(item.path);
            boolean grantAccess = "action://grant-all-files".equals(item.path);
            boolean drivePermission = "action://drive-permission".equals(item.path);
            boolean renewPermission = "action://drive-renew".equals(item.path);
            boolean actionable = reload || clearFilters || grantAccess || renewPermission;
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(loading ? 16 : 22), dp(loading ? 10 : 16), dp(loading ? 16 : 22), dp(loading ? 10 : 16));
            row.setBackground(roundedBg(
                Ui.color(MainActivity.this, loading ? Ui.BACKGROUND : Ui.SURFACE),
                Ui.color(MainActivity.this, loading ? Ui.BACKGROUND : Ui.OUTLINE),
                Ui.radiusCard(MainActivity.this)
            ));
            row.setForeground(loading ? null : selectableItemBackground());
            holder.thumbFrame.setVisibility(View.VISIBLE);
            holder.thumbFrame.setBackground(roundedBg(Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), Ui.radiusCard(MainActivity.this)));
            holder.thumbFrame.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
            holder.thumb.setPadding(loading ? 0 : dp(14), loading ? 0 : dp(14), loading ? 0 : dp(14), loading ? 0 : dp(14));
            holder.thumb.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            if (loading) {
                holder.thumb.setImageDrawable(new ColorDrawable(Ui.color(MainActivity.this, Ui.SURFACE_VARIANT)));
                holder.thumb.clearColorFilter();
            } else {
                holder.thumb.setImageResource(error || drivePermission ? R.drawable.ic_filehub_info : grantAccess ? R.drawable.ic_filehub_storage : reload || clearFilters || renewPermission ? R.drawable.ic_filehub_refresh : R.drawable.ic_filehub_folder);
                holder.thumb.setColorFilter(Ui.color(MainActivity.this, error ? Ui.ERROR : actionable ? Ui.PRIMARY : Ui.ON_SURFACE_VARIANT));
            }
            holder.info.setVisibility(View.VISIBLE);
            holder.info.setPadding(dp(14), 0, 0, 0);
            holder.info.setLayoutParams(new LinearLayout.LayoutParams(0, dp(72), 1));
            holder.name.setText(loading ? " " : drivePermission ? t("Folder access unavailable") : renewPermission ? t("Renew permission") : error ? t("Cannot open") : grantAccess ? t("Allow file access") : reload ? t("Reload") : clearFilters ? t("Clear filters") : t("This folder is empty"));
            holder.name.setTextColor(loading ? Ui.color(MainActivity.this, Ui.SURFACE_VARIANT) : Ui.color(MainActivity.this, error ? Ui.ERROR : Ui.ON_SURFACE));
            holder.name.setTextSize(15);
            holder.name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            holder.name.setSingleLine(true);
            if (loading) holder.name.setBackground(roundedBg(Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), dp(10)));
            else holder.name.setBackgroundColor(Color.TRANSPARENT);
            holder.meta.setVisibility(View.VISIBLE);
            holder.meta.setText(loading ? " " : drivePermission ? item.name : renewPermission ? t("Select the same folder and allow access") : error ? item.name : grantAccess ? t(Build.VERSION.SDK_INT < 30 ? "Allow reading and changing files" : "Android may be hiding files. Open settings to allow access.") : reload ? t("Try loading this folder again") : clearFilters ? t("Show all files") : t("No files in this folder"));
            holder.meta.setTextColor(loading ? Ui.color(MainActivity.this, Ui.SURFACE_VARIANT) : Ui.color(MainActivity.this, error ? Ui.ERROR : Ui.ON_SURFACE_VARIANT));
            holder.meta.setTextSize(12);
            if (loading) holder.meta.setBackground(roundedBg(Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), Ui.color(MainActivity.this, Ui.SURFACE_VARIANT), dp(10)));
            else holder.meta.setBackgroundColor(Color.TRANSPARENT);
            holder.size.setVisibility(View.GONE);
            holder.modified.setVisibility(View.GONE);
            holder.tileMenu.setVisibility(View.GONE);
            holder.playBadge.setVisibility(View.GONE);
            holder.overlayName.setVisibility(View.GONE);
            holder.thumb.setContentDescription(null);
            holder.thumb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            holder.thumb.setOnClickListener(null);
            holder.thumb.setOnLongClickListener(null);
            holder.thumb.setClickable(false);
            holder.thumb.setLongClickable(false);
            holder.thumb.setFocusable(false);
            holder.playBadge.setContentDescription(null);
            holder.playBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            holder.playBadge.setOnClickListener(null);
            holder.playBadge.setOnLongClickListener(null);
            holder.playBadge.setClickable(false);
            holder.playBadge.setLongClickable(false);
            holder.playBadge.setFocusable(false);
            holder.tileMenu.setOnClickListener(null);
            holder.tileMenu.setOnLongClickListener(null);
            holder.tileMenu.setClickable(false);
            holder.tileMenu.setLongClickable(false);
            holder.tileMenu.setFocusable(false);
            holder.info.setOnClickListener(null);
            holder.info.setOnLongClickListener(null);
            holder.info.setClickable(false);
            holder.info.setLongClickable(false);
            holder.info.setFocusable(false);
            holder.name.setOnClickListener(null);
            holder.name.setOnLongClickListener(null);
            holder.name.setClickable(false);
            holder.name.setLongClickable(false);
            holder.name.setFocusable(false);
            holder.meta.setOnClickListener(null);
            holder.meta.setOnLongClickListener(null);
            holder.meta.setClickable(false);
            holder.meta.setLongClickable(false);
            holder.meta.setFocusable(false);
            holder.overlayName.setOnClickListener(null);
            holder.overlayName.setOnLongClickListener(null);
            holder.overlayName.setClickable(false);
            holder.overlayName.setLongClickable(false);
            holder.overlayName.setFocusable(false);
            RecyclerView.LayoutParams params = row.getLayoutParams() instanceof RecyclerView.LayoutParams
                ? (RecyclerView.LayoutParams) row.getLayoutParams()
                : new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT);
            params.height = dp(loading ? 82 : 104);
            params.setMargins(dp(16), dp(loading ? 4 : 10), dp(16), dp(loading ? 4 : 10));
            row.setLayoutParams(params);
            row.setContentDescription(loading ? t("Loading") : error ? t("Cannot open") + ": " + item.name : item.name);
            if (!actionable) {
                clearRowActions(row);
                holder.thumbFrame.setOnClickListener(null);
                holder.thumbFrame.setOnLongClickListener(null);
                holder.thumbFrame.setClickable(false);
                holder.thumbFrame.setLongClickable(false);
                holder.thumbFrame.setFocusable(false);
                return;
            }
            View.OnClickListener click = v -> openPath(item.path, item.name);
            row.setOnClickListener(click);
            row.setOnLongClickListener(null);
            row.setLongClickable(false);
            row.setClickable(true);
            row.setFocusable(true);
            holder.thumbFrame.setOnClickListener(click);
            holder.thumbFrame.setOnLongClickListener(null);
            holder.thumbFrame.setClickable(true);
            holder.thumbFrame.setLongClickable(false);
            holder.thumbFrame.setFocusable(false);
        }

        final class RowHolder extends RecyclerView.ViewHolder {
            final LinearLayout row;
            final FrameLayout thumbFrame;
            final ImageView thumb;
            final TextView overlayName;
            final ImageView playBadge;
            final ImageButton tileMenu;
            final LinearLayout info;
            final TextView name;
            final TextView meta;
            final TextView size;
            final ImageButton modified;

            RowHolder(LinearLayout row, FrameLayout thumbFrame, ImageView thumb, TextView overlayName, ImageView playBadge, ImageButton tileMenu, LinearLayout info, TextView name, TextView meta, TextView size, ImageButton modified) {
                super(row);
                this.row = row;
                this.thumbFrame = thumbFrame;
                this.thumb = thumb;
                this.overlayName = overlayName;
                this.playBadge = playBadge;
                this.tileMenu = tileMenu;
                this.info = info;
                this.name = name;
                this.meta = meta;
                this.size = size;
                this.modified = modified;
            }
        }
    }

    private void toggleDualMode() {
        dualMode = !dualMode;
        if (dualMode && secondaryPath.isEmpty()) {
            secondaryPath = rightPanePath.isEmpty() ? currentPath : rightPanePath;
        }
        if (dualButton != null) dualButton.setText(t(dualMode ? "Single pane" : "Dual pane"));
        render(lastEntries);
        Toast.makeText(this, t(dualMode ? "Dual pane on" : "Dual pane off"), Toast.LENGTH_SHORT).show();
    }

    private void renderSecondaryPane() {
        if (secondaryList == null) return;
        if (dualButton != null) dualButton.setText(t(dualMode ? "Single pane" : "Dual pane"));
        if (secondaryPane != null) secondaryPane.setVisibility(dualMode ? View.VISIBLE : View.GONE);
        applyListAreaOrientation();
        if (!dualMode) return;
        if (secondaryPath == null || secondaryPath.isEmpty()) secondaryPath = currentPath;
        if (secondaryPaneTitle != null) secondaryPaneTitle.setText(t("Other pane") + "  " + secondaryPath);
        if (secondaryPath.equals(loadedSecondaryPath)) {
            renderInto(secondaryList, secondaryEntries, false);
        } else {
            loadSecondaryPane(secondaryPath);
        }
    }

    private void applyListAreaOrientation() {
        if (listArea == null) return;
        boolean wide = getResources().getDisplayMetrics().widthPixels >= dp(840);
        boolean horizontal = dualMode && wide;
        listArea.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        for (int i = 0; i < listArea.getChildCount(); i++) {
            View child = listArea.getChildAt(i);
            LinearLayout.LayoutParams params = horizontal
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
            child.setLayoutParams(params);
        }
    }

    private boolean compactRows() {
        return dualMode && getResources().getDisplayMetrics().widthPixels >= dp(840);
    }

    private boolean phoneCompact() {
        return getResources().getDisplayMetrics().widthPixels < dp(700);
    }

    private boolean shortScreen() {
        return getResources().getDisplayMetrics().heightPixels < dp(700);
    }

    private void loadSecondaryPane(String path) {
        secondaryReads.cancel();
        secondaryReads = browserReads.child();
        ReadScope reads = secondaryReads;
        if (path == null || path.isEmpty() || isVirtualView(path)) {
            secondaryEntries.clear();
            loadedSecondaryPath = "";
            if (secondaryAdapter != null) secondaryAdapter.setItems(new ArrayList<>());
            return;
        }
        if (remote) {
            reads.execute(browseWorker, () -> {
                try {
                    List<FileItem> entries = remoteList(path);
                    postRead(reads, () -> {
                        secondaryPath = path;
                        loadedSecondaryPath = path;
                        secondaryEntries.clear();
                        secondaryEntries.addAll(entries);
                        renderInto(secondaryList, secondaryEntries, false);
                    });
                } catch (Exception ex) {
                    postRead(reads, () -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
                }
            });
        } else {
            reads.execute(browseWorker, () -> {
                File[] files = new File(path).listFiles();
                List<FileItem> entries = new ArrayList<>();
                if (files != null) {
                    for (File file : files) entries.add(new FileItem(file.getName(), file.getAbsolutePath(), file.isDirectory(), file.length(), file.lastModified()));
                    Collections.sort(entries, (a, b) -> {
                        if (a.directory != b.directory) return a.directory ? -1 : 1;
                        return compareItems(a, b);
                    });
                }
                postRead(reads, () -> {
                    secondaryPath = path;
                    loadedSecondaryPath = path;
                    secondaryEntries.clear();
                    secondaryEntries.addAll(entries);
                    renderInto(secondaryList, secondaryEntries, false);
                });
            });
        }
    }

    private void openSecondaryPath(String path) {
        secondaryPath = path;
        if (rightPanePath.isEmpty() || rightPaneActive) rightPanePath = path;
        loadSecondaryPane(path);
    }

    private void loadThumbnail(FileItem item, ImageView target) {
        if (activeImageSession != null || thumbnailReads.isCancelled()) return;
        if (observedThumbnailTargets.add(target)) target.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { }
            @Override public void onViewDetachedFromWindow(View view) { cancelThumbnail((ImageView) view); }
        });
        boolean bookFolder = isBookFolder(item);
        if ((!bookFolder && item.directory) || item.path == null || item.path.isEmpty()) return;
        if (!bookFolder && !shouldShowThumbnail(item)) return;
        cancelThumbnail(target);
        ReadScope reads = thumbnailReads.child();
        thumbnailTargets.put(target, reads);
        boolean remoteCover = remote;
        String memoryKey = thumbnailKey(item);
        long browseToken = documentLoadToken;
        reads.execute(thumbnailWorker, () -> {
            Bitmap bitmap = null;
            boolean deferred = false;
            try {
                ReadScope.checkCurrent();
                if (browseToken != documentLoadToken) return;
                File diskThumb = thumbnailDiskCacheFile(item);
                if (diskThumb.exists()) bitmap = decodeSmallBitmap(diskThumb, dp(260), dp(260));
                if (bitmap == null) {
                    File legacyThumb = legacyPixelThumbnailDiskCacheFile(item);
                    if (legacyThumb != null && legacyThumb.exists()) {
                        bitmap = decodeSmallBitmap(legacyThumb, dp(260), dp(260));
                        if (bitmap != null) {
                            saveThumbnailDiskCache(diskThumb, bitmap);
                            legacyThumb.delete();
                        }
                    }
                }
                if (bitmap == null && remote && playbackLockHolders > 0) {
                    deferred = true;
                    return;
                }
                ReadScope.checkCurrent();
                if (browseToken != documentLoadToken) return;
                if (bitmap == null && remote && System.currentTimeMillis() < remoteThumbnailPausedUntil) {
                    deferred = true;
                    return;
                }
                if (bitmap == null && bookFolder && !isDocumentItem(item)) {
                    List<FileItem> pages;
                    if (remoteCover) {
                        // A cover must not issue one directory request per shelf tile.
                        // Opening the folder populates this snapshot for later visits.
                        List<FileItem> snapshot = readRemoteDirectorySnapshot(item.path);
                        if (snapshot.isEmpty()) {
                            deferred = true;
                            return;
                        }
                        pages = new ArrayList<>();
                        for (FileItem entry : snapshot) {
                            if (!entry.directory && isImage(entry.name)) pages.add(entry);
                        }
                        Collections.sort(pages, this::compareItems);
                    } else {
                        pages = imageEntriesOf(item.path, false);
                    }
                    if (!pages.isEmpty()) {
                        File cover = remoteCover ? cachedRemoteThumbnailSource(pages.get(0)) : new File(pages.get(0).path);
                        bitmap = decodeSmallBitmap(cover, dp(220), dp(300));
                    }
                }
                if (bitmap == null && isDocumentItem(item)) {
                    bitmap = contentUriThumbnail(item);
                    if (bitmap == null && isPdf(item.name)) bitmap = pdfPreview(Uri.parse(item.path), dp(220), dp(220));
                }
                if (bitmap == null && remote && isVideo(item.name)) {
                    if (bitmap == null) {
                        for (long rangeBytes : remoteVideoThumbnailRangeCandidates(item)) {
                            if (playbackLockHolders > 0) {
                                deferred = true;
                                break;
                            }
                            File partial = cachedRemoteRangeThumbnailSource(item, rangeBytes);
                            if (partial.exists()) bitmap = videoPreview(partial);
                            if (bitmap != null) break;
                        }
                    }
                    // Avoid handing full remote movie streams to MediaMetadataRetriever from a scrolling list.
                    // It can block NAS/SFTP playback and makes thumbnails feel slower than a clean placeholder.
                    if (bitmap == null && item.size > 0 && item.size <= 6L * 1024L * 1024L && playbackLockHolders == 0) {
                        File fallback = cachedRemoteThumbnailSource(item);
                        if (fallback.exists()) bitmap = videoPreview(fallback);
                    }
                } else if (bitmap == null && hasRenderableThumbnail(item)) {
                    File file = remote ? cachedRemoteThumbnailSource(item) : new File(item.path);
                    if (file.exists() && file.length() <= 1024L * 1024L * 1024L) {
                        if (isImage(item.name)) bitmap = decodeSmallBitmap(file, dp(180), dp(180));
                        else if (isVideo(item.name)) {
                            bitmap = mediaStoreThumbnail(item);
                            if (bitmap == null) bitmap = videoPreview(file);
                        }
                        else if (isPdf(item.name)) bitmap = pdfPreview(file, dp(180), dp(180));
                        else if (isEpub(item.name)) bitmap = epubCoverPreview(file);
                        else if (isCbz(item.name)) bitmap = cbzCoverPreview(file);
                        else if (isAudio(item.name)) bitmap = audioArtwork(file);
                    }
                }
                if (!remote && bitmap == null) bitmap = mediaStoreThumbnail(item);
                if (bitmap == null && !bookFolder) bitmap = fileCoverThumbnail(item, dp(220), dp(220));
                ReadScope.checkCurrent();
                if (bitmap != null) {
                    Bitmap scaled = scaleBitmapToFit(bitmap, dp(260), dp(260));
                    if (scaled != bitmap && !bitmap.isRecycled()) bitmap.recycle();
                    saveThumbnailDiskCache(diskThumb, scaled);
                    thumbnailCachePut(memoryKey, scaled);
                    clearThumbnailSkip(item.path);
                    String expectedPath = item.path;
                    postRead(reads, () -> {
                        Object tag = target.getTag();
                        if (expectedPath.equals(tag)) {
                            target.setPadding(0, 0, 0, 0);
                            target.setScaleType(bookshelfMode ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
                            target.clearColorFilter();
                            target.setImageBitmap(scaled);
                        } else {
                            queueThumbnailRefresh();
                        }
                    });
                }
                if (bitmap == null && !deferred) markThumbnailSkipped(item.path);
            } catch (Exception ex) {
                if (reads.isCancelled()) return;
                String message = ex.getMessage();
                if (message != null && message.contains("deferred")) deferred = true;
                if (remote && isTransientRemoteFailure(ex)) {
                    if (isRemotePathLookupFailure(ex)) {
                        markThumbnailSkipped(item.path);
                    } else {
                        pauseRemoteThumbnails();
                        deferred = true;
                    }
                }
                if (!deferred) markThumbnailSkipped(item.path);
            } finally {
                thumbnailLoading.remove(item.path);
            }
        });
    }

    private void queueThumbnailRefresh() {
        if (thumbnailRefreshQueued) return;
        thumbnailRefreshQueued = true;
        main.postDelayed(() -> {
            thumbnailRefreshQueued = false;
            refreshListAdapters();
        }, 120);
    }

    private void pauseRemoteThumbnails() {
        remoteThumbnailPausedUntil = System.currentTimeMillis() + 2_000L;
        main.postDelayed(() -> {
            if (System.currentTimeMillis() < remoteThumbnailPausedUntil || playbackLockHolders > 0) return;
            queueThumbnailRefresh();
        }, 2_100L);
    }

    private Bitmap thumbnailCacheGet(String key) {
        if (key == null || key.isEmpty()) return null;
        synchronized (thumbnailCache) {
            return thumbnailCache.get(key);
        }
    }

    private void thumbnailCachePut(String key, Bitmap bitmap) {
        if (key == null || key.isEmpty() || bitmap == null) return;
        synchronized (thumbnailCache) {
            thumbnailCache.put(key, bitmap);
        }
    }

    private int thumbnailCacheSize() {
        synchronized (thumbnailCache) {
            return thumbnailCache.size();
        }
    }

    private void thumbnailCacheClear() {
        synchronized (thumbnailCache) {
            thumbnailCache.evictAll();
        }
    }

    private boolean isThumbnailSkipped(String path) {
        if (path == null || path.isEmpty()) return false;
        Long skippedAt = thumbnailSkipTimes.get(path);
        if (skippedAt == null) {
            if (!thumbnailSkips.contains(path)) return false;
            skippedAt = 0L;
        }
        long retryAfter = remote ? 30_000L : 300_000L;
        if (skippedAt > 0 && System.currentTimeMillis() - skippedAt < retryAfter) return true;
        thumbnailSkips.remove(path);
        thumbnailSkipTimes.remove(path);
        return false;
    }

    private void markThumbnailSkipped(String path) {
        if (path == null || path.isEmpty()) return;
        thumbnailSkips.add(path);
        thumbnailSkipTimes.put(path, System.currentTimeMillis());
    }

    private void clearThumbnailSkip(String path) {
        if (path == null || path.isEmpty()) return;
        thumbnailSkips.remove(path);
        thumbnailSkipTimes.remove(path);
    }

    private long remoteVideoThumbnailRangeBytes(FileItem item) {
        long size = item == null ? 0L : item.size;
        long cap = 1536L * 1024L;
        if (size > 512L * 1024L * 1024L) cap = 512L * 1024L;
        else if (size > 128L * 1024L * 1024L) cap = 1024L * 1024L;
        return Math.max(256L * 1024L, Math.min(cap, size > 0 ? size : cap));
    }

    private long[] remoteVideoThumbnailRangeCandidates(FileItem item) {
        if (pixelPersistentThumbnailItem(item)) {
            return pixelRemoteVideoThumbnailRangeCandidates(item);
        }
        long size = item == null ? 0L : item.size;
        long first = remoteVideoThumbnailRangeBytes(item);
        long second = Math.max(first, Math.min(size > 0 ? size : 4L * 1024L * 1024L, 4L * 1024L * 1024L));
        long third = Math.max(second, Math.min(size > 0 ? size : 10L * 1024L * 1024L, 10L * 1024L * 1024L));
        if (size > 0 && size <= first) return new long[] {first};
        if (size > 0 && size <= second) return first == second ? new long[] {first} : new long[] {first, second};
        if (second == first) return third == second ? new long[] {first} : new long[] {first, third};
        return third == second ? new long[] {first, second} : new long[] {first, second, third};
    }

    private long[] pixelRemoteVideoThumbnailRangeCandidates(FileItem item) {
        long size = item == null ? 0L : item.size;
        long first = Math.min(size > 0 ? size : 2L * 1024L * 1024L, 2L * 1024L * 1024L);
        long second = Math.min(size > 0 ? size : 8L * 1024L * 1024L, 8L * 1024L * 1024L);
        long third = Math.min(size > 0 ? size : 16L * 1024L * 1024L, 16L * 1024L * 1024L);
        if (second <= first) return new long[] {first};
        if (third <= second) return new long[] {first, second};
        return new long[] {first, second, third};
    }

    // Include the connection, not credentials. Unrelated accounts often expose identical paths.
    private String mediaSource() {
        return remote ? new JSONArray(Arrays.asList("remote", activeRemoteProtocol,
            safe(activeRemoteHostSpec).isEmpty() ? activeRemoteHost : activeRemoteHostSpec,
            activeRemotePort, activeRemoteUser)).toString() : "local";
    }

    private String thumbnailKey(FileItem item) {
        return ImagePagerSession.mediaKey(mediaSource(), item);
    }

    private File thumbnailDiskCacheFile(FileItem item) {
        File folder = pixelPersistentThumbnailItem(item)
            ? new File(getFilesDir(), "persistent-pixel-thumbnails")
            : new File(getCacheDir(), remote ? "remote-thumb-bitmaps" : "local-thumb-bitmaps");
        if (!folder.exists()) folder.mkdirs();
        String stamp = thumbnailKey(item);
        return new File(folder, sha1Name(stamp) + ".jpg");
    }

    private File legacyPixelThumbnailDiskCacheFile(FileItem item) {
        return null;
    }

    private boolean pixelPersistentThumbnailItem(FileItem item) {
        if (item == null || item.path == null) return false;
        String path = normalizeConnectionStartPath(item.path).toLowerCase(Locale.US);
        return path.equals("/pixel") || path.startsWith("/pixel/");
    }

    private void saveThumbnailDiskCache(File target, Bitmap bitmap) {
        if (target == null || bitmap == null || target.exists()) return;
        File part = new File(target.getParentFile(), target.getName() + ".part");
        try (FileOutputStream out = new FileOutputStream(part, false)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out);
            out.flush();
            if (target.exists()) target.delete();
            if (part.renameTo(target) && managedCacheFile(target)) queueCacheTrim();
        } catch (Exception ignored) {
            if (part.exists()) part.delete();
        }
    }

    private boolean managedCacheFile(File file) {
        if (file == null) return false;
        try {
            String cacheRoot = getCacheDir().getCanonicalPath();
            String path = file.getCanonicalPath();
            return path.equals(cacheRoot) || path.startsWith(cacheRoot + File.separator);
        } catch (Exception ignored) {
            return false;
        }
    }

    private String remoteDirectoryCacheKey(String path) {
        String connectionIdentity = safe(activeRemoteHostSpec).trim();
        if (connectionIdentity.isEmpty()) connectionIdentity = safe(activeRemoteHost).trim();
        return normalizeRemoteProtocol(activeRemoteProtocol) + "|"
            + connectionIdentity.toLowerCase(Locale.US) + "|"
            + activeRemotePort + "|" + safe(activeRemoteUser).trim().toLowerCase(Locale.US) + "|"
            + normalizeConnectionStartPath(path);
    }

    private File remoteDirectorySnapshotFile(String path) {
        File folder = new File(getFilesDir(), "remote-directory-snapshots");
        if (!folder.exists()) folder.mkdirs();
        return new File(folder, sha1Name(remoteDirectoryCacheKey(path)) + ".json");
    }

    private List<FileItem> readRemoteDirectorySnapshot(String path) {
        String key = remoteDirectoryCacheKey(path);
        List<FileItem> memory = remoteDirectoryMemoryCache.get(key);
        if (memory != null && !memory.isEmpty()) return new ArrayList<>(memory);
        File file = remoteDirectorySnapshotFile(path);
        if (!file.exists() || file.length() <= 0) return Collections.emptyList();
        try {
            JSONObject root = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            if (!key.equals(root.optString("key"))) return Collections.emptyList();
            long savedAt = root.optLong("savedAt", 0L);
            if (savedAt <= 0 || System.currentTimeMillis() - savedAt > 30L * 24L * 60L * 60L * 1000L) {
                file.delete();
                return Collections.emptyList();
            }
            JSONArray rows = root.optJSONArray("entries");
            if (rows == null) return Collections.emptyList();
            List<FileItem> entries = new ArrayList<>();
            for (int i = 0; i < rows.length() && i < 5000; i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null) continue;
                String name = row.optString("name", "");
                String itemPath = row.optString("path", "");
                if (name.isEmpty() || itemPath.isEmpty()) continue;
                entries.add(new FileItem(name, itemPath, row.optBoolean("directory", false), row.optLong("size", 0L), row.optLong("modified", 0L)));
            }
            if (!entries.isEmpty()) remoteDirectoryMemoryCache.put(key, new ArrayList<>(entries));
            return entries;
        } catch (Exception ignored) {
            file.delete();
            return Collections.emptyList();
        }
    }

    private void writeRemoteDirectorySnapshot(String path, List<FileItem> entries) {
        if (entries == null) return;
        String key = remoteDirectoryCacheKey(path);
        remoteDirectoryMemoryCache.put(key, new ArrayList<>(entries));
        File target = remoteDirectorySnapshotFile(path);
        File part = new File(target.getParentFile(), target.getName() + ".part");
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("key", key);
            root.put("savedAt", System.currentTimeMillis());
            JSONArray rows = new JSONArray();
            for (FileItem item : entries) {
                if (item == null || isStateRow(item)) continue;
                JSONObject row = new JSONObject();
                row.put("name", safe(item.name));
                row.put("path", safe(item.path));
                row.put("directory", item.directory);
                row.put("size", item.size);
                row.put("modified", item.modified);
                rows.put(row);
            }
            root.put("entries", rows);
            try (FileOutputStream out = new FileOutputStream(part, false)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            if (target.exists()) target.delete();
            if (!part.renameTo(target)) throw new IOException("Cannot save directory snapshot");
            trimRemoteDirectorySnapshots(target.getParentFile());
        } catch (Exception ignored) {
            if (part.exists()) part.delete();
        }
    }

    private void trimRemoteDirectorySnapshots(File folder) {
        File[] files = folder == null ? null : folder.listFiles((dir, name) -> name.endsWith(".json"));
        if (files == null || files.length <= 120) return;
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < files.length - 120; i++) files[i].delete();
    }

    private String sha1Name(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest((value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder();
            for (byte b : hash) builder.append(String.format(Locale.US, "%02x", b & 0xff));
            return builder.toString();
        } catch (Exception ignored) {
            return safeFileName(value);
        }
    }


    private File cachedRemoteRangeThumbnailSource(FileItem item, long bytes) throws Exception {
        if (item.size <= 0) throw new Exception("Remote size unknown");
        long length = Math.min(item.size, bytes);
        File folder = new File(getCacheDir(), "remote-thumbnails");
        Files.createDirectories(folder.toPath());
        File target = new File(folder, sha1Name(thumbnailKey(item)) + ".head" + length);
        if (target.exists() && target.length() == length) return target;
        File part = File.createTempFile("range-", ".part", folder);
        try {
            try (FileOutputStream out = new FileOutputStream(part, false)) {
                remoteThumbnailCopyRange(item.path, out, 0, length);
            }
            ReadScope.checkCurrent();
            Files.move(part.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            part.delete();
        }
        queueCacheTrim();
        return target;
    }

    private void remoteThumbnailCopyRange(String remotePath, OutputStream output, long start, long length) throws Exception {
        ReadScope.checkCurrent();
        if (ReadScope.current() != null) {
            remoteThumbnailSlot.acquire();
            try { scopedRemoteRead(client -> { client.copyRange(remotePath, output, start, length); return null; }); }
            finally { remoteThumbnailSlot.release(); }
            return;
        }
        boolean acquired = false;
        RemoteClient client = null;
        boolean reusable = false;
        long generation = remoteConnectionGeneration;
        try {
            remoteThumbnailSlot.acquire();
            acquired = true;
            client = remoteThumbnailClients.poll();
            if (client == null || !client.isConnected()) client = connectActiveRemoteClient();
            client.copyRange(remotePath, output, start, length);
            reusable = true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ex;
        } catch (Exception ex) {
            if (isTransientRemoteFailure(ex)) pauseRemoteThumbnails();
            throw ex;
        } finally {
            if (client != null) {
                if (!reusable || generation != remoteConnectionGeneration || !remoteThumbnailClients.offer(client)) {
                    try {
                        client.close();
                    } catch (Exception ignored) {
                    }
                }
            }
            if (acquired) remoteThumbnailSlot.release();
        }
    }

    private void remoteThumbnailDownload(FileItem item, File target) throws Exception {
        ReadScope.checkCurrent();
        if (ReadScope.current() != null) {
            remoteThumbnailSlot.acquire();
            try { scopedRemoteRead(client -> { client.download(item.path, target.getAbsolutePath(), null, item.size); return null; }); }
            finally { remoteThumbnailSlot.release(); }
            return;
        }
        boolean acquired = false;
        RemoteClient client = null;
        boolean reusable = false;
        long generation = remoteConnectionGeneration;
        try {
            remoteThumbnailSlot.acquire();
            acquired = true;
            client = remoteThumbnailClients.poll();
            if (client == null || !client.isConnected()) client = connectActiveRemoteClient();
            client.download(item.path, target.getAbsolutePath(), null, item.size);
            reusable = true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ex;
        } catch (Exception ex) {
            if (isTransientRemoteFailure(ex)) pauseRemoteThumbnails();
            throw ex;
        } finally {
            if (client != null) {
                if (!reusable || generation != remoteConnectionGeneration || !remoteThumbnailClients.offer(client)) {
                    try {
                        client.close();
                    } catch (Exception ignored) {
                    }
                }
            }
            if (acquired) remoteThumbnailSlot.release();
        }
    }

    private File cachedRemoteThumbnailSource(FileItem item) throws Exception {
        if (playbackLockHolders > 0) throw new Exception("Remote thumbnail deferred during playback");
        // List scrolling must not compete with folder navigation for large files.
        long imageLimit = 8L * 1024L * 1024L;
        long videoLimit = 3L * 1024L * 1024L;
        long pdfLimit = 8L * 1024L * 1024L;
        long limit = isVideo(item.name) ? videoLimit : isPdf(item.name) ? pdfLimit : imageLimit;
        if (item.size > limit) throw new Exception("Remote thumbnail skipped: " + item.name);
        File folder = new File(getCacheDir(), "remote-thumbnails");
        Files.createDirectories(folder.toPath());
        File target = new File(folder, sha1Name(thumbnailKey(item)) + ".cache");
        if (target.exists() && (item.size <= 0 || target.length() == item.size)) return target;
        File part = File.createTempFile("cover-", ".part", folder);
        try {
            remoteThumbnailDownload(item, part);
            ReadScope.checkCurrent();
            if (item.size > 0 && part.length() != item.size) throw new IOException("Incomplete thumbnail source");
            Files.move(part.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            part.delete();
        }
        queueCacheTrim();
        return target;
    }

    private Bitmap scaleBitmapToFit(Bitmap source, int maxWidth, int maxHeight) {
        if (source == null) return null;
        int width = source.getWidth();
        int height = source.getHeight();
        if (width <= 0 || height <= 0) return source;
        float scale = Math.min((float) maxWidth / width, (float) maxHeight / height);
        if (scale >= 1f) return source;
        int targetWidth = Math.max(1, Math.round(width * scale));
        int targetHeight = Math.max(1, Math.round(height * scale));
        return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true);
    }

    private String safeFileName(String value) {
        String clean = value == null ? "file" : value.replaceAll("[^A-Za-z0-9._-]+", "_");
        if (clean.length() > 160) clean = clean.substring(clean.length() - 160);
        return clean.isEmpty() ? "file" : clean;
    }

    private Bitmap mediaStoreThumbnail(FileItem item) {
        if (Build.VERSION.SDK_INT < 29) return null;
        Uri content = findMediaUri(item);
        if (content == null) return null;
        try {
            return getContentResolver().loadThumbnail(content, new android.util.Size(dp(96), dp(96)), currentReadSignal());
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap contentUriThumbnail(FileItem item) {
        if (Build.VERSION.SDK_INT < 29 || item == null || item.path == null || !item.path.startsWith("content://")) return null;
        try {
            return getContentResolver().loadThumbnail(Uri.parse(item.path), new android.util.Size(dp(220), dp(220)), currentReadSignal());
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean shouldShowThumbnail(FileItem item) {
        if (item == null || item.directory) return false;
        String name = safe(item.name);
        return !isText(name) && !isHtml(name);
    }

    private BookProgressStore shelfStore() {
        if (shelfProgress == null) shelfProgress = new BookProgressStore(this);
        return shelfProgress;
    }

    private String bookIdentity(FileItem item) { return item == null ? "" : bookIdentity(item.path); }
    private String bookIdentity(String path) {
        String identity = folderViewIdentity(path);
        return identity.isEmpty() ? "" : sha1Name(identity);
    }

    private List<String> shelfAncestors(FileItem item) {
        List<String> ids = new ArrayList<>();
        String parent = shelfParents.get(bookIdentity(item));
        if (parent == null) parent = bookIdentity(currentPath);
        while (parent != null && !parent.isEmpty() && !ids.contains(parent) && ids.size() < 24) {
            ids.add(parent); parent = shelfParents.get(parent);
        }
        return ids;
    }

    private String shelfName(FileItem item) {
        String name = safe(item.name);
        if (!item.directory) name = name.replaceFirst("(?i)\\.(pdf|epub|cbz|png|jpe?g|webp|avif)$", "");
        return name.replace('_', ' ');
    }

    private void rememberShelfFolder(String path, List<FileItem> entries) {
        String id = bookIdentity(path);
        if (id.isEmpty() || entries == null || entries.stream().anyMatch(this::isStateRow)) return;
        int images=0,dirs=0,other=0,volumes=0;
        for (FileItem child : entries) {
            if (isVirtualActionItem(child)) continue;
            String childId = bookIdentity(child);
            if (!childId.isEmpty() && !childId.equals(id)) shelfParents.put(childId,id);
            if (child.directory) {
                dirs++;
                if (child.name.matches(".*(?:[0-9０-９]+\\s*巻|[Vv][Oo][Ll]\\.?\\s*[0-9]+).*$")) volumes++;
            } else if (isImage(child.name)) images++;
            else if (!child.name.equals(".nomedia") && !child.name.equals(".DS_Store") && !child.name.equalsIgnoreCase("Thumbs.db")) other++;
        }
        if (shelfParents.size()>2000) shelfParents.clear();
        shelfStore().folder(id,images>0&&dirs==0&&other==0,images,volumes);
    }

    private boolean shelfCollection(FileItem item) {
        if (!item.directory) return false;
        BookProgressStore.Folder info = shelfStore().folder(bookIdentity(item));
        return info == null || !info.imageBook;
    }

    // A downloaded preview may have a different cache filename on every open.
    private String readingPositionKey(String format, FileItem item) {
        if (remote && !isDocumentItem(item)) return format + ":remote:" + bookIdentity(item);
        return format + ":" + item.path;
    }

    private String shelfLegacyPreference(FileItem item) {
        if (item.directory) return PREF_MEDIA_POS_PREFIX + "image-book:" + (isDocumentItem(item) ? FolderViewPreferences.identity(item.path, "") : (remote ? safe(remoteLabel)+":" : "")+item.path);
        if (isCbz(item.name)) return PREF_MEDIA_POS_PREFIX+readingPositionKey("cbz",item);
        if (isPdf(item.name)) return PREF_MEDIA_POS_PREFIX+readingPositionKey("pdf",item);
        if (isEpub(item.name)) return PREF_MEDIA_POS_PREFIX+readingPositionKey("epub",item);
        return "";
    }

    private BookProgressStore.Entry shelfState(FileItem item) {
        String id=bookIdentity(item);
        BookProgressStore.Entry entry=shelfStore().get(id,item);
        if (entry!=null) return entry;
        String legacy=shelfLegacyPreference(item);
        int page=legacy.isEmpty()?0:prefs().getInt(legacy,0);
        if (page<=0) return null;
        return new BookProgressStore.Entry(id,item,shelfAncestors(item),"",legacy,page,0,0,true,false);
    }

    private boolean matchesShelfFilter(FileItem item) {
        if ("all".equals(shelfFilter)) return true;
        BookProgressStore.Entry e=shelfState(item);
        boolean reading=e!=null&&e.reading() || shelfCollection(item)&&shelfStore().readingUnder(bookIdentity(item));
        boolean complete=e!=null&&e.complete;
        return "reading".equals(shelfFilter)?reading:"complete".equals(shelfFilter)?complete:!reading&&!complete;
    }

    private String shelfStatus(FileItem item) {
        BookProgressStore.Entry e=shelfState(item);
        if (e!=null && e.complete) return "読了";
        if (e!=null && e.opened) return e.total>0?e.percent()+"% · "+(e.page+1)+" / "+e.total+(isEpub(item.name)?"章":"ページ"):"続きを読む · "+(e.page+1)+"ページ";
        if (shelfCollection(item)&&shelfStore().readingUnder(bookIdentity(item))) return "読書中の巻あり";
        return "未読";
    }

    private String shelfDetail(FileItem item) {
        BookProgressStore.Folder info=shelfStore().folder(bookIdentity(item));
        if (item.directory) return info!=null&&info.imageBook?"全"+info.pages+"ページ":info!=null&&info.volumes>0?info.volumes+"巻のシリーズ":"シリーズ / コレクション";
        if (isPdf(item.name)) return "PDF";
        if (isEpub(item.name)) return "EPUB";
        if (isCbz(item.name)) return "コミック · CBZ";
        return "画像の本";
    }

    private void openShelfBook(FileItem item) {
        if ("action://clear-filters".equals(item.path)) { shelfFilter="all"; clearFilters(); return; }
        if (isVirtualActionItem(item) || isStateRow(item)) { openPath(item.path,item.name); return; }
        if (enteringSelection || !selectedPaths.isEmpty()) { toggleSelection(item); return; }
        if (item.directory) openImageBook(item); else openFile(item);
    }

    private void renderBookshelf(RecyclerView target, List<FileItem> entries) {
        if (activeImageSession == null) Ui.applySystemBars(this);
        if (bookshelfAdapter==null) bookshelfAdapter=new BookshelfAdapter(this,new BookshelfAdapter.Host() {
            public String title(){return title==null||title.getText().length()==0?"本棚":title.getText().toString();}
            public String filter(){return shelfFilter;}
            public int paneWidth(){int width=getResources().getDisplayMetrics().widthPixels;return dualMode&&width>=dp(840)?width/2:width;}
            public int columns(){return gridColumnCount(paneWidth());}
            public String name(FileItem item){return shelfName(item);}
            public String detail(FileItem item){return shelfDetail(item);}
            public String status(FileItem item){return shelfStatus(item);}
            public boolean collection(FileItem item){return shelfCollection(item);}
            public boolean selected(FileItem item){return selectedPaths.contains(item.path);}
            public boolean selecting(){return enteringSelection||!selectedPaths.isEmpty();}
            public void select(FileItem item){toggleSelection(item);}
            public BookProgressStore.Entry progress(FileItem item){return shelfState(item);}
            public BookProgressStore.Entry continuation(){return shelfStore().latest(bookIdentity(currentPath));}
            public void open(FileItem item){openShelfBook(item);}
            public void actions(FileItem item){showFileActions(item);}
            public void filter(String value){shelfFilter=value;render(lastEntries);}
            public void sort(){showShelfSort();}
            public void density(){prefs().edit().putInt("shelf_columns",prefs().getInt("shelf_columns",3)==3?2:3).apply();render(lastEntries);}
            public void cover(FileItem item,ImageView image){loadShelfCover(item,image);}
            public void cancel(ImageView image){cancelThumbnail(image);}
        });
        int columns=bookshelfAdapter.host.columns();
        if (!(target.getLayoutManager() instanceof GridLayoutManager) || ((GridLayoutManager)target.getLayoutManager()).getSpanCount()!=columns)
            target.setLayoutManager(new GridLayoutManager(this,columns));
        ((GridLayoutManager)target.getLayoutManager()).setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup(){
            @Override public int getSpanSize(int position){return bookshelfAdapter.fullSpan(position)?columns:1;}
        });
        if (target.getAdapter()!=bookshelfAdapter) target.setAdapter(bookshelfAdapter);
        List<FileItem> visible=new ArrayList<>(filtered(entries));
        if ("recent".equals(prefs().getString("shelf_sort","title"))) visible.sort((a,b)->{
            BookProgressStore.Entry x=shelfState(a),y=shelfState(b);
            int order=Long.compare(y==null?0:y.updated,x==null?0:x.updated);
            return order==0?NaturalNameOrder.compare(a.name,b.name):order;
        });
        else if ("added".equals(prefs().getString("shelf_sort","title"))) visible.sort((a,b)->Long.compare(b.modified,a.modified));
        if (visible.isEmpty()) visible.add(new FileItem("all".equals(shelfFilter)&&filterQuery.isEmpty()?"まだ本がありません":"条件に合う本がありません",hasRealRows(entries)?"action://clear-filters":"action://empty-folder",false,0,0));
        bookshelfAdapter.submit(visible);
    }

    private void showShelfSort() {
        List<MoreAction> actions=new ArrayList<>();
        String[] values={"title","recent","added"},labels={"タイトル順","最近読んだ順","更新が新しい順"};
        for (int i=0;i<values.length;i++) {
            String value=values[i];actions.add(new MoreAction(labels[i],"","view",()->{prefs().edit().putString("shelf_sort",value).apply();render(lastEntries);}));
        }
        showActionList("本棚の並べ替え",actions);
    }

    private void markShelfBook(FileItem item,boolean complete) {
        BookProgressStore.Entry previous=shelfState(item);
        if (!complete) {
            String key=previous==null?shelfLegacyPreference(item):previous.legacyPreference;
            if (!key.isEmpty()) prefs().edit().remove(key).apply();
        }
        shelfStore().mark(bookIdentity(item),item,shelfAncestors(item),title==null?"":title.getText().toString(),complete);
        refreshListAdapters();
    }

    private int shelfSavedPage(FileItem item,int fallback) {
        BookProgressStore.Entry entry=shelfStore().get(bookIdentity(item),item);
        if (entry != null && !entry.opened) return 0;
        if (isDocumentItem(item) && entry != null && entry.reading()) return entry.page;
        return fallback;
    }

    private void rememberBookReading(FileItem item,String preference,int page,int total) {
        if (item==null || total<=0) return;
        BookProgressStore.Entry old=shelfStore().get(bookIdentity(item),item);
        String parent=old!=null&&!old.parentTitle.isEmpty()?old.parentTitle:title==null?"":title.getText().toString();
        shelfStore().update(bookIdentity(item),item,shelfAncestors(item),parent,preference,page,total);
    }

    private void rememberImageReading(ImagePagerSession session,int page) {
        if (!session.bookMode || session.shelfBook==null || session.pages.isEmpty() || page<0) return;
        shelfStore().update(session.shelfIdentity,session.shelfBook,session.shelfAncestors,session.shelfParentTitle,
            PREF_MEDIA_POS_PREFIX+session.bookPositionKey,page,session.pages.size());
    }

    private File shelfCoverFile(String id) { return new File(new File(getCacheDir(),"shelf-covers"),id+".jpg"); }
    private void cacheReadCover(ImagePagerSession session,FileItem page,Bitmap bitmap) throws IOException {
        if (bitmap==null || !session.bookMode || session.shelfIdentity.isEmpty() || session.pages.isEmpty() || !session.pages.get(0).path.equals(page.path)) return;
        List<String> ids=new ArrayList<>();ids.add(session.shelfIdentity);ids.addAll(session.shelfAncestors.subList(0,Math.min(2,session.shelfAncestors.size())));
        Bitmap small=scaleBitmapToFit(bitmap,dp(240),dp(340));
        try {
            for(String id:ids){ReadScope.checkCurrent();File target=shelfCoverFile(id);target.getParentFile().mkdirs();File part=File.createTempFile("cover-",".part",target.getParentFile());
                try {
                    try (FileOutputStream output = new FileOutputStream(part)) {
                        if (!small.compress(Bitmap.CompressFormat.JPEG, 85, output)) throw new IOException("Cannot cache book cover");
                        output.flush();
                    }
                    ReadScope.checkCurrent();Files.move(part.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }finally{part.delete();}}
            File[] files=shelfCoverFile(session.shelfIdentity).getParentFile().listFiles((dir,name)->name.endsWith(".jpg"));
            if(files!=null&&files.length>240){Arrays.sort(files,java.util.Comparator.comparingLong(File::lastModified));for(int i=0;i<files.length-240;i++)files[i].delete();}
        } finally {if(small!=bitmap&&!small.isRecycled())small.recycle();}
    }

    private void loadShelfCover(FileItem item, ImageView target) {
        if (activeImageSession != null || thumbnailReads.isCancelled()) return;
        cancelThumbnail(target);
        ReadScope reads = thumbnailReads.child();
        thumbnailTargets.put(target, reads);
        String id = bookIdentity(item), expectedPath = item.path;
        boolean remoteCover = remote;
        long token = documentLoadToken;
        reads.execute(coverWorker, () -> {
            Bitmap bitmap = null;
            try {
                ReadScope.checkCurrent();
                File cached = shelfCoverFile(id);
                if (cached.isFile() && cached.length() > 0) bitmap = decodeSmallBitmap(cached, dp(240), dp(340));
                boolean fromCache = bitmap != null;
                if (bitmap == null && isDocumentItem(item)) bitmap = contentUriThumbnail(item);
                if (bitmap == null) {
                    FileItem source = BookCoverResolver.resolve(item, folder -> {
                        ReadScope.checkCurrent();
                        if (isDocumentItem(folder)) return DocumentFolderRead.read(getContentResolver(), Uri.parse(folder.path));
                        if (remoteCover) return remoteList(folder.path);
                        File[] files = new File(folder.path).listFiles();
                        if (files == null) throw new IOException("Cannot list cover folder");
                        List<FileItem> children = new ArrayList<>();
                        for (File f : files) children.add(new FileItem(f.getName(), f.getAbsolutePath(), f.isDirectory(), f.length(), f.lastModified()));
                        return children;
                    });
                    if (source != null) bitmap = decodeShelfCoverSource(source, remoteCover);
                }
                ReadScope.checkCurrent();
                if (bitmap == null) return;
                if (!fromCache) {
                File cover = shelfCoverFile(id);cover.getParentFile().mkdirs();
                File part = File.createTempFile("cold-cover-", ".part", cover.getParentFile());
                try {
                    try (FileOutputStream output = new FileOutputStream(part)) {
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) throw new IOException("Cannot cache cover");
                    }
                    ReadScope.checkCurrent();Files.move(part.toPath(), cover.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } finally { part.delete(); }
                File[] covers = cover.getParentFile().listFiles((directory,name) -> name.endsWith(".jpg"));
                if (covers != null && covers.length > 240) {
                    Arrays.sort(covers,java.util.Comparator.comparingLong(File::lastModified));
                    for (int i=0;i<covers.length-240;i++) covers[i].delete();
                }
                }
                Bitmap result = bitmap;
                postRead(reads, () -> {
                    if (token != documentLoadToken || !expectedPath.equals(target.getTag())) return;
                    target.clearColorFilter();target.setPadding(0,0,0,0);target.setImageBitmap(result);
                });
            } catch (Exception ignored) {
                // The placeholder remains usable. Detach/navigation cancels the source; it is not retried in a loop.
            }
        });
    }

    private Bitmap decodeShelfCoverSource(FileItem item, boolean remoteCover) throws Exception {
        if (isDocumentItem(item)) {
            Bitmap provider = contentUriThumbnail(item);
            if (provider != null) return provider;
        }
        boolean document = isDocumentItem(item);
        File file = null, temporary = null;
        try {
            if (!document && !remoteCover) file = new File(item.path);
            else {
                final long limit = 12L * 1024L * 1024L;
                if (item.size > limit) return null;
                temporary = File.createTempFile("shelf-cover-source-", ".tmp", getCacheDir());file = temporary;
                try (OutputStream output = new FileOutputStream(file)) {
                    if (document) {
                        try (InputStream input = openReadStream(Uri.parse(item.path))) {
                            byte[] buffer = new byte[64*1024];long read=0;int count;
                            while ((count=input.read(buffer))!=-1) {ReadScope.checkCurrent();read+=count;if(read>limit)throw new IOException("Cover source too large");output.write(buffer,0,count);}
                        }
                    } else remoteCopyRange(item.path, output, 0, item.size > 0 ? item.size : limit);
                }
            }
            ReadScope.checkCurrent();
            if (BookCoverResolver.image(item.name)) return decodeSmallBitmap(file, dp(240), dp(340));
            if (isPdf(item.name)) return pdfPreview(file, dp(240), dp(340));
            if (isCbz(item.name)) return cbzCoverPreview(file);
            if (isEpub(item.name)) return epubCoverPreview(file);
            return null;
        } finally { if (temporary != null) temporary.delete(); }
    }

    private boolean isBookFolder(FileItem item) {
        return bookshelfMode && !browseHome && item != null && item.directory && item.path != null
            && !isVirtualActionItem(item)
            && !item.path.startsWith("media://") && !item.path.startsWith("action://");
    }

    private void openShelfCollection(FileItem folder) {
        String identity = folderViewIdentity(folder.path);
        if (!identity.isEmpty()) {
            shelfNavigationFolders.add(identity);
            while (shelfNavigationFolders.size() > 128)
                shelfNavigationFolders.remove(shelfNavigationFolders.iterator().next());
        }
        openPath(folder.path, folder.name);
    }

    private void openImageBook(FileItem folder) {
        Integer explicitView = new FolderViewPreferences(prefs()).get(folderViewIdentity(folder.path));
        if (explicitView != null && explicitView != 3) {
            openPath(folder.path, folder.name);
            return;
        }
        boolean remoteBook = remote;
        boolean documentBook = isDocumentItem(folder);
        String sourcePath = currentPath;
        ReadScope reads = beginPreviewRead();
        reads.execute(browseWorker, () -> {
            List<FileItem> pages;
            boolean mixed;
            try {
                List<FileItem> children = new ArrayList<>();
                if (documentBook) children.addAll(DocumentFolderRead.read(getContentResolver(), Uri.parse(folder.path)));
                else if (remoteBook) children.addAll(remoteList(folder.path));
                else {
                    File[] files = new File(folder.path).listFiles();
                    if (files == null) throw new IOException("Cannot list image folder");
                    for (File file : files) children.add(new FileItem(file.getName(), file.getAbsolutePath(), file.isDirectory(), file.length(), file.lastModified()));
                }
                pages = new ArrayList<>();
                mixed = false;
                for (FileItem child : children) {
                    if (child.directory) mixed = true;
                    else if (isImage(child.name)) pages.add(child);
                    else if (!child.name.equals(".nomedia") && !child.name.equals(".DS_Store") && !child.name.equalsIgnoreCase("Thumbs.db")) mixed = true;
                }
                pages.sort(this::compareItems);
            } catch (Exception ex) {
                postRead(reads, () -> {
                    if (safe(sourcePath).equals(safe(currentPath))) openShelfCollection(folder);
                });
                return;
            }
            boolean openAsFolder = mixed || pages.isEmpty();
            postRead(reads, () -> {
                if (!safe(sourcePath).equals(safe(currentPath))) return;
                shelfStore().folder(bookIdentity(folder), !openAsFolder, pages.size(), 0);
                if (openAsFolder) {
                    openShelfCollection(folder);
                    return;
                }
                showImageViewer(pages.get(0), remoteBook || documentBook ? null : new File(pages.get(0).path), pages, folder,
                    "image-book:" + (documentBook ? FolderViewPreferences.identity(folder.path, "")
                        : (remoteBook ? safe(remoteLabel) + ":" : "") + folder.path));
            });
        });
    }

    private boolean hasRenderableThumbnail(FileItem item) {
        if (item == null || item.directory) return false;
        String name = safe(item.name);
        return isImage(name) || isVideo(name) || isPdf(name) || isEpub(name) || isCbz(name) || isAudio(name);
    }

    private Bitmap epubCoverPreview(File file) {
        if (file == null || !file.isFile()) return null;
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry best = null;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName().toLowerCase(Locale.US);
                if (entry.isDirectory() || !(name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp"))) continue;
                if (best == null) best = entry;
                if (name.contains("cover")) { best = entry; break; }
            }
            if (best == null) return null;
            byte[] bytes = readZipEntryBytes(zip.getInputStream(best), 4 * 1024 * 1024);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap cbzCoverPreview(File file) {
        if (file == null || !file.isFile()) return null;
        try {
            byte[] bytes = CbzReader.coverBytes(file);
            return bytes == null ? null : BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void showCbzViewer(FileItem item, File file) {
        Toast.makeText(this, t("Preparing book"), Toast.LENGTH_SHORT).show();
        ReadScope reads = beginPreviewRead();
        reads.execute(browseWorker, () -> {
            try {
                File cache = new File(getCacheDir(), "cbz-reader/" + sha1Name(file.getAbsolutePath() + ":" + file.length() + ":" + file.lastModified()));
                List<CbzReader.Page> extracted = CbzReader.extract(file, cache);
                List<FileItem> pages = new ArrayList<>();
                for (CbzReader.Page page : extracted) {
                    pages.add(new FileItem(page.name, page.file.getAbsolutePath(), false, page.file.length(), page.file.lastModified()));
                }
                postRead(reads, () -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (pages.isEmpty()) Toast.makeText(this, t("No readable pages"), Toast.LENGTH_LONG).show();
                    else showImageViewer(pages.get(0), new File(pages.get(0).path), pages, null, readingPositionKey("cbz", item), item);
                });
            } catch (Exception ex) {
                postRead(reads, () -> Toast.makeText(this, t("Cannot open") + ": " + safe(ex.getMessage()), Toast.LENGTH_LONG).show());
            }
        });
    }

    private Bitmap pdfPreview(Uri uri, int reqWidth, int reqHeight) {
        if (uri == null) return null;
        try (ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(uri, "r", currentReadSignal());
             ReadScope.Resource resource = ReadScope.current() == null ? null : ReadScope.current().track(fd)) {
            if (fd == null) return null;
            return pdfPreview(fd, reqWidth, reqHeight);
        } catch (Exception ignored) {
            return null;
        }
    }
    private Bitmap pdfPreview(File file, int reqWidth, int reqHeight) {
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            return pdfPreview(fd, reqWidth, reqHeight);
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap pdfPreview(ParcelFileDescriptor fd, int reqWidth, int reqHeight) {
        try (PdfRenderer renderer = new PdfRenderer(fd)) {
            if (renderer.getPageCount() <= 0) return null;
            PdfRenderer.Page page = renderer.openPage(0);
            try {
                float scale = Math.min((float) reqWidth / Math.max(1, page.getWidth()), (float) reqHeight / Math.max(1, page.getHeight()));
                int width = Math.max(1, Math.round(page.getWidth() * scale));
                int height = Math.max(1, Math.round(page.getHeight() * scale));
                Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                canvas.drawColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bitmap;
            } finally {
                page.close();
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap audioArtwork(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            byte[] artwork = retriever.getEmbeddedPicture();
            if (artwork == null || artwork.length == 0) return null;
            return BitmapFactory.decodeByteArray(artwork, 0, artwork.length);
        } catch (Exception ignored) {
            return null;
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
        }
    }

    private Bitmap fileCoverThumbnail(FileItem item, int width, int height) {
        if (isEpub(item.name)) return epubFallbackCover(item, width, height);
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, width), Math.max(1, height), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        int surface = Ui.color(this, Ui.SURFACE_VARIANT);
        int ink = Ui.kindColor(this, safe(item.path) + " " + safe(item.name));
        canvas.drawColor(surface);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(ink);
        float left = width * 0.24f, top = height * 0.16f, right = width * 0.76f, bottom = height * 0.80f, fold = width * 0.13f;
        Path page = new Path();
        page.moveTo(left, top); page.lineTo(right - fold, top); page.lineTo(right, top + fold);
        page.lineTo(right, bottom); page.lineTo(left, bottom); page.close();
        canvas.drawPath(page, paint);
        paint.setColor(surface);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        paint.setTextSize(Math.max(dp(13), width * 0.13f));
        String ext = extension(item.name).toUpperCase(Locale.US);
        if (ext.isEmpty()) ext = "FILE";
        if (ext.length() > 5) ext = ext.substring(0, 5);
        canvas.drawText(ext, width / 2f, height * 0.59f, paint);
        return bitmap;
    }

    private Bitmap epubFallbackCover(FileItem item, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(Math.max(1, width), Math.max(1, height), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        int paper = Ui.dark(this) ? Color.rgb(57, 71, 83) : Color.rgb(226, 236, 240);
        int ink = Ui.dark(this) ? Color.rgb(232, 241, 247) : Color.rgb(35, 62, 78);
        canvas.drawColor(paper);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(ink);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(2, width / 80f));
        canvas.drawRoundRect(width * .09f, height * .08f, width * .91f, height * .92f, width * .04f, width * .04f, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(width * .13f);
        canvas.drawText("EPUB", width * .17f, height * .25f, paint);
        String title = safe(item.name).replaceFirst("(?i)\\.epub$", "").replace('_', ' ');
        if (title.length() > 24) title = title.substring(0, 23) + "…";
        paint.setTextSize(width * .11f);
        int split = paint.breakText(title, true, width * .65f, null);
        canvas.drawText(title.substring(0, split), width * .17f, height * .49f, paint);
        if (split < title.length()) canvas.drawText(title.substring(split), width * .17f, height * .61f, paint);
        return bitmap;
    }
    private Uri findMediaUri(FileItem item) {
        Uri base = isVideo(item.name) ? Video.Media.EXTERNAL_CONTENT_URI : Images.Media.EXTERNAL_CONTENT_URI;
        String[] projection = { MediaStore.MediaColumns._ID };
        String selection = MediaStore.MediaColumns.DISPLAY_NAME + "=? OR " + MediaStore.MediaColumns.DATA + "=?";
        String[] args = { item.name, item.path };
        try (Cursor cursor = getContentResolver().query(base, projection, selection, args, MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID));
                return Uri.withAppendedPath(base, String.valueOf(id));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private Uri findFileContentUri(FileItem item) {
        Uri base = MediaStore.Files.getContentUri("external");
        String[] projection = { MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA };
        String selection = MediaStore.MediaColumns.DISPLAY_NAME + "=? OR " + MediaStore.MediaColumns.DATA + "=?";
        String[] args = { item.name, item.path };
        Uri first = null;
        try (Cursor cursor = getContentResolver().query(base, projection, selection, args, MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            if (cursor == null) return null;
            int idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int dataIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DATA);
            while (cursor.moveToNext()) {
                long id = cursor.getLong(idIndex);
                Uri uri = Uri.withAppendedPath(base, String.valueOf(id));
                if (first == null) first = uri;
                if (dataIndex >= 0) {
                    String data = cursor.getString(dataIndex);
                    if (item.path != null && item.path.equals(data)) return uri;
                }
            }
        } catch (Exception ignored) {
        }
        return first;
    }

    private Bitmap decodeSmallBitmap(File file, int reqWidth, int reqHeight) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = calculateSampleSize(bounds, reqWidth, reqHeight);
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private int calculateSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        int height = options.outHeight;
        int width = options.outWidth;
        int sample = 1;
        while ((height / sample) >= reqHeight * 2 && (width / sample) >= reqWidth * 2) {
            sample *= 2;
        }
        return Math.max(1, sample);
    }

    private void buildSearchOptions(LinearLayout parent) {
        LinearLayout options = new LinearLayout(this);
        searchOptions = options;
        options.setGravity(Gravity.CENTER_VERTICAL);
        options.setPadding(dp(16), 0, dp(16), dp(4));
        inlineType = toolbarButton("Filter by type");
        inlineType.setOnClickListener(v -> showTypeFilterDialog());
        options.addView(inlineType, new LinearLayout.LayoutParams(0, dp(48), 1));
        inlineDeep = toolbarButton("Deep name search");
        inlineDeep.setText(japaneseUi() ? "サブフォルダも検索" : "Search subfolders");
        inlineDeep.setContentDescription(inlineDeep.getText());
        inlineDeep.setMaxLines(2);
        inlineType.setMaxLines(2);
        inlineType.setEllipsize(TextUtils.TruncateAt.END);
        if (scaledLabel(14) > dp(17)) {
            inlineDeep.setText(japaneseUi() ? "下層も検索" : "Search deeper");
            inlineDeep.setTextSize(12);
            inlineType.setTextSize(12);
            inlineType.getLayoutParams().height = LinearLayout.LayoutParams.WRAP_CONTENT;
        }
        inlineDeep.setOnClickListener(v -> {
            String query = inlineSearch.getText().toString().trim();
            if (query.isEmpty()) { focusInlineSearch(); return; }
            ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(inlineSearch.getWindowToken(), 0);
            searchRecursive(query);
        });
        options.addView(inlineDeep, new LinearLayout.LayoutParams(0, inlineType.getLayoutParams().height, 1));
        parent.addView(options);
        inlineSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (syncingSearch) return;
                filterQuery = s.toString();
                render(lastEntries);
            }
            public void afterTextChanged(Editable s) {}
        });
        inlineSearch.setOnEditorActionListener((v, action, event) -> {
            ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
            return true;
        });
    }

    private void focusInlineSearch() {
        inlineSearch.requestFocus();
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(inlineSearch, InputMethodManager.SHOW_IMPLICIT);
    }

    private void syncSearchBar() {
        if (inlineSearch == null) return;
        syncingSearch = true;
        if (!inlineSearch.getText().toString().equals(filterQuery)) inlineSearch.setText(filterQuery);
        syncingSearch = false;
        String scope = japaneseUi() ? (browseHome ? "最近のファイル・場所を検索" : "このフォルダ内を検索")
            : (browseHome ? "Search recent files and places" : "Search this folder");
        inlineSearch.setHint(compactLabels() ? (japaneseUi() ? (browseHome ? "最近の項目を検索" : "検索") : "Search") : scope);
        inlineSearch.setContentDescription(scope);
        inlineClear.setVisibility(hasActiveFilters() ? View.VISIBLE : View.GONE);
        String filterName = (japaneseUi() ? "種類: " : "Type: ") + typeFilterLabel(typeFilter);
        inlineType.setContentDescription(filterName);
        inlineType.setText((scaledLabel(14) > dp(17) ? typeFilterLabel(typeFilter) : filterName) + " ▾");
        inlineType.setVisibility(browseHome ? View.GONE : View.VISIBLE);
        inlineDeep.setVisibility(isVirtualView(currentPath) || currentPath.startsWith("content://") ? View.GONE : View.VISIBLE);
        searchOptions.setVisibility(browseHome || bookshelfMode ? View.GONE : View.VISIBLE);
    }

    private void showSearchHub() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Name filter", "Filter the current folder", "search filter", () -> showSearchDialog(false)));
        actions.add(new MoreAction("Deep name search", "Search inside subfolders", "search deep", () -> showSearchDialog(true)));
        actions.add(new MoreAction("Find text in files", "Search readable text files", "search text", this::showFindTextInFilesDialog));
        actions.add(new MoreAction("Filter by type", typeFilterLabel(typeFilter), "filter type", this::showTypeFilterDialog));
        actions.add(new MoreAction("Clear filters", activeFilterSummary(), "filter clear", this::clearFilters));
        showActionList("Search", actions);
    }

    private boolean hasActiveFilters() {
        return (filterQuery != null && !filterQuery.trim().isEmpty()) || !"all".equals(typeFilter);
    }

    private String activeFilterSummary() {
        if (!hasActiveFilters()) return t("No active filters");
        List<String> parts = new ArrayList<>();
        if (!"all".equals(typeFilter)) parts.add(typeFilterLabel(typeFilter));
        if (filterQuery != null && !filterQuery.trim().isEmpty()) parts.add((japaneseUi() ? "検索: " : "Search: ") + filterQuery.trim());
        return TextUtils.join(" · ", parts);
    }

    private void clearFilters() {
        filterQuery = "";
        typeFilter = "all";
        saveSettings();
        render(lastEntries);
        Toast.makeText(this, t("Filters cleared"), Toast.LENGTH_SHORT).show();
    }

    private void showSearchDialog() {
        showSearchDialog(false);
    }

    private void showSearchDialog(boolean deepOnly) {
        showInputSheet(deepOnly ? "Deep name search" : "Name filter", filterQuery, "Name or path", deepOnly ? "Search" : "Filter", value -> {
            String query = value.trim();
            if (deepOnly) {
                if (!query.isEmpty()) searchRecursive(query);
            } else {
                filterQuery = value;
                render(lastEntries);
            }
        });
    }

    private void searchRecursive(String query) {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to search deeply"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, t("Searching..."), Toast.LENGTH_SHORT).show();
        ReadScope reads = browserReads.child();
        reads.execute(browseWorker, () -> {
            List<FileItem> results = new ArrayList<>();
            String error = null;
            try {
                if (remote) collectRemoteMatches(currentPath, query.toLowerCase(Locale.US), results, 600);
                else collectLocalMatches(new File(currentPath), query.toLowerCase(Locale.US), results, 600);
                Collections.sort(results, (a, b) -> {
                    if (a.directory != b.directory) return a.directory ? -1 : 1;
                    return compareItems(a, b);
                });
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            postRead(reads, () -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                filterQuery = "";
                title.setText(t("Search"));
                subtitle.setText(query + "  " + results.size() + " " + t(results.size() == 1 ? "result" : "results"));
                render(results);
            });
        });
    }

    private void showFindTextInFilesDialog() {
        if (remote || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Text search is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        showInputSheet("Find text in files", "", "Text to find", "Find", value -> {
            String query = value.trim();
            if (!query.isEmpty()) findTextInFiles(query);
        });
    }

    private void findTextInFiles(String query) {
        Toast.makeText(this, t("Searching text..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            List<String> results = new ArrayList<>();
            String error = null;
            try {
                collectTextMatches(new File(currentPath), query.toLowerCase(Locale.US), results, 120);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                showTextSearchResultLines(query, results);
            });
        });
    }

    private void collectTextMatches(File file, String query, List<String> results, int limit) throws Exception {
        if (file == null || results.size() >= limit) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) return;
            for (File child : children) {
                if (results.size() >= limit) return;
                collectTextMatches(child, query, results, limit);
            }
            return;
        }
        if (file.length() > 2L * 1024L * 1024L) return;
        String name = file.getName();
        if (!isText(name) && !isHtml(name) && !looksTextual(file)) return;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null && results.size() < limit) {
                lineNumber++;
                if (line.toLowerCase(Locale.US).contains(query)) {
                    results.add(file.getAbsolutePath() + ":" + lineNumber + "  " + line.trim());
                }
                if (lineNumber > 20000) break;
            }
        } catch (Exception ignored) {
        }
    }

    private void showTextSearchResultLines(String query, List<String> results) {
        StringBuilder builder = new StringBuilder();
        if (results.isEmpty()) builder.append("No matches for ").append(query);
        else {
            builder.append(results.size()).append(" match(es)");
            if (results.size() >= 120) builder.append(" shown");
            builder.append("\n\n");
            for (String result : results) builder.append(result).append('\n');
        }
        showInfoSheet("Find text", builder.toString(), () -> shareText("FILNIO text search", builder.toString()));
    }

    private void collectLocalMatches(File folder, String query, List<FileItem> results, int limit) {
        if (results.size() >= limit || folder == null) return;
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (results.size() >= limit) return;
            FileItem item = new FileItem(file.getName(), file.getAbsolutePath(), file.isDirectory(), file.length(), file.lastModified());
            if (matchesQuery(item, query)) results.add(item);
            if (file.isDirectory()) collectLocalMatches(file, query, results, limit);
        }
    }

    private void collectRemoteMatches(String path, String query, List<FileItem> results, int limit) throws Exception {
        if (results.size() >= limit) return;
        for (FileItem item : remoteList(path)) {
            if (results.size() >= limit) return;
            if (matchesQuery(item, query)) results.add(item);
            if (item.directory) collectRemoteMatches(item.path, query, results, limit);
        }
    }

    private boolean matchesQuery(FileItem item, String query) {
        return item.name.toLowerCase(Locale.US).contains(query) || item.path.toLowerCase(Locale.US).contains(query);
    }

    private void showMoreActions() {
        List<MoreAction> groups = new ArrayList<>();
        groups.add(new MoreAction("Refresh", "", "view", this::refreshByUser));
        if (!activeRemoteHost.isEmpty()) groups.add(new MoreAction("Current remote locations", remoteLabel.isEmpty() ? activeRemoteHost : remoteLabel, "places remote", this::showRemoteLocations));
        if (!clipboardItems.isEmpty()) {
            groups.add(new MoreAction("Paste here", clipboardSubtitle(), "operate copy", () -> pasteClipboard()));
            groups.add(new MoreAction("Clear clipboard", "Cancel copy or move", "operate", () -> clearFileClipboard()));
        }
        if (!isVirtualView(currentPath)) {
            groups.add(new MoreAction("New folder", "", "operate", this::createFolder));
            groups.add(new MoreAction("Select all", "", "select", this::selectAllVisible));
        }
        if (!selectedPaths.isEmpty()) groups.add(new MoreAction("File operations", "", "operate", this::showFileOperationActions));
        groups.add(new MoreAction("Locations and connections", "", "places remote", this::showPlacesActions));
        groups.add(new MoreAction("Transfers", "", "places", this::showTransfers));
        groups.add(new MoreAction("View mode", "", "view", this::showViewModeChooser));
        groups.add(new MoreAction(showHidden ? "Hide hidden files" : "Show hidden files", "", "view", this::toggleHiddenFiles));
        groups.add(new MoreAction("Edit path", "", "places", this::editCurrentPath));
        groups.add(new MoreAction("Find a command", "", "search", () -> showActionSearch(moreActions())));
        showActionList("More", groups);
    }

    private void toggleViewMode() {
        if (!thumbnailMode && !gridMode) setViewMode(1);
        else if (thumbnailMode && !gridMode) setViewMode(2);
        else if (gridMode && !bookshelfMode) setViewMode(3);
        else setViewMode(0);
    }

    private String folderViewIdentity(String path) {
        String connection = remote ? safe(activeRemoteProtocol)+"|"+safe(activeRemoteHostSpec.isEmpty()?activeRemoteHost:activeRemoteHostSpec)
            +"|"+activeRemotePort+"|"+safe(activeRemoteUser) : "";
        return FolderViewPreferences.identity(path, connection);
    }

    private Integer folderViewDefault() { return new FolderViewPreferences(prefs()).get(folderViewIdentity(currentPath)); }

    private void applyViewModeFlags(int mode) {
        thumbnailMode = mode != 0;
        gridMode = mode == 2 || mode == 3;
        bookshelfMode = mode == 3;
        updateViewButtonIcon();
    }

    private void prepareFolderView() {
        Integer saved = folderViewDefault();
        boolean shelfNavigation = shelfNavigationFolders.contains(folderViewIdentity(currentPath));
        applyViewModeFlags(saved != null ? saved : shelfNavigation ? 3 : globalViewMode);
    }

    private void setFolderViewMode(FileItem folder, int mode) {
        String identity = folderViewIdentity(folder.path);
        if (identity.isEmpty()) return;
        new FolderViewPreferences(prefs()).set(identity, mode);
        if (safe(currentPath).equals(folder.path)) { applyViewModeFlags(mode); render(lastEntries); }
        Toast.makeText(this, japaneseUi() ? "このフォルダーの表示を保存しました" : "Folder view saved", Toast.LENGTH_SHORT).show();
    }

    private void resetFolderViewMode() {
        new FolderViewPreferences(prefs()).remove(folderViewIdentity(currentPath));
        shelfNavigationFolders.remove(folderViewIdentity(currentPath));
        prepareFolderView();
        applyContentPreferredView(lastEntries);
        render(lastEntries);
    }

    private void setViewMode(int mode) {
        applyViewModeFlags(mode);
        String identity = folderViewIdentity(currentPath);
        if (identity.isEmpty()) globalViewMode = mode;
        else new FolderViewPreferences(prefs()).set(identity, mode);
        saveSettings();
        updateViewButtonIcon();
        render(lastEntries);
        showViewStateToast();
    }

    private void showViewStateToast() {
        Toast.makeText(this, t(viewModeLabel()) + "  " + sortModeLabel(), Toast.LENGTH_SHORT).show();
    }

    private String viewModeLabel() {
        if (bookshelfMode && !browseHome) return "Bookshelf view";
        if (gridMode) return browseHome ? "Card view" : "Grid view";
        return thumbnailMode ? "List view" : "Details view";
    }

    private String nextViewModeActionLabel() {
        if (bookshelfMode) return "Switch to details list";
        if (gridMode) return "Switch to details list";
        if (thumbnailMode) return "Switch to grid view";
        return "Switch to list view";
    }

    private void showViewModeChooser() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction(markCurrentView(0) + "Details list", "Small rows. Best for many files and exact dates.", "view", () -> setViewMode(0)));
        actions.add(new MoreAction(markCurrentView(1) + "Comfort list", "Large file icons with size and modified date.", "view", () -> setViewMode(1)));
        actions.add(new MoreAction(markCurrentView(2) + "Grid tiles", "Folder tiles and media thumbnails.", "view", () -> setViewMode(2)));
        actions.add(new MoreAction(markCurrentView(3) + "Bookshelf view", "Image folders, PDF, EPUB and CBZ. Open to read.", "view", () -> setViewMode(3)));
        if (!folderViewIdentity(currentPath).isEmpty()) {
            actions.add(new MoreAction(japaneseUi() ? "フォルダーの既定表示を解除" : "Reset folder view", "", "view", this::resetFolderViewMode));
        }
        showActionList(japaneseUi() && !folderViewIdentity(currentPath).isEmpty() ? "このフォルダーの既定表示" : "View mode", actions);
    }

    private String markCurrentView(int mode) {
        boolean active = mode == 3 ? bookshelfMode : mode == 2 ? gridMode && !bookshelfMode : mode == 1 ? thumbnailMode && !gridMode : !thumbnailMode && !gridMode;
        return active ? "✓ " : "";
    }

    private void showViewActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("View mode", "Switch details, list, or grid", "view", () -> showViewModeChooser()));
        actions.add(new MoreAction("Sort", sortModeLabel(), "view", () -> cycleSort()));
        actions.add(new MoreAction("Filter by type", "Show only folders, media, docs, or archives", "view search", () -> showTypeFilterDialog()));
        actions.add(new MoreAction("Search in this folder", currentPath, "view search", () -> showSearchHub()));
        actions.add(new MoreAction(showHidden ? "Hide hidden files" : "Show hidden files", showHidden ? "Dotfiles are visible" : "Dotfiles are hidden", "view", () -> toggleHiddenFiles()));
        actions.add(new MoreAction("Breadcrumb path", "Jump to a parent folder", "view places", () -> showBreadcrumbs()));
        showActionList("Sort, Filter, Search", actions);
    }

    private void showSelectActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Select all", lastEntries.size() + " shown", "select", () -> selectAllVisible()));
        actions.add(new MoreAction("Clear selection", selectionActionSubtitle("Nothing selected"), "select", () -> clearSelection()));
        actions.add(new MoreAction("Invert selection", "Swap selected and unselected items", "select", () -> invertSelection()));
        actions.add(new MoreAction("Select files only", "Keep folders unselected", "select", () -> selectByKind(false)));
        actions.add(new MoreAction("Select folders only", "Keep files unselected", "select", () -> selectByKind(true)));
        actions.add(new MoreAction("Select by extension", "Match names like jpg, mp4, pdf", "select search", () -> showSelectExtensionDialog()));
        actions.add(new MoreAction("Select by size", "Choose files above a size", "select search", () -> showSelectSizeDialog()));
        actions.add(new MoreAction("Select by date", "Choose files changed after a date", "select search", () -> showSelectDateDialog()));
        showActionList("Select Items", actions);
    }

    private void showFileOperationActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Copy selected", selectionActionSubtitle("Copy to another folder"), "operate copy", () -> copySelection(false)));
        actions.add(new MoreAction("Move selected", selectionActionSubtitle("Move to another folder"), "operate move", () -> copySelection(true)));
        actions.add(new MoreAction("Move to new folder", selectionActionSubtitle("Create folder and move items"), "operate move", () -> moveSelectionToNewFolder()));
        actions.add(new MoreAction("Duplicate selected", selectionActionSubtitle("Copy in the same folder"), "operate copy", () -> duplicateSelection()));
        actions.add(new MoreAction("Move to Trash", selectionActionSubtitle("Local files only"), "operate delete", () -> moveSelectionToTrash()));
        actions.add(new MoreAction("Delete selected", selectionActionSubtitle("Permanently remove items"), "operate delete", () -> deleteSelection()));
        actions.add(new MoreAction("Batch rename", selectionActionSubtitle("Rename many items"), "operate", () -> showBatchRenameActions()));
        actions.add(new MoreAction("Selected info", selectionActionSubtitle("Show count, size, and paths"), "select view", () -> showSelectedInfo()));
        showActionList("File Operations", actions);
    }

    private void showCreateAndArchiveActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("New folder or file", "Create in this folder", "operate", () -> showCreateMenu()));
        actions.add(new MoreAction("Paste here", clipboardSubtitle(), "operate copy", () -> pasteClipboard()));
        actions.add(new MoreAction("Create ZIP from selection", selectionActionSubtitle("Archive selected items"), "operate archive", () -> zipSelection()));
        actions.add(new MoreAction("Share selection as ZIP", selectionActionSubtitle("Create temporary ZIP to share"), "operate archive", () -> shareSelectionZip()));
        actions.add(new MoreAction("Extract selected archive", selectionActionSubtitle("Unzip into this folder"), "operate archive", () -> unzipSelection()));
        actions.add(new MoreAction("Export selected list", selectionActionSubtitle("Save names and paths"), "select operate", () -> exportSelectedList()));
        actions.add(new MoreAction("Export checksums", selectionActionSubtitle("SHA-256 for selected files"), "select operate", () -> exportSelectedChecksums()));
        actions.add(new MoreAction("Export playlist", selectionActionSubtitle("M3U for selected media"), "select media operate", () -> exportSelectedPlaylist()));
        showActionList("New, Paste, Archive", actions);
    }

    private String selectionActionSubtitle(String fallback) {
        int count = selectedItems().size();
        if (count <= 0) return fallback;
        if (japaneseUi()) return count + "件選択中";
        return count + " selected";
    }

    private String clipboardSubtitle() {
        if (clipboardItems.isEmpty()) return "Clipboard is empty";
        if (japaneseUi()) return (clipboardMove ? "移動 " : "コピー ") + clipboardItems.size() + "件";
        return (clipboardMove ? "Move " : "Copy ") + clipboardItems.size() + " item(s)";
    }

    private String itemCountText(int count) {
        return japaneseUi() ? count + "件" : count + " item(s)";
    }

    private String copyMoveToast(boolean move, int count) {
        if (japaneseUi()) return (move ? "移動 " : "コピー ") + itemCountText(count);
        return (move ? "Move " : "Copy ") + itemCountText(count);
    }

    private String copyMoveDoneToast(boolean move, int count) {
        if (japaneseUi()) return itemCountText(count) + (move ? "を移動しました" : "をコピーしました");
        return (move ? "Moved " : "Copied ") + itemCountText(count);
    }

    private void showAnalysisActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Storage stats", "Free space and current location size", "view", () -> showStorageStats()));
        actions.add(new MoreAction("Folder analysis", "Break down files by type", "view search", () -> showFolderAnalysis()));
        actions.add(new MoreAction("Largest files", "Find heavy files in this folder", "view search", () -> showLargestFiles()));
        actions.add(new MoreAction("Recently modified", "Newest changes first", "view search", () -> showRecentlyModified()));
        actions.add(new MoreAction("Empty folders", "Find folders with no files", "view search", () -> showEmptyFolders()));
        actions.add(new MoreAction("Duplicate candidates", "Same size and similar names", "view search", () -> showDuplicateCandidates()));
        showActionList("Analyze Folder", actions);
    }

    private void showPlacesActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Home", t("Main file manager screen"), "places", () -> showStartPage()));
        actions.add(new MoreAction("Local storage", "Internal storage, downloads, media folders", "places folder", () -> showLocalPlacesActions()));
        actions.add(new MoreAction("Remote servers", t("SMB, SFTP and FTP"), "places remote", () -> showRemotePlacesActions()));
        actions.add(new MoreAction("Google Drive folders", "Open saved Drive folders", "places cloud", () -> showCloudPlacesActions()));
        actions.add(new MoreAction("Favorites", "Pinned local and remote folders", "places", () -> showFavorites()));
        actions.add(new MoreAction("Recent", "Recently opened files and folders", "places", () -> showRecents()));
        actions.add(new MoreAction("Transfers", "Copy, download, upload history", "places", () -> showTransfers()));
        actions.add(new MoreAction("FILNIO tools", "Trash, cache, permissions, playback", "places view", () -> showToolPlacesActions()));
        showActionList("Locations and connections", actions);
    }

    private void showLocalPlacesActions() {
        List<MoreAction> actions = new ArrayList<>();
        addLocalPlaceActions(actions);
        actions.add(new MoreAction("Android media", clipboardDestinationSubtitle(new File(Environment.getExternalStorageDirectory(), "Android/media").getAbsolutePath()), "places folder", () -> openLocal(new File(Environment.getExternalStorageDirectory(), "Android/media").getAbsolutePath(), t("Android media"))));
        actions.add(new MoreAction("FILNIO Inbox", clipboardDestinationSubtitle(fileHubInbox().getAbsolutePath()), "places folder", () -> openLocal(fileHubInbox().getAbsolutePath(), "FILNIO Inbox")));
        showActionList("Local storage", actions);
    }

    private void showRemotePlacesActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Remote servers", t("SMB, SFTP and FTP"), "places remote", () -> showSftpHub()));
        actions.add(new MoreAction("New remote connection", "Add SMB share", "places remote", () -> showConnectDialog("", "", "")));
        actions.add(new MoreAction("Saved remote connections", "Manage saved remote entries", "places remote", () -> showSavedConnections()));
        if (!activeRemoteHost.isEmpty()) {
            actions.add(new MoreAction("Remote status", remoteEndpointSummary(), "places remote view", () -> showRemoteDiagnostics()));
            actions.add(new MoreAction("Current remote locations", currentPath, "places remote", () -> showRemoteLocations()));
            actions.add(new MoreAction("Reconnect current remote", remoteReconnectPath(), "places remote", () -> reconnectCurrentRemote()));
        }
        showActionList("Remote servers", actions);
    }

    private void showCloudPlacesActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Google Drive folders", "Open saved Drive folders", "places cloud", () -> openCloudFolder()));
        actions.add(new MoreAction("Open last Google Drive folder", "Continue recent Drive folder", "places cloud", () -> openLastCloudFolder()));
        actions.add(new MoreAction("Add Google Drive folder", "Add Drive or document folders", "places cloud", () -> addCloudFolder()));
        actions.add(new MoreAction("Remove Google Drive folder", "Manage saved Drive folders", "places cloud delete", () -> showRemoveDocumentRoots()));
        showActionList("Google Drive folders", actions);
    }

    private void showToolPlacesActions() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Trash", "Local deleted items", "places operate", () -> showTrashActions()));
        actions.add(new MoreAction("Cache", "Preview and temporary files", "places", () -> showCacheActions()));
        actions.add(licensesAction());
        actions.add(privacyAction());
        actions.add(new MoreAction("Permissions", "Storage access status", "places view", () -> showPermissionStatus()));
        actions.add(new MoreAction("Playback diagnostics", "Audio, video, notification, remote stream", "places view media", () -> showPlaybackDiagnostics()));
        actions.add(new MoreAction("Stop all playback", "Close audio, video, notifications, and remote streams", "media operate", this::stopAllPlayback));
        if (Build.VERSION.SDK_INT >= 30) actions.add(new MoreAction("All-files access", "Open storage permission settings", "places view", this::openAllFilesSettings));
        actions.add(new MoreAction("Battery optimization", "Stable screen-off playback", "places view", () -> openBatteryOptimizationSettings()));
        actions.add(new MoreAction("Pane slots", "Dual pane locations", "places", () -> showPaneActions()));
        actions.add(new MoreAction("Favorites", "Pinned local and remote folders", "places", () -> showFavorites()));
        actions.add(new MoreAction("Add current to favorites", currentPath, "places", () -> addCurrentFavorite()));
        showActionList("FILNIO tools", actions);
    }

    private MoreAction privacyAction() {
        return new MoreAction("Privacy", "Files, connections and shared storage", "places privacy permissions",
            () -> showInfoSheet("Privacy", PrivacyNotice.text(japaneseUi()), null));
    }

    private MoreAction licensesAction() {
        return new MoreAction("Open source licenses", "FILNIO " + BuildConfig.VERSION_NAME,
            "places licenses notices", this::showLicenseList);
    }

    private void showLicenseList() {
        List<MoreAction> documents = new ArrayList<>();
        for (LicenseNotice notice : LicenseNotice.values()) {
            documents.add(new MoreAction(notice.title, "view", () -> showLicense(notice)));
        }
        showActionList("Open source licenses", documents);
    }

    private void showLicense(LicenseNotice notice) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        RecyclerView list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setVerticalScrollBarEnabled(true);
        list.setPadding(dp(10), dp(8), dp(10), dp(12));
        list.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(16)));
        list.setAdapter(new NoticeAdapter(Collections.singletonList(t("Loading"))));
        // Keep asset I/O independent of file transfers, and never inflate one enormous TextView.
        Thread reader = new Thread(() -> {
            try (InputStream in = getAssets().open("licenses/" + notice.file)) {
                List<String> blocks = LicenseNotice.read(in);
                main.post(() -> {
                    if (dialog.isShowing() && !isDestroyed()) list.setAdapter(new NoticeAdapter(blocks));
                });
            } catch (IOException error) {
                main.post(() -> {
                    if (dialog.isShowing() && !isDestroyed()) {
                        list.setAdapter(new NoticeAdapter(Collections.singletonList(t("Cannot open license text"))));
                    }
                });
            }
        }, "filnio-license");
        dialog.setOnDismissListener(d -> reader.interrupt());
        showActionSheetBody(dialog, notice.title, list, 10);
        reader.start();
    }

    private final class NoticeAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        final List<String> blocks;
        NoticeAdapter(List<String> blocks) { this.blocks = blocks; }
        @Override public int getItemCount() { return blocks.size(); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            TextView text = label("", 14, false);
            text.setTextColor(Ui.color(MainActivity.this, Ui.ON_SURFACE));
            text.setTextIsSelectable(true);
            text.setLineSpacing(dp(2), 1f);
            text.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerView.ViewHolder(text) {};
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int index) {
            String block = blocks.get(index);
            int end = block.endsWith("\n") ? block.length() - 1 : block.length();
            ((TextView) holder.itemView).setText(block.substring(0, end));
        }
    }

    private void addLocalPlaceActions(List<MoreAction> actions) {
        actions.add(new MoreAction("Internal storage", clipboardDestinationSubtitle(Environment.getExternalStorageDirectory().getAbsolutePath()), "places folder", () -> openLocal(Environment.getExternalStorageDirectory().getAbsolutePath(), t("Internal storage"))));
        actions.add(new MoreAction("Downloads", clipboardDestinationSubtitle(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath()), "places folder", () -> openLocal(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath(), t("Downloads"))));
        actions.add(new MoreAction("DCIM", clipboardDestinationSubtitle(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).getAbsolutePath()), "places folder", () -> openLocal(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).getAbsolutePath(), "DCIM")));
        actions.add(new MoreAction("Pictures", clipboardDestinationSubtitle(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).getAbsolutePath()), "places folder", () -> openLocal(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).getAbsolutePath(), t("Pictures"))));
        actions.add(new MoreAction("Videos", clipboardDestinationSubtitle(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).getAbsolutePath()), "places folder", () -> openLocal(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).getAbsolutePath(), t("Videos"))));
        actions.add(new MoreAction("Music", clipboardDestinationSubtitle(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).getAbsolutePath()), "places folder", () -> openLocal(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).getAbsolutePath(), t("Music"))));
        actions.add(new MoreAction("Documents", clipboardDestinationSubtitle(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).getAbsolutePath()), "places folder", () -> openLocal(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).getAbsolutePath(), t("Documents"))));
    }

    private String clipboardDestinationSubtitle(String path) {
        if (clipboardItems.isEmpty()) return path;
        if (japaneseUi()) return (clipboardMove ? "移動先: " : "コピー先: ") + clipboardItems.size() + "件";
        return (clipboardMove ? "Move destination: " : "Copy destination: ") + clipboardItems.size() + " item(s)";
    }

    private List<MoreAction> moreActions() {
        List<MoreAction> actions = new ArrayList<>();
        if (!clipboardItems.isEmpty()) {
            actions.add(new MoreAction("Paste here", clipboardSubtitle(), "operate copy", () -> pasteClipboard()));
            actions.add(new MoreAction("Clear clipboard", "Cancel copy or move", "operate", () -> clearFileClipboard()));
        }
        actions.add(new MoreAction("Copy selected", "operate copy", () -> copySelection(false)));
        actions.add(new MoreAction("Move selected", "operate move", () -> copySelection(true)));
        if (clipboardItems.isEmpty()) actions.add(new MoreAction("Paste here", "operate copy", () -> pasteClipboard()));
        actions.add(new MoreAction("Move to new folder", "operate move", () -> moveSelectionToNewFolder()));
        actions.add(new MoreAction("Move to Trash", "operate delete", () -> moveSelectionToTrash()));
        actions.add(new MoreAction("Delete selected", "operate delete", () -> deleteSelection()));
        actions.add(new MoreAction("Duplicate selected", "operate copy", () -> duplicateSelection()));
        actions.add(new MoreAction("Clear selection", "select", () -> clearSelection()));
        actions.add(new MoreAction("Selected info", "select view", () -> showSelectedInfo()));
        actions.add(new MoreAction("Copy selected paths", "select operate", () -> copySelectedPaths()));
        actions.add(new MoreAction("Copy selected names", "select operate", () -> copySelectedNames()));
        actions.add(new MoreAction("Export selected list", "select operate", () -> exportSelectedList()));
        actions.add(new MoreAction("Share selected text", "select operate", () -> shareSelectedText()));
        actions.add(new MoreAction("Export checksums", "select operate", () -> exportSelectedChecksums()));
        actions.add(new MoreAction("Export playlist", "select media operate", () -> exportSelectedPlaylist()));
        actions.add(new MoreAction("Batch rename", "operate", () -> showBatchRenameActions()));
        actions.add(new MoreAction("Invert selection", "select", () -> invertSelection()));
        actions.add(new MoreAction("Select files", "select", () -> selectByKind(false)));
        actions.add(new MoreAction("Select folders", "select", () -> selectByKind(true)));
        actions.add(new MoreAction("Select by extension", "select", () -> showSelectExtensionDialog()));
        actions.add(new MoreAction("Select by size", "select", () -> showSelectSizeDialog()));
        actions.add(new MoreAction("Select by date", "select", () -> showSelectDateDialog()));
        actions.add(new MoreAction("Filter type", "view search", () -> showTypeFilterDialog()));
        actions.add(new MoreAction("Find text in files", "view search", () -> showFindTextInFilesDialog()));
        actions.add(new MoreAction("New file", "operate", () -> createFile()));
        actions.add(new MoreAction("Create ZIP", "operate archive", () -> zipSelection()));
        actions.add(new MoreAction("Share ZIP", "operate archive", () -> shareSelectionZip()));
        actions.add(new MoreAction("Extract ZIP", "operate archive", () -> unzipSelection()));
        actions.add(new MoreAction("Back history", "view places", () -> navigateHistory(-1)));
        actions.add(new MoreAction("Forward history", "view places", () -> navigateHistory(1)));
        actions.add(new MoreAction("Home", "view places", () -> goHome()));
        actions.add(new MoreAction("Up one folder", "view places", () -> goUpOneFolder()));
        actions.add(new MoreAction("Return to source folder", "view places", () -> returnToResultSource()));
        actions.add(new MoreAction("Path breadcrumbs", "view places", () -> showBreadcrumbs()));
        actions.add(new MoreAction("Storage stats", "view", () -> showStorageStats()));
        actions.add(new MoreAction("Folder analysis", "view search", () -> showFolderAnalysis()));
        actions.add(new MoreAction("Largest files", "view search", () -> showLargestFiles()));
        actions.add(new MoreAction("Recently modified", "view search", () -> showRecentlyModified()));
        actions.add(new MoreAction("Empty folders", "view search", () -> showEmptyFolders()));
        actions.add(new MoreAction("Duplicate candidates", "view search", () -> showDuplicateCandidates()));
        actions.add(new MoreAction("Pane slots", "view places", () -> showPaneActions()));
        actions.add(new MoreAction("Transfers", "places", () -> showTransfers()));
        actions.add(new MoreAction("Recent", "places", () -> showRecents()));
        actions.add(new MoreAction("Cache", "places", () -> showCacheActions()));
        actions.add(new MoreAction("Trash", "places operate", () -> showTrashActions()));
        actions.add(licensesAction());
        actions.add(privacyAction());
        actions.add(new MoreAction("Permissions", "places view", () -> showPermissionStatus()));
        actions.add(new MoreAction("Saved remote connections", "places remote", () -> showSavedConnections()));
        actions.add(new MoreAction("Add current to favorites", "places", () -> addCurrentFavorite()));
        actions.add(new MoreAction("Favorites", "places", () -> showFavorites()));
        actions.add(new MoreAction(showHidden ? "Hide hidden files" : "Show hidden files", "view", () -> toggleHiddenFiles()));
        actions.add(new MoreAction("New remote connection", "places remote", () -> showConnectDialog("", "", "")));
        return actions;
    }

    private void showMoreActionGroup(String titleText, List<MoreAction> all, String tag) {
        List<MoreAction> filtered = new ArrayList<>();
        for (MoreAction action : all) {
            if (action.tags.contains(tag)) filtered.add(action);
        }
        showActionList(titleText, filtered);
    }

    private FrameLayout actionSheetRoot(int scrimAlpha) {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.argb(scrimAlpha, 0, 0, 0));
        return root;
    }

    private void styleActionSheetPanel(LinearLayout panel) {
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18), dp(8), dp(18), dp(14) + navigationBarHeight());
        panel.setBackground(topRoundedBg(Ui.color(this, Ui.SURFACE), dp(24)));
        panel.setClickable(true);
        panel.setOnClickListener(v -> {});
    }

    private TextView actionSheetHandle() {
        TextView handle = new TextView(this);
        handle.setText("");
        int color = Ui.color(this, Ui.OUTLINE);
        handle.setBackground(roundedBg(color, color, dp(3)));
        return handle;
    }

    private void styleActionSheetInput(EditText input) {
        input.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(18)));
        input.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        input.setHintTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        input.setPadding(dp(14), 0, dp(14), 0);
    }

    private void showActionSearch(List<MoreAction> all) {
        if (all == null || all.isEmpty()) return;
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = actionSheetRoot(36);
        root.setOnClickListener(v -> dialog.dismiss());
        LinearLayout panel = new LinearLayout(this);
        styleActionSheetPanel(panel);
        TextView handle = actionSheetHandle();
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(10));
        panel.addView(handle, handleParams);

        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setOrientation(LinearLayout.HORIZONTAL);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label(t("Find action"), 18, true);
        heading.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        headingRow.addView(heading, new LinearLayout.LayoutParams(0, dp(48), 1));
        ImageButton close = mediaIconButton(R.drawable.ic_filehub_close, "Close", false);
        close.setOnClickListener(v -> dialog.dismiss());
        headingRow.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(headingRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));

        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText input = input("");
        input.setSingleLine(true);
        input.setHint(japaneseUi() ? "コピー、zip、ゴミ箱、sftp..." : "copy, zip, trash, sftp...");
        styleActionSheetInput(input);
        Button find = toolbarButton("Find");
        searchRow.addView(input, new LinearLayout.LayoutParams(0, dp(48), 1));
        LinearLayout.LayoutParams findParams = new LinearLayout.LayoutParams(dp(88), dp(48));
        findParams.setMargins(dp(8), 0, 0, 0);
        searchRow.addView(find, findParams);
        panel.addView(searchRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));

        TextView hint = label(t("Search all available actions"), 12, false);
        hint.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        hint.setPadding(dp(4), dp(4), dp(4), dp(6));
        panel.addView(hint, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32)));

        ScrollView scroll = new ScrollView(this);
        LinearLayout resultList = new LinearLayout(this);
        resultList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(resultList);
        panel.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        Runnable runSearch = () -> {
            String query = input.getText().toString().trim().toLowerCase(Locale.US);
            resultList.removeAllViews();
            if (query.isEmpty()) {
                Toast.makeText(this, t("Enter an action name"), Toast.LENGTH_SHORT).show();
                return;
            }
            List<MoreAction> matches = matchingActions(all, query);
            if (matches.isEmpty()) {
                TextView empty = label(t("No matching actions"), 14, false);
                empty.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
                empty.setGravity(Gravity.CENTER);
                resultList.addView(empty, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(80)));
                return;
            }
            for (MoreAction action : matches) {
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rowHeightForAction(action));
                rowParams.setMargins(0, dp(2), 0, 0);
                resultList.addView(actionRow(action, dialog), rowParams);
            }
        };
        find.setOnClickListener(v -> runSearch.run());
        input.setOnEditorActionListener((v, actionId, event) -> {
            runSearch.run();
            return true;
        });
        attachActionSheetDrag(dialog, panel, handle, headingRow);
        int width = getResources().getDisplayMetrics().widthPixels >= dp(720) ? dp(640) : FrameLayout.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(width, Math.min(getResources().getDisplayMetrics().heightPixels - statusBarHeight(), dp(520) + navigationBarHeight()), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(panel, panelParams);
        showActionSheetDialog(dialog, root, 6, () -> {
            input.requestFocus();
            Window window = dialog.getWindow();
            if (window != null) window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        });
    }

    private List<MoreAction> matchingActions(List<MoreAction> all, String query) {
        List<MoreAction> matches = new ArrayList<>();
        for (MoreAction action : all) {
            String translated = t(action.label).toLowerCase(Locale.US);
            String subtitleText = t(action.subtitle).toLowerCase(Locale.US);
            if (action.label.toLowerCase(Locale.US).contains(query)
                || translated.contains(query)
                || subtitleText.contains(query)
                || action.tags.contains(query)) {
                matches.add(action);
            }
        }
        return matches;
    }

    private void showInputSheet(String titleText, String value, String hintText, String positiveText, Consumer<String> onSubmit) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = actionSheetRoot(36);
        root.setOnClickListener(v -> dialog.dismiss());
        LinearLayout panel = new LinearLayout(this);
        styleActionSheetPanel(panel);
        TextView handle = actionSheetHandle();
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(10));
        panel.addView(handle, handleParams);

        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setOrientation(LinearLayout.HORIZONTAL);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label(t(titleText), 18, true);
        heading.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        headingRow.addView(heading, new LinearLayout.LayoutParams(0, dp(48), 1));
        ImageButton close = mediaIconButton(R.drawable.ic_filehub_close, "Close", false);
        close.setOnClickListener(v -> dialog.dismiss());
        headingRow.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(headingRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));

        EditText input = input(value == null ? "" : value);
        input.setSingleLine(true);
        // Use a normal text field so the active IME can expose language/layout switching.
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_NORMAL);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setHint(t(hintText));
        input.setSelectAllOnFocus(true);
        styleActionSheetInput(input);
        panel.addView(input, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));

        Button submit = toolbarButton(positiveText == null || positiveText.isEmpty() ? "OK" : positiveText);
        LinearLayout.LayoutParams submitParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        submitParams.setMargins(0, dp(12), 0, 0);
        panel.addView(submit, submitParams);
        Runnable submitAction = () -> {
            if (onSubmit != null) onSubmit.accept(input.getText().toString());
            dialog.dismiss();
        };
        submit.setOnClickListener(v -> submitAction.run());
        input.setOnEditorActionListener((v, actionId, event) -> {
            boolean doneAction = actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEND;
            boolean enterUp = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_UP;
            if (doneAction || enterUp) {
                submitAction.run();
                return true;
            }
            return false;
        });
        attachActionSheetDrag(dialog, panel, handle, headingRow);
        int width = getResources().getDisplayMetrics().widthPixels >= dp(720) ? dp(640) : FrameLayout.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(width, dp(220) + navigationBarHeight(), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        root.addView(panel, panelParams);
        showActionSheetDialog(dialog, root, 3, () -> {
            input.requestFocus();
            selectAllInputText(input);
            Window window = dialog.getWindow();
            if (window != null) window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            main.postDelayed(() -> selectAllInputText(input), 90);
            main.postDelayed(() -> selectAllInputText(input), 220);
        });
    }

    private void selectAllInputText(EditText input) {
        if (input == null) return;
        input.requestFocus();
        int length = input.getText() == null ? 0 : input.getText().length();
        input.setSelection(0, length);
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        } catch (Exception ignored) {
        }
    }

    private void showActionList(String titleText, List<MoreAction> actions) {
        if (actions == null || actions.isEmpty()) return;
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        int shown = 0;
        for (MoreAction action : actions) {
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rowHeightForAction(action));
            rowParams.setMargins(0, shown == 0 ? 0 : dp(2), 0, 0);
            list.addView(actionRow(action, dialog), rowParams);
            shown++;
        }
        showActionSheetBody(dialog, titleText, scroll, actions.size());
    }

    private void showActionSheetBody(Dialog dialog, String titleText, View body, int actionCount) {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = actionSheetRoot(36);
        root.setOnClickListener(v -> dialog.dismiss());
        LinearLayout panel = new LinearLayout(this);
        styleActionSheetPanel(panel);
        TextView handle = actionSheetHandle();
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(10));
        panel.addView(handle, handleParams);

        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setOrientation(LinearLayout.HORIZONTAL);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label(t(titleText), 18, true);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        heading.setPadding(dp(4), 0, dp(4), 0);
        headingRow.addView(heading, new LinearLayout.LayoutParams(0, dp(48), 1));
        ImageButton close = mediaIconButton(R.drawable.ic_filehub_close, "Close", false);
        close.setOnClickListener(v -> dialog.dismiss());
        headingRow.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(headingRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));

        panel.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        attachActionSheetDrag(dialog, panel, handle, headingRow);
        int width = getResources().getDisplayMetrics().widthPixels >= dp(720) ? dp(640) : FrameLayout.LayoutParams.MATCH_PARENT;
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(width, actionSheetHeight(actionCount) + navigationBarHeight(), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        panelParams.leftMargin = width == FrameLayout.LayoutParams.MATCH_PARENT ? 0 : dp(14);
        panelParams.rightMargin = width == FrameLayout.LayoutParams.MATCH_PARENT ? 0 : dp(14);
        root.addView(panel, panelParams);
        showActionSheetDialog(dialog, root, actionCount, null);
    }

    private void showDangerConfirmSheet(String titleText, String messageText, String confirmText, Runnable onConfirm) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = actionSheetRoot(44);
        root.setOnClickListener(v -> dialog.dismiss());
        LinearLayout panel = new LinearLayout(this);
        styleActionSheetPanel(panel);
        TextView handle = actionSheetHandle();
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(10));
        panel.addView(handle, handleParams);

        TextView titleView = label(t(titleText), 18, true);
        titleView.setTextColor(Ui.color(this, Ui.ERROR));
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setPadding(dp(4), 0, dp(4), 0);
        panel.addView(titleView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));

        TextView message = label(messageText == null ? "" : messageText, 14, false);
        message.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        message.setPadding(dp(4), dp(4), dp(4), dp(4));
        ScrollView scroller = new ScrollView(this);
        scroller.addView(message);
        panel.addView(scroller, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        Button cancel = toolbarButton("Cancel");
        cancel.setBackground(filledRoundedBg(Ui.color(this, Ui.SURFACE_VARIANT), dp(20)));
        Button confirm = toolbarButton(confirmText);
        confirm.setTextColor(Color.WHITE);
        confirm.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        confirm.setBackground(filledRoundedBg(Ui.color(this, Ui.ERROR), dp(20)));
        buttons.addView(cancel, new LinearLayout.LayoutParams(0, dp(50), 1));
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(0, dp(50), 1.1f);
        confirmParams.setMargins(dp(10), 0, 0, 0);
        buttons.addView(confirm, confirmParams);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58));
        buttonsParams.setMargins(0, dp(10), 0, 0);
        panel.addView(buttons, buttonsParams);

        cancel.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> {
            dialog.dismiss();
            if (onConfirm != null) onConfirm.run();
        });
        attachActionSheetDrag(dialog, panel, handle, titleView);
        int width = getResources().getDisplayMetrics().widthPixels >= dp(720) ? dp(640) : FrameLayout.LayoutParams.MATCH_PARENT;
        int height = Math.min(getResources().getDisplayMetrics().heightPixels - statusBarHeight(), dp(360) + navigationBarHeight());
        root.addView(panel, new FrameLayout.LayoutParams(width, height, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        showActionSheetDialog(dialog, root, 4, null);
    }

    private void showInfoSheet(String titleText, String messageText, Runnable copyAction) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = actionSheetRoot(36);
        root.setOnClickListener(v -> dialog.dismiss());
        LinearLayout panel = new LinearLayout(this);
        styleActionSheetPanel(panel);

        TextView handle = actionSheetHandle();
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(42), dp(5));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.setMargins(0, 0, 0, dp(10));
        panel.addView(handle, handleParams);

        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setOrientation(LinearLayout.HORIZONTAL);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = label(t(titleText), 18, true);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        heading.setPadding(dp(4), 0, dp(4), 0);
        headingRow.addView(heading, new LinearLayout.LayoutParams(0, dp(48), 1));
        ImageButton close = mediaIconButton(R.drawable.ic_filehub_close, "Close", false);
        close.setOnClickListener(v -> dialog.dismiss());
        headingRow.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        panel.addView(headingRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)));

        TextView message = label(messageText == null ? "" : messageText, 13, false);
        message.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        message.setTextIsSelectable(true);
        message.setPadding(dp(12), dp(12), dp(12), dp(12));
        message.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(16)));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(message);
        panel.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        Button copy = toolbarButton("Copy");
        copy.setVisibility(copyAction == null ? View.GONE : View.VISIBLE);
        copy.setBackground(filledRoundedBg(Ui.color(this, Ui.SURFACE_VARIANT), dp(20)));
        Button done = toolbarButton("OK");
        done.setTextColor(Color.WHITE);
        done.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        done.setBackground(filledRoundedBg(Ui.color(this, Ui.ON_SURFACE), dp(20)));
        buttons.addView(copy, new LinearLayout.LayoutParams(0, dp(50), 1));
        LinearLayout.LayoutParams doneParams = new LinearLayout.LayoutParams(0, dp(50), 1.1f);
        doneParams.setMargins(dp(10), 0, 0, 0);
        buttons.addView(done, doneParams);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58));
        buttonsParams.setMargins(0, dp(10), 0, 0);
        panel.addView(buttons, buttonsParams);

        copy.setOnClickListener(v -> {
            if (copyAction != null) copyAction.run();
        });
        done.setOnClickListener(v -> dialog.dismiss());
        attachActionSheetDrag(dialog, panel, handle, headingRow);
        int width = getResources().getDisplayMetrics().widthPixels >= dp(720) ? dp(640) : FrameLayout.LayoutParams.MATCH_PARENT;
        int height = Math.min(getResources().getDisplayMetrics().heightPixels - statusBarHeight(), dp(500) + navigationBarHeight());
        root.addView(panel, new FrameLayout.LayoutParams(width, height, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        showActionSheetDialog(dialog, root, 7, null);
    }

    private void showActionSheetDialog(Dialog dialog, View root, int actionCount, Runnable afterVisible) {
        if (dialog == null || root == null) return;
        root.setVisibility(View.INVISIBLE);
        root.setAlpha(0f);
        dialog.setContentView(root);
        dialog.setOnShowListener(d -> {
            applyActionSheetWindow(dialog, actionCount);
            attachImeAwareActionSheet(root);
            root.postOnAnimation(() -> {
                View panel = root instanceof ViewGroup && ((ViewGroup) root).getChildCount() > 0 ? ((ViewGroup) root).getChildAt(0) : null;
                if (panel != null) {
                    panel.setTranslationY(dp(18));
                    panel.setAlpha(0.96f);
                }
                root.setVisibility(View.VISIBLE);
                root.animate().alpha(1f).setDuration(120).start();
                if (panel != null) panel.animate().translationY(0).alpha(1f).setDuration(150).start();
                if (afterVisible != null) root.post(afterVisible);
            });
        });
        dialog.show();
    }

    private void attachImeAwareActionSheet(View root) {
        if (!(root instanceof ViewGroup) || ((ViewGroup) root).getChildCount() == 0) return;
        View panel = ((ViewGroup) root).getChildAt(0);
        if (!(panel.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams initial = (FrameLayout.LayoutParams) panel.getLayoutParams();
        int baseHeight = initial.height;
        int baseBottomMargin = initial.bottomMargin;
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int imeBottom = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom;
            } else {
                Rect visible = new Rect();
                view.getWindowVisibleDisplayFrame(visible);
                imeBottom = Math.max(0, view.getRootView().getHeight() - visible.bottom);
            }
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) panel.getLayoutParams();
            int availableHeight = Math.max(dp(280), view.getRootView().getHeight() - imeBottom - statusBarHeight());
            params.height = Math.min(baseHeight, availableHeight);
            params.bottomMargin = imeBottom > 0 ? imeBottom : baseBottomMargin;
            panel.setLayoutParams(params);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void applyActionSheetWindow(Dialog dialog, int actionCount) {
        Window w = dialog.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setWindowAnimations(0);
        w.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        );
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.copyFrom(w.getAttributes());
        params.width = WindowManager.LayoutParams.MATCH_PARENT;
        params.height = WindowManager.LayoutParams.MATCH_PARENT;
        params.dimAmount = 0f;
        w.setAttributes(params);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    }

    private int actionSheetHeight(int actionCount) {
        int availableHeight = getResources().getDisplayMetrics().heightPixels - statusBarHeight() - dp(16);
        int maxSheetHeight = Math.round(availableHeight * 0.64f);
        int estimatedHeight = dp(100) + actionCount * dp(62);
        return Math.min(maxSheetHeight, Math.max(dp(236), estimatedHeight));
    }

    private int navigationBarHeight() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsets insets = getWindow().getDecorView().getRootWindowInsets();
            if (insets != null) return insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
        }
        Rect visible = new Rect();
        getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int bottomInset = Math.max(0, screenHeight - visible.bottom);
        return bottomInset > 0 ? bottomInset : dp(16);
    }

    private void attachActionSheetDrag(Dialog dialog, View panel, View... handles) {
        View.OnTouchListener listener = new View.OnTouchListener() {
            float startY;
            boolean dragging;

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        dragging = false;
                        panel.animate().cancel();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = Math.max(0, event.getRawY() - startY);
                        dragging = dy > dp(8);
                        panel.setTranslationY(dy);
                        panel.setAlpha(Math.max(0.72f, 1f - dy / dp(420)));
                        return dragging;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float total = event.getRawY() - startY;
                        if (total > dp(72)) {
                            dialog.dismiss();
                            return true;
                        }
                        panel.animate().translationY(0).alpha(1f).setDuration(120).start();
                        if (!dragging && event.getActionMasked() == MotionEvent.ACTION_UP) view.performClick();
                        return dragging;
                    default:
                        return false;
                }
            }
        };
        for (View handle : handles) {
            if (handle != null) handle.setOnTouchListener(listener);
        }
    }

    private View actionRow(MoreAction action, Dialog dialog) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), 0, dp(4), 0);
        row.setMinimumHeight(dp(56));
        row.setBackground(roundedBg(Ui.color(this, Ui.SURFACE), Ui.color(this, Ui.SURFACE), Ui.radiusCard(this)));
        row.setForeground(selectableItemBackground());
        ImageView icon = new ImageView(this);
        int res = actionIconRes(action.label, action.tags);
        icon.setImageResource(res == 0 ? R.drawable.ic_filehub_file : res);
        boolean destructive = isDestructiveAction(action.label);
        icon.setColorFilter(destructive ? Ui.color(this, Ui.ERROR) : Ui.color(this, Ui.ON_SURFACE_VARIANT));
        icon.setPadding(dp(10), dp(10), dp(10), dp(10));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setGravity(Gravity.CENTER_VERTICAL);
        copy.setPadding(dp(10), 0, 0, 0);
        TextView text = label(actionDisplayLabel(action.label), action.subtitle.isEmpty() ? 15 : 14, true);
        text.setTextColor(destructive ? Ui.color(this, Ui.ERROR) : Ui.color(this, Ui.ON_SURFACE));
        text.setIncludeFontPadding(false);
        text.setSingleLine(false);
        text.setMaxLines(1);
        text.setEllipsize(TextUtils.TruncateAt.END);
        copy.addView(text, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, action.subtitle.isEmpty() ? LinearLayout.LayoutParams.MATCH_PARENT : 0, action.subtitle.isEmpty() ? 0 : 1));
        if (!action.subtitle.isEmpty()) {
            TextView sub = label(t(action.subtitle), 12, false);
            sub.setTextColor(destructive ? Ui.color(this, Ui.ERROR) : Ui.color(this, Ui.ON_SURFACE_VARIANT));
            sub.setIncludeFontPadding(false);
            sub.setSingleLine(false);
            sub.setMaxLines(longActionSubtitle(action.subtitle) ? 2 : 1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            copy.addView(sub, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        }
        row.addView(copy, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));
        row.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
        return row;
    }

    private int rowHeightForAction(MoreAction action) {
        if (action == null || action.subtitle == null || action.subtitle.isEmpty()) return dp(54);
        return dp(longActionSubtitle(action.subtitle) ? 76 : 64);
    }

    private boolean longActionSubtitle(String text) {
        String value = t(text);
        return value.length() > 42 || value.contains("\n");
    }

    private String actionDisplayLabel(String label) {
        String value = safe(label);
        if (value.startsWith("✓ ")) return "✓ " + t(value.substring(2));
        return t(value);
    }

    private boolean isDestructiveAction(String label) {
        String value = safe(label);
        if (value.startsWith("✓ ")) value = value.substring(2);
        return value.contains("Delete") || value.contains("Trash") || value.contains("削除") || value.contains("ゴミ箱");
    }

    private int actionIconRes(String label, String tags) {
        String value = safe(label);
        String tagValue = safe(tags);
        if (value.startsWith("✓ ")) value = value.substring(2);
        if (value.contains("Grid") || value.contains("グリッド")) return R.drawable.ic_filehub_grid;
        if (value.contains("List") || value.contains("Details") || value.contains("リスト")) return R.drawable.ic_filehub_list;
        if (value.contains("Delete") || value.contains("Trash") || value.contains("Remove") || value.contains("削除") || value.contains("ゴミ箱")) return R.drawable.ic_filehub_delete;
        if (value.contains("Share") || value.contains("共有")) return R.drawable.ic_filehub_share;
        if (value.contains("Info") || value.contains("情報")) return R.drawable.ic_filehub_info;
        if (value.contains("Rename") || value.contains("Edit") || value.contains("名前を変更") || value.contains("編集")) return R.drawable.ic_filehub_edit;
        if (value.contains("Copy") || value.contains("Duplicate") || value.contains("コピー") || value.contains("複製")) return R.drawable.ic_filehub_copy;
        if (value.contains("Move") || value.contains("移動")) return R.drawable.ic_filehub_move;
        if (value.contains("Paste") || value.contains("Import") || value.contains("Export") || value.contains("貼り付け") || value.contains("取り込み") || value.contains("書き出し")) return R.drawable.ic_filehub_download;
        if (value.contains("Open") || value.contains("Reveal") || value.contains("開く")) return R.drawable.ic_filehub_open;
        if (value.contains("New") || value.contains("Add") || value.contains("作成") || value.contains("追加")) return R.drawable.ic_filehub_folder;
        if (value.contains("Home") || value.contains("Parent") || value.contains("Up one") || value.contains("戻る") || value.contains("上")) return R.drawable.ic_filehub_back;
        if (value.contains("View mode") || value.contains("表示")) return R.drawable.ic_filehub_grid;
        if (value.contains("Sort") || value.contains("Name ") || value.contains("Date ") || value.contains("Size ") || value.contains("Type ") || value.contains("Filter") || value.contains("並べ替え") || value.contains("絞り込み")) return R.drawable.ic_filehub_search;
        if (value.contains("Select") || value.contains("選択")) return R.drawable.ic_filehub_list_detail;
        if (value.contains("File operations") || value.contains("操作")) return R.drawable.ic_filehub_storage;
        if (value.contains("SFTP") || value.contains("Remote") || value.contains("remote") || value.contains("server") || tagValue.contains("remote")) return R.drawable.ic_filehub_cloud;
        if (value.contains("Google Drive") || value.contains("Cloud") || tagValue.contains("cloud")) return R.drawable.ic_filehub_cloud;
        if (value.contains("folder") || value.contains("Folder") || value.contains("Home") || value.contains("Parent")) return R.drawable.ic_filehub_folder;
        if (value.contains("Image") || value.contains("画像")) return R.drawable.ic_filehub_image;
        if (value.contains("Video") || value.contains("動画")) return R.drawable.ic_filehub_video;
        if (value.contains("Audio") || value.contains("音声")) return R.drawable.ic_filehub_audio;
        if (value.contains("Search") || value.contains("Find")) return R.drawable.ic_filehub_search;
        if (value.contains("Refresh")) return R.drawable.ic_filehub_refresh;
        if (value.contains("Archive") || value.contains("ZIP") || value.contains("Zip")) return R.drawable.ic_filehub_archive;
        if (value.contains("Download")) return R.drawable.ic_filehub_download;
        if (value.contains("Star") || value.contains("Favorite")) return R.drawable.ic_filehub_star;
        if (value.contains("Storage") || value.contains("Cache") || value.contains("Permissions")) return R.drawable.ic_filehub_storage;
        return R.drawable.ic_filehub_file;
    }

    private void showCacheActions() {
        worker.execute(() -> {
            String error = null;
            long[] stats = null;
            try {
                stats = folderStats(getCacheDir());
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            long[] finalStats = stats;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                String message = "Files: " + finalStats[0] + "\nFolders: " + finalStats[1] + "\nSize: " + formatBytes(finalStats[2]) +
                    "\nPlayback positions: " + playbackPositionCount();
                List<MoreAction> actions = new ArrayList<>();
                actions.add(new MoreAction("Cache status", message, "view storage", () -> showInfoSheet("Cache", message, () -> copyPlainText("FILNIO cache", message))));
                actions.add(new MoreAction("Reload thumbnails", formatBytes(thumbnailCacheSize()) + " memory, " + thumbnailSkips.size() + " skipped", "view storage", this::reloadThumbnails));
                actions.add(new MoreAction("Clear playback", "Remove saved media positions", "operate", this::clearPlaybackPositions));
                actions.add(new MoreAction("Clear cache", formatBytes(finalStats[2]), "delete", () -> showDangerConfirmSheet("Clear cache", message, "Clear", this::clearCache)));
                showActionList("Cache", actions);
            });
        });
    }

    private void showLargestFiles() {
        if (remote || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Largest files is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, t("Scanning largest files..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            List<SizedFile> files = new ArrayList<>();
            String error = null;
            try {
                collectLargestFiles(new File(currentPath), files, 100000);
                Collections.sort(files, (a, b) -> Long.compare(b.size, a.size));
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                showLocalResultList("Largest files", sizedFilesToItems(files, 200), "Largest first  " + files.size() + " scanned");
            });
        });
    }

    private void showFolderAnalysis() {
        if (remote || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Folder analysis is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, t("Analyzing folder..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            FolderAnalysis analysis = new FolderAnalysis();
            String error = null;
            try {
                collectFolderAnalysis(new File(currentPath), analysis, 120000);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                showReportDialog("Folder analysis", folderAnalysisReport(analysis), "FILNIO folder analysis");
            });
        });
    }

    private void showRecentlyModified() {
        if (remote || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Recently modified is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, t("Scanning recent files..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            List<SizedFile> files = new ArrayList<>();
            String error = null;
            try {
                collectLargestFiles(new File(currentPath), files, 100000);
                Collections.sort(files, (a, b) -> Long.compare(b.modified, a.modified));
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                showLocalResultList("Recently modified", sizedFilesToItems(files, 200), "Newest first  " + files.size() + " scanned");
            });
        });
    }

    private void showEmptyFolders() {
        if (remote || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Empty folders is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, t("Scanning empty folders..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            List<String> folders = new ArrayList<>();
            String error = null;
            try {
                collectEmptyFolders(new File(currentPath), folders, 10000);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                showLocalResultList("Empty folders", pathsToItems(folders, true, 300), folders.size() + " empty folder(s)");
            });
        });
    }

    private void showDuplicateCandidates() {
        if (remote || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Duplicate candidates is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, t("Scanning duplicate candidates..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            List<SizedFile> files = new ArrayList<>();
            String error = null;
            try {
                collectLargestFiles(new File(currentPath), files, 100000);
                Collections.sort(files, (a, b) -> {
                    int bySize = Long.compare(b.size, a.size);
                    if (bySize != 0) return bySize;
                    return a.path.compareToIgnoreCase(b.path);
                });
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                showLocalResultList("Duplicate candidates", duplicateCandidateItems(files, 300), "Same-size candidates. Check before deleting.");
            });
        });
    }

    private void showTypeFilterDialog() {
        String[] labels = {"All", "Folders", "Images", "Videos", "Audio", "Documents", "Archives"};
        String[] values = {"all", "folders", "images", "videos", "audio", "documents", "archives"};
        List<MoreAction> actions = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            String label = (values[i].equals(typeFilter) ? "✓ " : "") + labels[i];
            String value = values[i];
            actions.add(new MoreAction(label, value.equals("all") ? "Show all files" : "Show " + labels[i].toLowerCase(Locale.US), "filter view", () -> {
                typeFilter = value;
                saveSettings();
                Toast.makeText(this, t("Filter") + ": " + typeFilterLabel(value), Toast.LENGTH_SHORT).show();
                render(lastEntries);
            }));
        }
        showActionList("Filter type", actions);
    }

    private void saveConnection(String label, String host, int port, String user, String password, String startPath) {
        saveConnection("sftp", label, host, port, user, password, startPath, "");
    }

    private void saveConnection(String protocol, String label, String host, int port, String user, String password, String startPath) {
        saveConnection(protocol, label, host, port, user, password, startPath, "");
    }

    private void saveConnection(String protocol, String label, String host, int port, String user, String password, String startPath, String privateKey) {
        String cleanProtocol = remoteProtocolFromEndpoint(protocol, host);
        String cleanHost = normalizeEndpointSpec(host);
        if (firstRemoteEndpointHost(cleanHost).isEmpty()) {
            Toast.makeText(this, t("Host is required"), Toast.LENGTH_LONG).show();
            return;
        }
        int cleanPort = normalizeRemotePort(cleanProtocol, host, port);
        String cleanUser = effectiveRemoteUser(host, user);
        String cleanPassword = effectiveRemotePassword(host, password);
        String cleanStartPath = effectiveRemoteStartPath(host, startPath);
        String cleanPrivateKey = safe(privateKey);
        String cleanLabel = normalizeConnectionLabel(safe(label).trim().isEmpty() ? cleanHost : safe(label).trim());
        String encoded = encodeConnection(cleanLabel, cleanHost, cleanPort, cleanUser, cleanPassword, normalizeConnectionStartPath(cleanStartPath), cleanProtocol, cleanPrivateKey);
        List<String> connections = savedConnections();
        List<String> updated = new ArrayList<>();
        for (String item : connections) {
            String[] parts = parseConnection(item);
            if (parts == null || !parts[0].equalsIgnoreCase(cleanLabel)) updated.add(item);
        }
        updated.add(0, encoded);
        while (updated.size() > 100) updated.remove(updated.size() - 1);
        saveEncryptedConnections(updated);
        sidebar.removeAllViews();
        buildSidebar();
        Toast.makeText(this, t("Saved remote") + ": " + cleanLabel, Toast.LENGTH_SHORT).show();
    }

    private File serversTextFile() {
        return new File(new File(Environment.getExternalStorageDirectory(), "FILNIO"), "servers.txt");
    }

    private String serverTextLine(String[] parts) throws IOException {
        String host = safe(parts[1]);
        if (host.contains("@") || host.contains("://")) host = normalizeEndpointSpec(host);
        String user = safe(parts[3]);
        String label = safe(parts[0]);
        if (host.isEmpty() || host.contains("@") || user.contains(":")
                || (label.contains(":") && label.contains("@"))) {
            throw new IOException(t("Check the server name, host and username in connection settings."));
        }
        String[] fields = {connectionProtocol(parts), label, host, safe(parts[2]), user, "", connectionStartPath(parts)};
        for (String field : fields) {
            if (field.indexOf('|') >= 0 || field.indexOf('\r') >= 0 || field.indexOf('\n') >= 0) {
                throw new IOException(t("A server field cannot be represented in servers.txt."));
            }
        }
        return TextUtils.join("|", fields);
    }

    private void writeServersText(File file, String content) throws IOException {
        File parent = file.getAbsoluteFile().getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs() && !parent.isDirectory())) {
            throw new IOException(t("Cannot open the servers.txt folder."));
        }
        File staged = File.createTempFile(".filnio-servers-", ".tmp", parent);
        try {
            try (FileOutputStream out = new FileOutputStream(staged)) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            android.system.Os.rename(staged.getAbsolutePath(), file.getAbsolutePath());
        } catch (android.system.ErrnoException ex) {
            throw new IOException(t("Cannot replace servers.txt."), ex);
        } finally {
            if (staged.exists()) staged.delete();
        }
    }

    private String defaultServersText() {
        StringBuilder builder = new StringBuilder();
        builder.append("# FILNIO remote servers\n");
        builder.append("# format: protocol|name|host|port|user|password|start_folder\n");
        builder.append("# example: smb|My NAS|nas.example.test|445|user||/share\n");
        builder.append("# password column is intentionally blank. Enter credentials/private keys in the app; saved secrets stay encrypted and are never exported here.\n");
        return builder.toString();
    }

    private void confirmServersWrite(File file, boolean export, Runnable onConfirm) {
        if (!ensureLegacyWriteAccess(file.getAbsolutePath())) return;
        String message = t("Other apps with storage access can read server names, hosts, ports, usernames and folders here.")
            + "\n\n" + file.getAbsolutePath();
        if (file.exists()) message += "\n\n" + t("This will replace the existing file.");
        new AlertDialog.Builder(this)
            .setTitle(t(export ? "Export saved to servers.txt" : "Save and import"))
            .setMessage(message)
            .setNegativeButton(t("Cancel"), null)
            .setPositiveButton(t(export ? "Export" : "Save"), (dialog, which) -> onConfirm.run())
            .show();
    }

    private void exportSavedServersText() {
        File file = serversTextFile();
        List<String> connections = savedConnections();
        if (connections.isEmpty()) {
            Toast.makeText(this, t("No saved remote connections"), Toast.LENGTH_SHORT).show();
            return;
        }
        confirmServersWrite(file, true, () -> {
            try {
                StringBuilder content = new StringBuilder(defaultServersText());
                for (String encoded : connections) {
                    String[] parts = parseConnection(encoded);
                    if (parts == null) throw new IOException(t("Check the server name, host and username in connection settings."));
                    content.append(serverTextLine(parts)).append('\n');
                }
                writeServersText(file, content.toString());
                Toast.makeText(this, t("Saved servers.txt") + ": " + file.getAbsolutePath(), Toast.LENGTH_LONG).show();
            } catch (IOException ex) {
                Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private List<String> lifeOsConfigUrls() {
        // Public builds do not discover a private service automatically.
        return Collections.emptyList();
    }

    private void syncLifeOsConnections(boolean showResult) {
        if (showResult) Toast.makeText(this, t("Syncing shared remotes..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            int imported = -1;
            String errorMessage = "";
            for (String url : lifeOsConfigUrls()) {
                try {
                    imported = importLifeOsConnections(url);
                    if (imported >= 0) {
                        prefs().edit().putLong(PREF_LAST_LIFEOS_SYNC, System.currentTimeMillis()).apply();
                        break;
                    }
                } catch (Exception ex) {
                    errorMessage = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                }
            }
            int finalImported = imported;
            String finalErrorMessage = errorMessage;
            main.post(() -> {
                if (root != null) {
                    normalizeSavedConnections();
                    sidebar.removeAllViews();
                    buildSidebar();
                }
                if (showResult) {
                    if (finalImported >= 0) Toast.makeText(this, t("Synced shared remotes") + ": " + finalImported, Toast.LENGTH_LONG).show();
                    else Toast.makeText(this, t("Remote sync failed") + (finalErrorMessage.isEmpty() ? "" : ": " + finalErrorMessage), Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private int importLifeOsConnections(String configUrl) throws Exception {
        String body = fetchText(configUrl, 3000);
        JSONObject root = new JSONObject(body);
        JSONObject data = root.optJSONObject("data");
        if (data == null || data.optInt("contractVersion", 0) < 1) return -1;
        JSONObject policy = data.optJSONObject("policy");
        if (policy == null || policy.optBoolean("secretsIncluded", true)) return -1;
        JSONArray sources = data.optJSONArray("sources");
        if (sources == null) return 0;

        int imported = 0;
        for (int i = 0; i < sources.length(); i++) {
            JSONObject source = sources.optJSONObject(i);
            if (source == null) continue;
            String protocol = normalizeRemoteProtocol(source.optString("protocol", "sftp"));
            if (!isRemoteProtocol(protocol)) continue;
            String user = source.optString("loginUser", "").trim();
            if (user.isEmpty()) continue;
            JSONArray routes = source.optJSONArray("routes");
            String hostSpec = routeSpecFromLifeOs(routes);
            if (hostSpec.isEmpty()) continue;
            int port = firstRoutePort(routes, "ftp".equals(protocol) ? 21 : 22);
            String label = source.optString("displayName", source.optString("id", "Shared Remote"));
            String startPath = source.optString("defaultPath", "/");
            upsertConnection(protocol, label, hostSpec, port, user, "", startPath);
            imported += 1;
        }
        return imported;
    }

    private String fetchText(String url, int timeoutMs) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(timeoutMs);
        connection.setReadTimeout(timeoutMs);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/json");
        int code = connection.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
        String text = readText(stream);
        connection.disconnect();
        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
        return text;
    }

    private String readText(InputStream stream) throws IOException {
        if (stream == null) return "";
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) builder.append(line).append('\n');
        }
        return builder.toString();
    }

    private String routeSpecFromLifeOs(JSONArray routes) {
        if (routes == null) return "";
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < routes.length(); i++) {
            JSONObject route = routes.optJSONObject(i);
            if (route == null) continue;
            String label = route.optString("label", "").trim();
            if (label.isEmpty()) {
                String host = route.optString("host", "").trim();
                int port = route.optInt("port", 22);
                if (!host.isEmpty()) label = host + ":" + port;
            }
            if (!label.isEmpty()) labels.add(label);
        }
        return TextUtils.join(",", labels);
    }

    private int firstRoutePort(JSONArray routes, int fallback) {
        if (routes == null || routes.length() == 0) return fallback;
        JSONObject first = routes.optJSONObject(0);
        if (first == null) return fallback;
        int port = first.optInt("port", fallback);
        return port > 0 ? port : fallback;
    }

    private void editServersTextFile() {
        showServersTextEditor(serversTextFile());
    }

    private void showServersTextEditor(File file) {
        String content;
        try {
            // Opening or cancelling the editor must not create a shared file.
            content = file.exists() ? readFullText(file) : defaultServersText();
        } catch (Exception ex) {
            Toast.makeText(this, t("Cannot read servers.txt."), Toast.LENGTH_LONG).show();
            return;
        }
        int screenBg = Ui.color(this, Ui.BACKGROUND);
        int panelBg = Ui.color(this, Ui.SURFACE);
        int editorBg = Ui.color(this, Ui.SURFACE_VARIANT);
        Dialog editDialog = viewerDialog(t("Edit servers.txt"), screenBg);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(screenBg);
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(12), dp(10), dp(12), dp(10));
        controls.setBackgroundColor(panelBg);
        Button cancel = toolbarButton("Cancel");
        Button export = toolbarButton("Export saved");
        Button save = toolbarButton("Save and import");
        save.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        cancel.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        cancel.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(18)));
        export.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        export.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(18)));
        save.setTextColor(Color.WHITE);
        save.setBackground(filledRoundedBg(Ui.color(this, Ui.PRIMARY), dp(18)));
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(dp(96), dp(48));
        cancelParams.setMargins(0, 0, dp(8), 0);
        controls.addView(cancel, cancelParams);
        LinearLayout.LayoutParams exportParams = new LinearLayout.LayoutParams(0, dp(48), 1);
        exportParams.setMargins(0, 0, dp(8), 0);
        controls.addView(export, exportParams);
        controls.addView(save, new LinearLayout.LayoutParams(0, dp(48), 1));
        EditText editor = new EditText(this);
        editor.setText(content);
        editor.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        editor.setHintTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        editor.setTextSize(13);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setMinLines(14);
        editor.setPadding(dp(14), dp(14), dp(14), dp(14));
        editor.setBackground(roundedBg(editorBg, Ui.color(this, Ui.OUTLINE), Ui.radiusCard(this)));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setPadding(dp(12), dp(12), dp(12), dp(12) + navigationBarHeight());
        scroll.setBackgroundColor(screenBg);
        scroll.addView(editor);
        box.addView(controls, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        cancel.setOnClickListener(v -> editDialog.dismiss());
        export.setOnClickListener(v -> exportSavedServersText());
        save.setOnClickListener(v -> confirmServersWrite(file, false, () -> {
            try {
                int imported = saveServersEditorText(file, editor.getText().toString());
                normalizeSavedConnections();
                if (sidebar != null) {
                    sidebar.removeAllViews();
                    buildSidebar();
                }
                Toast.makeText(this, t("Imported servers") + ": " + imported, Toast.LENGTH_LONG).show();
                editDialog.dismiss();
                showSftpHub();
            } catch (Exception ex) {
                Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        editDialog.setContentView(box);
        editDialog.show();
        applyViewerWindow(editDialog, screenBg);
    }

    private void upsertConnection(String label, String host, int port, String user, String password, String startPath) {
        upsertConnection("sftp", label, host, port, user, password, startPath);
    }

    private void upsertConnection(String protocol, String label, String host, int port, String user, String password, String startPath) {
        List<String> updated = savedConnections();
        if (mergeConnection(updated, protocol, label, host, port, user, password, startPath) != null) {
            saveEncryptedConnections(updated);
        }
    }

    private String mergeConnection(List<String> updated, String protocol, String label, String host, int port,
                                   String user, String password, String startPath) {
        String cleanProtocol = remoteProtocolFromEndpoint(protocol, host);
        String cleanHost = normalizeEndpointSpec(host);
        if (firstRemoteEndpointHost(cleanHost).isEmpty() || cleanHost.contains("@")) return null;
        int cleanPort = normalizeRemotePort(cleanProtocol, host, port);
        String cleanUser = effectiveRemoteUser(host, user);
        String cleanPassword = effectiveRemotePassword(host, password);
        String cleanStartPath = effectiveRemoteStartPath(host, startPath);
        String cleanPrivateKey = "";
        String cleanLabel = normalizeConnectionLabel(safe(label).trim().isEmpty() ? cleanHost : safe(label).trim());
        java.util.Iterator<String> records = updated.iterator();
        while (records.hasNext()) {
            String[] parts = parseConnection(records.next());
            if (parts == null || !parts[0].equalsIgnoreCase(cleanLabel)) continue;
            records.remove();
            boolean sameEndpoint = cleanProtocol.equalsIgnoreCase(connectionProtocol(parts))
                    && cleanHost.equalsIgnoreCase(safe(parts[1]))
                    && cleanPort == parsePort(parts[2])
                    && cleanUser.equals(safe(parts[3]));
            if (sameEndpoint) {
                if (cleanPassword.isEmpty()) cleanPassword = connectionPassword(parts);
                cleanPrivateKey = connectionPrivateKey(parts);
            }
        }
        String encoded = encodeConnection(cleanLabel, cleanHost, cleanPort, cleanUser, cleanPassword, normalizeConnectionStartPath(cleanStartPath), cleanProtocol, cleanPrivateKey);
        updated.add(0, encoded);
        while (updated.size() > 100) updated.remove(updated.size() - 1);
        return encoded;
    }

    private boolean handleFILNIOUri(Uri uri) {
        String host = safe(uri.getHost()).toLowerCase(Locale.US);
        String path = safe(uri.getPath()).toLowerCase(Locale.US);
        if ("player".equals(host) || path.startsWith("/player")) {
            String action = query(uri, "action", "open");
            boolean videoTarget = path.contains("/video") || "video".equalsIgnoreCase(query(uri, "type", ""));
            if (videoTarget) {
                if ("toggle".equals(action)) toggleActiveVideoPlayback();
                else if ("stop".equals(action)) stopAllPlayback();
            } else if ("toggle".equals(action)) toggleActiveAudioPlayback();
            else if ("stop".equals(action)) stopAllPlayback();
            else if ("prev".equals(action)) skipActiveAudio(-1);
            else if ("next".equals(action)) skipActiveAudio(1);
            else reopenActiveAudioPlayer();
            return true;
        }
        if ("open".equals(host) || "/open".equals(path)) {
            String target = query(uri, "path", "");
            String label = query(uri, "label", "");
            if (target.startsWith("content://")) {
                Uri document = Uri.parse(target);
                if (!canReadSharedUri(document)) return showInvalidSharedFile();
                openDocumentFolder(document, label);
            } else if (!target.isEmpty() && !target.contains("://")) {
                File localTarget = sharedStorageTarget(target);
                if (localTarget == null) return showInvalidSharedFile();
                if (localTarget.exists() && !localTarget.isDirectory()) openLocalFileFromPath(localTarget);
                else openPath(localTarget.getAbsolutePath(), label);
            } else if (target.matches("(?:action|section|media|filter|filehub|sftp)://[a-z-]+")) {
                openPath(target, label);
            } else showStartPage();
            return true;
        }
        if (!"connect".equals(host) && !"/connect".equals(path)) return false;
        String label = query(uri, "label", "Remote");
        String protocol = query(uri, "protocol", "sftp");
        String server = query(uri, "host", "");
        protocol = remoteProtocolFromEndpoint(protocol, server);
        int port = parsePort(query(uri, "port", String.valueOf(defaultRemotePort(protocol))));
        String user = query(uri, "user", "");
        String password = query(uri, "password", "");
        String startPath = query(uri, "path", "");
        if (server.trim().isEmpty()) {
            Toast.makeText(this, t("Host is required"), Toast.LENGTH_LONG).show();
            showConnectDialog(label, "", startPath);
            return true;
        }
        upsertConnection(protocol, label, server, port, user, password, startPath);
        prefs().edit().putString(PREF_LAST_SFTP, label).apply();
        connectRemote(protocol, label, server, port, user, password, "", startPath);
        return true;
    }

    private String query(Uri uri, String key, String fallback) {
        String value = uri.getQueryParameter(key);
        return value == null ? fallback : value;
    }

    private void openLocalFileFromPath(File local) {
        if (local == null) return;
        remote = false;
        browseHome = false;
        resultView = false;
        List<FileItem> siblingsForRender = new ArrayList<>();
        File parent = local.getParentFile();
        if (parent != null) {
            currentPath = parent.getAbsolutePath();
            parentPath = parent.getParent() == null ? currentPath : parent.getParent();
            lastEntries.clear();
            File[] siblings = parent.listFiles();
            if (siblings != null) {
                for (File sibling : siblings) {
                    siblingsForRender.add(new FileItem(sibling.getName(), sibling.getAbsolutePath(), sibling.isDirectory(), sibling.length(), sibling.lastModified()));
                }
                Collections.sort(siblingsForRender, (a, b) -> {
                    if (a.directory != b.directory) return a.directory ? -1 : 1;
                    return compareItems(a, b);
                });
            }
            title.setText(parent.getName().isEmpty() ? parent.getAbsolutePath() : parent.getName());
            subtitle.setText(displayPath(currentPath));
            pathInput.setText(displayPath(currentPath));
            resetFileSelection();
            render(siblingsForRender);
        }
        FileItem target = new FileItem(local.getName(), local.getAbsolutePath(), false, local.length(), local.lastModified());
        main.postDelayed(() -> openFile(target), parent == null ? 0 : 220);
    }

    private void chooseServersFileToImport() {
        List<File> candidates = new ArrayList<>();
        candidates.add(serversTextFile());
        File storage = Environment.getExternalStorageDirectory();
        candidates.add(new File(storage, "Download/filehub_servers.txt"));
        candidates.add(new File(storage, "Download/servers.txt"));
        File appExternal = getExternalFilesDir(null);
        if (appExternal != null) candidates.add(new File(appExternal, "servers.txt"));
        List<MoreAction> choices = new ArrayList<>();
        for (File file : candidates) {
            if (!file.exists() || !file.isFile()) continue;
            choices.add(new MoreAction(file.getName(), file.getAbsolutePath(), "places remote", () -> {
                int imported = importServersFile(file);
                Toast.makeText(this, t("Imported servers") + ": " + imported, Toast.LENGTH_LONG).show();
                if (imported > 0) {
                    normalizeSavedConnections();
                    if (sidebar != null) {
                        sidebar.removeAllViews();
                        buildSidebar();
                    }
                    showSftpHub();
                }
            }));
        }
        if (choices.isEmpty()) Toast.makeText(this, t("No servers.txt found"), Toast.LENGTH_LONG).show();
        else showActionList("Import servers.txt", choices);
    }

    private int saveServersEditorText(File file, String content) throws IOException {
        List<String> updated = savedConnections();
        String[] lines = content.split("\\r\\n|\\r|\\n", -1);
        int count = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = stripUtf8Bom(lines[i].trim());
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.contains("|") && parseKeyValueServerConfigLine(line).length == 0) {
                String[] columns = line.split("\\|", -1);
                int expected = isRemoteProtocol(columns[0]) ? 7 : 6;
                if (columns.length != expected) throw new IOException(t("Invalid server at line") + " " + (i + 1));
            }
            String[] parts = parseServerConfigLine(line);
            String encoded = mergeServerConfig(updated, parts);
            if (encoded == null) throw new IOException(t("Invalid server at line") + " " + (i + 1));
            lines[i] = serverTextLine(parseConnection(encoded));
            count++;
        }
        if (count > 0 && !connectionPrefs().edit().putString(PREF_CONNECTIONS, joinStoredLines(updated)).commit()) {
            throw new IOException(t("Cannot save encrypted connections."));
        }
        try {
            writeServersText(file, TextUtils.join("\n", lines));
        } catch (IOException ex) {
            if (count == 0) throw ex;
            throw new IOException(t("Connections imported. Could not update servers.txt. Retry saving."), ex);
        }
        return count;
    }

    private String mergeServerConfig(List<String> updated, String[] parts) {
        if (parts.length < 4) return null;
        return mergeConnection(updated, parts.length > 6 ? normalizeRemoteProtocol(parts[6]) : "sftp",
                parts[0].trim(), parts[1].trim(), parsePort(parts[2].trim()), parts[3].trim(),
                parts.length > 4 ? parts[4] : "", parts.length > 5 ? normalizeConnectionStartPath(parts[5]) : "");
    }

    private int importServersFile(File file) {
        int count = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = stripUtf8Bom(line.trim());
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                String[] parts = parseServerConfigLine(trimmed);
                List<String> updated = savedConnections();
                if (mergeServerConfig(updated, parts) != null) {
                    saveEncryptedConnections(updated);
                    count++;
                }
            }
        } catch (Exception ignored) {
        }
        return count;
    }

    private String[] parseServerConfigLine(String trimmed) {
        trimmed = stripUtf8Bom(trimmed);
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return new String[0];
        String[] keyed = parseKeyValueServerConfigLine(trimmed);
        if (keyed.length > 0) return keyed;
        if (trimmed.indexOf('|') >= 0) {
            String[] parts = trimmed.split("\\|", -1);
            if (parts.length >= 7 && isRemoteProtocol(parts[0])) {
                return new String[] {parts[1], parts[2], parts[3], parts[4], parts[5], parts[6], parts[0]};
            }
            if (parts.length >= 6) return new String[] {parts[0], parts[1], parts[2], parts[3], parts[4], parts[5], "sftp"};
            return parts;
        }
        String[] compact = trimmed.split("\\s+", -1);
        if (compact.length == 1 && compact[0].contains("://")) {
            String endpoint = compact[0];
            String protocol = remoteProtocolFromEndpoint("sftp", endpoint);
            String host = remoteHostOnly(endpoint);
            String port = String.valueOf(normalizeRemotePort(protocol, endpoint, -1));
            String user = effectiveRemoteUser(endpoint, "");
            String password = effectiveRemotePassword(endpoint, "");
            String startPath = effectiveRemoteStartPath(endpoint, "");
            return new String[] {host.isEmpty() ? "Remote" : host, host, port, user, password, startPath, protocol};
        }
        if (compact.length < 2) return new String[0];
        String protocol = "sftp";
        int protocolOffset = 0;
        if (isRemoteProtocol(compact[0])) {
            protocol = compact[0];
            protocolOffset = 1;
        }
        String first = compact[protocolOffset];
        String label = compact.length > protocolOffset + 5 ? first : first.contains("@") || first.contains(":") ? "Remote" : first;
        int offset = label.equals(first) && compact.length > protocolOffset + 5 ? protocolOffset + 1 : protocolOffset;
        String endpoint = compact[offset];
        protocol = remoteProtocolFromEndpoint(protocol, endpoint);
        String user = compact.length > offset + 1 ? compact[offset + 1] : "";
        String password = compact.length > offset + 2 ? compact[offset + 2] : "";
        String startPath = compact.length > offset + 3 ? compact[offset + 3] : "";
        String host = remoteHostOnly(endpoint);
        String port = String.valueOf(normalizeRemotePort(protocol, endpoint, -1));
        user = effectiveRemoteUser(endpoint, user);
        password = effectiveRemotePassword(endpoint, password);
        if (startPath.isEmpty()) startPath = effectiveRemoteStartPath(endpoint, "");
        if (!endpoint.contains("://") && endpoint.contains("@")) {
            user = effectiveRemoteUser(endpoint, "");
        }
        return new String[] {label, host, port, user, password, startPath, protocol};
    }

    private String[] parseKeyValueServerConfigLine(String trimmed) {
        List<String> tokens = tokenizeServerConfigLine(trimmed);
        if (tokens.isEmpty()) return new String[0];
        Map<String, String> values = new HashMap<>();
        for (String token : tokens) {
            int eq = token.indexOf('=');
            if (eq <= 0) return new String[0];
            String key = token.substring(0, eq).trim().toLowerCase(Locale.US);
            String value = token.substring(eq + 1).trim();
            if (key.isEmpty()) return new String[0];
            values.put(key, value);
        }
        String host = firstNonEmpty(values, "host", "hosts", "server", "endpoint", "url");
        if (host.isEmpty()) return new String[0];
        String protocol = firstNonEmpty(values, "protocol", "proto", "type");
        if (protocol.isEmpty()) protocol = remoteProtocolFromEndpoint("sftp", host);
        protocol = normalizeRemoteProtocol(protocol);
        String label = firstNonEmpty(values, "name", "label", "title", "alias");
        String user = firstNonEmpty(values, "user", "username", "login");
        String password = firstNonEmpty(values, "password", "pass");
        String path = firstNonEmpty(values, "path", "folder", "start", "start_folder", "startpath", "root");
        String port = firstNonEmpty(values, "port");
        if (port.isEmpty()) port = String.valueOf(normalizeRemotePort(protocol, host, -1));
        String cleanHost = normalizeEndpointSpec(host);
        if (label.isEmpty()) label = firstRemoteEndpointHost(cleanHost);
        user = effectiveRemoteUser(host, user);
        password = effectiveRemotePassword(host, password);
        if (path.isEmpty()) path = effectiveRemoteStartPath(host, "");
        return new String[] {label, cleanHost, port, user, password, normalizeConnectionStartPath(path), protocol};
    }

    private List<String> tokenizeServerConfigLine(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;
        char quote = 0;
        boolean escape = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (escape) {
                current.append(ch);
                escape = false;
                continue;
            }
            if (inQuote && ch == '\\') {
                escape = true;
                continue;
            }
            if (inQuote) {
                if (ch == quote) inQuote = false;
                else current.append(ch);
                continue;
            }
            if (ch == '"' || ch == '\'') {
                inQuote = true;
                quote = ch;
                continue;
            }
            if (Character.isWhitespace(ch)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            current.append(ch);
        }
        if (current.length() > 0) tokens.add(current.toString());
        return tokens;
    }

    private String firstNonEmpty(Map<String, String> values, String... keys) {
        for (String key : keys) {
            String value = values.get(key);
            if (value != null && !value.trim().isEmpty()) return value.trim();
        }
        return "";
    }

    private void showSavedConnections() {
        List<String> connections = savedConnections();
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("New remote connection", "SMB share", "places remote", () -> showConnectDialog("", "", "")));
        actions.add(new MoreAction("Server list file", "FILNIO/servers.txt", "places remote", () -> {
            List<MoreAction> fileActions = new ArrayList<>();
            addServersFileActions(fileActions);
            showActionList("Server list file", fileActions);
        }));
        for (String encoded : connections) {
            String[] parts = parseConnection(encoded);
            if (parts == null) continue;
            actions.add(new MoreAction(parts[0], connectionSubtitle(parts), "places remote", () -> connectSavedConnection(parts)));
        }
        if (!connections.isEmpty()) {
            actions.add(new MoreAction("Test saved remotes", connections.size() + " " + t("saved"), "places remote", () -> testSavedConnections(connections)));
            actions.add(new MoreAction("Remove saved remote", "Manage saved remote folders", "places remote delete", () -> showRemoveConnections(connections)));
        }
        showActionList("Saved remote connections", actions);
    }

    private void showSftpHub() {
        seedDefaultConnections();
        List<String> connections = savedConnections();
        if (connections.isEmpty()) {
            // A deleted account must not reappear from an older export.
            showSavedConnections();
            return;
        }
        remote = false;
        browseHome = false;
        currentPath = "remote://servers";
        loadedSecondaryPath = "";
        parentPath = "";
        title.setText(t("Remote servers"));
        subtitle.setText(connections.size() + " " + t("saved"));
        pathInput.setText(displayPath(currentPath));
        resetFileSelection();
        thumbnailMode = true;
        gridMode = false;
        bookshelfMode = false;
        List<FileItem> entries = new ArrayList<>();
        for (String encoded : connections) {
            String[] parts = parseConnection(encoded);
            if (parts == null) continue;
            entries.add(new FileItem(parts[0], "remote-saved://" + Uri.encode(encoded), true, 0, System.currentTimeMillis())
                .withDetail(connectionListDetail(parts)));
        }
        entries.add(new FileItem(t("New remote connection"), "action://new-remote", true, 0, System.currentTimeMillis()).withDetail(t("Add a remote connection")));
        render(entries);
        saveLastLocation(currentPath, t("Remote servers"));
    }

    private String connectionListDetail(String[] parts) {
        if (parts == null || parts.length < 4) return t("Saved connection");
        String protocol = connectionProtocol(parts).toUpperCase(Locale.US);
        String host = safe(parts[1]);
        String port = safe(parts[2]);
        String user = safe(parts[3]);
        String start = connectionStartPath(parts);
        List<String> bits = new ArrayList<>();
        if (!host.isEmpty()) bits.add(protocol + " " + host + (port.isEmpty() ? "" : ":" + port));
        if (!user.isEmpty()) bits.add(user);
        if (savedConnectionMissingCredentials(parts)) bits.add(t("Credentials not saved"));
        if (start != null && !start.trim().isEmpty()) bits.add(start.trim());
        return bits.isEmpty() ? t("Saved connection") : TextUtils.join("  ·  ", bits);
    }

    private void connectSavedConnection(String[] parts) {
        if (parts == null) return;
        prefs().edit().putString(PREF_LAST_SFTP, parts[0]).apply();
        if (savedConnectionMissingCredentials(parts)) {
            Toast.makeText(this, t("Authentication required"), Toast.LENGTH_LONG).show();
            showConnectDialog(connectionProtocol(parts), parts[1], parts[3], parts[0], parts[2], connectionPassword(parts), connectionStartPath(parts), connectionPrivateKey(parts));
            return;
        }
        connectRemote(connectionProtocol(parts), parts[0], parts[1], parsePort(parts[2]), parts[3], connectionPassword(parts), connectionPrivateKey(parts), connectionStartPath(parts));
    }

    private boolean savedConnectionMissingCredentials(String[] parts) {
        if (parts == null) return false;
        if (!"sftp".equals(connectionProtocol(parts)) && !"smb".equals(connectionProtocol(parts))) return false;
        String user = parts.length > 3 ? safe(parts[3]).trim() : "";
        return !user.isEmpty() && connectionPassword(parts).isEmpty() && connectionPrivateKey(parts).isEmpty();
    }

    private void testSavedConnections(List<String> connections) {
        if (connections == null || connections.isEmpty()) {
            Toast.makeText(this, t("No saved remote connections"), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, t("Testing saved remotes..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            StringBuilder report = new StringBuilder();
            int ok = 0;
            int failed = 0;
            for (String encoded : connections) {
                String[] parts = parseConnection(encoded);
                if (parts == null) continue;
                RemoteClient client = null;
                String protocol = connectionProtocol(parts);
                String label = parts[0];
                String host = parts[1];
                int port = parsePort(parts[2]);
                String start = connectionStartPath(parts);
                RemoteEndpoint connectedEndpoint = null;
                try {
                    Exception connectFailure = null;
                    for (RemoteEndpoint endpoint : remoteEndpointCandidates(protocol, host, port)) {
                        try {
                            client = remoteClientFor(endpoint.protocol);
                            client.connect(endpoint.host, endpoint.port, parts[3], connectionPassword(parts), connectionPrivateKey(parts), "");
                            connectedEndpoint = endpoint;
                            break;
                        } catch (Exception ex) {
                            connectFailure = ex;
                            if (client != null) {
                                try {
                                    client.close();
                                } catch (Exception ignored) {
                                }
                                client = null;
                            }
                        }
                    }
                    if (client == null || connectedEndpoint == null) throw connectFailure == null ? new IOException("Remote connect failed") : connectFailure;
                    String target = start == null || start.trim().isEmpty() ? client.pwd() : start;
                    List<FileItem> entries;
                    try {
                        entries = client.list(target);
                    } catch (Exception first) {
                        if (target.startsWith("/")) throw first;
                        entries = client.list("/" + target);
                    }
                    ok++;
                    report.append("✓ ").append(label).append("  ")
                        .append(connectedEndpoint.protocol.toUpperCase(Locale.US)).append("  ")
                        .append(connectedEndpoint.host).append(':').append(connectedEndpoint.port).append("  ")
                        .append(target).append("  ")
                        .append(entries.size()).append(" item(s)\n");
                } catch (Exception ex) {
                    failed++;
                    report.append("! ").append(label).append("  ")
                        .append(protocol.toUpperCase(Locale.US)).append("  ")
                        .append(host).append("  ")
                        .append(ex.getMessage()).append('\n');
                } finally {
                    if (client != null) client.close();
                }
            }
            int finalOk = ok;
            int finalFailed = failed;
            String finalReport = report.toString();
            main.post(() -> {
                addTransferLog("Remote test completed: " + finalOk + " ok, " + finalFailed + " failed");
                showInfoSheet("Remote test", finalReport.isEmpty() ? t("No saved remote connections") : finalReport, () -> copyPlainText("FILNIO remote test", finalReport));
            });
        });
    }

    private String connectionSubtitle(String[] parts) {
        if (parts == null) return "";
        String path = connectionStartPath(parts);
        String host = parts[1];
        String port = parts[2];
        String endpoint = host.contains(",") ? host : host + ":" + port;
        return connectionProtocol(parts).toUpperCase(Locale.US) + "  " + parts[3] + "@" + endpoint + (path == null || path.isEmpty() ? "" : "  " + path);
    }

    private String remoteEndpointSummary() {
        if (activeRemoteHost == null || activeRemoteHost.isEmpty()) return t("Offline");
        String candidates = activeRemoteHostSpec == null || activeRemoteHostSpec.trim().isEmpty() ? "" : "  [" + activeRemoteHostSpec + "]";
        return safe(activeRemoteProtocol).toUpperCase(Locale.US) + "  " + safe(activeRemoteUser) + "@" + safe(activeRemoteHost) + ":" + activeRemotePort + candidates;
    }

    private String remoteReconnectPath() {
        if (currentPath == null || currentPath.isEmpty() || "sftp://locations".equals(currentPath)) return "";
        return isVirtualView(currentPath) ? "" : currentPath;
    }

    private void reconnectCurrentRemote() {
        if (activeRemoteHost == null || activeRemoteHost.isEmpty()) {
            Toast.makeText(this, t("Connect first"), Toast.LENGTH_SHORT).show();
            return;
        }
        String start = remoteReconnectPath();
        String host = activeRemoteHostSpec == null || activeRemoteHostSpec.trim().isEmpty() ? activeRemoteHost : activeRemoteHostSpec;
        connectRemote(activeRemoteProtocol, remoteLabel, host, activeRemotePort, activeRemoteUser, activeRemotePassword, activeRemotePrivateKey, start);
    }

    private void showRemoteDiagnostics() {
        if (activeRemoteHost == null || activeRemoteHost.isEmpty()) {
            Toast.makeText(this, t("Connect first"), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, t("Checking remote..."), Toast.LENGTH_SHORT).show();
        ReadScope reads = browserReads.child();
        reads.execute(browseWorker, () -> {
            StringBuilder report = new StringBuilder();
            report.append(t("Remote")).append('\n');
            report.append(statusLine("Endpoint", remoteEndpointSummary()));
            report.append(statusLine("Remote label", remoteLabel == null || remoteLabel.isEmpty() ? "-" : remoteLabel));
            report.append(statusLine("Current path", currentPath == null || currentPath.isEmpty() ? "-" : currentPath));
            report.append(statusLine("Browser connection", sftp != null && sftp.isConnected() ? "Active" : "Inactive"));
            report.append(statusLine("Stream connection", streamRemoteClient != null && streamRemoteClient.isConnected() ? "Active" : "Inactive"));
            try {
                String pwd = remotePwd();
                report.append(statusLine("Remote pwd", pwd));
                if (currentPath != null && !currentPath.isEmpty() && !isVirtualView(currentPath)) {
                    List<FileItem> entries = remoteList(currentPath);
                    report.append(statusLine("Current list", entries.size() + " item(s)"));
                }
            } catch (Exception ex) {
                report.append(statusLine("Remote check", ex.getMessage()));
            }
            String finalReport = report.toString();
            postRead(reads, () -> {
                List<MoreAction> actions = new ArrayList<>();
                actions.add(new MoreAction("Diagnostics", finalReport, "view remote", () -> showInfoSheet("Remote status", finalReport, () -> copyPlainText("FILNIO remote status", finalReport))));
                actions.add(new MoreAction("Reconnect current remote", remoteReconnectPath(), "places remote", () -> reconnectCurrentRemote()));
                actions.add(new MoreAction("Current remote locations", currentPath, "places remote", () -> showRemoteLocations()));
                showActionList("Remote status", actions);
            });
        });
    }

    private String[] preferredSavedConnection(List<String> connections) {
        String last = prefs().getString(PREF_LAST_SFTP, "");
        for (String encoded : connections) {
            String[] parts = parseConnection(encoded);
            if (parts == null) continue;
            if (last != null && !last.trim().isEmpty() && last.equals(parts[0])) return parts;
        }
        return null;
    }

    private void normalizeSavedConnections() {
        List<String> normalized = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (String encoded : savedConnections()) {
            String[] parts = parseConnection(encoded);
            if (parts == null) continue;
            String cleanLabel = normalizeConnectionLabel(parts[0]);
            if (cleanLabel.startsWith("#") || safe(parts[1]).trim().startsWith("#")) continue;
            if (isRemoteProtocol(cleanLabel) && !isLikelyHost(parts[1])) continue;
            if (isDangerousBundledPcFileuserConnection(cleanLabel, parts)) continue;
            if ("sftp".equals(connectionProtocol(parts)) && (cleanLabel.endsWith("via SSH") || cleanLabel.contains("server via SSH"))) continue;
            String key = connectionProtocol(parts) + "|" + cleanLabel.toLowerCase(Locale.US) + "|" + parts[1].toLowerCase(Locale.US) + "|" + parts[2] + "|" + parts[3].toLowerCase(Locale.US) + "|" + connectionStartPath(parts);
            if (seen.contains(key)) continue;
            seen.add(key);
            normalized.add(encodeConnection(cleanLabel, parts[1], parsePort(parts[2]), parts[3], connectionPassword(parts), connectionStartPath(parts), connectionProtocol(parts), connectionPrivateKey(parts)));
        }
        saveEncryptedConnections(normalized);
    }

    private boolean isLikelyHost(String value) {
        String clean = safe(value).trim();
        if (clean.isEmpty() || clean.matches(".*\\s+.*")) return false;
        return clean.contains(".") || clean.contains(":") || clean.equalsIgnoreCase("localhost") || clean.matches(".*[A-Za-z].*");
    }

    private String normalizeConnectionLabel(String label) {
        String value = safe(label).trim().replace('+', ' ');
        while (value.contains("  ")) value = value.replace("  ", " ");
        return value.isEmpty() ? "Remote" : value;
    }

    private String normalizeConnectionStartPath(String path) {
        String value = safe(path).trim().replace('\\', '/');
        for (int i = 0; i < 3; i++) {
            String decoded = Uri.decode(value);
            if (decoded == null || decoded.equals(value)) break;
            value = decoded;
        }
        return value;
    }

    private void showRemoveConnections(List<String> connections) {
        if (connections == null || connections.isEmpty()) {
            Toast.makeText(this, t("No saved remote connections"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<MoreAction> actions = new ArrayList<>();
        for (String encoded : connections) {
            String[] parts = parseConnection(encoded);
            if (parts == null) continue;
            actions.add(new MoreAction(parts[0], connectionSubtitle(parts), "places remote delete", () -> removeSavedConnection(encoded)));
        }
        showActionList("Remove saved remote", actions);
    }

    private void removeSavedConnection(String encoded) {
        List<String> updated = new ArrayList<>();
        for (String item : savedConnections()) {
            if (!item.equals(encoded)) updated.add(item);
        }
        saveEncryptedConnections(updated);
        if (sidebar != null) {
            sidebar.removeAllViews();
            buildSidebar();
        }
        Toast.makeText(this, t("Removed remote connection"), Toast.LENGTH_SHORT).show();
    }

    private List<String> savedConnections() {
        String raw = connectionPrefs().getString(PREF_CONNECTIONS, "");
        List<String> result = new ArrayList<>();
        if (raw.trim().isEmpty()) return result;
        for (String line : raw.split("\\n")) {
            if (parseConnection(line) != null) result.add(line);
        }
        return result;
    }

    private boolean isBundledPcDefaultConnection(String[] parts) {
        return false;
    }

    private boolean isDangerousBundledPcFileuserConnection(String label, String[] parts) {
        return false;
    }

    private boolean isDefaultPcHostSpec(String hostSpec) {
        return false;
    }

    private String encodeConnection(String label, String host, int port, String user, String password, String startPath) {
        return encodeConnection(label, host, port, user, password, startPath, "smb");
    }

    private String encodeConnection(String label, String host, int port, String user, String password, String startPath, String protocol) {
        return encodeConnection(label, host, port, user, password, startPath, protocol, "");
    }

    private String encodeConnection(String label, String host, int port, String user, String password, String startPath, String protocol, String privateKey) {
        return encodeToken(label) + "|" + encodeToken(host) + "|" + port + "|" + encodeToken(user) + "|" + encodeToken(password) + "|" + encodeToken(startPath) + "|" + encodeToken(normalizeRemoteProtocol(protocol)) + "|" + encodeToken(privateKey);
    }

    private String[] parseConnection(String encoded) {
        if (encoded == null) return null;
        String[] parts = encoded.split("\\|", -1);
        if (parts.length < 4 || parts.length > 8) return null;
        if (parts.length == 4) return new String[] {decodeToken(parts[0]), decodeToken(parts[1]), parts[2], decodeToken(parts[3]), "", "", "smb", ""};
        if (parts.length == 5) return new String[] {decodeToken(parts[0]), decodeToken(parts[1]), parts[2], decodeToken(parts[3]), decodeToken(parts[4]), "", "smb", ""};
        if (parts.length == 6) return new String[] {decodeToken(parts[0]), decodeToken(parts[1]), parts[2], decodeToken(parts[3]), decodeToken(parts[4]), decodeToken(parts[5]), "smb", ""};
        if (parts.length == 7) return new String[] {decodeToken(parts[0]), decodeToken(parts[1]), parts[2], decodeToken(parts[3]), decodeToken(parts[4]), decodeToken(parts[5]), normalizeRemoteProtocol(decodeToken(parts[6])), ""};
        return new String[] {decodeToken(parts[0]), decodeToken(parts[1]), parts[2], decodeToken(parts[3]), decodeToken(parts[4]), decodeToken(parts[5]), normalizeRemoteProtocol(decodeToken(parts[6])), decodeToken(parts[7])};
    }

    private String connectionPassword(String[] parts) {
        return parts != null && parts.length > 4 ? parts[4] : "";
    }

    private String connectionStartPath(String[] parts) {
        return parts != null && parts.length > 5 ? normalizeConnectionStartPath(parts[5]) : "";
    }

    private String connectionProtocol(String[] parts) {
        return parts != null && parts.length > 6 ? normalizeRemoteProtocol(parts[6]) : "smb";
    }

    private String connectionPrivateKey(String[] parts) {
        return parts != null && parts.length > 7 ? safe(parts[7]) : "";
    }

    private boolean isRemoteProtocol(String value) {
        String clean = stripUtf8Bom(safe(value)).trim().toLowerCase(Locale.US);
        return "smb".equals(clean) || "sftp".equals(clean) || "ftp".equals(clean) || "ftps".equals(clean);
    }

    private String stripUtf8Bom(String value) {
        if (value == null || value.isEmpty()) return "";
        return value.charAt(0) == '\uFEFF' ? value.substring(1) : value;
    }

    private void clearCache() {
        worker.execute(() -> {
            String error = null;
            try {
                File[] files = getCacheDir().listFiles();
                if (files != null) {
                    for (File file : files) deleteRecursive(file);
                }
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Cache cleared");
                    Toast.makeText(this, t("Cache cleared"), Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void queueCacheTrim() {
        synchronized (cacheTrimLock) {
            if (cacheTrimQueued) return;
            cacheTrimQueued = true;
        }
        worker.execute(() -> {
            try {
                trimViewerCacheQuietly();
            } finally {
                synchronized (cacheTrimLock) {
                    cacheTrimQueued = false;
                }
            }
        });
    }

    private void trimViewerCacheQuietly() {
        CacheManager.trimManagedCache(getCacheDir());
    }

    private void reloadThumbnails() {
        thumbnailCacheClear();
        thumbnailSkips.clear();
        thumbnailSkipTimes.clear();
        thumbnailLoading.clear();
        worker.execute(() -> {
            String error = null;
            try {
                deleteRecursive(new File(getCacheDir(), "remote-thumb-bitmaps"));
                deleteRecursive(new File(getCacheDir(), "local-thumb-bitmaps"));
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                addTransferLog("Thumbnails reloaded");
                Toast.makeText(this, t("Thumbnails reloaded"), Toast.LENGTH_SHORT).show();
                render(lastEntries);
            });
        });
    }

    private int playbackPositionCount() {
        int count = 0;
        for (String key : prefs().getAll().keySet()) {
            if (key.startsWith(PREF_MEDIA_POS_PREFIX)) count++;
        }
        return count;
    }

    private void clearPlaybackPositions() {
        SharedPreferences.Editor editor = prefs().edit();
        int count = 0;
        for (String key : prefs().getAll().keySet()) {
            if (key.startsWith(PREF_MEDIA_POS_PREFIX)) {
                editor.remove(key);
                count++;
            }
        }
        editor.apply();
        addTransferLog("Playback positions cleared: " + count);
        Toast.makeText(this, t("Playback positions cleared") + ": " + count, Toast.LENGTH_SHORT).show();
    }

    private void showReportDialog(String titleText, String report, String shareTitle) {
        showInfoSheet(titleText, report, () -> shareText(shareTitle, report));
    }

    private void addTransferLog(String message) {
        String stamp = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date());
        transferLog.add(0, stamp + "  " + message);
        while (transferLog.size() > 100) transferLog.remove(transferLog.size() - 1);
    }

    private RemoteClient.Progress transferProgress(String label) {
        long[] lastUi = new long[] {0};
        return (transferred, total) -> {
            long now = System.currentTimeMillis();
            boolean done = total > 0 && transferred >= total;
            if (!done && transferred > 0 && now - lastUi[0] < 700) return;
            lastUi[0] = now;
            main.post(() -> {
                if (bottomStatus == null) return;
                String totalText = total > 0 ? " / " + formatBytes(total) : "";
                bottomStatus.setText(label + "  " + formatBytesOrZero(transferred) + totalText);
            });
        };
    }

    private void showTransfers() {
        List<MoreAction> actions = new ArrayList<>();
        if (transferLog.isEmpty()) {
            actions.add(new MoreAction("No transfers yet", "Copy, move, upload, and download history appears here", "places", () -> {}));
        } else {
            actions.add(new MoreAction("Clear transfer history", transferLog.size() + " item(s)", "operate", () -> {
                transferLog.clear();
                Toast.makeText(this, t("Transfer history cleared"), Toast.LENGTH_SHORT).show();
            }));
            for (String line : transferLog) {
                actions.add(new MoreAction(line, "Tap to copy this transfer log entry", "copy", () -> copyPlainText("FILNIO transfer", line)));
            }
        }
        showActionList("Transfers", actions);
    }

    private void copyPlainText(String label, String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
        Toast.makeText(this, t("Copied"), Toast.LENGTH_SHORT).show();
    }

    private String joinLines(List<String> lines) {
        StringBuilder builder = new StringBuilder();
        for (String line : lines) builder.append(line).append('\n');
        return builder.toString();
    }

    private void showPaneActions() {
        String message = "Left: " + (leftPanePath.isEmpty() ? "-" : leftPanePath) + "\nRight: " + (rightPanePath.isEmpty() ? "-" : rightPanePath);
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Pane status", message, "view", () -> showInfoSheet("Pane", message, () -> copyPlainText("FILNIO panes", message))));
        actions.add(new MoreAction("Save current to left", displayPath(currentPath), "places", () -> {
            leftPanePath = currentPath;
            rightPaneActive = false;
            Toast.makeText(this, t("Saved left"), Toast.LENGTH_SHORT).show();
        }));
        actions.add(new MoreAction("Save current to right", displayPath(currentPath), "places", () -> {
            rightPanePath = currentPath;
            rightPaneActive = true;
            Toast.makeText(this, t("Saved right"), Toast.LENGTH_SHORT).show();
        }));
        if (!leftPanePath.isEmpty()) actions.add(new MoreAction("Open left", leftPanePath, "places", () -> {
            rightPaneActive = false;
            openPath(leftPanePath, "Left");
        }));
        if (!rightPanePath.isEmpty()) actions.add(new MoreAction("Open right", rightPanePath, "places", () -> {
            rightPaneActive = true;
            openPath(rightPanePath, "Right");
        }));
        actions.add(new MoreAction("Swap left/right", message, "operate", () -> {
            String temp = leftPanePath;
            leftPanePath = rightPanePath;
            rightPanePath = temp;
            Toast.makeText(this, t("Swapped panes"), Toast.LENGTH_SHORT).show();
        }));
        actions.add(new MoreAction("Copy selected to other pane", selectedPaths.size() + " item(s)", "copy", this::copyToOtherPane));
        showActionList("Pane", actions);
    }

    private void addCurrentFavorite() {
        if (currentPath == null || currentPath.isEmpty() || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Cannot favorite this view"), Toast.LENGTH_SHORT).show();
            return;
        }
        String encoded = (remote ? "remote" : "local") + "|" + safe(remoteLabel) + "|" + currentPath;
        Set<String> favorites = new HashSet<>(prefs().getStringSet(PREF_FAVORITES, new HashSet<>()));
        favorites.add(encoded);
        prefs().edit().putStringSet(PREF_FAVORITES, favorites).apply();
        Toast.makeText(this, t("Added favorite"), Toast.LENGTH_SHORT).show();
    }

    private void showFavorites() {
        List<String> favorites = new ArrayList<>(prefs().getStringSet(PREF_FAVORITES, new HashSet<>()));
        Collections.sort(favorites, String::compareToIgnoreCase);
        if (favorites.isEmpty()) {
            Toast.makeText(this, t("No favorites yet"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Remove favorite", favorites.size() + " item(s)", "delete", () -> showRemoveFavorites(favorites)));
        for (String favorite : favorites) actions.add(new MoreAction(favoriteLabel(favorite), favorite, "places", () -> openFavorite(favorite)));
        showActionList("Favorites", actions);
    }

    private void showRemoveFavorites(List<String> favorites) {
        List<MoreAction> actions = new ArrayList<>();
        for (String favorite : favorites) {
            actions.add(new MoreAction(favoriteLabel(favorite), favorite, "delete", () -> {
                Set<String> updated = new HashSet<>(favorites);
                updated.remove(favorite);
                prefs().edit().putStringSet(PREF_FAVORITES, updated).apply();
                Toast.makeText(this, t("Removed favorite"), Toast.LENGTH_SHORT).show();
            }));
        }
        showActionList("Remove favorite", actions);
    }

    private void openFavorite(String encoded) {
        String[] parts = encoded.split("\\|", 3);
        if (parts.length < 3) return;
        if ("remote".equals(parts[0])) {
            if (!remote || !safe(remoteLabel).equals(parts[1])) {
                Toast.makeText(this, t("Connect first") + ": " + parts[1], Toast.LENGTH_LONG).show();
                return;
            }
            openRemote(parts[2], parts[1].isEmpty() ? remoteLabel : parts[1]);
        } else {
            String path = parts[2];
            String label = path.startsWith("content://") ? t("Google Drive") : new File(path).getName();
            openPath(path, label.isEmpty() ? "Device" : label);
        }
    }

    private String favoriteLabel(String encoded) {
        String[] parts = encoded.split("\\|", 3);
        if (parts.length < 3) return encoded;
        return ("remote".equals(parts[0]) ? parts[1] + "  " : "") + parts[2];
    }

    private void addRecent(String kind, FileItem item) {
        if (item == null || item.path == null || item.path.isEmpty()) return;
        addRecent(kind, item.directory, item.name, item.path);
    }

    private void addRecent(String kind, boolean directory, String name, String path) {
        addRecentAtLocation(kind, remote ? "remote" : "local", safe(remoteLabel), directory, name, path);
    }

    private void addLocalRecent(String kind, boolean directory, String name, String path) {
        addRecentAtLocation(kind, "local", "", directory, name, path);
    }

    private void addRecentAtLocation(String kind, String location, String remoteName, boolean directory, String name, String path) {
        if (path == null || path.isEmpty() || isVirtualView(path)) return;
        if (excludedFromRecents(path)) return;
        String encoded = kind + "|" + location + "|" + encodeToken(remoteName) + "|" + (directory ? "dir" : "file") + "|" + encodeToken(safe(name)) + "|" + encodeToken(path);
        List<String> recents = storedRecentList();
        recents.remove(encoded);
        recents.add(0, encoded);
        while (recents.size() > 30) recents.remove(recents.size() - 1);
        prefs().edit().putString(PREF_RECENTS, joinStoredLines(recents)).apply();
    }

    private List<String> recentList() {
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File[] files = null;
        try { files = downloads.listFiles(); } catch (SecurityException ignored) { }
        if (files != null) {
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            long clearedAt = prefs().getLong(PREF_RECENTS_CLEARED_AT, 0L);
            for (File file : files) {
                if (result.size() >= 10) break;
                if (file.isHidden() || file.lastModified() <= clearedAt || excludedFromRecents(file.getAbsolutePath())) continue;
                String path = file.getAbsolutePath();
                result.add("Download|local||" + (file.isDirectory() ? "dir" : "file") + "|" + encodeToken(file.getName()) + "|" + encodeToken(path));
                seen.add("local|" + normalizeRecentPath(path));
            }
        }
        for (String recent : storedRecentList()) {
            String[] parts = recent.split("\\|", 6);
            if (parts.length < 6) continue;
            String key = parts[1] + "|" + normalizeRecentPath(decodeToken(parts[5]));
            if (seen.add(key)) result.add(recent);
            if (result.size() >= 30) break;
        }
        return result;
    }

    private List<String> storedRecentList() {
        String raw = prefs().getString(PREF_RECENTS, "");
        List<String> recents = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return recents;
        boolean pruned = false;
        for (String line : raw.split("\n")) {
            String clean = line.trim();
            if (clean.isEmpty()) continue;
            if (recentEntryStillValid(clean)) recents.add(clean);
            else pruned = true;
        }
        if (pruned) prefs().edit().putString(PREF_RECENTS, joinStoredLines(recents)).apply();
        return recents;
    }

    private boolean recentEntryStillValid(String encoded) {
        String[] parts = encoded.split("\\|", 6);
        if (parts.length < 6) return false;
        String location = parts[1];
        String path = decodeToken(parts[5]);
        if (path == null || path.trim().isEmpty() || isVirtualView(path)) return false;
        if (excludedFromRecents(path)) return false;
        if ("remote".equals(location)) return true;
        if (path.startsWith("content://") || path.startsWith("http://") || path.startsWith("https://")) return true;
        if (looksRemoteDrivePath(path)) return true;
        return new File(path).exists();
    }

    private boolean excludedFromRecents(String path) {
        String normalized = normalizeRecentPath(path);
        if (normalized.isEmpty()) return false;
        for (String excluded : recentExcludeList()) {
            String rule = normalizeRecentPath(decodeToken(excluded));
            if (rule.isEmpty()) continue;
            if (normalized.equals(rule) || normalized.startsWith(rule.endsWith("/") ? rule : rule + "/")) return true;
        }
        return false;
    }

    private String normalizeRecentPath(String path) {
        String value = normalizeConnectionStartPath(path).trim();
        while (value.endsWith("/") && value.length() > 1) value = value.substring(0, value.length() - 1);
        return value.toLowerCase(Locale.US);
    }

    private List<String> recentExcludeList() {
        String raw = prefs().getString(PREF_RECENT_EXCLUDES, "");
        List<String> result = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return result;
        for (String line : raw.split("\n")) {
            String clean = line.trim();
            if (!clean.isEmpty() && !result.contains(clean)) result.add(clean);
        }
        return result;
    }

    private void setRecentExcluded(FileItem item, boolean excluded) {
        if (item == null || item.path == null || item.path.isEmpty()) return;
        String encodedPath = encodeToken(item.path);
        List<String> excludes = recentExcludeList();
        if (excluded) {
            if (!excludes.contains(encodedPath)) excludes.add(encodedPath);
            prefs().edit().putString(PREF_RECENT_EXCLUDES, joinStoredLines(excludes)).apply();
            removeRecentMatching(item.path);
            Toast.makeText(this, t("Hidden from Recent"), Toast.LENGTH_SHORT).show();
        } else {
            excludes.remove(encodedPath);
            prefs().edit().putString(PREF_RECENT_EXCLUDES, joinStoredLines(excludes)).apply();
            Toast.makeText(this, t("Shown in Recent"), Toast.LENGTH_SHORT).show();
        }
        refreshCurrentLocation();
    }

    private void removeRecentMatching(String path) {
        String normalized = normalizeRecentPath(path);
        List<String> updated = new ArrayList<>();
        for (String recent : storedRecentList()) {
            String[] parts = recent.split("\\|", 6);
            if (parts.length < 6) continue;
            String recentPath = normalizeRecentPath(decodeToken(parts[5]));
            if (recentPath.equals(normalized) || recentPath.startsWith(normalized + "/")) continue;
            updated.add(recent);
        }
        prefs().edit().putString(PREF_RECENTS, joinStoredLines(updated)).apply();
    }

    private String joinStoredLines(List<String> lines) {
        StringBuilder builder = new StringBuilder();
        for (String line : lines) builder.append(line).append('\n');
        return builder.toString();
    }

    private void showRecents() {
        List<String> recents = recentList();
        if (recents.isEmpty()) {
            Toast.makeText(this, t("No recent items yet"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Clear", recents.size() + " item(s)", "delete", () -> showDangerConfirmSheet("Recent", t("Clear"), "Clear", () -> {
            prefs().edit().remove(PREF_RECENTS).putLong(PREF_RECENTS_CLEARED_AT, System.currentTimeMillis()).apply();
            refreshCurrentLocation();
        })));
        actions.add(new MoreAction("Manage hidden Recent items", recentExcludeList().size() + " item(s)", "places", this::showRecentExcludeManager));
        for (String recent : recents) actions.add(new MoreAction(recentLabel(recent), recent, "places", () -> showRecentItemActions(recent)));
        showActionList("Recent", actions);
    }

    private void showRecentItemActions(String recent) {
        String[] parts = recent.split("\\|", 6);
        if (parts.length < 6) {
            openRecent(recent);
            return;
        }
        String location = parts[1];
        String remoteName = decodeToken(parts[2]);
        boolean directory = "dir".equals(parts[3]);
        String name = decodeToken(parts[4]);
        String path = decodeToken(parts[5]);
        if (name.isEmpty()) name = path;
        FileItem item = new FileItem(name, path, directory, 0, System.currentTimeMillis());
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Open", recentDisplayPath(location, remoteName, path), "view places", () -> openRecent(recent)));
        actions.add(new MoreAction("Hide from Recent", directory ? "Hide this folder and its contents" : "Hide this file", "places delete", () -> setRecentExcluded(item, true)));
        actions.add(new MoreAction("Copy path", path, "copy", () -> copyPath(item)));
        showActionList(name, actions);
    }

    private void showRecentExcludeManager() {
        List<String> excludes = recentExcludeList();
        List<MoreAction> actions = new ArrayList<>();
        if (excludes.isEmpty()) {
            actions.add(new MoreAction("No hidden Recent items", t("Hide files or folders from their action menu"), "view", () -> {}));
        } else {
            for (String encodedPath : excludes) {
                String path = decodeToken(encodedPath);
                FileItem item = new FileItem(new File(path).getName().isEmpty() ? path : new File(path).getName(), path, true, 0, System.currentTimeMillis());
                actions.add(new MoreAction(path, t("Show in Recent"), "places", () -> setRecentExcluded(item, false)));
            }
        }
        showActionList("Hidden Recent items", actions);
    }

    private String recentLabel(String encoded) {
        String[] parts = encoded.split("\\|", 6);
        if (parts.length < 6) return encoded;
        String label = decodeToken(parts[4]).isEmpty() ? decodeToken(parts[5]) : decodeToken(parts[4]);
        String kind = "File".equals(parts[0]) ? t("File") : "Folder".equals(parts[0]) ? t("Folder") : t(parts[0]);
        return kind + "  " + ("remote".equals(parts[1]) ? decodeToken(parts[2]) + "  " : "") + label;
    }

    private void openRecent(String encoded) {
        String[] parts = encoded.split("\\|", 6);
        if (parts.length < 6) return;
        boolean wasRemote = "remote".equals(parts[1]);
        boolean directory = "dir".equals(parts[3]);
        String savedLabel = decodeToken(parts[2]);
        String savedName = decodeToken(parts[4]);
        String savedPath = decodeToken(parts[5]);
        String name = savedName.isEmpty() ? savedPath : savedName;
        String path = savedPath;
        if (wasRemote && (!remote || !safe(remoteLabel).equals(savedLabel))) {
            String[] connection = savedConnectionByLabel(savedLabel);
            if (connection != null) {
                connectRemote(connectionProtocol(connection), connection[0], connection[1], parsePort(connection[2]), connection[3], connectionPassword(connection), connectionPrivateKey(connection), path);
            } else {
                Toast.makeText(this, t("Connect first") + ": " + savedLabel, Toast.LENGTH_LONG).show();
            }
            return;
        }
        if (!wasRemote && looksRemoteDrivePath(path)) {
            String[] connection = savedConnectionForPath(path);
            if (connection != null) {
                connectRemote(connectionProtocol(connection), connection[0], connection[1], parsePort(connection[2]), connection[3], connectionPassword(connection), connectionPrivateKey(connection), path);
                return;
            }
        }
        if (directory) openPath(path, name);
        else {
            if (wasRemote) {
                openRemoteFile(new FileItem(name, path, false, 0, System.currentTimeMillis()));
            } else if (path.startsWith("content://")) {
                openDocumentFile(new FileItem(name, path, false, 0, System.currentTimeMillis()));
            } else {
                File file = new File(path);
                openLocalFile(new FileItem(name, path, false, file.length(), file.lastModified()));
            }
        }
    }

    private boolean looksRemoteDrivePath(String path) {
        String value = safe(path);
        return value.matches("^/[A-Za-z]:/.*") || value.matches("^[A-Za-z]:/.*");
    }

    private String[] savedConnectionByLabel(String label) {
        String wanted = safe(label);
        for (String encoded : savedConnections()) {
            String[] parts = parseConnection(encoded);
            if (parts == null || parts.length < 2) continue;
            if (safe(parts[0]).equals(wanted)) return parts;
        }
        return null;
    }

    private String[] savedConnectionForPath(String path) {
        String target = safe(path);
        String[] fallback = savedConnectionByLabel(prefs().getString(PREF_LAST_SFTP, ""));
        String[] best = null;
        int bestLength = -1;
        for (String encoded : savedConnections()) {
            String[] parts = parseConnection(encoded);
            if (parts == null || parts.length < 6) continue;
            String start = connectionStartPath(parts);
            if (start.isEmpty()) continue;
            if (target.equals(start) || target.startsWith(remoteChild(start, "")) || target.startsWith(start.endsWith("/") ? start : start + "/")) {
                if (start.length() > bestLength) {
                    best = parts;
                    bestLength = start.length();
                }
            }
        }
        return best != null ? best : fallback;
    }

    private String encodeToken(String value) {
        return value.replace("%", "%25").replace("|", "%7C").replace("\n", "%0A");
    }

    private String decodeToken(String value) {
        return value.replace("%0A", "\n").replace("%7C", "|").replace("%25", "%");
    }

    private void toggleHiddenFiles() {
        showHidden = !showHidden;
        saveSettings();
        Toast.makeText(this, t(showHidden ? "Hidden files visible" : "Hidden files hidden"), Toast.LENGTH_SHORT).show();
        render(lastEntries);
    }

    private void loadSettings() {
        SharedPreferences prefs = prefs();
        sortMode = prefs.getString(PREF_SORT_MODE, "name");
        sortAscending = prefs.getBoolean(PREF_SORT_ASC, true);
        showHidden = prefs.getBoolean(PREF_SHOW_HIDDEN, false);
        typeFilter = prefs.getString(PREF_TYPE_FILTER, "all");
        int viewMode = prefs.getInt(PREF_VIEW_MODE, 1);
        globalViewMode = viewMode;
        thumbnailMode = viewMode != 0;
        gridMode = viewMode == 2 || viewMode == 3;
        bookshelfMode = viewMode == 3;
    }

    private void saveSettings() {
        int viewMode = bookshelfMode ? 3 : gridMode ? 2 : thumbnailMode ? 1 : 0;
        prefs().edit()
            .putString(PREF_SORT_MODE, sortMode)
            .putBoolean(PREF_SORT_ASC, sortAscending)
            .putInt(PREF_VIEW_MODE, globalViewMode)
            .putBoolean(PREF_SHOW_HIDDEN, showHidden)
            .putString(PREF_TYPE_FILTER, typeFilter)
            .apply();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private SharedPreferences connectionPrefs() {
        if (secureConnectionPrefs != null) return secureConnectionPrefs;
        try {
            MasterKey masterKey = new MasterKey.Builder(this)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            secureConnectionPrefs = EncryptedSharedPreferences.create(
                    this,
                    SECURE_CONNECTION_PREFS,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
            return secureConnectionPrefs;
        } catch (Exception ex) {
            throw new IllegalStateException("Encrypted connection storage is unavailable", ex);
        }
    }

    private void saveEncryptedConnections(List<String> connections) {
        connectionPrefs().edit().putString(PREF_CONNECTIONS, joinStoredLines(connections)).apply();
    }

    private void migrateLegacyConnectionsToEncryptedPrefs() {
        SharedPreferences legacyPrefs = prefs();
        if (!legacyPrefs.contains(PREF_CONNECTIONS)) return;
        String legacyConnections = legacyPrefs.getString(PREF_CONNECTIONS, "");
        SharedPreferences encryptedPrefs = connectionPrefs();
        if (!encryptedPrefs.contains(PREF_CONNECTIONS) && legacyConnections != null && !legacyConnections.isEmpty()) {
            // Keep the legacy copy until the encrypted write reaches disk.
            if (!encryptedPrefs.edit().putString(PREF_CONNECTIONS, legacyConnections).commit()) {
                return;
            }
        }
        legacyPrefs.edit().remove(PREF_CONNECTIONS).apply();
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private void copyToOtherPane() {
        String targetPath = rightPaneActive ? leftPanePath : rightPanePath;
        if (targetPath == null || targetPath.isEmpty() || isVirtualView(targetPath)) {
            Toast.makeText(this, t("Set the other pane first"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        worker.execute(() -> {
            String error = null;
            int copied = 0;
            for (FileItem item : items) {
                try {
                    if (remote) {
                        copyRemoteRecursive(item, uniqueRemotePath(remoteChild(targetPath, item.name)));
                    } else {
                        File target = uniqueTarget(new File(targetPath, item.name));
                        copyRecursive(new File(item.path), target);
                    }
                    copied++;
                } catch (Exception ex) {
                    error = ex.getMessage();
                    break;
                }
            }
            String finalError = error;
            int finalCopied = copied;
            main.post(() -> {
                if (finalError != null) {
                    addTransferLog("Pane copy failed: " + finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Pane copy completed: " + finalCopied + " item(s)");
                    Toast.makeText(this, t("Copied to other pane") + ": " + finalCopied, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void toggleSelection(FileItem item) {
        if (isHomeSection(item)) return;
        if (selectedPaths.contains(item.path)) selectedPaths.remove(item.path);
        else selectedPaths.add(item.path);
        refreshListAdapters();
    }

    private void notifyReachedEnd(String message) {
        View target = root != null ? root : list;
        if (target != null) target.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void toggleSelectAll() {
        List<FileItem> visible = filtered(lastEntries);
        if (visible.isEmpty()) return;
        if (selectedPaths.size() >= visible.size()) {
            resetFileSelection();
        } else {
            for (FileItem item : visible) selectedPaths.add(item.path);
        }
        refreshListAdapters();
    }

    private void selectAllVisible() {
        resetFileSelection();
        for (FileItem item : filtered(lastEntries)) selectedPaths.add(item.path);
        refreshListAdapters();
        Toast.makeText(this, selectedCountText(selectedPaths.size()), Toast.LENGTH_SHORT).show();
    }

    private void invertSelection() {
        List<FileItem> visible = filtered(lastEntries);
        Set<String> next = new HashSet<>();
        for (FileItem item : visible) {
            if (!selectedPaths.contains(item.path)) next.add(item.path);
        }
        resetFileSelection();
        selectedPaths.addAll(next);
        refreshListAdapters();
        Toast.makeText(this, selectedCountText(selectedPaths.size()), Toast.LENGTH_SHORT).show();
    }

    private void selectByKind(boolean folders) {
        resetFileSelection();
        for (FileItem item : filtered(lastEntries)) {
            if (item.directory == folders) selectedPaths.add(item.path);
        }
        refreshListAdapters();
        Toast.makeText(this, selectedCountText(selectedPaths.size()), Toast.LENGTH_SHORT).show();
    }

    private void showSelectExtensionDialog() {
        showInputSheet("Select by extension", "", "jpg, mp4, pdf...", "Select", value -> {
            String ext = value.trim().toLowerCase(Locale.US);
            if (ext.startsWith(".")) ext = ext.substring(1);
            resetFileSelection();
            for (FileItem item : filtered(lastEntries)) {
                if (!item.directory && extension(item.name).toLowerCase(Locale.US).equals(ext)) selectedPaths.add(item.path);
            }
            refreshListAdapters();
            Toast.makeText(this, selectedCountText(selectedPaths.size()), Toast.LENGTH_SHORT).show();
        });
    }

    private void showSelectSizeDialog() {
        String[] choices = {"Large > 100 MB", "Medium > 10 MB", "Tiny < 1 MB", "Zero byte"};
        List<MoreAction> actions = new ArrayList<>();
        for (int i = 0; i < choices.length; i++) {
            final int which = i;
            actions.add(new MoreAction(choices[i], "select", "select", () -> {
                resetFileSelection();
                for (FileItem item : filtered(lastEntries)) {
                    if (item.directory) continue;
                    boolean match = false;
                    if (which == 0) match = item.size > 100L * 1024L * 1024L;
                    else if (which == 1) match = item.size > 10L * 1024L * 1024L;
                    else if (which == 2) match = item.size < 1024L * 1024L;
                    else match = item.size == 0;
                    if (match) selectedPaths.add(item.path);
                }
                refreshListAdapters();
                Toast.makeText(this, selectedCountText(selectedPaths.size()), Toast.LENGTH_SHORT).show();
            }));
        }
        showActionList("Select by size", actions);
    }

    private void showSelectDateDialog() {
        String[] choices = {"Modified today", "Modified this week", "Modified this month", "Older than 1 year"};
        List<MoreAction> actions = new ArrayList<>();
        for (int i = 0; i < choices.length; i++) {
            final int which = i;
            actions.add(new MoreAction(choices[i], "select", "select", () -> {
                long now = System.currentTimeMillis();
                long day = 24L * 60L * 60L * 1000L;
                resetFileSelection();
                for (FileItem item : filtered(lastEntries)) {
                    long age = now - item.modified;
                    boolean match;
                    if (which == 0) match = age >= 0 && age <= day;
                    else if (which == 1) match = age >= 0 && age <= 7L * day;
                    else if (which == 2) match = age >= 0 && age <= 31L * day;
                    else match = age > 365L * day;
                    if (match) selectedPaths.add(item.path);
                }
                refreshListAdapters();
                Toast.makeText(this, selectedCountText(selectedPaths.size()), Toast.LENGTH_SHORT).show();
            }));
        }
        showActionList("Select by date", actions);
    }

    private void refreshListAdapters() {
        updateFilterStatus();
        if (bookshelfMode && !browseHome && list != null) renderInto(list, lastEntries, true);
        else if (primaryAdapter != null) primaryAdapter.refreshVisibleRows();
        if (secondaryAdapter != null) secondaryAdapter.refreshVisibleRows();
    }

    private String selectedCountText(int count) {
        if (japaneseUi()) return count + "件選択しました";
        return count + " selected";
    }

    private String copiedPathsText(int count) {
        if (japaneseUi()) return count + "件のパスをコピーしました";
        return "Copied " + count + " path(s)";
    }

    private String copiedNamesText(int count) {
        if (japaneseUi()) return count + "件の名前をコピーしました";
        return "Copied " + count + " name(s)";
    }

    private List<FileItem> selectedItems() {
        List<FileItem> items = new ArrayList<>();
        for (FileItem item : lastEntries) {
            if (selectedPaths.contains(item.path)) items.add(item);
        }
        return items;
    }

    private boolean isVirtualView(String path) {
        return path != null && (path.startsWith("media://") || path.startsWith("sftp://") || "filehub://start".equals(path));
    }

    private String mediaTitle(String kind) {
        if ("images".equals(kind)) return "Images";
        if ("videos".equals(kind)) return "Videos";
        if ("audio".equals(kind)) return "Audio";
        return "Media";
    }

    private void resetFileSelection() {
        enteringSelection = false;
        selectedPaths.clear();
    }

    private void clearSelection() {
        resetFileSelection();
        refreshListAdapters();
        Toast.makeText(this, t("Selection cleared"), Toast.LENGTH_SHORT).show();
    }

    private void showSelectedInfo() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        long files = 0;
        long folders = 0;
        long bytes = 0;
        for (FileItem item : items) {
            if (item.directory) folders++;
            else {
                files++;
                bytes += item.size;
            }
        }
        String message = "Selected: " + items.size() + "\nFiles: " + files + "\nFolders: " + folders + "\nListed file size: " + formatBytes(bytes);
        showInfoSheet("Selected info", message, () -> copySelectedPaths());
    }

    private void copySelectedPaths() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (FileItem item : items) builder.append(item.path).append('\n');
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("FILNIO paths", builder.toString()));
        Toast.makeText(this, copiedPathsText(items.size()), Toast.LENGTH_SHORT).show();
    }

    private void copySelectedNames() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder builder = new StringBuilder();
        for (FileItem item : items) builder.append(item.name).append('\n');
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("FILNIO names", builder.toString()));
        Toast.makeText(this, copiedNamesText(items.size()), Toast.LENGTH_SHORT).show();
    }

    private void exportSelectedList() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        worker.execute(() -> {
            File target = new File(getCacheDir(), "filehub-selected-list.csv");
            String error = null;
            try (FileOutputStream out = new FileOutputStream(target, false)) {
                out.write("name,path,type,size,modified\n".getBytes(StandardCharsets.UTF_8));
                for (FileItem item : items) {
                    String line = csv(item.name) + "," + csv(item.path) + "," + csv(item.directory ? "folder" : "file") + "," +
                        item.size + "," + csv(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(item.modified)) + "\n";
                    out.write(line.getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Exported selected list: " + items.size() + " item(s)");
                    shareLocalFile("filehub-selected-list.csv", target);
                }
            });
        });
    }

    private void shareSelectedText() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder builder = new StringBuilder();
        builder.append("FILNIO selected items\n");
        builder.append("Count: ").append(items.size()).append("\n\n");
        for (FileItem item : items) {
            builder.append(item.directory ? "[Folder] " : "[File] ");
            builder.append(item.name).append('\n');
            builder.append(item.path).append('\n');
            if (!item.directory) builder.append(formatBytes(item.size)).append('\n');
            builder.append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(item.modified)).append("\n\n");
        }
        shareText("FILNIO selected items", builder.toString());
    }

    private void shareText(String title, String text) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_SUBJECT, title);
            intent.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(intent, title));
        } catch (Exception ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void exportSelectedChecksums() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, t("Calculating checksums..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            File target = new File(getCacheDir(), "filehub-checksums.csv");
            String error = null;
            int hashed = 0;
            try (FileOutputStream out = new FileOutputStream(target, false)) {
                out.write("name,path,size,sha256,status\n".getBytes(StandardCharsets.UTF_8));
                for (FileItem item : items) {
                    String hash = "";
                    String status = "ok";
                    File temp = null;
                    try {
                        if (item.directory) {
                            status = "folder skipped";
                        } else {
                            File source = new File(item.path);
                            if (remote) {
                                temp = File.createTempFile("filehub-checksum-", ".tmp", getCacheDir());
                                remoteDownload(item.path, temp.getAbsolutePath(), transferProgress("Checksum " + item.name), item.size);
                                source = temp;
                            }
                            hash = sha256(source);
                            hashed++;
                        }
                    } catch (Exception ex) {
                        status = "error: " + ex.getMessage();
                    } finally {
                        if (temp != null && temp.exists()) temp.delete();
                    }
                    String line = csv(item.name) + "," + csv(item.path) + "," + item.size + "," + csv(hash) + "," + csv(status) + "\n";
                    out.write(line.getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            int finalHashed = hashed;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Exported checksums: " + finalHashed + " file(s)");
                    shareLocalFile("filehub-checksums.csv", target);
                }
            });
        });
    }

    private void exportSelectedPlaylist() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select media files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        worker.execute(() -> {
            File target = new File(getCacheDir(), "filehub-playlist.m3u");
            String error = null;
            int count = 0;
            try (FileOutputStream out = new FileOutputStream(target, false)) {
                out.write("#EXTM3U\n".getBytes(StandardCharsets.UTF_8));
                for (FileItem item : items) {
                    if (item.directory || (!isAudio(item.name) && !isVideo(item.name))) continue;
                    String entryPath = remote ? "sftp://" + remoteLabel + item.path : item.path;
                    out.write(("#EXTINF:-1," + item.name.replace("\n", " ") + "\n").getBytes(StandardCharsets.UTF_8));
                    out.write((entryPath + "\n").getBytes(StandardCharsets.UTF_8));
                    count++;
                }
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            int finalCount = count;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else if (finalCount == 0) {
                    Toast.makeText(this, t("No audio or video selected"), Toast.LENGTH_SHORT).show();
                } else {
                    addTransferLog("Exported playlist: " + finalCount + " item(s)");
                    shareLocalFile("filehub-playlist.m3u", target);
                }
            });
        });
    }

    private String csv(String value) {
        String safeValue = value == null ? "" : value;
        return "\"" + safeValue.replace("\"", "\"\"") + "\"";
    }

    private void showBatchRenameActions() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Add prefix", items.size() + " item(s)", "operate", () -> showBatchRenameInput(0)));
        actions.add(new MoreAction("Add suffix", items.size() + " item(s)", "operate", () -> showBatchRenameInput(1)));
        actions.add(new MoreAction("Number sequence", items.size() + " item(s)", "operate", () -> showBatchRenameInput(2)));
        actions.add(new MoreAction("Find and replace", items.size() + " item(s)", "operate search", () -> showBatchRenameInput(3)));
        showActionList("Batch rename", actions);
    }

    private void showBatchRenameInput(int mode) {
        String titleText = mode == 0 ? "Add prefix" : mode == 1 ? "Add suffix" : mode == 2 ? "Number sequence" : "Find and replace";
        String hintText = mode == 0 ? "Prefix" : mode == 1 ? "Suffix" : mode == 2 ? "Base name" : "old=>new";
        showInputSheet(titleText, mode == 2 ? "File" : "", hintText, "Rename", value -> batchRename(mode, value));
    }

    private void batchRename(int mode, String token) {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (token == null) token = "";
        String finalToken = token;
        worker.execute(() -> {
            String error = null;
            int renamed = 0;
            for (int i = 0; i < items.size(); i++) {
                FileItem item = items.get(i);
                try {
                    String nextName = renamedName(item.name, finalToken, mode, i + 1);
                    if (nextName.trim().isEmpty() || nextName.equals(item.name)) continue;
                    if (remote) {
                        remoteRename(item.path, uniqueRemotePath(remoteChild(parentOf(item), nextName)));
                    } else {
                        File from = new File(item.path);
                        File parent = from.getParentFile();
                        File to = uniqueTarget(new File(parent == null ? new File(currentPath) : parent, nextName));
                        if (!from.renameTo(to)) throw new Exception("Cannot rename " + item.name);
                    }
                    renamed++;
                } catch (Exception ex) {
                    error = ex.getMessage();
                    break;
                }
            }
            String finalError = error;
            int finalRenamed = renamed;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    addTransferLog("Batch rename failed: " + finalError);
                } else {
                    Toast.makeText(this, t("Renamed") + ": " + finalRenamed, Toast.LENGTH_SHORT).show();
                    addTransferLog("Batch rename completed: " + finalRenamed + " item(s)");
                }
                resetFileSelection();
                refreshCurrentLocation();
            });
        });
    }

    private String renamedName(String original, String token, int mode, int index) {
        if (mode == 0) return token + original;
        int dot = original.lastIndexOf('.');
        String base = dot > 0 ? original.substring(0, dot) : original;
        String ext = dot > 0 ? original.substring(dot) : "";
        if (mode == 1) return base + token + ext;
        if (mode == 3) {
            String[] parts = token == null ? new String[0] : token.split("=>", 2);
            if (parts.length < 2 || parts[0].isEmpty()) return original;
            return original.replace(parts[0], parts[1]);
        }
        String prefix = token == null || token.trim().isEmpty() ? "File" : token.trim();
        return prefix + "_" + String.format(Locale.US, "%03d", index) + ext;
    }

    private void copySelection(boolean move) {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        boolean documentSource = false;
        for (FileItem item : items) {
            if (isDocumentItem(item)) {
                documentSource = true;
                break;
            }
        }
        if (documentSource && move) {
            Toast.makeText(this, japaneseUi() ? "この保存場所からはコピーを選択してください" : "Choose Copy for this document provider", Toast.LENGTH_LONG).show();
            return;
        }
        clipboardItems.clear();
        clipboardItems.addAll(items);
        trayError = "";
        trayThumbnail = thumbnailCacheGet(thumbnailKey(items.get(0)));
        traySource = currentDocumentFolder() ? documentFolderLabel(Uri.parse(currentPath), t("Google Drive")) :
            (remote ? remoteLabel + " " : "") + currentPath;
        trayConnection = remote ? trayConnectionId() : "";
        clipboardMove = move;
        clipboardRemote = remote;
        resetFileSelection();
        saveFileClipboard();
        refreshListAdapters();

    }

    private void showClipboardReadyActions(int count, boolean move) {
        List<MoreAction> actions = new ArrayList<>();
        if (!isVirtualView(currentPath)) {
            actions.add(new MoreAction("Paste here", pasteHereSubtitle(count, move), "operate copy", () -> pasteClipboard()));
        }
        actions.add(new MoreAction("Choose destination", move ? "Open a location, then paste" : "Open a location, then paste", "places", () -> showPlacesActions()));
        actions.add(new MoreAction("Clear clipboard", "Cancel copy or move", "operate", () -> clearFileClipboard()));
        showActionList(move ? "Move ready" : "Copy ready", actions);
    }

    private String pasteHereSubtitle(int count, boolean move) {
        if (japaneseUi()) return (move ? "移動 " : "コピー ") + count + "件をこの場所へ";
        return (move ? "Move " : "Copy ") + count + " item(s) to this folder";
    }

    private void clearFileClipboard() {
        clipboardItems.clear();
        resetFileSelection();
        saveFileClipboard();
        updateBottomStatus(dataRows(filtered(lastEntries)).size(), dataRows(visibleEntries(lastEntries)).size());
        Toast.makeText(this, t("Clipboard cleared"), Toast.LENGTH_SHORT).show();
    }

    private void moveSelectionToNewFolder() {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to organize files"), Toast.LENGTH_LONG).show();
            return;
        }
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (!remote && !currentDocumentFolder() && !ensureLegacyWriteAccess(currentPath)) return;
        showInputSheet("Move to new folder", "New Folder", "Folder name", "Move", value -> {
            String name = value.trim();
            if (name.isEmpty()) return;
            worker.execute(() -> {
                String error = null;
                int moved = 0;
                try {
                    if (remote) {
                        String targetFolder = uniqueRemotePath(remoteChild(currentPath, name));
                        remoteMkdir(targetFolder);
                        for (FileItem item : items) {
                            remoteRename(item.path, uniqueRemotePath(remoteChild(targetFolder, item.name)));
                            moved++;
                        }
                    } else if (currentDocumentFolder()) {
                        Uri parentUri = Uri.parse(currentPath);
                        Uri targetFolder = DocumentsContract.createDocument(getContentResolver(), parentUri, DocumentsContract.Document.MIME_TYPE_DIR, name);
                        if (targetFolder == null) throw new Exception("Cannot create " + name);
                        for (FileItem item : items) {
                            Uri movedUri = DocumentsContract.moveDocument(getContentResolver(), Uri.parse(item.path), parentUri, targetFolder);
                            if (movedUri == null) throw new Exception("Cannot move " + item.name);
                            moved++;
                        }
                    } else {
                        File targetFolder = uniqueTarget(new File(currentPath, name));
                        if (!targetFolder.mkdirs()) throw new Exception("Cannot create " + targetFolder.getName());
                        for (FileItem item : items) {
                            File source = new File(item.path);
                            File target = uniqueTarget(new File(targetFolder, source.getName()));
                            if (!source.renameTo(target)) {
                                copyRecursive(source, target);
                                deleteRecursive(source);
                            }
                            moved++;
                        }
                    }
                } catch (Exception ex) {
                    error = ex.getMessage();
                }
                String finalError = error;
                int finalMoved = moved;
                main.post(() -> {
                    if (finalError != null) {
                        addTransferLog("Move to folder failed: " + finalError);
                        Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    } else {
                        addTransferLog("Moved to new folder: " + finalMoved + " item(s)");
                        Toast.makeText(this, t("Moved") + ": " + finalMoved, Toast.LENGTH_SHORT).show();
                    }
                    resetFileSelection();
                    refreshCurrentLocation();
                });
            });
        });
    }

    private void pasteClipboard() {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to paste"), Toast.LENGTH_LONG).show();
            return;
        }
        if (clipboardItems.isEmpty()) {
            Toast.makeText(this, t("Clipboard is empty"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (clipboardRemote && !trayConnection.equals(trayConnectionId())) {
            Toast.makeText(this, japaneseUi() ? "コピー元の接続先を選び直してください" : "Reconnect to the source and select the files again", Toast.LENGTH_LONG).show();
            return;
        }
        final String destination = currentPath;
        final boolean toRemote = remote, fromRemote = clipboardRemote, move = clipboardMove;
        final boolean ja = japaneseUi();
        final boolean toDocument = currentDocumentFolder();
        final long generation = remoteConnectionGeneration;
        final List<FileItem> batch = new ArrayList<>(clipboardItems);

        if (!toRemote && !toDocument && !ensureLegacyWriteAccess(destination)) return;
        if (move && !fromRemote && Build.VERSION.SDK_INT < 30) {
            for (FileItem item : batch) {
                if (!isDocumentItem(item) && !ensureLegacyWriteAccess(item.path)) return;
            }
        }
        android.app.ProgressDialog progress = new android.app.ProgressDialog(this);
        progress.setCancelable(false);
        progress.setTitle(t(move ? "Move" : "Copy"));
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(batch.size());
        progress.show();
        worker.execute(() -> {
            int copied = 0;
            String error = null;
            for (FileItem item : batch) {
                try {
                    if ((fromRemote || toRemote) && generation != remoteConnectionGeneration) throw new IOException(t("Disconnected"));
                    if (item.name.isEmpty() || item.name.contains("/") || item.name.contains("\\") || ".".equals(item.name) || "..".equals(item.name)) {
                        throw new IOException("Invalid filename");
                    }
                    if (toDocument) {
                        copyFileItemToDocumentFolder(Uri.parse(destination), item, item.name, fromRemote);
                        if (move && fromRemote) deleteRemoteRecursive(item);
                        else if (move && isDocumentItem(item)) DocumentsContract.deleteDocument(getContentResolver(), Uri.parse(item.path));
                        else if (move) deleteRecursive(new File(item.path));
                    } else if (toRemote && fromRemote) {
                        String target = uniqueRemotePath(remoteChild(destination, item.name));
                        copyRemoteRecursive(item, target);
                        if (move) deleteRemoteRecursive(item);
                    } else if (toRemote && isDocumentItem(item)) {
                        File temp = contentTempFile(item);
                        try {
                            remoteUpload(temp.getAbsolutePath(), uniqueRemotePath(remoteChild(destination, item.name)), transferProgress("Upload " + item.name), temp.length());
                        } finally {
                            if (temp.exists()) temp.delete();
                        }
                    } else if (toRemote && !fromRemote) {
                        File source = new File(item.path);
                        uploadRecursive(source, uniqueRemotePath(remoteChild(destination, source.getName())));
                        if (move) deleteRecursive(source);
                    } else if (!toRemote && fromRemote) {
                        File target = uniqueTarget(new File(destination, item.name));
                        downloadRecursive(item, target);
                        if (move) deleteRemoteRecursive(item);
                    } else if (!toRemote && isDocumentItem(item)) {
                        File target = uniqueTarget(new File(destination, item.name));
                        copyContentToFile(item, target);
                    } else {
                        File source = new File(item.path);
                        File target = uniqueTarget(new File(destination, source.getName()));
                        if (move) {
                            if (!source.renameTo(target)) {
                                copyRecursive(source, target);
                                deleteRecursive(source);
                            }
                        } else {
                            copyRecursive(source, target);
                        }
                    }
                    copied++;
                    int done = copied;
                    main.post(() -> progress.setProgress(done));
                } catch (Exception ex) {
                    error = TransferFailure.classify(ex, toRemote && !fromRemote).message(ja);
                    break;
                }
            }
            String finalError = error;
            int finalCopied = copied;
            main.post(() -> {
                progress.dismiss();
                if (finalError != null) {
                    addTransferLog((move ? "Move" : "Copy") + " failed: " + finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog((move ? "Move" : "Copy") + " completed: " + finalCopied + " item(s)");
                    Toast.makeText(this, copyMoveDoneToast(move, finalCopied), Toast.LENGTH_SHORT).show();
                }
                trayError = finalError == null ? "" : finalError;
                clipboardItems.clear();
                clipboardItems.addAll(batch.subList(finalCopied, batch.size()));
                saveFileClipboard();
                resetFileSelection();
                refreshCurrentLocation();
            });
        });
    }

    private String trayConnectionId() {
        return java.util.UUID.nameUUIDFromBytes((activeRemoteProtocol + "|" + activeRemoteHostSpec + "|" +
            activeRemoteHost + "|" + activeRemotePort + "|" + activeRemoteUser).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    private void saveFileClipboard() {
        List<String> lines = new ArrayList<>();
        for (FileItem item : clipboardItems) {
            lines.add(encodeToken(item.name) + "|" + encodeToken(item.path) + "|" + (item.directory ? "dir" : "file") + "|" + item.size + "|" + item.modified);
        }
        prefs().edit()
            .putString("trayError", trayError)
            .putString("traySource", traySource)
            .putString("trayConnection", trayConnection)
            .putString(PREF_CLIPBOARD_ITEMS, joinStoredLines(lines))
            .putBoolean(PREF_CLIPBOARD_MOVE, clipboardMove)
            .putBoolean(PREF_CLIPBOARD_REMOTE, clipboardRemote)
            .apply();
    }

    private void loadFileClipboard() {
        clipboardItems.clear();
        trayError = prefs().getString("trayError", "");
        traySource = prefs().getString("traySource", "");
        trayConnection = prefs().getString("trayConnection", "");
        String raw = prefs().getString(PREF_CLIPBOARD_ITEMS, "");
        if (raw == null || raw.trim().isEmpty()) {
            clipboardMove = false;
            clipboardRemote = false;
            return;
        }
        for (String line : raw.split("\\n")) {
            String[] parts = line.split("\\|", 5);
            if (parts.length < 5) continue;
            try {
                clipboardItems.add(new FileItem(
                    decodeToken(parts[0]),
                    decodeToken(parts[1]),
                    "dir".equals(parts[2]),
                    Long.parseLong(parts[3]),
                    Long.parseLong(parts[4])
                ));
            } catch (Exception ignored) {
            }
        }
        clipboardMove = prefs().getBoolean(PREF_CLIPBOARD_MOVE, false);
        clipboardRemote = prefs().getBoolean(PREF_CLIPBOARD_REMOTE, false);
        if (clipboardItems.isEmpty()) {
            clipboardMove = false;
            clipboardRemote = false;
        }
    }

    private void duplicateSelection() {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to duplicate files"), Toast.LENGTH_LONG).show();
            return;
        }
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        worker.execute(() -> {
            int copied = 0;
            String error = null;
            for (FileItem item : items) {
                try {
                    if (remote) {
                        copyRemoteRecursive(item, uniqueRemotePath(remoteChild(parentOf(item), item.name)));
                    } else if (currentDocumentFolder()) {
                        copyFileItemToCurrentDocumentFolder(item, duplicateDocumentName(item.name));
                    } else {
                        File source = new File(item.path);
                        File parent = source.getParentFile();
                        copyRecursive(source, uniqueTarget(new File(parent == null ? new File(currentPath) : parent, source.getName())));
                    }
                    copied++;
                } catch (Exception ex) {
                    error = ex.getMessage();
                    break;
                }
            }
            String finalError = error;
            int finalCopied = copied;
            main.post(() -> {
                if (finalError != null) {
                    addTransferLog("Duplicate failed: " + finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Duplicate completed: " + finalCopied + " item(s)");
                    Toast.makeText(this, t("Duplicated") + ": " + finalCopied, Toast.LENGTH_SHORT).show();
                }
                resetFileSelection();
                refreshCurrentLocation();
            });
        });
    }

    private boolean isDocumentItem(FileItem item) {
        return item != null && item.path != null && item.path.startsWith("content://");
    }

    private boolean currentDocumentFolder() {
        return !remote && currentPath != null && currentPath.startsWith("content://");
    }

    private Uri createDocumentInCurrentFolder(String name, String mimeType) throws Exception {
        if (!currentDocumentFolder()) throw new Exception("Open a Drive folder first");
        return createDocumentInFolder(Uri.parse(currentPath), name, mimeType);
    }

    private Uri createDocumentInFolder(Uri folder, String name, String mimeType) throws Exception {
        Uri created = DocumentsContract.createDocument(
            getContentResolver(),
            folder,
            mimeType == null || mimeType.trim().isEmpty() ? "application/octet-stream" : mimeType,
            name == null || name.trim().isEmpty() ? "Untitled" : name.trim()
        );
        if (created == null) throw new Exception("Cannot create " + name);
        return created;
    }

    private void copyFileItemToCurrentDocumentFolder(FileItem item, String targetName) throws Exception {
        copyFileItemToDocumentFolder(Uri.parse(currentPath), item, targetName, remote);
    }

    private void copyFileItemToDocumentFolder(Uri folder, FileItem item, String targetName, boolean sourceRemote) throws Exception {
        if (item == null) throw new Exception("No file selected");
        if (item.directory) throw new Exception("Folder copy to Drive is not supported yet");
        Uri targetUri = createDocumentInFolder(folder,
            targetName == null || targetName.trim().isEmpty() ? item.name : targetName,
            mimeFor(item.name)
        );
        try (OutputStream out = getContentResolver().openOutputStream(targetUri, "w")) {
            if (out == null) throw new Exception("Cannot write " + item.name);
            if (sourceRemote || safe(item.path).startsWith("sftp:")) {
                File temp = File.createTempFile("filehub-drive-", ".tmp", getCacheDir());
                try {
                    downloadRecursive(item, temp);
                    try (InputStream in = new FileInputStream(temp)) {
                        copyStream(in, out);
                    }
                } finally {
                    if (temp.exists()) temp.delete();
                }
            } else if (isDocumentItem(item)) {
                try (InputStream in = getContentResolver().openInputStream(Uri.parse(item.path))) {
                    if (in == null) throw new Exception("Cannot read " + item.name);
                    copyStream(in, out);
                }
            } else {
                try (InputStream in = new FileInputStream(new File(item.path))) {
                    copyStream(in, out);
                }
            }
        }
    }

    private void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[128 * 1024];
        int read;
        while ((read = in.read(buffer)) >= 0) {
            if (read > 0) out.write(buffer, 0, read);
        }
    }

    private String duplicateDocumentName(String name) {
        if (name == null || name.trim().isEmpty()) return "Copy";
        int dot = name.lastIndexOf('.');
        if (dot > 0) return name.substring(0, dot) + " copy" + name.substring(dot);
        return name + " copy";
    }

    private File contentTempFile(FileItem item) throws Exception {
        File target = new File(getCacheDir(), "filehub-content-" + System.nanoTime() + "-" + safeFileName(item.name));
        try {
            copyContentToFile(item, target);
            return target;
        } catch (Exception error) {
            target.delete();
            throw error;
        }
    }

    private void copyContentToFile(FileItem item, File target) throws Exception {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("Cannot create " + parent.getAbsolutePath());
        try (InputStream in = getContentResolver().openInputStream(Uri.parse(item.path));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(target, false))) {
            if (in == null) throw new Exception("Cannot open " + item.name);
            byte[] buffer = new byte[128 * 1024];
            long done = 0;
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read == 0) continue;
                out.write(buffer, 0, read);
                done += read;
                if (done % (1024 * 1024) < read) {
                    long progressDone = done;
                    main.post(() -> {
                        if (bottomStatus != null) bottomStatus.setText(t("Copy") + ": " + item.name + "  " + formatBytesOrZero(progressDone));
                    });
                }
            }
        }
    }

    private void deleteSelection() {
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        showDangerConfirmSheet("Delete selected", deleteMessage(items), "Delete", () -> worker.execute(() -> {
                String error = null;
                int deleted = 0;
                for (FileItem item : items) {
                    try {
                        if (remote) deleteRemoteRecursive(item);
                        else if (isDocumentItem(item)) DocumentsContract.deleteDocument(getContentResolver(), Uri.parse(item.path));
                        else deleteRecursive(new File(item.path));
                        deleted++;
                    } catch (Exception ex) {
                        error = ex.getMessage();
                        break;
                    }
                }
                String finalError = error;
                int finalDeleted = deleted;
                main.post(() -> {
                    if (finalError != null) {
                        addTransferLog("Delete failed after " + finalDeleted + " item(s): " + finalError);
                        Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    } else {
                        addTransferLog("Deleted " + finalDeleted + " item(s)");
                        Toast.makeText(this, t("Deleted") + ": " + finalDeleted, Toast.LENGTH_SHORT).show();
                    }
                    resetFileSelection();
                    refreshCurrentLocation();
                });
            }));
    }

    private String deleteMessage(List<FileItem> items) {
        StringBuilder message = new StringBuilder();
        if (japaneseUi()) {
            message.append(items.size()).append("件を削除します。\n");
            message.append(remote ? remoteProtocolLabel() + "上の項目は元に戻せない場合があります。" : "ローカル項目は完全削除されます。");
            message.append("\n\n");
        } else {
            message.append("Delete ").append(items.size()).append(" item(s).\n");
            message.append(remote ? "Remote " + remoteProtocolLabel() + " items may not be recoverable." : "Local items will be permanently removed.");
            message.append("\n\n");
        }
        int limit = Math.min(items.size(), 5);
        for (int i = 0; i < limit; i++) {
            message.append("• ").append(items.get(i).name).append('\n');
        }
        if (items.size() > limit) message.append("… +").append(items.size() - limit).append('\n');
        return message.toString();
    }

    private void moveSelectionToTrash() {
        if (remote || isVirtualView(currentPath) || currentDocumentFolder()) {
            Toast.makeText(this, t("Trash is available for local files"), Toast.LENGTH_LONG).show();
            return;
        }
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        worker.execute(() -> {
            String error = null;
            int moved = 0;
            try {
                File trash = trashDir();
                if (!trash.exists() && !trash.mkdirs()) throw new Exception("Cannot create Trash");
                for (FileItem item : items) {
                    File source = new File(item.path);
                    File target = uniqueTarget(new File(trash, System.currentTimeMillis() + "_" + source.getName()));
                    if (!source.renameTo(target)) {
                        copyRecursive(source, target);
                        deleteRecursive(source);
                    }
                    writeTrashMeta(target, item.path);
                    moved++;
                }
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            int finalMoved = moved;
            main.post(() -> {
                if (finalError != null) {
                    addTransferLog("Trash failed: " + finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Moved to Trash: " + finalMoved + " item(s)");
                    Toast.makeText(this, t("Moved to Trash") + ": " + finalMoved, Toast.LENGTH_SHORT).show();
                }
                resetFileSelection();
                refreshCurrentLocation();
            });
        });
    }

    private void showTrashActions() {
        File trash = trashDir();
        File[] files = trash.listFiles((dir, name) -> !name.endsWith(".meta"));
        if (files == null || files.length == 0) {
            Toast.makeText(this, t("Trash is empty"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<File> items = new ArrayList<>();
        Collections.addAll(items, files);
        Collections.sort(items, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Empty trash", items.size() + " item(s)", "operate delete", () ->
            showDangerConfirmSheet("Empty trash", "Delete all items in Trash.", "Delete", this::emptyTrash)));
        for (File file : items) {
            actions.add(new MoreAction(stripTrashPrefix(file.getName()), formatBytes(file.length()), "operate", () -> showTrashItemActions(file)));
        }
        showActionList("Trash", actions);
    }

    private void showTrashItemActions(File file) {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Open", formatBytes(file.length()), "view", () -> openLocalFile(new FileItem(file.getName(), file.getAbsolutePath(), file.isDirectory(), file.length(), file.lastModified()))));
        actions.add(new MoreAction("Restore", readTrashOriginalPathQuiet(file), "operate", () -> restoreTrashItem(file)));
        actions.add(new MoreAction("Delete permanently", "Cannot be undone", "operate delete", () ->
            showDangerConfirmSheet("Delete", stripTrashPrefix(file.getName()), "Delete", () -> deleteTrashItem(file))));
        if (!file.isDirectory()) actions.add(new MoreAction("Share", formatBytes(file.length()), "share", () -> shareLocalFile(file.getName(), file)));
        showActionList(stripTrashPrefix(file.getName()), actions);
    }

    private String readTrashOriginalPathQuiet(File file) {
        try {
            return readTrashOriginalPath(file);
        } catch (Exception ignored) {
            return "";
        }
    }

    private void restoreTrashItem(File file) {
        worker.execute(() -> {
            String error = null;
            File restored = null;
            try {
                String original = readTrashOriginalPath(file);
                File target = original.isEmpty() ? new File(Environment.getExternalStorageDirectory(), stripTrashPrefix(file.getName())) : new File(original);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("Cannot create restore folder");
                target = uniqueTarget(target);
                if (!file.renameTo(target)) {
                    copyRecursive(file, target);
                    deleteRecursive(file);
                }
                deleteTrashMeta(file);
                restored = target;
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            File finalRestored = restored;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Restored: " + finalRestored.getAbsolutePath());
                    Toast.makeText(this, t("Restored"), Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void deleteTrashItem(File file) {
        worker.execute(() -> {
            String error = null;
            try {
                deleteRecursive(file);
                deleteTrashMeta(file);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                else Toast.makeText(this, t("Deleted permanently"), Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void emptyTrash() {
        worker.execute(() -> {
            String error = null;
            try {
                File[] files = trashDir().listFiles();
                if (files != null) for (File file : files) deleteRecursive(file);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                else Toast.makeText(this, t("Trash emptied"), Toast.LENGTH_SHORT).show();
            });
        });
    }

    private File trashDir() {
        return new File(getFilesDir(), "filehub-trash");
    }

    private void writeTrashMeta(File trashed, String originalPath) throws Exception {
        try (FileOutputStream out = new FileOutputStream(trashMetaFile(trashed), false)) {
            out.write(originalPath.getBytes(StandardCharsets.UTF_8));
        }
    }

    private String readTrashOriginalPath(File trashed) throws Exception {
        File meta = trashMetaFile(trashed);
        if (!meta.exists()) return "";
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(meta), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) builder.append(line);
        }
        return builder.toString();
    }

    private File trashMetaFile(File trashed) {
        return new File(trashed.getParentFile(), trashed.getName() + ".meta");
    }

    private void deleteTrashMeta(File trashed) {
        File meta = trashMetaFile(trashed);
        if (meta.exists()) meta.delete();
    }

    private String stripTrashPrefix(String name) {
        int index = name.indexOf('_');
        return index > 0 && index < name.length() - 1 ? name.substring(index + 1) : name;
    }

    private void zipSelection() {
        if (remote || isVirtualView(currentPath) || currentDocumentFolder()) {
            Toast.makeText(this, t("Zip is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        showInputSheet("Create ZIP", "Archive.zip", "Archive.zip", "Create", value -> worker.execute(() -> {
                String error = null;
                try {
                    String name = value == null || value.trim().isEmpty() ? "Archive.zip" : value.trim();
                    if (!name.toLowerCase(Locale.US).endsWith(".zip")) name += ".zip";
                    File target = uniqueTarget(new File(currentPath, name));
                    try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(target))) {
                        for (FileItem item : items) addToZip(new File(item.path), item.name, zip);
                    }
                } catch (Exception ex) {
                    error = ex.getMessage();
                }
                String finalError = error;
                main.post(() -> {
                    if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    resetFileSelection();
                    refreshCurrentLocation();
                });
            }));
    }

    private void shareSelectionZip() {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to share selected files"), Toast.LENGTH_LONG).show();
            return;
        }
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, t("Preparing ZIP..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            File target = uniqueTarget(new File(getCacheDir(), "filehub-selection.zip"));
            File staging = new File(getCacheDir(), "share-zip-staging");
            String error = null;
            int zipped = 0;
            try {
                if (remote && !staging.exists() && !staging.mkdirs()) throw new Exception("Cannot create staging folder");
                Set<String> usedNames = new HashSet<>();
                try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(target))) {
                    for (FileItem item : items) {
                        String entryName = uniqueZipName(item.name, usedNames);
                        if (remote) {
                            File localCopy = uniqueTarget(new File(staging, item.name));
                            downloadRecursive(item, localCopy);
                            addToZip(localCopy, entryName, zip);
                        } else if (isDocumentItem(item)) {
                            File localCopy = contentTempFile(item);
                            addToZip(localCopy, entryName, zip);
                            if (localCopy.exists()) localCopy.delete();
                        } else {
                            addToZip(new File(item.path), entryName, zip);
                        }
                        zipped++;
                    }
                }
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            int finalZipped = zipped;
            main.post(() -> {
                if (finalError != null) {
                    addTransferLog("Share ZIP failed: " + finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Share ZIP ready: " + finalZipped + " item(s)");
                    shareLocalFile("filehub-selection.zip", target);
                }
            });
        });
    }

    private String uniqueZipName(String name, Set<String> usedNames) {
        String clean = name == null || name.trim().isEmpty() ? "item" : name.trim();
        String candidate = clean;
        int index = 2;
        while (usedNames.contains(candidate.toLowerCase(Locale.US))) {
            int dot = clean.lastIndexOf('.');
            candidate = dot > 0 ? clean.substring(0, dot) + " " + index + clean.substring(dot) : clean + " " + index;
            index++;
        }
        usedNames.add(candidate.toLowerCase(Locale.US));
        return candidate;
    }

    private void unzipSelection() {
        if (remote || isVirtualView(currentPath) || currentDocumentFolder()) {
            Toast.makeText(this, t("Unzip is available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        List<FileItem> items = selectedItems();
        if (items.isEmpty()) {
            Toast.makeText(this, t("Select ZIP files first"), Toast.LENGTH_SHORT).show();
            return;
        }
        worker.execute(() -> {
            String error = null;
            for (FileItem item : items) {
                try {
                    if (!item.name.toLowerCase(Locale.US).endsWith(".zip")) continue;
                    File output = uniqueTarget(new File(currentPath, item.name.substring(0, item.name.length() - 4)));
                    unzipFile(new File(item.path), output);
                } catch (Exception ex) {
                    error = ex.getMessage();
                    break;
                }
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                resetFileSelection();
                refreshCurrentLocation();
            });
        });
    }

    private void showBreadcrumbs() {
        List<MoreAction> actions = breadcrumbActionsForCurrentPath();
        if (actions.isEmpty()) {
            Toast.makeText(this, title.getText().toString(), Toast.LENGTH_SHORT).show();
            return;
        }
        showActionList("Path breadcrumbs", actions);
    }

    private List<MoreAction> breadcrumbActionsForCurrentPath() {
        List<MoreAction> actions = new ArrayList<>();
        if (isVirtualView(currentPath)) {
            if (title != null) actions.add(new MoreAction(title.getText().toString(), t("Current folder"), "places", () -> showLocationActions()));
            return actions;
        }
        actions.add(new MoreAction("Home", t("Main file manager screen"), "places", () -> goHome()));
        if (currentPath != null && currentPath.startsWith("content://")) {
            addDocumentBreadcrumbActions(actions, Uri.parse(currentPath));
        } else if (remote) {
            String build = "";
            String rootLabel = remoteLabel == null || remoteLabel.trim().isEmpty() ? t("Remote servers") : remoteLabel;
            actions.add(new MoreAction(rootLabel, "/", "places remote", () -> openPath("/", rootLabel)));
            for (String part : currentPath.split("/")) {
                if (part.isEmpty()) continue;
                build = build.isEmpty() || "/".equals(build) ? "/" + part : build + "/" + part;
                String path = build;
                actions.add(new MoreAction(part, path, "places folder", () -> openPath(path, part)));
            }
        } else {
            String externalRoot = Environment.getExternalStorageDirectory().getAbsolutePath();
            String localPath = currentPath == null ? "" : currentPath;
            if (!externalRoot.isEmpty() && (localPath.equals(externalRoot) || localPath.startsWith(externalRoot + File.separator))) {
                actions.add(new MoreAction("Internal storage", displayPath(externalRoot), "places folder", () -> openPath(externalRoot, t("Internal storage"))));
                String relative = localPath.equals(externalRoot) ? "" : localPath.substring(externalRoot.length() + 1);
                String build = externalRoot;
                for (String part : relative.split("[/\\\\]+")) {
                    if (part.isEmpty()) continue;
                    build = build + File.separator + part;
                    String path = build;
                    actions.add(new MoreAction(part, displayPath(path), "places folder", () -> openPath(path, part)));
                }
            } else {
                File file = new File(currentPath);
                List<File> chain = new ArrayList<>();
                while (file != null) {
                    chain.add(0, file);
                    file = file.getParentFile();
                }
                for (File level : chain) {
                    String label = level.getName().isEmpty() ? level.getAbsolutePath() : level.getName();
                    String path = level.getAbsolutePath();
                    actions.add(new MoreAction(label, displayPath(path), "places folder", () -> openPath(path, label)));
                }
            }
        }
        return actions;
    }

    private Uri documentParentUri(Uri uri) {
        try {
            if (uri == null) return null;
            String docId = DocumentsContract.getDocumentId(uri);
            String treeId = DocumentsContract.getTreeDocumentId(uri);
            if (docId == null || docId.isEmpty() || docId.equals(treeId)) return null;
            int slash = docId.lastIndexOf('/');
            String parentId = slash <= 0 ? treeId : docId.substring(0, slash);
            if (parentId == null || parentId.isEmpty() || parentId.equals(docId)) return null;
            return DocumentsContract.buildDocumentUriUsingTree(uri, parentId);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void addDocumentBreadcrumbActions(List<MoreAction> actions, Uri currentUri) {
        actions.add(new MoreAction("Google Drive folders", t("Open saved Drive folders"), "places cloud", () -> openCloudFolder()));
        if (currentUri.equals(documentPermissionFolder) && lastEntries.stream().anyMatch(item -> "action://drive-permission".equals(item.path))) {
            String label = documentPermissionLabel.isEmpty() ? t("Google Drive") : documentPermissionLabel;
            actions.add(new MoreAction(label, "", "places cloud", () -> renewDocumentPermission(currentUri, label)));
            return;
        }
        try {
            String treeId = DocumentsContract.getTreeDocumentId(currentUri);
            String docId = DocumentsContract.getDocumentId(currentUri);
            if (treeId == null || docId == null || treeId.isEmpty() || docId.isEmpty()) return;
            String build = treeId;
            Uri rootUri = DocumentsContract.buildDocumentUriUsingTree(currentUri, build);
            actions.add(new MoreAction(documentFolderLabel(rootUri, t("Google Drive")), t("Cloud folder"), "places cloud", () -> openDocumentFolder(rootUri, documentFolderLabel(rootUri, t("Google Drive")))));
            if (docId.equals(treeId)) return;
            String remainder = docId.startsWith(treeId + "/") ? docId.substring(treeId.length() + 1) : docId;
            for (String part : remainder.split("/")) {
                if (part.isEmpty()) continue;
                build = build + "/" + part;
                Uri levelUri = DocumentsContract.buildDocumentUriUsingTree(currentUri, build);
                String label = documentFolderLabel(levelUri, part);
                actions.add(new MoreAction(label, t("Cloud folder"), "places cloud", () -> openDocumentFolder(levelUri, label)));
            }
        } catch (Exception ignored) {
        }
    }

    private void showStorageStats() {
        if (remote || isVirtualView(currentPath)) {
            Toast.makeText(this, t("Stats are available in local folders"), Toast.LENGTH_LONG).show();
            return;
        }
        worker.execute(() -> {
            long[] stats = folderStats(new File(currentPath));
            File rootFile = new File(currentPath);
            long free = rootFile.getFreeSpace();
            long total = rootFile.getTotalSpace();
            String message = "Files: " + stats[0] + "\nFolders: " + stats[1] + "\nSelected size: " + formatBytes(stats[2]) +
                "\nFree: " + formatBytes(free) + "\nTotal: " + formatBytes(total);
            main.post(() -> showInfoSheet("Storage", message, () -> {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("FILNIO storage", message));
                Toast.makeText(this, t("Copied"), Toast.LENGTH_SHORT).show();
            }));
        });
    }

    private File uniqueTarget(File target) {
        if (!target.exists()) return target;
        String name = target.getName();
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        File parent = target.getParentFile();
        int count = 2;
        File next;
        do {
            next = new File(parent, base + " (" + count + ")" + ext);
            count++;
        } while (next.exists());
        return next;
    }

    private void uploadRecursive(File source, String remotePath) throws Exception {
        if (source.isDirectory()) {
            try {
                remoteMkdir(remotePath);
            } catch (Exception ignored) {
            }
            File[] children = source.listFiles();
            if (children == null) return;
            for (File child : children) uploadRecursive(child, remoteChild(remotePath, child.getName()));
        } else {
            remoteUpload(source.getAbsolutePath(), remotePath, transferProgress("Upload " + source.getName()), source.length());
        }
    }

    private void downloadRecursive(FileItem item, File target) throws Exception {
        if (item.directory) {
            if (!target.exists() && !target.mkdirs()) throw new Exception("Cannot create " + target.getName());
            for (FileItem child : remoteList(item.path)) {
                downloadRecursive(child, new File(target, safeDownloadName(child.name)));
            }
        } else {
            remoteDownload(item.path, target.getAbsolutePath(), transferProgress("Download " + item.name), item.size);
        }
    }

    private String safeDownloadName(String name) {
        String clean = safe(name).replace('/', '_').replace('\\', '_').trim();
        if (clean.isEmpty() || ".".equals(clean) || "..".equals(clean)) return "download";
        return clean;
    }

    private void downloadRemoteQuick(FileItem item) {
        if (item == null) return;
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (!ensureLegacyWriteAccess(downloads.getAbsolutePath())) return;
        if (!downloads.exists() && !downloads.mkdirs()) {
            Toast.makeText(this, t("Cannot open Downloads"), Toast.LENGTH_LONG).show();
            return;
        }
        File target = uniqueTarget(new File(downloads, safeDownloadName(item.name)));
        Toast.makeText(this, t("Download started") + ": " + item.name, Toast.LENGTH_SHORT).show();
        addTransferLog("Download started: " + item.name);
        worker.execute(() -> {
            String error = null;
            try {
                downloadRecursive(item, target);
            } catch (Exception ex) {
                error = ex.getMessage() == null || ex.getMessage().trim().isEmpty() ? ex.toString() : ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError == null) {
                    addTransferLog("Downloaded: " + target.getAbsolutePath());
                    addLocalRecent("Download", target.isDirectory(), target.getName(), target.getAbsolutePath());
                    if (bottomStatus != null) bottomStatus.setText(t("Downloaded") + ": " + target.getName());
                    Toast.makeText(this, t("Downloaded") + ": " + target.getName(), Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Download failed: " + finalError);
                    if (bottomStatus != null) bottomStatus.setText(t("Download failed") + ": " + finalError);
                    Toast.makeText(this, t("Download failed") + ": " + finalError, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void showRemoteSaveAsDialog(FileItem item) {
        if (item == null || item.directory) return;
        pendingRemoteSaveAsItem = item;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mimeFor(item.name));
        intent.putExtra(Intent.EXTRA_TITLE, safeDownloadName(item.name));
        try {
            startActivityForResult(intent, REQ_SAVE_REMOTE_DOCUMENT);
        } catch (Exception error) {
            pendingRemoteSaveAsItem = null;
            Toast.makeText(this, t("Cannot open save dialog"), Toast.LENGTH_LONG).show();
        }
    }

    private void downloadRemoteToDocument(FileItem item, Uri targetUri) {
        if (item == null || targetUri == null) return;
        Toast.makeText(this, t("Download started") + ": " + item.name, Toast.LENGTH_SHORT).show();
        addTransferLog("Save dialog download started: " + item.name);
        worker.execute(() -> {
            String error = null;
            File temp = null;
            try {
                temp = File.createTempFile("filehub-download-", ".part", getCacheDir());
                remoteDownload(item.path, temp.getAbsolutePath(), transferProgress("Download " + item.name), item.size);
                try (
                    InputStream in = new FileInputStream(temp);
                    OutputStream out = getContentResolver().openOutputStream(targetUri, "w")
                ) {
                    if (out == null) throw new IOException("Cannot write selected file");
                    copyStream(in, out);
                }
            } catch (Exception ex) {
                error = ex.getMessage() == null || ex.getMessage().trim().isEmpty() ? ex.toString() : ex.getMessage();
            } finally {
                if (temp != null && temp.exists()) temp.delete();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError == null) {
                    addTransferLog("Downloaded with save dialog: " + item.name);
                    if (bottomStatus != null) bottomStatus.setText(t("Downloaded") + ": " + item.name);
                    Toast.makeText(this, t("Downloaded") + ": " + item.name, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog("Save dialog download failed: " + finalError);
                    if (bottomStatus != null) bottomStatus.setText(t("Download failed") + ": " + finalError);
                    Toast.makeText(this, t("Download failed") + ": " + finalError, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void copyRemoteRecursive(FileItem item, String targetPath) throws Exception {
        if (item.directory) {
            try {
                remoteMkdir(targetPath);
            } catch (Exception ignored) {
            }
            for (FileItem child : remoteList(item.path)) {
                copyRemoteRecursive(child, remoteChild(targetPath, child.name));
            }
        } else {
            File temp = File.createTempFile("filehub-sftp-copy-", ".tmp", getCacheDir());
            try {
                remoteDownload(item.path, temp.getAbsolutePath(), transferProgress("Copy down " + item.name), item.size);
                remoteUpload(temp.getAbsolutePath(), targetPath, transferProgress("Copy up " + item.name), temp.length());
            } finally {
                if (temp.exists()) temp.delete();
            }
        }
    }

    private String uniqueRemotePath(String targetPath) {
        String parent = remoteParent(targetPath);
        String name = targetPath.substring(targetPath.lastIndexOf('/') + 1);
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        String candidate = targetPath;
        int count = 2;
        while (remoteExists(candidate)) {
            candidate = remoteChild(parent, base + " (" + count + ")" + ext);
            count++;
        }
        return candidate;
    }

    private boolean remoteExists(String path) {
        try {
            remoteStat(path);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void deleteRemoteRecursive(FileItem item) throws Exception {
        if (item.directory) {
            for (FileItem child : remoteList(item.path)) deleteRemoteRecursive(child);
        }
        remoteDelete(item.path, item.directory);
    }

    private void copyRecursive(File source, File target) throws Exception {
        if (source.isDirectory()) {
            if (!target.exists() && !target.mkdirs()) throw new Exception("Cannot create " + target.getName());
            File[] files = source.listFiles();
            if (files == null) return;
            for (File child : files) copyRecursive(child, new File(target, child.getName()));
        } else {
            try (FileInputStream in = new FileInputStream(source); FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[1024 * 512];
                int read;
                while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            }
        }
    }

    private void deleteRecursive(File file) throws Exception {
        if (file.isDirectory()) {
            File[] files = file.listFiles();
            if (files != null) {
                for (File child : files) deleteRecursive(child);
            }
        }
        if (file.exists() && !file.delete()) throw new Exception("Cannot delete " + file.getName());
    }

    private void addToZip(File source, String entryName, ZipOutputStream zip) throws Exception {
        if (source.isDirectory()) {
            String dirName = entryName.endsWith("/") ? entryName : entryName + "/";
            zip.putNextEntry(new ZipEntry(dirName));
            zip.closeEntry();
            File[] children = source.listFiles();
            if (children != null) {
                for (File child : children) addToZip(child, dirName + child.getName(), zip);
            }
        } else {
            zip.putNextEntry(new ZipEntry(entryName));
            try (FileInputStream in = new FileInputStream(source)) {
                byte[] buffer = new byte[1024 * 256];
                int read;
                while ((read = in.read(buffer)) != -1) zip.write(buffer, 0, read);
            }
            zip.closeEntry();
        }
    }

    private void unzipFile(File zipFile, File outputFolder) throws Exception {
        if (!outputFolder.exists() && !outputFolder.mkdirs()) throw new Exception("Cannot create " + outputFolder.getName());
        String rootPath = outputFolder.getCanonicalPath() + File.separator;
        try (ZipInputStream zip = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            byte[] buffer = new byte[1024 * 256];
            while ((entry = zip.getNextEntry()) != null) {
                File out = new File(outputFolder, entry.getName());
                String outPath = out.getCanonicalPath();
                if (!outPath.startsWith(rootPath)) throw new Exception("Blocked unsafe ZIP entry");
                if (entry.isDirectory()) {
                    if (!out.exists() && !out.mkdirs()) throw new Exception("Cannot create " + out.getName());
                } else {
                    File parent = out.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("Cannot create " + parent.getName());
                    try (FileOutputStream fileOut = new FileOutputStream(out)) {
                        int read;
                        while ((read = zip.read(buffer)) != -1) fileOut.write(buffer, 0, read);
                    }
                }
                zip.closeEntry();
            }
        }
    }

    private long[] folderStats(File file) {
        long files = 0;
        long folders = 0;
        long bytes = 0;
        if (file.isDirectory()) {
            folders++;
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    long[] childStats = folderStats(child);
                    files += childStats[0];
                    folders += childStats[1];
                    bytes += childStats[2];
                }
            }
        } else {
            files++;
            bytes += file.length();
        }
        return new long[] {files, folders, bytes};
    }

    private int collectLargestFiles(File file, List<SizedFile> result, int remaining) {
        if (remaining <= 0 || file == null || !file.exists()) return remaining;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) return remaining;
            for (File child : children) {
                remaining = collectLargestFiles(child, result, remaining);
                if (remaining <= 0) break;
            }
            return remaining;
        }
        result.add(new SizedFile(file.getAbsolutePath(), file.length(), file.lastModified()));
        return remaining - 1;
    }

    private String largestFilesReport(List<SizedFile> files) {
        StringBuilder builder = new StringBuilder();
        builder.append("Folder: ").append(currentPath).append('\n');
        builder.append("Scanned files: ").append(files.size()).append('\n');
        if (files.size() >= 100000) builder.append("Reached scan limit: 100000 files\n");
        builder.append('\n');
        int limit = Math.min(50, files.size());
        for (int i = 0; i < limit; i++) {
            SizedFile file = files.get(i);
            builder.append(i + 1).append(". ").append(formatBytes(file.size)).append("  ");
            builder.append(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(file.modified)).append('\n');
            builder.append(file.path).append("\n\n");
        }
        if (limit == 0) builder.append("(No files)\n");
        return builder.toString();
    }

    private int collectFolderAnalysis(File file, FolderAnalysis analysis, int remaining) {
        if (remaining <= 0 || file == null || !file.exists()) {
            analysis.limitReached = remaining <= 0;
            return remaining;
        }
        if (file.isDirectory()) {
            analysis.folders++;
            File[] children = file.listFiles();
            if (children == null || children.length == 0) analysis.emptyFolders.add(file.getAbsolutePath());
            if (children != null) {
                for (File child : children) {
                    remaining = collectFolderAnalysis(child, analysis, remaining);
                    if (remaining <= 0) break;
                }
            }
            return remaining;
        }
        analysis.files++;
        analysis.bytes += file.length();
        String ext = extension(file.getName()).toLowerCase(Locale.US);
        if (ext.isEmpty()) ext = "(none)";
        analysis.extCounts.put(ext, analysis.extCounts.containsKey(ext) ? analysis.extCounts.get(ext) + 1 : 1);
        analysis.extBytes.put(ext, analysis.extBytes.containsKey(ext) ? analysis.extBytes.get(ext) + file.length() : file.length());
        if (isImage(file.getName())) analysis.imageBytes += file.length();
        else if (isVideo(file.getName())) analysis.videoBytes += file.length();
        else if (isAudio(file.getName())) analysis.audioBytes += file.length();
        else if (isPdf(file.getName()) || isOfficeDocument(file.getName()) || isEpub(file.getName()) || isText(file.getName())) analysis.documentBytes += file.length();
        else if (isArchive(file.getName())) analysis.archiveBytes += file.length();
        else analysis.otherBytes += file.length();
        analysis.recent.add(new SizedFile(file.getAbsolutePath(), file.length(), file.lastModified()));
        return remaining - 1;
    }

    private String folderAnalysisReport(FolderAnalysis analysis) {
        Collections.sort(analysis.recent, (a, b) -> Long.compare(b.modified, a.modified));
        StringBuilder builder = new StringBuilder();
        builder.append("Folder: ").append(currentPath).append('\n');
        builder.append("Files: ").append(analysis.files).append('\n');
        builder.append("Folders: ").append(analysis.folders).append('\n');
        builder.append("Size: ").append(formatBytes(analysis.bytes)).append('\n');
        if (analysis.limitReached) builder.append("Reached scan limit\n");
        builder.append('\n').append("By type\n");
        builder.append("Images: ").append(formatBytes(analysis.imageBytes)).append('\n');
        builder.append("Videos: ").append(formatBytes(analysis.videoBytes)).append('\n');
        builder.append("Audio: ").append(formatBytes(analysis.audioBytes)).append('\n');
        builder.append("Documents: ").append(formatBytes(analysis.documentBytes)).append('\n');
        builder.append("Archives: ").append(formatBytes(analysis.archiveBytes)).append('\n');
        builder.append("Other: ").append(formatBytes(analysis.otherBytes)).append('\n');
        builder.append('\n').append("Top extensions\n");
        List<String> extensions = new ArrayList<>(analysis.extCounts.keySet());
        Collections.sort(extensions, (a, b) -> Long.compare(analysis.extBytes.get(b), analysis.extBytes.get(a)));
        int extLimit = Math.min(20, extensions.size());
        for (int i = 0; i < extLimit; i++) {
            String ext = extensions.get(i);
            builder.append(ext).append("  ");
            builder.append(analysis.extCounts.get(ext)).append(" file(s), ");
            builder.append(formatBytes(analysis.extBytes.get(ext))).append('\n');
        }
        if (extLimit == 0) builder.append("(No files)\n");
        builder.append('\n').append("Newest files\n");
        int recentLimit = Math.min(10, analysis.recent.size());
        for (int i = 0; i < recentLimit; i++) {
            SizedFile file = analysis.recent.get(i);
            builder.append(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(file.modified));
            builder.append("  ").append(formatBytes(file.size)).append('\n');
            builder.append(file.path).append('\n');
        }
        builder.append('\n').append("Empty folders: ").append(analysis.emptyFolders.size()).append('\n');
        int emptyLimit = Math.min(10, analysis.emptyFolders.size());
        for (int i = 0; i < emptyLimit; i++) builder.append(analysis.emptyFolders.get(i)).append('\n');
        return builder.toString();
    }

    private String recentFilesReport(List<SizedFile> files) {
        StringBuilder builder = new StringBuilder();
        builder.append("Folder: ").append(currentPath).append('\n');
        builder.append("Scanned files: ").append(files.size()).append("\n\n");
        int limit = Math.min(80, files.size());
        for (int i = 0; i < limit; i++) {
            SizedFile file = files.get(i);
            builder.append(i + 1).append(". ");
            builder.append(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(file.modified));
            builder.append("  ").append(formatBytes(file.size)).append('\n');
            builder.append(file.path).append("\n\n");
        }
        if (limit == 0) builder.append("(No files)\n");
        return builder.toString();
    }

    private int collectEmptyFolders(File file, List<String> folders, int remaining) {
        if (remaining <= 0 || file == null || !file.exists() || !file.isDirectory()) return remaining;
        File[] children = file.listFiles();
        if (children == null || children.length == 0) {
            folders.add(file.getAbsolutePath());
            return remaining - 1;
        }
        for (File child : children) {
            if (child.isDirectory()) {
                remaining = collectEmptyFolders(child, folders, remaining);
                if (remaining <= 0) break;
            }
        }
        return remaining;
    }

    private String emptyFoldersReport(List<String> folders) {
        StringBuilder builder = new StringBuilder();
        builder.append("Folder: ").append(currentPath).append('\n');
        builder.append("Empty folders: ").append(folders.size()).append("\n\n");
        int limit = Math.min(200, folders.size());
        for (int i = 0; i < limit; i++) builder.append(i + 1).append(". ").append(folders.get(i)).append('\n');
        if (limit == 0) builder.append("(No empty folders)\n");
        if (folders.size() > limit) builder.append("\nShowing first ").append(limit).append(" folder(s)\n");
        return builder.toString();
    }

    private String duplicateCandidatesReport(List<SizedFile> files) {
        StringBuilder builder = new StringBuilder();
        builder.append("Folder: ").append(currentPath).append('\n');
        builder.append("Rule: same file size. Check before deleting.\n\n");
        int groups = 0;
        int shown = 0;
        int i = 0;
        while (i < files.size() && shown < 80) {
            SizedFile first = files.get(i);
            int j = i + 1;
            while (j < files.size() && files.get(j).size == first.size) j++;
            if (j - i > 1 && first.size > 0) {
                groups++;
                builder.append(formatBytes(first.size)).append("  ").append(j - i).append(" file(s)\n");
                for (int k = i; k < j && shown < 80; k++) {
                    builder.append(files.get(k).path).append('\n');
                    shown++;
                }
                builder.append('\n');
            }
            i = j;
        }
        if (groups == 0) builder.append("(No same-size candidates)\n");
        if (shown >= 80) builder.append("Showing first 80 candidate files\n");
        return builder.toString();
    }

    private void showLocalResultList(String label, List<FileItem> results, String detail) {
        resultView = true;
        resultBasePath = currentPath;
        resultBaseLabel = title == null ? "" : title.getText().toString();
        remote = false;
        resetFileSelection();
        filterQuery = "";
        typeFilter = "all";
        title.setText(label);
        subtitle.setText(resultSubtitle(detail, resultBaseLabel));
        pathInput.setText(displayPath(currentPath));
        render(results);
        Toast.makeText(this, label + ": " + itemCountText(results.size()), Toast.LENGTH_SHORT).show();
    }

    private String resultSubtitle(String detail, String baseLabel) {
        String safeDetail = detail == null ? "" : detail;
        String base = baseLabel == null || baseLabel.isEmpty() ? t("folder") : baseLabel;
        if (japaneseUi()) return safeDetail + "  ・  上/更新で" + base + "へ戻ります";
        return safeDetail + "  • Up/Refresh returns to " + base;
    }

    private List<FileItem> sizedFilesToItems(List<SizedFile> files, int limit) {
        List<FileItem> items = new ArrayList<>();
        int count = Math.min(limit, files.size());
        for (int i = 0; i < count; i++) {
            File file = new File(files.get(i).path);
            if (file.exists()) items.add(new FileItem(file.getName(), file.getAbsolutePath(), file.isDirectory(), file.length(), file.lastModified()));
        }
        return items;
    }

    private List<FileItem> pathsToItems(List<String> paths, boolean folders, int limit) {
        List<FileItem> items = new ArrayList<>();
        int count = Math.min(limit, paths.size());
        for (int i = 0; i < count; i++) {
            File file = new File(paths.get(i));
            if (file.exists()) items.add(new FileItem(file.getName(), file.getAbsolutePath(), folders || file.isDirectory(), file.length(), file.lastModified()));
        }
        return items;
    }

    private List<FileItem> duplicateCandidateItems(List<SizedFile> files, int limit) {
        List<FileItem> items = new ArrayList<>();
        int i = 0;
        while (i < files.size() && items.size() < limit) {
            SizedFile first = files.get(i);
            int j = i + 1;
            while (j < files.size() && files.get(j).size == first.size) j++;
            if (j - i > 1 && first.size > 0) {
                for (int k = i; k < j && items.size() < limit; k++) {
                    File file = new File(files.get(k).path);
                    if (file.exists()) items.add(new FileItem(file.getName(), file.getAbsolutePath(), false, file.length(), file.lastModified()));
                }
            }
            i = j;
        }
        return items;
    }

    private int compareItems(FileItem a, FileItem b) {
        if (a.directory != b.directory) return a.directory ? -1 : 1;
        int result;
        if ("date".equals(sortMode)) result = Long.compare(a.modified, b.modified);
        else if ("size".equals(sortMode)) result = Long.compare(a.size, b.size);
        else if ("type".equals(sortMode)) result = extension(a.name).compareToIgnoreCase(extension(b.name));
        else result = NaturalNameOrder.compare(a.name, b.name);
        return sortAscending ? result : -result;
    }

    private String sortModeLabel() {
        String base;
        if ("date".equals(sortMode)) base = sortAscending ? "Date old-new" : "Date new-old";
        else if ("size".equals(sortMode)) base = sortAscending ? "Size small-large" : "Size large-small";
        else if ("type".equals(sortMode)) base = sortAscending ? "Type A-Z" : "Type Z-A";
        else base = sortAscending ? "Name A-Z" : "Name Z-A";
        return t(base);
    }

    private void cycleSort() {
        showSortChooser();
    }

    private void showSortChooser() {
        List<MoreAction> actions = new ArrayList<>();
        addSortAction(actions, "name", true, "Name A-Z", "Folders first, then file names ascending");
        addSortAction(actions, "name", false, "Name Z-A", "Folders first, then file names descending");
        addSortAction(actions, "date", false, "Date new-old", "Newest modified items first");
        addSortAction(actions, "date", true, "Date old-new", "Oldest modified items first");
        addSortAction(actions, "size", false, "Size large-small", "Largest files first");
        addSortAction(actions, "size", true, "Size small-large", "Smallest files first");
        addSortAction(actions, "type", true, "Type A-Z", "Group by extension A to Z");
        addSortAction(actions, "type", false, "Type Z-A", "Group by extension Z to A");
        showActionList("Sort", actions);
    }

    private void addSortAction(List<MoreAction> actions, String mode, boolean ascending, String label, String subtitle) {
        String display = (sortMode.equals(mode) && sortAscending == ascending ? "✓ " : "") + label;
        actions.add(new MoreAction(display, subtitle, "view", () -> applySort(mode, ascending, label)));
    }

    private void applySort(String mode, boolean ascending, String label) {
        sortMode = mode;
        sortAscending = ascending;
        saveSettings();
        if (bottomStatus != null) bottomStatus.setText(t("Sort") + ": " + t(label));
        render(lastEntries);
        Toast.makeText(this, t("Sort") + ": " + t(label), Toast.LENGTH_SHORT).show();
    }

    private String extension(String name) {
        return FileTypes.extension(name);
    }

    private boolean isImage(String name) {
        return FileTypes.isImage(name);
    }

    private boolean isRawImage(String name) {
        return FileTypes.isRawImage(name);
    }

    private boolean isVideo(String name) {
        return FileTypes.isVideo(name);
    }

    private boolean isR3dVideo(String name) {
        return FileTypes.isR3dVideo(name);
    }

    private boolean isAudio(String name) {
        return FileTypes.isAudio(name);
    }

    private boolean isPdf(String name) {
        return FileTypes.isPdf(name);
    }

    private boolean isArchive(String name) {
        return FileTypes.isArchive(name);
    }

    private boolean isEpub(String name) {
        return FileTypes.isEpub(name);
    }

    private boolean isCbz(String name) {
        return FileTypes.isCbz(name);
    }

    private boolean isBlend(String name) {
        return FileTypes.isBlend(name);
    }

    private boolean isModel3d(String name) {
        return FileTypes.isModel3d(name);
    }

    private boolean isOfficeDocument(String name) {
        return FileTypes.isOfficeDocument(name);
    }

    private boolean isHtml(String name) {
        return FileTypes.isHtml(name);
    }

    private boolean isText(String name) {
        return FileTypes.isText(name);
    }

    private int mediaIcon(String name) {
        String lower = (name == null ? "" : name).toLowerCase(Locale.US);
        if (isImage(lower)) return R.drawable.ic_filehub_image;
        if (isVideo(lower) || isR3dVideo(lower)) return R.drawable.ic_filehub_video;
        if (isAudio(lower)) return R.drawable.ic_filehub_audio;
        return R.drawable.ic_filehub_file;
    }

    private int placeholderIconRes(FileItem item) {
        if ("action://loading".equals(item.path)) return R.drawable.ic_filehub_refresh;
        if ("action://empty-folder".equals(item.path)) return R.drawable.ic_filehub_folder;
        if ("action://refresh-current".equals(item.path)) return R.drawable.ic_filehub_refresh;
        if ("action://remote-error".equals(item.path)) return R.drawable.ic_filehub_sftp;
        if ("media://images".equals(item.path)) return R.drawable.ic_filehub_image;
        if ("media://videos".equals(item.path)) return R.drawable.ic_filehub_video;
        if ("media://audio".equals(item.path)) return R.drawable.ic_filehub_audio;
        if ("filter://documents".equals(item.path)) return R.drawable.ic_filehub_file;
        if ("action://recent".equals(item.path)) return R.drawable.ic_filehub_refresh;
        if ("action://favorites".equals(item.path)) return R.drawable.ic_filehub_star;
        if ("action://sftp".equals(item.path)) return R.drawable.ic_filehub_sftp;
        if ("remote://servers".equals(item.path) || (item.path != null && item.path.startsWith("remote-saved://"))) return R.drawable.ic_filehub_sftp;
        if ("action://new-remote".equals(item.path) || "action://test-remotes".equals(item.path) || "action://remove-remotes".equals(item.path)) return R.drawable.ic_filehub_sftp;
        if ("action://server-config".equals(item.path)) return R.drawable.ic_filehub_file;
        if ("action://drive".equals(item.path)) return R.drawable.ic_filehub_cloud;
        if ("action://transfers".equals(item.path)) return R.drawable.ic_filehub_download;
        if (item.path.equals(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath())) return R.drawable.ic_filehub_download;
        if (item.path.equals(Environment.getExternalStorageDirectory().getAbsolutePath())) return R.drawable.ic_filehub_storage;
        if (item.directory) return R.drawable.ic_filehub_folder;
        String kind = fileKind(item.name);
        if ("archive".equals(kind)) return R.drawable.ic_filehub_archive;
        if ("audio".equals(kind)) return R.drawable.ic_filehub_audio;
        if ("video".equals(kind)) return R.drawable.ic_filehub_video;
        return R.drawable.ic_filehub_file;
    }

    private String homeSubtitle(FileItem item) {
        if ("action://loading".equals(item.path)) return t("Loading");
        if ("action://empty-folder".equals(item.path)) return t("This folder is empty");
        if ("action://refresh-current".equals(item.path)) return t("Reload this folder");
        if ("action://remote-error".equals(item.path)) return t("Connection failed");
        if (item.detailOverride != null && !item.detailOverride.isEmpty()) return item.detailOverride;
        if ("action://sftp".equals(item.path)) return "SMB · SFTP · FTP";
        if ("action://drive".equals(item.path)) return "";
        return "";
    }

    private String folderMeta(FileItem item) {
        if (item == null) return t("Folder");
        String date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(item.modified);
        return japaneseUi() ? date : t("Folder") + "  " + date;
    }

    private String fileKindLabel(FileItem item) {
        if (item == null) return "";
        String kind = fileKind(item.name);
        String label;
        if ("image".equals(kind)) label = japaneseUi() ? "画像" : "Image";
        else if ("video".equals(kind)) label = japaneseUi() ? "動画" : "Video";
        else if ("audio".equals(kind)) label = japaneseUi() ? "音声" : "Audio";
        else if ("archive".equals(kind)) label = japaneseUi() ? "圧縮" : "Archive";
        else if ("document".equals(kind)) label = japaneseUi() ? "文書" : "Document";
        else {
            String ext = extension(item.name).toUpperCase(Locale.US);
            label = ext.isEmpty() ? (japaneseUi() ? "ファイル" : "File") : ext;
        }
        return item.size > 0 ? label + "  " + formatBytes(item.size) : label;
    }
    private Bitmap placeholderBitmap(FileItem item) {
        String key = "placeholder:" + (item.directory ? "folder" : fileKind(item.name));
        Bitmap cached = thumbnailCacheGet(key);
        if (cached != null) return cached;
        int size = dp(72);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        String kind = item.directory ? "folder" : fileKind(item.name);
        int fg = Color.rgb(84, 91, 86);
        if ("folder".equals(kind)) {
            fg = Color.rgb(84, 91, 86);
        } else if ("image".equals(kind)) {
            fg = Color.rgb(96, 106, 116);
        } else if ("video".equals(kind)) {
            fg = Color.rgb(96, 106, 116);
        } else if ("audio".equals(kind)) {
            fg = Color.rgb(96, 106, 116);
        } else if ("archive".equals(kind)) {
            fg = Color.rgb(96, 106, 116);
        } else if ("document".equals(kind)) {
            fg = Color.rgb(96, 106, 116);
        }
        paint.setColor(fg);
        paint.setStyle(Paint.Style.FILL);
        if ("folder".equals(kind)) {
            canvas.drawRoundRect(new RectF(dp(18), dp(27), dp(56), dp(50)), dp(3), dp(3), paint);
            canvas.drawRoundRect(new RectF(dp(19), dp(22), dp(35), dp(29)), dp(3), dp(3), paint);
            paint.setColor(Color.argb(42, 255, 255, 255));
            canvas.drawRoundRect(new RectF(dp(21), dp(30), dp(53), dp(34)), dp(2), dp(2), paint);
        } else if ("video".equals(kind)) {
            paint.setColor(Color.argb(235, 255, 255, 255));
            canvas.drawCircle(dp(36), dp(36), dp(15), paint);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(56, 64, 72));
            float[] points = {dp(32), dp(27), dp(32), dp(45), dp(46), dp(36)};
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(points[0], points[1]);
            path.lineTo(points[2], points[3]);
            path.lineTo(points[4], points[5]);
            path.close();
            canvas.drawPath(path, paint);
        } else if ("audio".equals(kind)) {
            canvas.drawRoundRect(new RectF(dp(33), dp(18), dp(38), dp(47)), dp(2), dp(2), paint);
            canvas.drawRoundRect(new RectF(dp(37), dp(18), dp(52), dp(24)), dp(2), dp(2), paint);
            canvas.drawCircle(dp(29), dp(49), dp(8), paint);
        } else if ("image".equals(kind)) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            canvas.drawRoundRect(new RectF(dp(20), dp(21), dp(52), dp(51)), dp(4), dp(4), paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(dp(43), dp(31), dp(4), paint);
            android.graphics.Path mountain = new android.graphics.Path();
            mountain.moveTo(dp(22), dp(49));
            mountain.lineTo(dp(31), dp(39));
            mountain.lineTo(dp(39), dp(48));
            mountain.lineTo(dp(50), dp(36));
            mountain.lineTo(dp(50), dp(51));
            mountain.lineTo(dp(22), dp(51));
            mountain.close();
            canvas.drawPath(mountain, paint);
        } else {
            canvas.drawRoundRect(new RectF(dp(25), dp(18), dp(48), dp(54)), dp(4), dp(4), paint);
            paint.setColor(Color.WHITE);
            canvas.drawRect(dp(30), dp(32), dp(43), dp(35), paint);
            canvas.drawRect(dp(30), dp(40), dp(43), dp(43), paint);
            canvas.drawRect(dp(30), dp(48), dp(39), dp(51), paint);
        }
        paint.setStyle(Paint.Style.FILL);
        thumbnailCachePut(key, bitmap);
        return bitmap;
    }

    private String fileKind(String name) {
        if (isImage(name)) return "image";
        if (isVideo(name) || isR3dVideo(name)) return "video";
        if (isAudio(name)) return "audio";
        if (isArchive(name)) return "archive";
        if (isPdf(name) || isOfficeDocument(name) || isEpub(name) || isText(name) || isHtml(name)) return "document";
        return "file";
    }

    private void showCreateMenu() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("New folder", "Create in this folder", "operate", () -> createFolder()));
        actions.add(new MoreAction("New file", "Create in this folder", "operate", () -> createFile()));
        showActionList("New", actions);
    }

    private void createFolder() {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to create folders"), Toast.LENGTH_LONG).show();
            return;
        }
        if (!remote && !currentDocumentFolder() && !ensureLegacyWriteAccess(currentPath)) return;
        showInputSheet("New Folder", "", "Folder name", "Create", name -> {
            String cleanName = name.trim();
            if (cleanName.isEmpty()) return;
            if (remote) {
                worker.execute(() -> {
                    try {
                        String target = uniqueRemotePath(remoteChild(currentPath, cleanName));
                        remoteMkdir(target);
                        main.post(() -> {
                            addTransferLog("Folder created: " + target);
                            refreshCurrentLocation();
                        });
                    } catch (Exception ex) {
                        main.post(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
                    }
                });
            } else if (currentDocumentFolder()) {
                worker.execute(() -> {
                    String error = null;
                    try {
                        createDocumentInCurrentFolder(cleanName, DocumentsContract.Document.MIME_TYPE_DIR);
                    } catch (Exception ex) {
                        error = ex.getMessage();
                    }
                    String finalError = error;
                    main.post(() -> {
                        if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                        else addTransferLog("Folder created: " + cleanName);
                        refreshCurrentLocation();
                    });
                });
            } else {
                File folder = uniqueTarget(new File(currentPath, cleanName));
                if (!folder.mkdir()) Toast.makeText(this, t("Cannot create folder"), Toast.LENGTH_LONG).show();
                else addTransferLog("Folder created: " + folder.getAbsolutePath());
                refreshCurrentLocation();
            }
        });
    }

    private void createFile() {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to create files"), Toast.LENGTH_LONG).show();
            return;
        }
        showInputSheet("New File", "New File.txt", "File name", "Create", value -> {
            String name = value.trim();
            if (name.isEmpty()) return;
            worker.execute(() -> {
                String error = null;
                try {
                    if (remote) {
                        File temp = File.createTempFile("filehub-new-", ".tmp", getCacheDir());
                        try {
                            remoteUpload(temp.getAbsolutePath(), uniqueRemotePath(remoteChild(currentPath, name)), transferProgress("Create " + name), temp.length());
                        } finally {
                            if (temp.exists()) temp.delete();
                        }
                    } else if (currentDocumentFolder()) {
                        createDocumentInCurrentFolder(name, mimeFor(name));
                    } else {
                        File target = uniqueTarget(new File(currentPath, name));
                        if (!target.createNewFile()) throw new Exception("Cannot create " + name);
                    }
                } catch (Exception ex) {
                    error = ex.getMessage();
                }
                String finalError = error;
                main.post(() -> {
                    if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    else addTransferLog("File created: " + name);
                    refreshCurrentLocation();
                });
            });
        });
    }

    private String remoteChild(String parent, String name) {
        return "/".equals(parent) ? "/" + name : parent + "/" + name;
    }

    private String parentOf(FileItem item) {
        if (remote) return remoteParent(item.path);
        File parent = new File(item.path).getParentFile();
        return parent == null ? currentPath : parent.getAbsolutePath();
    }

    private void showFileActions(FileItem item) {
        if (isVirtualActionItem(item)) {
            showVirtualItemActions(item);
            return;
        }
        List<MoreAction> actions = new ArrayList<>();
        if (bookshelfMode && !browseHome && (!item.directory || !shelfCollection(item))) {
            BookProgressStore.Entry progress = shelfState(item);
            actions.add(new MoreAction(progress != null && progress.complete ? "未読に戻す" : "読了にする", "", "view", () -> markShelfBook(item, progress == null || !progress.complete)));
        }
        actions.add(new MoreAction("Open", item.directory ? "Open folder" : "Open in FILNIO", "view", () -> {
            if (item.directory) openPath(item.path, item.name);
            else openFile(item);
        }));
        if (item.directory && !folderViewIdentity(item.path).isEmpty()) {
            actions.add(new MoreAction(japaneseUi() ? "このフォルダーは本棚で開く" : "Always open this folder as a bookshelf",
                new FolderViewPreferences(prefs()).get(folderViewIdentity(item.path)) != null ? t("View mode") : "", "view", () -> setFolderViewMode(item, 3)));
        }
        actions.add(new MoreAction("Select", "Add this item to selection", "select", () -> toggleSelection(item)));
        if (!item.directory && isAudio(item.name) && activeAudioPlayer != null) {
            actions.add(new MoreAction(japaneseUi() ? "次に再生" : "Play next", "", "media", () -> enqueueAudio(item, true)));
            actions.add(new MoreAction(japaneseUi() ? "キューの末尾へ" : "Add to queue", "", "media", () -> enqueueAudio(item, false)));
        }
        if (!item.directory) actions.add(new MoreAction("Share", "Send or export this file", "operate share", () -> shareFile(item)));
        if (remote) {
            actions.add(new MoreAction(
                item.directory ? "Download folder" : "Download",
                "Save directly to Downloads",
                "operate download",
                () -> downloadRemoteQuick(item)
            ));
            if (!item.directory) {
                actions.add(new MoreAction(
                    "Choose download location",
                    "Open the Android save dialog",
                    "operate download",
                    () -> showRemoteSaveAsDialog(item)
                ));
            }
        }
        actions.add(new MoreAction("Rename", "Change file or folder name", "operate", () -> renameItem(item)));
        actions.add(new MoreAction("Copy", "Copy to another folder", "operate copy", () -> copyItem(item, false)));
        actions.add(new MoreAction("Move", "Move to another folder", "operate move", () -> copyItem(item, true)));
        actions.add(new MoreAction("Info", "Size, type, dates, path", "view", () -> showFileInfo(item)));
        actions.add(new MoreAction("Hide from Recent", item.directory ? "Hide this folder and its contents" : "Hide this file", "places delete", () -> setRecentExcluded(item, true)));
        actions.add(new MoreAction("More", moreFileActionsSubtitle(item), "view operate", () -> showMoreFileActions(item)));
        actions.add(new MoreAction("Delete", "Permanently remove this item", "operate delete", () -> deleteItem(item)));
        showActionList(item.name, actions);
    }

    private boolean isVirtualActionItem(FileItem item) {
        if (item == null || item.path == null) return false;
        return item.path.startsWith("action://") || item.path.startsWith("remote-saved://") || item.path.startsWith("media://") || item.path.startsWith("filter://");
    }

    private void addServersFileActions(List<MoreAction> actions) {
        actions.add(new MoreAction("Edit servers.txt", serversTextFile().getAbsolutePath(), "places remote", this::editServersTextFile));
        actions.add(new MoreAction("Import servers.txt", "Choose a file to import", "places remote", this::chooseServersFileToImport));
        if (!savedConnections().isEmpty()) {
            actions.add(new MoreAction("Export saved to servers.txt", "Write current saved remotes", "places remote", this::exportSavedServersText));
        }
    }

    private void showVirtualItemActions(FileItem item) {
        List<MoreAction> actions = new ArrayList<>();
        String detail = item.detailOverride == null || item.detailOverride.isEmpty() ? item.path : item.detailOverride;
        actions.add(new MoreAction(virtualPrimaryActionLabel(item.path), detail, "view places", () -> openPath(item.path, item.name)));
        if ("action://refresh-current".equals(item.path)) {
            actions.add(new MoreAction("Reload", currentPath, "view", this::refreshByUser));
        }
        if ("action://server-config".equals(item.path)) {
            addServersFileActions(actions);
        }
        if ("action://test-remotes".equals(item.path)) {
            actions.add(new MoreAction("Test saved remotes", "Check reachability", "places remote", () -> testSavedConnections(savedConnections())));
        }
        if ("action://new-remote".equals(item.path)) {
            actions.add(new MoreAction("New remote connection", "SMB share", "places remote", () -> showConnectDialog("", "", "")));
        }
        if ("action://remove-remotes".equals(item.path)) {
            actions.add(new MoreAction("Remove saved remote", "Delete saved connection", "places remote delete", () -> showRemoveConnections(savedConnections())));
        }
        if (item.path != null && item.path.startsWith("remote-saved://")) {
            String encoded = Uri.decode(item.path.substring("remote-saved://".length()));
            String[] parts = parseConnection(encoded);
            if (parts != null) {
                actions.add(new MoreAction("Test connection", connectionListDetail(parts), "places remote", () -> testSavedConnections(Collections.singletonList(encoded))));
                actions.add(new MoreAction("Remove saved remote", parts[0], "places remote delete", () -> removeSavedConnection(encoded)));
            }
        }
        actions.add(new MoreAction("Copy path", item.path, "copy", () -> copyPath(item)));
        actions.add(new MoreAction("Info", detail, "view", () -> showVirtualItemInfo(item, detail)));
        showActionList(item.name, actions);
    }

    private String virtualPrimaryActionLabel(String path) {
        if (path == null) return "Open";
        if (path.startsWith("remote-saved://")) return "Connect";
        if ("action://new-remote".equals(path)) return "New remote connection";
        if ("action://test-remotes".equals(path)) return "Test saved remotes";
        if ("action://remove-remotes".equals(path)) return "Remove saved remote";
        if ("action://server-config".equals(path)) return "Edit servers.txt";
        if ("action://refresh-current".equals(path)) return "Reload";
        return "Open";
    }

    private void showVirtualItemInfo(FileItem item, String detail) {
        StringBuilder info = new StringBuilder();
        info.append("Name: ").append(item.name).append('\n');
        info.append("Path: ").append(item.path).append('\n');
        if (detail != null && !detail.trim().isEmpty()) info.append("Detail: ").append(detail).append('\n');
        info.append("Type: ").append(item.path != null && item.path.startsWith("remote-saved://") ? "Saved remote" : "FILNIO action").append('\n');
        showInfoSheet("Info", info.toString(), () -> copyPlainText("FILNIO info", info.toString()));
    }

    private String moreFileActionsSubtitle(FileItem item) {
        if (!clipboardItems.isEmpty()) return "Paste, duplicate, path, parent";
        return item.directory ? "Size, path, parent, reveal" : "Duplicate, path, parent, checksum";
    }

    private void showMoreFileActions(FileItem item) {
        List<MoreAction> actions = new ArrayList<>();
        if (!clipboardItems.isEmpty()) actions.add(new MoreAction("Paste here", clipboardSubtitle(), "operate copy", () -> pasteClipboard()));
        actions.add(new MoreAction("Duplicate", "Make a copy here", "operate copy", () -> duplicateItem(item)));
        actions.add(new MoreAction("Copy path", "Copy full path to clipboard", "operate copy", () -> copyPath(item)));
        if (item.directory) {
            actions.add(new MoreAction("Calculate size", "Scan folder contents", "view", () -> calculateSize(item)));
        }
        actions.add(new MoreAction("Parent folder", "Go up one level", "places", () -> openPath(parentOf(item), "Parent")));
        actions.add(new MoreAction("Reveal in folder", "Open parent and filter by name", "places search", () -> revealInFolder(item)));
        if (!item.directory) actions.add(new MoreAction("Edit text", "Open text/source editor", "operate", () -> editTextItem(item)));
        if (!item.directory) actions.add(new MoreAction("SHA-256", "Calculate checksum", "view", () -> calculateSha256(item)));
        showActionList(item.name, actions);
    }

    private void copyItem(FileItem item, boolean move) {
        resetFileSelection();
        selectedPaths.add(item.path);
        copySelection(move);
        resetFileSelection();
        render(lastEntries);
    }

    private String[] translatedLabels(String[] actions) {
        String[] labels = new String[actions.length];
        for (int i = 0; i < actions.length; i++) labels[i] = t(actions[i]);
        return labels;
    }

    private void revealInFolder(FileItem item) {
        String parent = parentOf(item);
        if (parent == null || parent.isEmpty()) return;
        String name = item.name == null ? "" : item.name;
        openPath(parent, "Parent");
        main.postDelayed(() -> {
            filterQuery = name;
            render(lastEntries);
            Toast.makeText(this, t("Revealed") + ": " + name, Toast.LENGTH_SHORT).show();
        }, 350);
    }

    private void copyPath(FileItem item) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("FILNIO path", item.path));
        Toast.makeText(this, t("Path copied"), Toast.LENGTH_SHORT).show();
    }

    private void duplicateItem(FileItem item) {
        resetFileSelection();
        selectedPaths.add(item.path);
        duplicateSelection();
    }

    private void calculateSize(FileItem item) {
        Toast.makeText(this, t("Calculating size..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            String error = null;
            long[] stats = null;
            try {
                stats = remote ? remoteStats(item) : folderStats(new File(item.path));
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            long[] finalStats = stats;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                String message = "Files: " + finalStats[0] + "\nFolders: " + finalStats[1] + "\nSize: " + formatBytes(finalStats[2]);
                showInfoSheet("Size: " + item.name, message, () -> copyPlainText("FILNIO size", message));
            });
        });
    }

    private long[] remoteStats(FileItem item) throws Exception {
        if (!item.directory) return new long[] {1, 0, item.size};
        long files = 0;
        long folders = 1;
        long bytes = 0;
        for (FileItem child : remoteList(item.path)) {
            long[] stats = remoteStats(child);
            files += stats[0];
            folders += stats[1];
            bytes += stats[2];
        }
        return new long[] {files, folders, bytes};
    }

    private void calculateSha256(FileItem item) {
        if (item.directory) {
            Toast.makeText(this, t("Checksum is for files"), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, t("Calculating SHA-256..."), Toast.LENGTH_SHORT).show();
        worker.execute(() -> {
            File target = null;
            String hash = null;
            String error = null;
            try {
                target = new File(item.path);
                if (remote) {
                    target = uniqueTarget(new File(new File(getCacheDir(), "remote-checksum"), item.name));
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("Cannot create cache");
                    remoteDownload(item.path, target.getAbsolutePath(), transferProgress("Checksum " + item.name), item.size);
                }
                hash = sha256(target);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            String finalHash = hash;
            main.post(() -> {
                if (finalError != null) {
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                showChecksum(item, finalHash);
            });
        });
    }

    private String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream raw = new FileInputStream(file); DigestInputStream in = new DigestInputStream(raw, digest)) {
            byte[] buffer = new byte[1024 * 256];
            while (in.read(buffer) != -1) {
                // DigestInputStream updates the digest as bytes are read.
            }
        }
        byte[] hash = digest.digest();
        StringBuilder builder = new StringBuilder();
        for (byte value : hash) builder.append(String.format(Locale.US, "%02x", value & 0xff));
        return builder.toString();
    }

    private void showChecksum(FileItem item, String hash) {
        String message = item.name + "\n\n" + hash;
        showInfoSheet("SHA-256", message, () -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("SHA-256", hash));
            Toast.makeText(this, t("Checksum copied"), Toast.LENGTH_SHORT).show();
        });
    }

    private void editTextItem(FileItem item) {
        if (item.directory) return;
        if (!isText(item.name) && !isHtml(item.name)) {
            Toast.makeText(this, t("Text editing is for text/source files"), Toast.LENGTH_LONG).show();
            return;
        }
        if (remote) {
            Toast.makeText(this, t("Preparing editor..."), Toast.LENGTH_SHORT).show();
            worker.execute(() -> {
                File target = uniqueTarget(new File(new File(getCacheDir(), "remote-edit"), item.name));
                String error = null;
                try {
                    File parent = target.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("Cannot create cache");
                    remoteDownload(item.path, target.getAbsolutePath(), transferProgress("Edit " + item.name), item.size);
                } catch (Exception ex) {
                    error = ex.getMessage();
                }
                String finalError = error;
                main.post(() -> {
                    if (finalError != null) {
                        addTransferLog("Remote edit download failed: " + finalError);
                        Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    } else {
                        addTransferLog("Remote edit ready: " + item.name);
                        showTextEditor(item, target, item.path);
                    }
                });
            });
        } else {
            showTextEditor(item, new File(item.path), null);
        }
    }

    private void showFileInfo(FileItem item) {
        StringBuilder info = new StringBuilder();
        info.append("Name: ").append(item.name).append('\n');
        info.append("Path: ").append(item.path).append('\n');
        info.append("Parent: ").append(parentOf(item)).append('\n');
        info.append("Type: ").append(item.directory ? "Folder" : extension(item.name).isEmpty() ? "File" : extension(item.name)).append('\n');
        info.append("MIME: ").append(item.directory ? "-" : mimeFor(item.name)).append('\n');
        info.append("Size: ").append(item.directory ? "-" : formatBytes(item.size)).append('\n');
        info.append("Modified: ").append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(item.modified)).append('\n');
        if (!remote) {
            File file = new File(item.path);
            info.append("Readable: ").append(file.canRead() ? "yes" : "no").append('\n');
            info.append("Writable: ").append(file.canWrite() ? "yes" : "no").append('\n');
            info.append("Hidden: ").append(file.isHidden() ? "yes" : "no").append('\n');
            appendMediaInfo(info, item, file);
        } else {
            info.append("Location: ").append(remoteProtocolLabel()).append(' ').append(remoteLabel).append('\n');
        }
        showInfoSheet("Info", info.toString(), () -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("FILNIO info", info.toString()));
            Toast.makeText(this, t("Copied"), Toast.LENGTH_SHORT).show();
        });
    }

    private void appendMediaInfo(StringBuilder info, FileItem item, File file) {
        try {
            if (isImage(item.name)) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getAbsolutePath(), options);
                if (options.outWidth > 0 && options.outHeight > 0) {
                    info.append("Dimensions: ").append(options.outWidth).append(" x ").append(options.outHeight).append('\n');
                }
            } else if (isVideo(item.name) || isAudio(item.name)) {
                MediaMetadataRetriever retriever = new MediaMetadataRetriever();
                try {
                    retriever.setDataSource(file.getAbsolutePath());
                    appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_DURATION, "Duration", true);
                    appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_BITRATE, "Bitrate", false);
                    if (isVideo(item.name)) {
                        appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, "Video width", false);
                        appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT, "Video height", false);
                        appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, "Rotation", false);
                    }
                    appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_TITLE, "Title", false);
                    appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_ARTIST, "Artist", false);
                    appendMetadata(info, retriever, MediaMetadataRetriever.METADATA_KEY_ALBUM, "Album", false);
                } finally {
                    try {
                        retriever.release();
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ex) {
            info.append("Media info: ").append(ex.getMessage()).append('\n');
        }
    }

    private void appendMetadata(StringBuilder info, MediaMetadataRetriever retriever, int key, String label, boolean duration) {
        String value = retriever.extractMetadata(key);
        if (value == null || value.trim().isEmpty()) return;
        if (duration) {
            try {
                info.append(label).append(": ").append(formatTime(Long.parseLong(value))).append('\n');
                return;
            } catch (Exception ignored) {
            }
        }
        if ("Bitrate".equals(label)) {
            try {
                info.append(label).append(": ").append(formatBytes(Long.parseLong(value) / 8)).append("/s\n");
                return;
            } catch (Exception ignored) {
            }
        }
        info.append(label).append(": ").append(value).append('\n');
    }

    private void shareFile(FileItem item) {
        if (item.directory || item.path == null || item.path.isEmpty()) return;
        if (remote) {
            Toast.makeText(this, t("Preparing share..."), Toast.LENGTH_SHORT).show();
            worker.execute(() -> {
                File target = null;
                String error = null;
                try {
                    File folder = new File(getCacheDir(), "remote-share");
                    if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create cache");
                    target = safeInboundTarget(folder, item.name, "shared-file");
                    remoteDownload(item.path, target.getAbsolutePath(), transferProgress("Share " + item.name), item.size);
                } catch (Exception ex) {
                    error = ex.getMessage();
                }
                File sharedFile = target;
                String finalError = error;
                main.post(() -> {
                    if (finalError != null) {
                        addTransferLog("Remote share download failed: " + finalError);
                        Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    } else {
                        addTransferLog("Remote share ready: " + item.name);
                        shareLocalFile(item.name, sharedFile);
                    }
                });
            });
            return;
        }
        shareLocalFile(item.name, new File(item.path));
    }

    private void shareLocalFile(String name, File file) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(mimeFor(name));
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Share " + name));
        } catch (Exception ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void renameItem(FileItem item) {
        if (isVirtualView(currentPath)) {
            Toast.makeText(this, t("Open a folder to rename files"), Toast.LENGTH_LONG).show();
            return;
        }
        showInputSheet("Rename", item.name, "Name", "Rename", value -> {
            String next = value.trim();
            if (next.isEmpty()) return;
            if (remote) {
                worker.execute(() -> {
                    try {
                        remoteRename(item.path, remoteChild(parentOf(item), next));
                        main.post(() -> refreshCurrentLocation());
                    } catch (Exception ex) {
                        main.post(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
                    }
                });
            } else if (isDocumentItem(item)) {
                worker.execute(() -> {
                    String error = null;
                    try {
                        Uri renamed = DocumentsContract.renameDocument(getContentResolver(), Uri.parse(item.path), next);
                        if (renamed == null) throw new Exception("Cannot rename");
                    } catch (Exception ex) {
                        error = ex.getMessage();
                    }
                    String finalError = error;
                    main.post(() -> {
                        if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                        refreshCurrentLocation();
                    });
                });
            } else {
                worker.execute(() -> {
                    String error = null;
                    try {
                        renameLocalFileItem(item, next);
                    } catch (Exception ex) {
                        error = ex.getMessage();
                    }
                    String finalError = error;
                    main.post(() -> {
                        if (finalError != null) Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                        else Toast.makeText(this, t("Renamed"), Toast.LENGTH_SHORT).show();
                        refreshCurrentLocation();
                    });
                });
            }
        });
    }

    private void renameLocalFileItem(FileItem item, String nextName) throws Exception {
        File from = new File(item.path);
        File parent = from.getParentFile();
        if (parent == null) throw new Exception(t("Cannot rename"));
        if (nextName.contains("/") || nextName.contains("\\") || nextName.equals(".") || nextName.equals("..")) {
            throw new Exception(t("Cannot rename"));
        }
        File to = new File(parent, nextName);
        if (from.getCanonicalPath().equals(to.getCanonicalPath())) return;
        if (to.exists()) throw new Exception(t("Cannot rename") + ": " + nextName);
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception atomicMoveError) {
            Files.move(from.toPath(), to.toPath());
        }
    }

    private void deleteItem(FileItem item) {
        showDangerConfirmSheet("Delete", deleteMessage(Collections.singletonList(item)), "Delete", () -> {
                if (remote) {
                    worker.execute(() -> {
                        try {
                            deleteRemoteRecursive(item);
                            main.post(() -> {
                                addTransferLog("Deleted: " + item.name);
                                Toast.makeText(this, t("Deleted") + ": " + item.name, Toast.LENGTH_SHORT).show();
                                refreshCurrentLocation();
                            });
                        } catch (Exception ex) {
                            main.post(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    });
                } else {
                    if (isDocumentItem(item)) {
                        worker.execute(() -> {
                            try {
                                DocumentsContract.deleteDocument(getContentResolver(), Uri.parse(item.path));
                                main.post(() -> {
                                    addTransferLog("Deleted: " + item.name);
                                    Toast.makeText(this, t("Deleted") + ": " + item.name, Toast.LENGTH_SHORT).show();
                                    refreshCurrentLocation();
                                });
                            } catch (Exception ex) {
                                main.post(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
                            }
                        });
                        return;
                    }
                    File file = new File(item.path);
                    try {
                        deleteRecursive(file);
                        addTransferLog("Deleted: " + item.name);
                        Toast.makeText(this, t("Deleted") + ": " + item.name, Toast.LENGTH_SHORT).show();
                    } catch (Exception ex) {
                        Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
                    }
                    refreshCurrentLocation();
                }
            });
    }

    private void openFile(FileItem item) {
        if (item.path != null && item.path.startsWith("action://")) return;
        if (item.path == null || item.path.isEmpty()) {
            Toast.makeText(this, t("No file path for") + ": " + item.name, Toast.LENGTH_LONG).show();
            return;
        }
        if (item.path.startsWith("recent://")) {
            openRecent(decodeToken(item.path.substring("recent://".length())));
            return;
        }
        addRecent("File", item);
        if (item.path.startsWith("http://") || item.path.startsWith("https://")) {
            openExternalUrl(item.path);
            return;
        }
        if (remote) {
            openRemoteFile(item);
            return;
        }
        if (item.path.startsWith("content://")) {
            openDocumentFile(item);
            return;
        }
        openLocalFile(item);
    }

    private void openExternalUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openDocumentFile(FileItem item) {
        try {
            Uri uri = Uri.parse(item.path);
            if (isGoogleDriveDocumentUri(uri) && !hasPersistedDocumentReadPermission(uri)) {
                showDocumentPermissionExpired(uri, t("Google Drive"));
                return;
            }
            if (isVideo(item.name)) {
                showVideoViewer(item, uri, "content:" + item.path, null);
                return;
            }
            if (isAudio(item.name)) {
                showAudioPlayer(item, uri, "content:" + item.path, audioMetadataSummary(uri, item));
                return;
            }
            Toast.makeText(this, t("Loading..."), Toast.LENGTH_SHORT).show();
            ReadScope reads = beginPreviewRead();
        reads.execute(browseWorker, () -> {
                try {
                    File viewerFile = contentViewerFile(item, uri);
                    postRead(reads, () -> {
                        if (!isFinishing() && !isDestroyed()) showDocumentPreview(item, viewerFile);
                    });
                } catch (Exception ex) {
                    postRead(reads, () -> Toast.makeText(this, documentErrorMessage(ex.getMessage()), Toast.LENGTH_LONG).show());
                }
            });
        } catch (Exception ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showDocumentPreview(FileItem item, File viewerFile) {
        try {
            if (isImage(item.name)) {
                showImageViewer(item, viewerFile);
            } else if (isPdf(item.name)) {
                showPdfViewer(item, viewerFile);
            } else if (isHtml(item.name)) {
                showHtmlViewer(item, viewerFile);
            } else if (isText(item.name)) {
                showTextViewer(item, viewerFile);
            } else if (isOfficeDocument(item.name)) {
                showOfficeViewer(item, viewerFile);
            } else if (isEpub(item.name)) {
                showEpubViewer(item, viewerFile);
            } else if (isCbz(item.name)) {
                showCbzViewer(item, viewerFile);
            } else if (isModel3d(item.name)) {
                openIn3dViewer(viewerFile, item.name);
            } else if (isBlend(item.name)) {
                showBlenderUnavailable(item);
            } else if (isR3dVideo(item.name)) {
                showR3dViewer(item, viewerFile);
            } else if (isArchive(item.name)) {
                showArchiveViewer(item, viewerFile);
            } else {
                showSmartPreview(item, viewerFile);
            }
        } catch (Exception ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private File contentViewerFile(FileItem item, Uri uri) throws Exception {
        File folder = new File(getCacheDir(), "document-preview");
        if (!folder.exists() && !folder.mkdirs()) throw new Exception("Cannot create document cache");
        File target = uniqueTarget(new File(folder, safeFileName(item.name == null || item.name.isEmpty() ? item.path : item.name)));
        try (InputStream in = openReadStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new Exception("Cannot read " + item.name);
            byte[] buffer = new byte[256 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) { ReadScope.checkCurrent(); out.write(buffer, 0, read); }
        } catch (Exception error) { target.delete(); throw error; }
        ReadScope.checkCurrent();
        return target;
    }

    private void openLocalFile(FileItem item) {
        File file = new File(item.path);
        if (!file.exists()) {
            Toast.makeText(this, t("Cannot open") + ": " + item.name, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            File viewerFile = readableViewerFile(item, file);
            if (isImage(item.name)) {
                showImageViewer(item, viewerFile);
            } else if (isVideo(item.name)) {
                showVideoViewer(item, viewerFile);
            } else if (isAudio(item.name)) {
                showAudioPlayer(item, viewerFile);
            } else if (isPdf(item.name)) {
                showPdfViewer(item, viewerFile);
            } else if (isHtml(item.name)) {
                showHtmlViewer(item, viewerFile);
            } else if (isText(item.name)) {
                showTextViewer(item, viewerFile);
            } else if (isOfficeDocument(item.name)) {
                showOfficeViewer(item, viewerFile);
            } else if (isEpub(item.name)) {
                showEpubViewer(item, viewerFile);
            } else if (isCbz(item.name)) {
                showCbzViewer(item, viewerFile);
            } else if (isModel3d(item.name)) {
                openIn3dViewer(viewerFile, item.name);
            } else if (isBlend(item.name)) {
                showBlenderUnavailable(item);
            } else if (isR3dVideo(item.name)) {
                showR3dViewer(item, viewerFile);
            } else if (isArchive(item.name)) {
                showArchiveViewer(item, viewerFile);
            } else {
                showSmartPreview(item, viewerFile);
            }
        } catch (Exception ex) {
            if (isStorageAccessError(ex)) showFileAccessError(item, ex.getMessage());
            else Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private File readableViewerFile(FileItem item, File file) throws Exception {
        if (canOpenForRead(file)) return file;
        Uri uri = findFileContentUri(item);
        if (uri == null) throw new Exception("Storage access blocked for " + item.name);
        File folder = new File(getCacheDir(), "local-preview");
        if (!folder.exists() && !folder.mkdirs()) throw new Exception("Cannot create preview cache");
        File target = uniqueTarget(new File(folder, item.name == null || item.name.trim().isEmpty() ? file.getName() : item.name));
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new Exception("Storage access blocked for " + item.name);
            byte[] buffer = new byte[128 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        }
        addTransferLog("Prepared local preview: " + target.getName());
        return target;
    }

    private boolean canOpenForRead(File file) {
        try (InputStream ignored = new FileInputStream(file)) {
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean isStorageAccessError(Exception ex) {
        String message = ex.getMessage();
        return message != null && (message.contains("Storage access blocked") || message.contains("EACCES") || message.contains("Permission denied") || message.contains("no access"));
    }

    private void showFileAccessError(FileItem item, String detail) {
        StringBuilder message = new StringBuilder();
        message.append(t("FILNIO cannot read this file with the current Android storage permission.")).append("\n\n");
        message.append(item.name).append('\n');
        if (item.path != null) message.append(item.path).append('\n');
        message.append("\n").append(t(Build.VERSION.SDK_INT < 30 ? "Allow reading and changing files"
            : "Documents in shared storage usually require all-files access on this Android version."));
        if (detail != null && !detail.trim().isEmpty()) message.append("\n\n").append(detail);
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Details", message.toString(), "view", () -> showInfoSheet("File access blocked", message.toString(), () -> copyPlainText("FILNIO access", message.toString()))));
        actions.add(new MoreAction("Permissions", "Review current Android access", "view storage", this::showPermissionStatus));
        if (Build.VERSION.SDK_INT >= 30) {
            actions.add(new MoreAction("All-files", "Open Android all-files settings", "settings storage", this::openAllFilesSettings));
        } else {
            actions.add(new MoreAction("Allow file access", "Allow reading and changing files", "settings storage", this::showLegacyStorageAccess));
        }
        showActionList("File access blocked", actions);
    }

    private void openRemoteFile(FileItem item) {
        if (isBlend(item.name)) {
            // PCでGLBに変換して端末側でレンダリングする。失敗時はPC側レンダリングに戻す。
            showBlendIn3d(item);
            return;
        }
        if (isImage(item.name)) {
            if (bottomStatus != null) bottomStatus.setText(t("Opening") + " " + item.name);
            showImageViewer(item, null);
            return;
        }
        if (isVideo(item.name)) {
            openRemotePlayable(item, true);
            return;
        }
        if (isAudio(item.name)) {
            openRemotePlayable(item, false);
            return;
        }
        if (isR3dVideo(item.name)) {
            openRemoteR3dPreview(item);
            return;
        }
        if (bottomStatus != null) bottomStatus.setText(t("Preparing preview") + " " + item.name);
        addTransferLog("Remote preview preparing: " + item.name);
        ReadScope reads = beginPreviewRead();
        reads.execute(browseWorker, () -> {
            File target = uniqueTarget(new File(new File(getCacheDir(), "remote-preview"), item.name));
            String error = null;
            try {
                File parent = target.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("Cannot create cache");
                remoteDownload(item.path, target.getAbsolutePath(), transferProgress("Preview " + item.name), item.size);
            } catch (Exception ex) {
                target.delete();
                error = ex.getMessage();
            }
            String finalError = error;
            postRead(reads, () -> {
                if (finalError != null) {
                    addTransferLog("Remote preview download failed: " + finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                queueCacheTrim();
                addTransferLog("Remote preview ready: " + item.name);
                if (bottomStatus != null) bottomStatus.setText(t("Preview ready") + " " + item.name);
                if (isCbz(item.name) || isPdf(item.name) || isEpub(item.name)) {
                    showDocumentPreview(item, target);
                } else {
                    openLocalFile(new FileItem(item.name, target.getAbsolutePath(), false, target.length(), target.lastModified()));
                }
            });
        });
    }

    private void openRemotePlayable(FileItem item, boolean video) {
        long openToken = ++remotePlaybackOpenToken;
        if (bottomStatus != null) bottomStatus.setText(t("Opening") + " " + item.name);
        addTransferLog((video ? "Remote video open: " : "Remote audio open: ") + item.name);
        playbackWorker.execute(() -> {
            Uri uri = null;
            String error = null;
            try {
                uri = remoteStreamUri(item);
            } catch (Exception ex) {
                error = ex.getMessage();
                Log.w(TAG, "Remote media URI registration failed: " + ex.getClass().getSimpleName());
            }
            Uri finalUri = uri;
            String finalError = error;
            main.post(() -> {
                if (openToken != remotePlaybackOpenToken) return;
                if (finalError != null || finalUri == null) {
                    addTransferLog((video ? "Remote video open failed: " : "Remote audio open failed: ") + finalError);
                    Toast.makeText(this, finalError == null ? t("Cannot play") : finalError, Toast.LENGTH_LONG).show();
                    return;
                }
                if (video) showVideoViewer(item, finalUri, "sftp:" + item.path, null);
                else showAudioPlayer(item, finalUri, "sftp:" + item.path, audioMetadataSummary(item));
            });
        });
    }

    private Dialog viewerDialog(String name) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle(name);
        applyViewerWindow(dialog, Color.BLACK);
        dialog.setOnShowListener(d -> applyViewerWindow(dialog, Color.BLACK));
        return dialog;
    }

    private Dialog viewerDialog(String name, int backgroundColor) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_NoTitleBar_Fullscreen);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle(name);
        applyViewerWindow(dialog, backgroundColor);
        dialog.setOnShowListener(d -> applyViewerWindow(dialog, backgroundColor));
        return dialog;
    }

    private void applyViewerWindow(Dialog dialog, int backgroundColor) {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(backgroundColor));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false);
        }
        window.addFlags(
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
        );
        window.setStatusBarColor(backgroundColor);
        window.setNavigationBarColor(backgroundColor);
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        window.setWindowAnimations(0);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    }

    private int mediaViewerChromeColor() {
        return Ui.dark(this) ? Color.argb(214, 30, 35, 37) : Color.argb(188, 92, 104, 98);
    }

    private int mediaViewerMutedTextColor() {
        return Ui.dark(this) ? Color.rgb(190, 198, 204) : Color.rgb(224, 230, 234);
    }

    private void setViewerBarsVisible(View topBar, View bottomBar, boolean visible) {
        animateViewerBar(topBar, visible);
        animateViewerBar(bottomBar, visible);
    }

    private void animateViewerBar(View view, boolean visible) {
        if (view == null) return;
        view.animate().cancel();
        if (visible) {
            view.setVisibility(View.VISIBLE);
            view.setAlpha(0f);
            view.animate().alpha(1f).setDuration(120).start();
        } else {
            view.animate().alpha(0f).setDuration(100).withEndAction(() -> {
                if (view.getAlpha() <= 0.05f) view.setVisibility(View.GONE);
            }).start();
        }
    }

    private void attachViewerSwipeDownToDismiss(Dialog dialog, View target, String label) {
        if (dialog == null || target == null) return;
        target.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            boolean dragging;
            boolean horizontalGesture;
            View decor;

            @Override public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        dragging = false;
                        horizontalGesture = false;
                        Window window = dialog.getWindow();
                        decor = window == null ? null : window.getDecorView();
                        if (decor != null) decor.animate().cancel();
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        float absDx = Math.abs(dx);
                        float absDy = Math.abs(dy);
                        if (!dragging && absDx > dp(16) && absDx >= absDy) {
                            horizontalGesture = true;
                            return false;
                        }
                        if (!horizontalGesture && !dragging && dy > dp(140) && absDy > absDx * 3.0f) dragging = true;
                        if (!dragging) return false;
                        float offset = Math.min(Math.max(0, dy), dp(360));
                        if (decor != null) {
                            decor.setTranslationY(offset * 0.56f);
                            decor.setAlpha(Math.max(0.62f, 1f - offset / dp(520)));
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!dragging) {
                            if (event.getActionMasked() == MotionEvent.ACTION_UP && !horizontalGesture) view.performClick();
                            return false;
                        }
                        float total = event.getRawY() - downY;
                        float totalX = event.getRawX() - downX;
                        if (total > dp(220) && Math.abs(total) > Math.abs(totalX) * 3.0f) {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            dialog.dismiss();
                        } else if (decor != null) {
                            decor.animate().translationY(0).alpha(1f).setDuration(130).start();
                        }
                        dragging = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
        target.setContentDescription(t("Swipe down to close") + ": " + safe(label));
    }

    private void revokeRemoteStream(FileItem item) {
        if (item != null && remoteStreamServer != null) remoteStreamServer.revoke(item.path);
    }

    private void closeRemoteStreamServer() {
        synchronized (remoteStreamServerLock) {
            if (remoteStreamServer != null) {
                remoteStreamServer.close();
                remoteStreamServer = null;
            }
        }
    }

    private Uri remoteStreamUri(FileItem item) throws IOException {
        synchronized (remoteStreamServerLock) {
            if (remoteStreamServer == null || remoteStreamServer.isClosed()) {
                remoteStreamServer = new RemoteStreamServer(remoteStreamItems, new RemoteStreamServer.Delegate() {
                @Override public String mimeFor(String name) {
                    return MainActivity.this.mimeFor(name);
                }

                @Override public FileItem itemWithSize(FileItem streamItem) {
                    return remoteStreamItemWithSize(streamItem);
                }

                @Override public void copyRange(FileItem streamItem, OutputStream output, long start, long length) throws Exception {
                    copyRemoteStreamRange(streamItem, output, start, length);
                }

                @Override public boolean isExpectedClose(Throwable ex) {
                    return isExpectedRemoteStreamClose(ex);
                }

                @Override public void onFailure(FileItem streamItem, Exception ex) {
                    handleRemoteStreamFailure(streamItem, ex);
                }
                });
            }
            return remoteStreamServer.register(item);
        }
    }

    private boolean isExpectedRemoteStreamClose(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            String message = cursor.getMessage();
            if (message != null) {
                String clean = message.toLowerCase(Locale.US);
                if (clean.contains("broken pipe")
                    || clean.contains("pipe closed")
                    || clean.contains("connection reset")
                    || clean.contains("socket closed")
                    || clean.contains("stream closed")
                    || clean.contains("unexpected end of stream")) return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private void copyRemoteStreamRange(FileItem item, OutputStream output, long start, long length) throws Exception {
        if (ReadScope.current() != null) {
            scopedRemoteRead(client -> { client.copyRange(item.path, output, start, length); return null; });
            return;
        }
        Exception failure = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                RemoteClient client = streamRemoteClient();
                synchronized (client) {
                    client.copyRange(item.path, output, start, length);
                    return;
                }
            } catch (Exception ex) {
                if (isExpectedRemoteStreamClose(ex)) throw ex;
                failure = ex;
                if (!isTransientRemoteFailure(ex)) throw ex;
                pauseRemoteThumbnails();
                closeStreamRemoteClient();
                Log.w(TAG, "Remote stream range failed, retrying: " + ex.getClass().getSimpleName());
                if (attempt < 2) {
                    try {
                        Thread.sleep(220L * (attempt + 1));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw interrupted;
                    }
                }
            }
        }
        throw failure == null ? new IOException("Cannot stream remote file") : failure;
    }

    private FileItem remoteStreamItemWithSize(FileItem item) {
        if (item == null || item.size > 0 || item.path == null || item.path.isEmpty()) return item;
        try {
            if (ReadScope.current() != null) return remoteStat(item.path);
            RemoteClient client = streamRemoteClient();
            synchronized (client) {
                FileItem stat = client.stat(item.path);
                if (stat != null && stat.size > 0) return new FileItem(
                    item.name == null || item.name.isEmpty() ? stat.name : item.name,
                    item.path,
                    item.directory,
                    stat.size,
                    stat.modified > 0 ? stat.modified : item.modified
                );
            }
        } catch (Exception ignored) {
        }
        return item;
    }

    private boolean handleBookPageTap(double fraction, boolean rtl, RecyclerView pager, int[] current) {
        int delta = BookTapNavigation.pageDelta(fraction, rtl);
        if (delta == 0) return false;
        RecyclerView.Adapter<?> adapter = pager.getAdapter();
        int target = current[0] + delta;
        if (adapter != null && pager.getScrollState() == RecyclerView.SCROLL_STATE_IDLE
                && target >= 0 && target < adapter.getItemCount()) {
            pager.smoothScrollToPosition(target);
        }
        return true;
    }

    private void showImageViewer(FileItem item, File file) {
        showImageViewer(item, file, null, null, "");
    }

    private void showImageViewer(FileItem item, File file, List<FileItem> bookPages, FileItem bookFolder, String bookPositionKey) {
        showImageViewer(item, file, bookPages, bookFolder, bookPositionKey, bookFolder != null ? bookFolder : item);
    }

    private void showImageViewer(FileItem item, File file, List<FileItem> bookPages, FileItem bookFolder, String bookPositionKey, FileItem readingItem) {
        cancelThumbnailReads();
        browserReads.cancel();
        ImagePagerSession session = new ImagePagerSession();
        activeImageSession = session;
        session.bookMode = bookshelfMode || (bookPages != null && bookFolder == null);
        session.bookPositionKey = safe(bookPositionKey);
        session.remoteSession = remote && (bookPages == null || bookFolder != null);
        session.rtl = prefs().getBoolean(PREF_IMAGE_RTL, false);
        session.autoNextFolder = prefs().getBoolean(PREF_IMAGE_AUTO_NEXT_FOLDER, false);
        session.slideshowSecs = Math.max(2, prefs().getInt(PREF_IMAGE_SLIDESHOW_SECS, 3));
        List<FileItem> images = new ArrayList<>();
        for (FileItem candidate : bookPages == null ? visibleEntries(lastEntries) : bookPages) {
            if (candidate.directory || candidate.path == null || candidate.name == null) continue;
            if (candidate.path.startsWith("action://") || candidate.path.startsWith("http://") || candidate.path.startsWith("https://")) continue;
            if (isImage(candidate.name)) images.add(candidate);
        }
        boolean listed = false;
        int startIndex = 0;
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).path.equals(item.path)) {
                startIndex = i;
                listed = true;
                break;
            }
        }
        if (!listed) {
            images.clear();
            if (file != null) {
                images.add(new FileItem(item.name, file.getAbsolutePath(), false, file.length(), file.lastModified()));
                session.remoteSession = false;
            } else {
                images.add(item);
            }
            startIndex = 0;
        }
        if (!session.bookPositionKey.isEmpty() && !images.isEmpty()) {
            startIndex = Math.max(0, Math.min(images.size() - 1, restoreMediaPagePosition(session.bookPositionKey)));
        }
        session.source = session.remoteSession ? mediaSource() : "local";
        session.pages.addAll(images);
        session.shelfBook = readingItem;
        session.shelfIdentity = bookIdentity(readingItem);
        session.shelfAncestors = shelfAncestors(readingItem);
        session.shelfParentTitle = title == null ? "" : title.getText().toString();
        if (session.bookMode) {
            BookProgressStore.Entry saved = shelfStore().get(session.shelfIdentity, readingItem);
            // Resuming a nested volume from its ancestor shelf must keep the series name.
            if (saved != null && !saved.parentTitle.isEmpty() && lastEntries.stream().noneMatch(entry -> entry.path.equals(readingItem.path)))
                session.shelfParentTitle = saved.parentTitle;
            if (saved != null && !saved.opened) startIndex = 0;
            rememberImageReading(session, startIndex);
        }
        if (file != null && listed) session.resolvedFiles.put(item.path, file);
        String folder = currentPath == null ? "" : currentPath;
        if (folder.isEmpty() || isVirtualView(folder) || folder.startsWith("content://")) folder = "";
        session.folderPath = bookFolder != null ? bookFolder.path : bookPages != null ? "" : listed ? folder : "";
        session.folderLabel = bookFolder != null ? bookFolder.name : title != null && title.getText() != null ? title.getText().toString() : "";
        session.canBrowseFolders = listed && !session.folderPath.isEmpty() && !session.folderPath.startsWith("content://") && !resultView;

        int readerBackground = Ui.dark(this) ? Color.rgb(24, 27, 31) : Color.rgb(247, 240, 225);
        int readerForeground = Ui.dark(this) ? Color.rgb(229, 231, 235) : Color.rgb(58, 47, 38);
        Dialog dialog = session.bookMode ? viewerDialog(item.name, readerBackground) : viewerDialog(item.name);
        Window viewerWindow = dialog.getWindow();
        if (viewerWindow != null) viewerWindow.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(session.bookMode ? readerBackground : Color.BLACK);

        RecyclerView pager = new RecyclerView(this);
        activeImagePager = pager;
        LinearLayoutManager pagerLayout = new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false);
        pager.setLayoutManager(pagerLayout);
        pager.setLayoutDirection(session.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        pager.setItemViewCacheSize(1);
        PagerSnapHelper snapHelper = new PagerSnapHelper();
        snapHelper.attachToRecyclerView(pager);
        frame.addView(pager, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), dp(8) + statusBarHeight(), dp(4), dp(8));
        topBar.setBackgroundColor(session.bookMode ? readerBackground : mediaViewerChromeColor());
        TextView nameView = label(item.name, 14, true);
        nameView.setTextColor(session.bookMode ? readerForeground : Color.WHITE);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        TextView counterView = label("", 13, false);
        counterView.setTextColor(session.bookMode ? readerForeground : mediaViewerMutedTextColor());
        counterView.setPadding(dp(10), 0, dp(10), 0);
        ImageButton closeButton = videoIconButton(R.drawable.ic_filehub_close, t("Close"));
        if (session.bookMode) closeButton.setColorFilter(readerForeground);
        topBar.addView(nameView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(counterView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        topBar.addView(closeButton, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        frame.addView(topBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setPadding(dp(8), dp(6), dp(8), dp(8) + navigationBarHeight());
        bottomBar.setBackgroundColor(session.bookMode ? readerBackground : mediaViewerChromeColor());
        attachViewerSwipeDownToDismiss(dialog, topBar, item.name);
        ImageButton prevButton = videoIconButton(R.drawable.ic_filehub_skip_previous, t("Previous image"));
        ImageButton playButton = videoIconButton(R.drawable.ic_filehub_play, t("Slideshow"));
        ImageButton nextButton = videoIconButton(R.drawable.ic_filehub_skip_next, t("Next image"));
        ImageButton moreActionsButton = videoIconButton(R.drawable.ic_filehub_more_vert, t("More"));
        if (session.bookMode) {
            prevButton.setColorFilter(readerForeground);
            playButton.setColorFilter(readerForeground);
            nextButton.setColorFilter(readerForeground);
            moreActionsButton.setColorFilter(readerForeground);
        }
        SeekBar pageSeek = new SeekBar(this);
        pageSeek.setContentDescription(t("Page scrubber"));
        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.CENTER);
        buttonRow.addView(prevButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        buttonRow.addView(playButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        buttonRow.addView(nextButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        buttonRow.addView(moreActionsButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottomBar.addView(pageSeek, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));
        bottomBar.addView(buttonRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        frame.addView(bottomBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        int[] current = new int[] { startIndex };
        boolean[] seekingPage = new boolean[] {false};
        Runnable[] slideTick = new Runnable[1];
        Runnable[] pageChanged = new Runnable[1];
        Runnable[] advanceToNextFolder = new Runnable[1];
        ImagePageAdapter[] adapterHolder = new ImagePageAdapter[1];

        Runnable toggleBars = () -> {
            boolean visible = topBar.getVisibility() != View.VISIBLE;
            setViewerBarsVisible(topBar, bottomBar, visible);
        };
        Runnable stopSlideshow = () -> {
            session.slideshowOn = false;
            playButton.setImageResource(R.drawable.ic_filehub_play);
            main.removeCallbacks(slideTick[0]);
        };
        Runnable updateHeader = () -> {
            int pos = current[0];
            if (pos < session.pages.size()) {
                FileItem page = session.pages.get(pos);
                nameView.setText(page.name);
                counterView.setText((pos + 1) + " / " + session.pages.size());
            } else {
                nameView.setText(session.folderLabel);
                counterView.setText(session.pages.size() + " / " + session.pages.size());
            }
            int max = Math.max(0, adapterHolder[0] == null ? session.pages.size() - 1 : adapterHolder[0].getItemCount() - 1);
            pageSeek.setMax(max);
            pageSeek.setEnabled(max > 0);
            if (!seekingPage[0]) pageSeek.setProgress(Math.max(0, Math.min(pos, max)));
        };

        advanceToNextFolder[0] = () -> {
            String[] target = session.nextFolder;
            if (target == null || session.advancing) return;
            session.advancing = true;
            session.reads.execute(thumbnailWorker, () -> {
                List<FileItem> nextImages = null;
                try {
                    nextImages = imageEntriesOf(target[0], session.remoteSession);
                } catch (Exception ignored) {
                }
                List<FileItem> finalImages = nextImages;
                postRead(ReadScope.current(), () -> {
                    session.advancing = false;
                    if (!dialog.isShowing()) return;
                    if (finalImages == null || finalImages.isEmpty()) {
                        Toast.makeText(this, t("No next folder with images"), Toast.LENGTH_SHORT).show();
                        if (session.slideshowOn) stopSlideshow.run();
                        return;
                    }
                    int oldCount = session.pages.size();
                    if (session.pipeline != null) session.pipeline.cancel();
                    session.pipeline = null;
                    session.reads = new ReadScope();
                    session.pages.clear();
                    session.pages.addAll(finalImages);
                    session.folderPath = target[0];
                    session.folderLabel = target[1];
                    session.shelfBook = new FileItem(target[1], target[0], true, 0, 0);
                    session.shelfIdentity = bookIdentity(session.shelfBook);
                    if (!session.bookPositionKey.isEmpty()) {
                        session.bookPositionKey = "image-book:" + (session.remoteSession ? safe(remoteLabel) + ":" : "") + target[0];
                    }
                    session.nextFolder = null;
                    session.nextFolderSearched = false;
                    session.resolvedFiles.clear();
                    if (oldCount > 0) adapterHolder[0].notifyItemRangeRemoved(0, oldCount);
                    if (!session.pages.isEmpty()) adapterHolder[0].notifyItemRangeInserted(0, session.pages.size());
                    current[0] = 0;
                    pager.scrollToPosition(0);
                    pageChanged[0].run();
                    Toast.makeText(this, t("Next folder") + ": " + target[1], Toast.LENGTH_SHORT).show();
                    if (session.remoteSession) openRemote(target[0], target[1]);
                    else openLocal(target[0], target[1]);
                });
            });
        };

        pageChanged[0] = () -> {
            updateHeader.run();
            int pos = current[0];
            if (!session.bookPositionKey.isEmpty() && pos < session.pages.size()) saveMediaPagePosition(session.bookPositionKey, pos);
            if (pos < session.pages.size()) rememberImageReading(session, pos);
            if (pos < session.pages.size()) {
                imagePipeline(session).moveTo(pos);
                if (session.slideshowOn) {
                    main.removeCallbacks(slideTick[0]);
                    main.postDelayed(slideTick[0], session.slideshowSecs * 1000L);
                }
            } else if (session.autoNextFolder) {
                ensureNextFolderSearch(session, () -> {
                    if (!dialog.isShowing()) return;
                    if (session.nextFolder != null) advanceToNextFolder[0].run();
                    else if (session.slideshowOn) {
                        stopSlideshow.run();
                        notifyReachedEnd(t("End of slideshow"));
                    }
                });
            } else if (session.slideshowOn) {
                stopSlideshow.run();
            }
        };

        slideTick[0] = () -> {
            if (!session.slideshowOn || !dialog.isShowing()) return;
            if (current[0] >= session.pages.size()) return;
            int next = current[0] + 1;
            if (next < session.pages.size()) {
                pager.smoothScrollToPosition(next);
                return;
            }
            if (session.canBrowseFolders && session.autoNextFolder) {
                ensureNextFolderSearch(session, () -> {
                    if (!dialog.isShowing() || !session.slideshowOn) return;
                    if (session.nextFolder != null) advanceToNextFolder[0].run();
                    else {
                        stopSlideshow.run();
                        notifyReachedEnd(t("End of slideshow"));
                    }
                });
                return;
            }
            stopSlideshow.run();
            notifyReachedEnd(t("End of slideshow"));
        };

        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return;
                View snapView = snapHelper.findSnapView(pagerLayout);
                if (snapView == null) return;
                int pos = pagerLayout.getPosition(snapView);
                if (pos == RecyclerView.NO_POSITION || pos == current[0]) return;
                current[0] = pos;
                pageChanged[0].run();
            }
        });

        ImagePageAdapter adapter = new ImagePageAdapter(session, toggleBars,
            fraction -> handleBookPageTap(fraction, session.rtl, pager, current), advanceToNextFolder,
            () -> {
                current[0] = 0;
                pager.scrollToPosition(0);
                pageChanged[0].run();
            },
            dialog::dismiss);
        adapterHolder[0] = adapter;
        pager.setAdapter(adapter);
        pager.scrollToPosition(startIndex);
        pageSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) counterView.setText((progress + 1) + " / " + Math.max(1, bar.getMax() + 1));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                seekingPage[0] = true;
                if (session.slideshowOn) stopSlideshow.run();
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                seekingPage[0] = false;
                int targetPage = Math.max(0, Math.min(bar.getProgress(), adapter.getItemCount() - 1));
                pager.stopScroll();
                current[0] = targetPage;
                pagerLayout.scrollToPositionWithOffset(targetPage, 0);
                pageChanged[0].run();
            }
        });

        prevButton.setOnClickListener(v -> {
            if (current[0] > 0) pager.smoothScrollToPosition(current[0] - 1);
        });
        nextButton.setOnClickListener(v -> {
            if (current[0] < adapter.getItemCount() - 1) pager.smoothScrollToPosition(current[0] + 1);
        });
        playButton.setOnClickListener(v -> {
            if (session.slideshowOn) {
                stopSlideshow.run();
                return;
            }
            session.slideshowOn = true;
            playButton.setImageResource(R.drawable.ic_filehub_pause);
            main.postDelayed(slideTick[0], session.slideshowSecs * 1000L);
        });
        moreActionsButton.setOnClickListener(v -> {
            FileItem page = current[0] < session.pages.size() ? session.pages.get(current[0]) : item;
            showImagePagerActions(session, page, dialog,
                () -> pager.setLayoutDirection(session.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR));
        });
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            session.reads.cancel();
            viewerPageLoading.clear();
            session.searchWaiters.clear();
            if (activeImageSession == session) { activeImageSession = null; activeImagePager = null; }
            rememberImageReading(session, Math.min(current[0], session.pages.size()-1));
            refreshListAdapters();
            session.slideshowOn = false;
            main.removeCallbacks(slideTick[0]);
            if (!session.bookPositionKey.isEmpty() && current[0] < session.pages.size()) saveMediaPagePosition(session.bookPositionKey, current[0]);
        });

        updateHeader.run();
        imagePipeline(session).moveTo(startIndex);
        dialog.setContentView(frame);
        dialog.show();
    }

    private void showImagePagerActions(ImagePagerSession session, FileItem current, Dialog dialog, Runnable applyDirection) {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Info", fileMeta(current), "view", () -> showFileInfo(current)));
        actions.add(new MoreAction("Share", current.name, "operate share", () -> shareFile(current)));
        actions.add(new MoreAction("Copy path", current.path, "operate copy", () -> copyPath(current)));
        actions.add(new MoreAction("Reading direction", session.rtl ? t("Right to left (book)") : t("Left to right"), "view media", () -> {
            session.rtl = !session.rtl;
            prefs().edit().putBoolean(PREF_IMAGE_RTL, session.rtl).apply();
            applyDirection.run();
            Toast.makeText(this, t("Reading direction") + ": " + (session.rtl ? t("Right to left (book)") : t("Left to right")), Toast.LENGTH_SHORT).show();
        }));
        actions.add(new MoreAction("Auto-advance to next folder", session.autoNextFolder ? "ON" : "OFF", "view media", () -> {
            session.autoNextFolder = !session.autoNextFolder;
            prefs().edit().putBoolean(PREF_IMAGE_AUTO_NEXT_FOLDER, session.autoNextFolder).apply();
            Toast.makeText(this, t("Auto-advance to next folder") + ": " + (session.autoNextFolder ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
        }));
        actions.add(new MoreAction("Slideshow interval", session.slideshowSecs + "s", "view media", () -> {
            int next = session.slideshowSecs >= 8 ? 2 : (session.slideshowSecs >= 5 ? 8 : (session.slideshowSecs >= 3 ? 5 : 3));
            session.slideshowSecs = next;
            prefs().edit().putInt(PREF_IMAGE_SLIDESHOW_SECS, next).apply();
            Toast.makeText(this, t("Slideshow interval") + ": " + next + "s", Toast.LENGTH_SHORT).show();
        }));
        actions.add(new MoreAction("Custom slideshow interval", session.slideshowSecs + "s", "view media", () -> {
            showInputSheet("Custom slideshow interval", String.valueOf(session.slideshowSecs), "Seconds", "Save", value -> {
                int seconds = parsePositiveInt(value, session.slideshowSecs);
                seconds = Math.max(2, Math.min(3600, seconds));
                session.slideshowSecs = seconds;
                prefs().edit().putInt(PREF_IMAGE_SLIDESHOW_SECS, seconds).apply();
                Toast.makeText(this, t("Slideshow interval") + ": " + seconds + "s", Toast.LENGTH_SHORT).show();
            });
        }));
        actions.add(new MoreAction("Reveal in folder", parentOf(current), "places view", () -> {
            dialog.dismiss();
            revealInFolder(current);
        }));
        actions.add(new MoreAction("Delete", "Permanently remove this item", "operate delete", () -> {
            dialog.dismiss();
            deleteItem(current);
        }));
        showActionList(current.name, actions);
    }

    private void ensureNextFolderSearch(ImagePagerSession session, Runnable onDone) {
        if (!session.canBrowseFolders || session.nextFolderSearched) {
            if (onDone != null) main.post(onDone);
            return;
        }
        if (onDone != null) session.searchWaiters.add(onDone);
        if (session.nextFolderSearching) return;
        session.nextFolderSearching = true;
        session.reads.execute(thumbnailWorker, () -> {
            String[] found = null;
            try {
                found = findNextImageFolder(session.folderPath, session.remoteSession);
            } catch (Exception ignored) {
            }
            String[] finalFound = found;
            postRead(ReadScope.current(), () -> {
                session.nextFolder = finalFound;
                session.nextFolderSearched = true;
                session.nextFolderSearching = false;
                List<Runnable> waiters = new ArrayList<>(session.searchWaiters);
                session.searchWaiters.clear();
                for (Runnable waiter : waiters) waiter.run();
            });
        });
    }

    private String[] findNextImageFolder(String folderPath, boolean remoteSession) throws Exception {
        if (remoteSession) {
            String parent = remoteParent(folderPath);
            if (parent == null || parent.isEmpty() || parent.equals(folderPath)) return null;
            List<FileItem> dirs = new ArrayList<>();
            for (FileItem entry : remoteList(parent)) {
                if (entry.directory) dirs.add(entry);
            }
            Collections.sort(dirs, this::compareItems);
            int index = indexOfPath(dirs, folderPath);
            if (index < 0) return null;
            int scanned = 0;
            for (int i = index + 1; i < dirs.size() && scanned < 12; i++, scanned++) {
                FileItem dir = dirs.get(i);
                int count = 0;
                try {
                    for (FileItem child : remoteList(dir.path)) {
                        if (!child.directory && isImage(child.name)) count++;
                    }
                } catch (Exception ignored) {
                    continue;
                }
                if (count > 0) return new String[] { dir.path, dir.name, String.valueOf(count) };
            }
            return null;
        }
        File folder = new File(folderPath);
        File parent = folder.getParentFile();
        if (parent == null) return null;
        File[] children = parent.listFiles();
        if (children == null) return null;
        List<FileItem> dirs = new ArrayList<>();
        for (File child : children) {
            if (child.isDirectory()) dirs.add(new FileItem(child.getName(), child.getAbsolutePath(), true, 0, child.lastModified()));
        }
        Collections.sort(dirs, this::compareItems);
        int index = indexOfPath(dirs, folder.getAbsolutePath());
        if (index < 0) return null;
        int scanned = 0;
        for (int i = index + 1; i < dirs.size() && scanned < 60; i++, scanned++) {
            File dir = new File(dirs.get(i).path);
            File[] files = dir.listFiles();
            if (files == null) continue;
            int count = 0;
            for (File child : files) {
                if (child.isFile() && isImage(child.getName())) count++;
            }
            if (count > 0) return new String[] { dir.getAbsolutePath(), dir.getName(), String.valueOf(count) };
        }
        return null;
    }

    private int indexOfPath(List<FileItem> items, String path) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).path.equals(path)) return i;
        }
        return -1;
    }

    private List<FileItem> imageEntriesOf(String folderPath, boolean remoteSession) throws Exception {
        List<FileItem> images = new ArrayList<>();
        if (remoteSession) {
            for (FileItem entry : remoteList(folderPath)) {
                if (!entry.directory && isImage(entry.name)) images.add(entry);
            }
        } else {
            File[] files = new File(folderPath).listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isFile() && isImage(file.getName())) {
                        images.add(new FileItem(file.getName(), file.getAbsolutePath(), false, file.length(), file.lastModified()));
                    }
                }
            }
        }
        Collections.sort(images, this::compareItems);
        return images;
    }

    private File resolveImagePageFile(ImagePagerSession session, FileItem page) throws Exception {
        Object pageLock = session.pageLocks.computeIfAbsent(page.path, key -> new Object());
        synchronized (pageLock) {
            ReadScope.checkCurrent();
            File seeded = session.resolvedFiles.get(page.path);
            if (seeded != null && seeded.exists()) return seeded;
            if (!page.path.startsWith("content://") && !session.remoteSession) {
                File local = new File(page.path);
                return canOpenForRead(local) ? local : readableViewerFile(page, local);
            }
            File target = viewerPageCacheFile(session, page);
            if (target.exists() && target.length() > 0 && (page.size <= 0 || target.length() == page.size)) return target;
            File part = File.createTempFile(target.getName().substring(0, Math.min(40, target.getName().length())), ".part", target.getParentFile());
            try {
                if (page.path.startsWith("content://")) {
                    try (InputStream in = openReadStream(Uri.parse(page.path)); OutputStream out = new FileOutputStream(part)) {
                        byte[] buffer = new byte[256 * 1024];
                        int count;
                        while ((count = in.read(buffer)) != -1) { ReadScope.checkCurrent(); out.write(buffer, 0, count); }
                    }
                } else remoteDownload(page.path, part.getAbsolutePath(), null, page.size);
                ReadScope.checkCurrent();
                if (page.size > 0 && part.length() != page.size) throw new IOException("Incomplete image page");
                Files.move(part.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                return target;
            } finally { part.delete(); }
        }
    }

    private File viewerPageCacheFile(ImagePagerSession session, FileItem page) throws Exception {
        File folder = new File(getCacheDir(), "viewer-pages");
        Files.createDirectories(folder.toPath());
        return new File(folder, sha1Name(session.pageKey(page)) + ".cache");
    }

    private Bitmap decodeViewerBitmap(File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        int maxSide = Math.min(2560, Math.max(1280, Math.max(metrics.widthPixels, metrics.heightPixels) * 2));
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = ReaderBitmapBudget.sample(bounds.outWidth, bounds.outHeight, Math.max(1L, viewerBitmapCache.maxSize()/20L), maxSide);
        Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
        if (bitmap == null) return null;
        int rotation = viewerExifRotation(file);
        if (rotation != 0) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotation);
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) bitmap.recycle();
            bitmap = rotated;
        }
        return bitmap;
    }

    private int viewerExifRotation(File file) {
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (orientation == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (orientation == ExifInterface.ORIENTATION_ROTATE_270) return 270;
        } catch (Exception ignored) {
        }
        return 0;
    }

    private ReadScope pageReadScope(ImagePagerSession session, FileItem page) {
        return session.pageReads.compute(page.path, (key, existing) -> existing == null || existing.isCancelled()
            ? session.reads.child() : existing);
    }

    private void resumeImagePipeline() {
        if (activeImageSession == null || activeImagePager == null) return;
        int page = ((LinearLayoutManager)activeImagePager.getLayoutManager()).findFirstVisibleItemPosition();
        imagePipeline(activeImageSession).moveTo(Math.max(0, Math.min(activeImageSession.pages.size()-1, page)));
    }

    private ReaderPagePipeline imagePipeline(ImagePagerSession session) {
        if (session.pipeline == null || session.pipeline.isCancelled()) {
            session.pipeline = new ReaderPagePipeline(session.reads, session.pages.size(), readerWorker, readerPrefetchWorker,
                index -> {
                    FileItem page = session.pages.get(index);
                    File resolved = resolveImagePageFile(session, page);
                    Bitmap bitmap = decodeViewerBitmap(resolved);
                    cacheReadCover(session, page, bitmap);
                    return bitmap;
                }, new ReaderPagePipeline.Cache() {
                    public Bitmap get(int index) { return index < session.pages.size() ? viewerBitmapCache.get(session.pageKey(session.pages.get(index))) : null; }
                    public void put(int index, Bitmap bitmap) { if (index < session.pages.size()) viewerBitmapCache.put(session.pageKey(session.pages.get(index)), bitmap); }
                });
        }
        return session.pipeline;
    }

    private final class ImagePageAdapter extends RecyclerView.Adapter<ImagePageAdapter.PageHolder> {
        private static final int TYPE_IMAGE = 0;
        private static final int TYPE_END = 1;
        private final ImagePagerSession session;
        private final Runnable onTap;
        private final java.util.function.DoublePredicate onPageTap;
        private final Runnable[] onAdvance;
        private final Runnable onRestart;
        private final Runnable onClose;

        ImagePageAdapter(ImagePagerSession session, Runnable onTap, java.util.function.DoublePredicate onPageTap, Runnable[] onAdvance, Runnable onRestart, Runnable onClose) {
            this.session = session;
            this.onTap = onTap;
            this.onPageTap = onPageTap;
            this.onAdvance = onAdvance;
            this.onRestart = onRestart;
            this.onClose = onClose;
        }

        @Override
        public int getItemCount() {
            return session.pages.size() + (session.canBrowseFolders ? 1 : 0);
        }

        @Override
        public int getItemViewType(int position) {
            return position >= session.pages.size() ? TYPE_END : TYPE_IMAGE;
        }

        @Override
        public PageHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == TYPE_END) {
                ScrollView scroll = new ScrollView(MainActivity.this);
                scroll.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.MATCH_PARENT));
                scroll.setFillViewport(true);
                LinearLayout panel = new LinearLayout(MainActivity.this);
                panel.setOrientation(LinearLayout.VERTICAL);
                panel.setGravity(Gravity.CENTER);
                panel.setPadding(dp(28), dp(28), dp(28), dp(28));
                scroll.addView(panel, new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.MATCH_PARENT));
                return new PageHolder(scroll, null, null, panel);
            }
            FrameLayout cell = new FrameLayout(MainActivity.this);
            cell.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.MATCH_PARENT));
            ZoomImageView image = new ZoomImageView(MainActivity.this);
            if (session.bookMode) image.setBackgroundColor(Ui.dark(MainActivity.this) ? Color.rgb(24, 27, 31) : Color.rgb(247, 240, 225));
            cell.addView(image, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            TextView status = label("", 13, false);
            status.setTextColor(session.bookMode ? (Ui.dark(MainActivity.this) ? Color.rgb(166, 174, 184) : Color.rgb(111, 92, 72)) : mediaViewerMutedTextColor());
            FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            cell.addView(status, statusParams);
            return new PageHolder(cell, image, status, null);
        }

        @Override
        public void onBindViewHolder(PageHolder holder, int position) {
            if (getItemViewType(position) == TYPE_END) {
                bindEndCard(holder);
                return;
            }
            FileItem page = session.pages.get(position);
            if (page.path == null) {
                holder.bindPath = "";
                holder.image.setImageDrawable(null);
                holder.status.setVisibility(View.VISIBLE);
                holder.status.setText(t("Image failed to load"));
                return;
            }
            holder.bindPath = page.path;
            holder.image.onSingleTap = onTap;
            holder.image.onPageTap = session.bookMode ? onPageTap : null;
            holder.image.onSwipeDown = null;
            Bitmap cached = viewerBitmapCache.get(session.pageKey(page));
            if (cached != null) {
                holder.image.setBitmapFit(cached);
                holder.status.setVisibility(View.GONE);
                return;
            }
            holder.image.setImageDrawable(null);
            holder.status.setVisibility(View.VISIBLE);
            holder.status.setText(t("Loading image..."));
            imagePipeline(session).request(position, (bitmap, error) -> {
                if (!page.path.equals(holder.bindPath)) return;
                if (bitmap != null) { holder.image.setBitmapFit(bitmap); holder.status.setVisibility(View.GONE); }
                else { holder.status.setVisibility(View.VISIBLE); holder.status.setText(error); }
            });
        }


        private void bindEndCard(PageHolder holder) {
            LinearLayout panel = holder.endPanel;
            panel.removeAllViews();
            TextView heading = label(t("End of folder"), 18, true);
            heading.setTextColor(Color.WHITE);
            heading.setGravity(Gravity.CENTER);
            TextView folderInfo = label(session.folderLabel + "  (" + session.pages.size() + ")", 13, false);
            folderInfo.setTextColor(mediaViewerMutedTextColor());
            folderInfo.setGravity(Gravity.CENTER);
            panel.addView(heading, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            addSpacer(panel, 6);
            panel.addView(folderInfo, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            addSpacer(panel, 18);
            TextView nextStatus = label("", 13, false);
            nextStatus.setTextColor(mediaViewerMutedTextColor());
            nextStatus.setGravity(Gravity.CENTER);
            panel.addView(nextStatus, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            addSpacer(panel, 10);
            Button nextBtn = compactButton(t("Next folder"));
            Button restartBtn = compactButton(t("Back to first image"));
            Button autoBtn = compactButton(t("Auto-advance to next folder") + ": " + (session.autoNextFolder ? "ON" : "OFF"));
            Button closeBtn = compactButton(t("Close"));
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
            buttonParams.topMargin = dp(8);
            panel.addView(nextBtn, buttonParams);
            LinearLayout.LayoutParams restartParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
            restartParams.topMargin = dp(8);
            panel.addView(restartBtn, restartParams);
            LinearLayout.LayoutParams autoParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
            autoParams.topMargin = dp(8);
            panel.addView(autoBtn, autoParams);
            LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
            closeParams.topMargin = dp(8);
            panel.addView(closeBtn, closeParams);
            if (!session.nextFolderSearched) {
                nextStatus.setText(t("Searching next folder..."));
                nextBtn.setEnabled(false);
                nextBtn.setAlpha(0.4f);
                ensureNextFolderSearch(session, () -> notifyItemChanged(session.pages.size()));
            } else if (session.nextFolder == null) {
                nextStatus.setText(t("No next folder with images"));
                nextBtn.setEnabled(false);
                nextBtn.setAlpha(0.4f);
            } else {
                nextStatus.setText(t("Next folder") + ": " + session.nextFolder[1] + "  (" + session.nextFolder[2] + ")");
                nextBtn.setEnabled(true);
                nextBtn.setAlpha(1f);
                nextBtn.setOnClickListener(v -> onAdvance[0].run());
            }
            restartBtn.setOnClickListener(v -> onRestart.run());
            autoBtn.setOnClickListener(v -> {
                session.autoNextFolder = !session.autoNextFolder;
                prefs().edit().putBoolean(PREF_IMAGE_AUTO_NEXT_FOLDER, session.autoNextFolder).apply();
                notifyItemChanged(session.pages.size());
            });
            closeBtn.setOnClickListener(v -> onClose.run());
        }

        final class PageHolder extends RecyclerView.ViewHolder {
            final ZoomImageView image;
            final TextView status;
            final LinearLayout endPanel;
            String bindPath = "";

            PageHolder(View root, ZoomImageView image, TextView status, LinearLayout endPanel) {
                super(root);
                this.image = image;
                this.status = status;
                this.endPanel = endPanel;
            }
        }
    }

    private void showViewerActions(FileItem item) {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Info", fileMeta(item), "view", () -> showFileInfo(item)));
        if (isVideo(item.name)) actions.add(new MoreAction("Video gestures", "Hold 2x, double tap seek, swipe seek, brightness, volume", "media view", () -> showVideoGestureHelp()));
        if (isAudio(item.name)) actions.add(new MoreAction("Playback diagnostics", "Audio, notification, remote stream", "media view", () -> showPlaybackDiagnostics()));
        actions.add(new MoreAction("Share", item.name, "operate share", () -> shareFile(item)));
        actions.add(new MoreAction("Copy path", item.path, "operate copy", () -> copyPath(item)));
        actions.add(new MoreAction("Parent folder", parentOf(item), "places", () -> openPath(parentOf(item), "Parent")));
        actions.add(new MoreAction("Reveal in folder", parentOf(item), "places view", () -> revealInFolder(item)));
        actions.add(new MoreAction("Delete", "Permanently remove this item", "operate delete", () -> deleteItem(item)));
        showActionList(item.name, actions);
    }

    private void showVideoGestureHelp() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Hold screen", "Temporary 2x playback while holding", "media view", () -> {}));
        actions.add(new MoreAction("Double tap left or right", "Seek backward or forward 10 seconds", "media view", () -> {}));
        actions.add(new MoreAction("Swipe horizontally", "Precise seek through the video", "media view", () -> {}));
        actions.add(new MoreAction("Swipe vertically left", "Adjust brightness", "media view", () -> {}));
        actions.add(new MoreAction("Swipe vertically right", "Adjust volume", "media view", () -> {}));
        showActionList("Video gestures", actions);
    }

    private String fileMeta(FileItem item) {
        if (item == null) return "";
        String size = item.directory ? t("Folder") : formatBytesOrZero(item.size);
        String date = item.modified > 0 ? DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(item.modified) : "";
        String base = date.isEmpty() ? size : size + "  " + date;
        return base;
    }

    private FileItem adjacentViewable(FileItem item, int direction, boolean imagesOnly) {
        List<FileItem> visible = visibleEntries(lastEntries);
        int index = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).path.equals(item.path)) {
                index = i;
                break;
            }
        }
        if (index < 0) return null;
        for (int i = index + direction; i >= 0 && i < visible.size(); i += direction) {
            FileItem candidate = visible.get(i);
            if (candidate.directory) continue;
            if (imagesOnly && !isImage(candidate.name)) continue;
            if (!imagesOnly && !(isImage(candidate.name) || isVideo(candidate.name) || isAudio(candidate.name) || isPdf(candidate.name) || isText(candidate.name) || isHtml(candidate.name) || isOfficeDocument(candidate.name) || isEpub(candidate.name))) continue;
            return candidate;
        }
        return null;
    }

    private FileItem adjacentAudio(FileItem item, int direction) {
        return adjacentAudio(item, direction, false);
    }

    private FileItem adjacentAudio(FileItem item, int direction, boolean wrap) {
        List<FileItem> visible = audioQueueFor(item);
        int index = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).path.equals(item.path)) {
                index = i;
                break;
            }
        }
        if (index < 0) return null;
        for (int i = index + direction; i >= 0 && i < visible.size(); i += direction) {
            FileItem candidate = visible.get(i);
            return candidate;
        }
        if (!wrap) return null;
        if (direction > 0) {
            for (FileItem candidate : visible) {
                return candidate;
            }
        } else {
            for (int i = visible.size() - 1; i >= 0; i--) {
                FileItem candidate = visible.get(i);
                return candidate;
            }
        }
        return null;
    }

    private List<FileItem> audioQueueFor(FileItem item) {
        List<FileItem> queue = new ArrayList<>();
        boolean activeHasItem = false;
        for (FileItem candidate : activeAudioQueue) {
            if (!candidate.directory && isAudio(candidate.name)) {
                queue.add(candidate);
                if (candidate.path.equals(item.path)) activeHasItem = true;
            }
        }
        if (activeHasItem) return queue;
        queue.clear();
        for (FileItem candidate : visibleEntries(lastEntries)) {
            if (!candidate.directory && isAudio(candidate.name)) queue.add(candidate);
        }
        boolean hasItem = false;
        for (FileItem candidate : queue) {
            if (candidate.path.equals(item.path)) {
                hasItem = true;
                break;
            }
        }
        if (!hasItem && item != null && !item.directory && isAudio(item.name)) queue.add(item);
        return queue;
    }

    private void enqueueAudio(FileItem item, boolean next) {
        ExoPlayer player = activeAudioPlayer;
        if (player == null) return;
        try {
            Uri uri = isDocumentItem(item) ? Uri.parse(item.path) :
                remote ? remoteStreamUri(item) : Uri.fromFile(new File(item.path));
            int index = next ? player.getCurrentMediaItemIndex() + 1 : player.getMediaItemCount();
            MediaItem media = audioMediaItemForQueueItem(item, uri, index + 1, player.getMediaItemCount() + 1);
            activeAudioQueue.add(index, item);
            player.addMediaItem(index, media);
            clearSelection();
            showAudioQueueEditor();
        } catch (IOException ex) {
            Toast.makeText(this, t("Cannot play") + ": " + item.name, Toast.LENGTH_LONG).show();
        }
    }

    private void resumeAudioQueueIndex(int index) {
        restoreAudioUiFromService();
        if (activeAudioPlayer == null) return;
        ExoPlayer current = audioPlayerFromService();
        PlaybackEngine.resume(current, index);
        updateMiniPlayer();
        updateAudioNotification();
    }

    private void showAudioQueueEditor() {
        restoreAudioUiFromService();
        ExoPlayer player = activeAudioPlayer;
        if (player == null) return;
        RecyclerView tracks = new RecyclerView(this);
        tracks.setLayoutManager(new LinearLayoutManager(this));
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(japaneseUi() ? "再生キュー · " + (player.getCurrentMediaItemIndex()+1) + " / " + player.getMediaItemCount() : "Playback queue")
            .setNeutralButton(japaneseUi() ? (player.isPlaying() ? "一時停止" : "途中から再開") : (player.isPlaying() ? "Pause" : "Resume"),
                (d, which) -> toggleActiveAudioPlayback())
            .setView(tracks).setPositiveButton(t("Close"), null).create();
        androidx.recyclerview.widget.ItemTouchHelper drag = new androidx.recyclerview.widget.ItemTouchHelper(
            new androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
                androidx.recyclerview.widget.ItemTouchHelper.UP | androidx.recyclerview.widget.ItemTouchHelper.DOWN, 0) {
                @Override public boolean isLongPressDragEnabled() { return false; }
                public boolean onMove(RecyclerView list, RecyclerView.ViewHolder from, RecyclerView.ViewHolder to) {
                    int a = from.getBindingAdapterPosition(), b = to.getBindingAdapterPosition();
                    if (a < 0 || b < 0 || activeAudioPlayer != player) return false;
                    activeAudioQueue.add(b, activeAudioQueue.remove(a));
                    player.moveMediaItem(a, b);
                    list.getAdapter().notifyItemMoved(a, b);
                    return true;
                }
                public void onSwiped(RecyclerView.ViewHolder row, int direction) {}
            });
        class TrackRow extends RecyclerView.ViewHolder {
            final Button track, remove;
            final TextView handle;
            TrackRow(LinearLayout row) {
                super(row);
                row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
                row.setGravity(Gravity.CENTER_VERTICAL);
                handle = label("≡", 22, false);
                handle.setGravity(Gravity.CENTER);
                handle.setOnTouchListener((v, e) -> {
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) drag.startDrag(this);
                    return true;
                });
                row.addView(handle, new LinearLayout.LayoutParams(dp(48), dp(48)));
                track = bottomStatusChip("", () -> {
                    int i = getBindingAdapterPosition();
                    if (i >= 0 && activeAudioPlayer == player) {
                        resumeAudioQueueIndex(i);
                        dialog.dismiss();
                    }
                });
                track.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                track.setBackgroundColor(Color.TRANSPARENT);
                track.setStateListAnimator(null);
                row.addView(track, new LinearLayout.LayoutParams(0, dp(48), 1));
                remove = bottomStatusChip("×", () -> {
                    int i = getBindingAdapterPosition();
                    if (i < 0 || activeAudioPlayer != player) return;
                    activeAudioQueue.remove(i);
                    player.removeMediaItem(i);
                    tracks.getAdapter().notifyItemRemoved(i);
                    if (activeAudioQueue.isEmpty()) {
                        PlaybackEngine.clearSavedQueue();
                        dialog.dismiss();
                        stopActiveAudio();
                    }
                });
                remove.setBackgroundColor(Color.TRANSPARENT);
                remove.setStateListAnimator(null);
                row.addView(remove, new LinearLayout.LayoutParams(dp(48), dp(48)));
            }
        }
        tracks.setAdapter(new RecyclerView.Adapter<TrackRow>() {
            public TrackRow onCreateViewHolder(ViewGroup parent, int type) {
                return new TrackRow(new LinearLayout(MainActivity.this));
            }
            public void onBindViewHolder(TrackRow row, int i) {
                FileItem file = activeAudioQueue.get(i);
                boolean current = i == player.getCurrentMediaItemIndex();
                row.track.setText((current ? (player.isPlaying() ? "▶ " : "Ⅱ ") : "") + file.name
                    + (current ? "  " + formatTime(player.getCurrentPosition()) : ""));
                row.track.setContentDescription((current && !player.isPlaying() ? (japaneseUi() ? "途中から再開 " : "Resume ") : "") + file.name);
                row.handle.setContentDescription((japaneseUi() ? "並べ替え " : "Reorder ") + file.name);
                row.remove.setContentDescription((japaneseUi() ? "キューから外す " : "Remove from queue ") + file.name);
            }
            public int getItemCount() { return activeAudioQueue.size(); }
        });
        drag.attachToRecyclerView(tracks);
        dialog.show();
    }

    private void captureAudioQueue(FileItem item) {
        List<FileItem> queue = audioQueueFor(item);
        activeAudioQueue.clear();
        activeAudioQueue.addAll(queue);
    }

    private FileItem adjacentVideo(FileItem item, int direction, boolean wrap) {
        List<FileItem> visible = visibleEntries(lastEntries);
        int index = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).path.equals(item.path)) {
                index = i;
                break;
            }
        }
        if (index < 0) return null;
        int start = index + direction;
        for (int i = start; i >= 0 && i < visible.size(); i += direction) {
            FileItem candidate = visible.get(i);
            if (!candidate.directory && isVideo(candidate.name)) return candidate;
        }
        if (!wrap) return null;
        if (direction > 0) {
            for (FileItem candidate : visible) {
                if (!candidate.directory && isVideo(candidate.name)) return candidate;
            }
        } else {
            for (int i = visible.size() - 1; i >= 0; i--) {
                FileItem candidate = visible.get(i);
                if (!candidate.directory && isVideo(candidate.name)) return candidate;
            }
        }
        return null;
    }

    private FileItem firstAudioInCurrentList() {
        if (!activeAudioQueue.isEmpty()) {
            for (FileItem candidate : activeAudioQueue) {
                if (!candidate.directory && isAudio(candidate.name)) return candidate;
            }
        }
        for (FileItem candidate : visibleEntries(lastEntries)) {
            if (!candidate.directory && isAudio(candidate.name)) return candidate;
        }
        return null;
    }

    private void stopActiveVideo() {
        if (activeVideoStopping) return;
        activeVideoStopping = true;
        revokeRemoteStream(activeVideoItem);
        Dialog dialog = activeVideoDialog;
        ExoPlayer player = activeVideoPlayer;
        Player.Listener listener = activeVideoListener;
        activeVideoDialog = null;
        activeVideoPlayer = null;
        activeVideoListener = null;
        activeVideoItem = null;
        activeVideoPositionKey = "";
        if (player != null) {
            try {
                if (listener != null) player.removeListener(listener);
                player.pause();
                player.stop();
            } catch (Exception ignored) {
            }
        }
        if (dialog != null && dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (Exception ignored) {
            }
        }
        if (player != null) {
            playbackWorker.execute(() -> {
                try {
                    player.release();
                } catch (Exception ignored) {
                }
            });
        }
        releasePlaybackLocks();
        if (activeAudioPlayer == null) clearPlaybackNotificationAndService();
        updateBottomStatus(dataRows(filtered(lastEntries)).size(), dataRows(visibleEntries(lastEntries)).size());
        activeVideoStopping = false;
    }

    private void pauseActiveVideoForBackground() {
        ExoPlayer player = activeVideoPlayer;
        if (player == null) return;
        try {
            if (player.isPlaying()) {
                player.pause();
                if (activeVideoItem != null) updateVideoNotification(activeVideoItem, false);
            }
        } catch (Exception ignored) {
        }
    }

    private void showVideoViewer(FileItem item, File file) {
        showVideoViewer(item, Uri.fromFile(file), mediaPositionKey(file), file);
    }

    @OptIn(markerClass = UnstableApi.class)
    private void showVideoViewer(FileItem item, Uri mediaUri, String positionKey, File previewFile) {
        stopActiveVideo();
        Dialog dialog = viewerDialog(item.name);
        FrameLayout frame = new FrameLayout(this);
        int playerChrome = Ui.dark(this) ? Color.rgb(24, 28, 30) : Color.rgb(72, 82, 76);
        int overlayChrome = Ui.dark(this) ? Color.argb(214, 30, 35, 37) : Color.argb(188, 92, 104, 98);
        int controlChip = Ui.dark(this) ? Color.argb(224, 60, 64, 67) : Color.argb(222, 112, 124, 118);
        int controlText = Color.WHITE;
        frame.setBackgroundColor(playerChrome);

        FrameLayout videoStage = new FrameLayout(this);
        videoStage.setBackgroundColor(playerChrome);
        frame.addView(videoStage, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        PlayerView playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setControllerAutoShow(true);
        playerView.setControllerShowTimeoutMs(3000);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        playerView.setKeepScreenOn(true);
        playerView.setBackgroundColor(playerChrome);
        playerView.setShutterBackgroundColor(playerChrome);
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        videoStage.addView(playerView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        ImageView poster = new ImageView(this);
        poster.setBackgroundColor(playerChrome);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        poster.setImageResource(R.drawable.ic_filehub_play);
        poster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        videoStage.addView(poster, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        thumbnailWorker.execute(() -> {
            Bitmap preview = previewFile != null ? videoPreview(previewFile) : videoPreview(mediaUri);
            if (preview != null) {
                main.post(() -> {
                    if (dialog.isShowing()) poster.setImageBitmap(preview);
                });
            }
        });

        TextView placeholder = label(t("Preparing video") + "\n" + item.name, 14, true);
        placeholder.setTextColor(controlText);
        placeholder.setGravity(Gravity.CENTER);
        placeholder.setBackgroundColor(Ui.dark(this) ? Color.argb(132, 24, 28, 30) : Color.argb(118, 72, 82, 76));
        videoStage.addView(placeholder, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        View gestureLayer = new View(this);
        gestureLayer.setBackgroundColor(Color.TRANSPARENT);
        gestureLayer.setClickable(true);
        gestureLayer.setFocusable(true);
        videoStage.addView(gestureLayer, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), statusBarHeight() + dp(7), dp(10), dp(7));
        topBar.setBackgroundColor(overlayChrome);
        ImageButton close = videoIconButton(R.drawable.ic_filehub_back, "Back");
        TextView status = label(item.name, 15, true);
        status.setTextColor(controlText);
        status.setTextSize(18);
        status.setSingleLine(true);
        ImageButton more = videoIconButton(R.drawable.ic_filehub_more_vert, "More");
        topBar.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        topBar.addView(status, new LinearLayout.LayoutParams(0, dp(48), 1f));
        topBar.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        frame.addView(topBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout controlRows = new LinearLayout(this);
        controlRows.setOrientation(LinearLayout.VERTICAL);
        controlRows.setPadding(0, dp(6), 0, 0);
        controlRows.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout primaryControls = new LinearLayout(this);
        primaryControls.setOrientation(LinearLayout.HORIZONTAL);
        primaryControls.setGravity(Gravity.CENTER);
        LinearLayout transportControls = new LinearLayout(this);
        transportControls.setOrientation(LinearLayout.HORIZONTAL);
        transportControls.setGravity(Gravity.CENTER);
        Button fit = compactButton(t("Fit"));
        fit.setBackground(filledRoundedBg(controlChip, dp(18)));
        fit.setTextColor(controlText);
        ImageButton back = mediaIconButton(R.drawable.ic_filehub_replay_10, "Back 10 seconds", false);
        Button speed = compactButton("1x");
        speed.setBackground(filledRoundedBg(controlChip, dp(18)));
        speed.setTextColor(controlText);
        ImageButton forward = mediaIconButton(R.drawable.ic_filehub_forward_10, "Forward 10 seconds", false);
        Button loop = compactButton(t("Repeat Off"));
        loop.setBackground(filledRoundedBg(controlChip, dp(18)));
        loop.setTextColor(controlText);
        ImageButton prev = mediaIconButton(R.drawable.ic_filehub_skip_previous, "Prev", false);
        ImageButton play = mediaIconButton(R.drawable.ic_filehub_pause, "Pause", true);
        ImageButton next = mediaIconButton(R.drawable.ic_filehub_skip_next, "Next", false);
        ImageButton sound = mediaIconButton(R.drawable.ic_filehub_volume_on, "Sound", false);
        LinearLayout.LayoutParams videoChip = new LinearLayout.LayoutParams(0, dp(shortScreen() ? 50 : 56), 1f);
        videoChip.setMargins(dp(4), dp(2), dp(4), dp(2));
        primaryControls.addView(fit, videoChip);
        LinearLayout.LayoutParams speedChip = new LinearLayout.LayoutParams(0, dp(shortScreen() ? 50 : 56), 1f);
        speedChip.setMargins(dp(4), dp(2), dp(4), dp(2));
        LinearLayout.LayoutParams loopChip = new LinearLayout.LayoutParams(0, dp(shortScreen() ? 50 : 56), 1.35f);
        loopChip.setMargins(dp(4), dp(2), dp(4), dp(2));
        primaryControls.addView(speed, speedChip);
        primaryControls.addView(loop, loopChip);
        int transportSize = shortScreen() ? dp(66) : dp(74);
        LinearLayout.LayoutParams iconCell = new LinearLayout.LayoutParams(transportSize, transportSize);
        iconCell.setMargins(dp(1), dp(1), dp(1), dp(1));
        transportControls.addView(new Space(this), new LinearLayout.LayoutParams(0, transportSize, 1f));
        transportControls.addView(back, iconCell);
        transportControls.addView(prev, new LinearLayout.LayoutParams(transportSize, transportSize));
        transportControls.addView(play, new LinearLayout.LayoutParams(shortScreen() ? dp(96) : dp(108), shortScreen() ? dp(82) : dp(92)));
        transportControls.addView(next, new LinearLayout.LayoutParams(transportSize, transportSize));
        transportControls.addView(forward, new LinearLayout.LayoutParams(transportSize, transportSize));
        transportControls.addView(sound, new LinearLayout.LayoutParams(transportSize, transportSize));
        transportControls.addView(new Space(this), new LinearLayout.LayoutParams(0, transportSize, 1f));
        controlRows.addView(primaryControls, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        controlRows.addView(transportControls, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView gestureBadge = label("", 20, true);
        gestureBadge.setTextColor(controlText);
        gestureBadge.setGravity(Gravity.CENTER);
        gestureBadge.setPadding(dp(22), dp(10), dp(22), dp(10));
        gestureBadge.setBackground(filledRoundedBg(controlChip, dp(28)));
        gestureBadge.setVisibility(View.GONE);
        FrameLayout.LayoutParams gestureParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        videoStage.addView(gestureBadge, gestureParams);

        LinearLayout playbackPanel = new LinearLayout(this);
        playbackPanel.setOrientation(LinearLayout.VERTICAL);
        playbackPanel.setPadding(dp(18), dp(12), dp(18), dp(18));
        playbackPanel.setBackgroundColor(overlayChrome);
        playbackPanel.setVisibility(View.VISIBLE);
        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView elapsed = label("0:00", 12, true);
        elapsed.setTextColor(controlText);
        TextView total = label("0:00", 12, true);
        total.setTextColor(controlText);
        total.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        SeekBar seek = new SeekBar(this);
        seekRow.addView(elapsed, new LinearLayout.LayoutParams(dp(54), dp(32)));
        seekRow.addView(seek, new LinearLayout.LayoutParams(0, dp(32), 1f));
        seekRow.addView(total, new LinearLayout.LayoutParams(dp(54), dp(32)));
        playbackPanel.addView(seekRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        playbackPanel.addView(controlRows, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams controlParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        frame.addView(playbackPanel, controlParams);

        ExoPlayer player = newPlaybackPlayer(false);
        activeVideoPlayer = player;
        activeVideoDialog = dialog;
        activeVideoItem = item;
        activeVideoPositionKey = positionKey == null ? "" : positionKey;
        playerView.setPlayer(player);
        MediaItem.Builder videoItem = new MediaItem.Builder().setUri(mediaUri);
        String videoCacheKey = stableCacheKey(item, mediaUri);
        if (videoCacheKey != null) videoItem.setCustomCacheKey(videoCacheKey);
        player.setMediaItem(videoItem.build());
        startPlaybackKeepAliveService();
        long resumePosition = savedMediaPosition(positionKey);
        int[] speedIndex = new int[] {Math.max(0, Math.min(videoSpeeds.length - 1, videoSpeedIndex))};
        speed.setText(formatSpeed(videoSpeeds[speedIndex[0]]));
        int[] repeatMode = new int[] {videoRepeatMode};
        loop.setText(videoLoopButtonLabel(repeatMode[0]));
        boolean[] userSeeking = new boolean[] {false};
        boolean[] renderedFrame = new boolean[] {false};
        Runnable[] progressUpdater = new Runnable[1];
        progressUpdater[0] = () -> {
            long duration = player.getDuration();
            long position = player.getCurrentPosition();
            if (!userSeeking[0] && duration > 0) seek.setProgress((int) Math.min(1000, position * 1000 / duration));
            elapsed.setText(formatTime(position));
            total.setText(duration > 0 ? formatTime(duration) : "--:--");
            main.postDelayed(progressUpdater[0], 500);
        };
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                long duration = player.getDuration();
                if (duration > 0) elapsed.setText(formatTime(duration * progress / 1000));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                userSeeking[0] = true;
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                long duration = player.getDuration();
                if (duration > 0) player.seekTo(safeVideoSeekTarget(duration * bar.getProgress() / 1000, duration));
                userSeeking[0] = false;
            }
        });
        back.setOnClickListener(v -> player.seekTo(Math.max(0, player.getCurrentPosition() - 10_000)));
        forward.setOnClickListener(v -> {
            long duration = player.getDuration();
            long target = player.getCurrentPosition() + 10_000;
            player.seekTo(safeVideoSeekTarget(target, duration));
        });
        play.setOnClickListener(v -> {
            if (player.isPlaying()) {
                player.pause();
                play.setImageResource(R.drawable.ic_filehub_play);
                play.setContentDescription(t("Play"));
                status.setText(t("Paused") + ": " + item.name);
                updateVideoNotification(item, false);
            } else {
                player.play();
                play.setImageResource(R.drawable.ic_filehub_pause);
                play.setContentDescription(t("Pause"));
                status.setText(item.name);
                updateVideoNotification(item, true);
            }
        });
        int[] fitIndex = new int[] {0};
        int[] resizeModes = new int[] {
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_FILL,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        };
        String[] fitLabels = new String[] {t("Fit"), t("Fill"), t("Zoom")};
        String[] fitIcons = new String[] {t("Fit"), t("Fill"), t("Zoom")};
        fit.setText(fitIcons[fitIndex[0]]);
        fit.setOnClickListener(v -> {
            fitIndex[0] = (fitIndex[0] + 1) % resizeModes.length;
            playerView.setResizeMode(resizeModes[fitIndex[0]]);
            fit.setText(fitIcons[fitIndex[0]]);
            status.setText(item.name + "  " + fitLabels[fitIndex[0]]);
        });
        boolean[] muted = new boolean[] {false};
        sound.setOnClickListener(v -> {
            muted[0] = !muted[0];
            player.setVolume(muted[0] ? 0f : 1f);
            sound.setImageResource(muted[0] ? R.drawable.ic_filehub_volume_off : R.drawable.ic_filehub_volume_on);
            sound.setContentDescription(t(muted[0] ? "Muted" : "Sound"));
            status.setText(item.name + (muted[0] ? "  " + t("Muted") : ""));
        });
        prev.setOnClickListener(v -> {
            FileItem adjacent = adjacentVideo(item, -1, repeatMode[0] == 2);
            if (adjacent != null) {
                dialog.dismiss();
                openFile(adjacent);
            }
        });
        next.setOnClickListener(v -> {
            FileItem adjacent = adjacentVideo(item, 1, repeatMode[0] == 2);
            if (adjacent != null) {
                dialog.dismiss();
                openFile(adjacent);
            }
        });
        Runnable toggleVideoLoop = () -> {
            repeatMode[0] = (repeatMode[0] + 1) % 3;
            videoRepeatMode = repeatMode[0];
            player.setRepeatMode(repeatMode[0] == 1 ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            loop.setText(videoLoopButtonLabel(repeatMode[0]));
            status.setText(item.name + "  " + videoLoopModeLabel(repeatMode[0]));
        };
        loop.setOnClickListener(v -> toggleVideoLoop.run());
        more.setOnClickListener(v -> showViewerActions(item));
        close.setOnClickListener(v -> dialog.dismiss());
        speed.setOnClickListener(v -> {
            speedIndex[0] = (speedIndex[0] + 1) % videoSpeeds.length;
            videoSpeedIndex = speedIndex[0];
            float nextSpeed = videoSpeeds[speedIndex[0]];
            player.setPlaybackSpeed(nextSpeed);
            speed.setText(formatSpeed(nextSpeed));
            status.setText(item.name + "  " + formatSpeed(nextSpeed));
        });
        attachVideoGestureControls(dialog, gestureLayer, topBar, playbackPanel, player, status, gestureBadge, item.name, speedIndex, play);
        Player.Listener videoListener = new Player.Listener() {
            @Override
            public void onVideoSizeChanged(VideoSize videoSize) {
                updateVideoPlaybackLayout(videoStage, playbackPanel, videoSize.width, videoSize.height);
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                updateVideoNotification(item, player.isPlaying());
                if (playbackState == Player.STATE_READY) {
                    play.setImageResource(player.isPlaying() ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
                    play.setContentDescription(t(player.isPlaying() ? "Pause" : "Play"));
                    status.setText(item.name);
                    poster.setVisibility(View.GONE);
                    placeholder.setVisibility(View.GONE);
                    if (resumePosition > 0 && player.getCurrentPosition() < 1000) {
                        long duration = player.getDuration();
                        if (duration <= 0 || resumePosition < duration - 3000) {
                            player.seekTo(resumePosition);
                            Toast.makeText(MainActivity.this, t("Resumed") + " " + formatTime(resumePosition), Toast.LENGTH_SHORT).show();
                        }
                    }
                } else if (playbackState == Player.STATE_BUFFERING) {
                    boolean initialBuffer = !renderedFrame[0] && player.getCurrentPosition() < 1000;
                    status.setText(initialBuffer ? t("Loading") + " " + item.name : item.name);
                    poster.setVisibility(renderedFrame[0] ? View.GONE : View.VISIBLE);
                    placeholder.setVisibility(renderedFrame[0] ? View.GONE : View.VISIBLE);
                } else if (playbackState == Player.STATE_ENDED) {
                    status.setText(t("Ended") + ": " + item.name);
                    playbackPanel.setVisibility(View.VISIBLE);
                    topBar.setVisibility(View.VISIBLE);
                    play.setImageResource(R.drawable.ic_filehub_play);
                    play.setContentDescription(t("Play"));
                    poster.setVisibility(View.VISIBLE);
                    placeholder.setVisibility(View.GONE);
                    if (repeatMode[0] == 2) {
                        FileItem adjacent = adjacentVideo(item, 1, true);
                        if (adjacent != null && !adjacent.path.equals(item.path)) {
                            main.postDelayed(() -> {
                                if (dialog.isShowing()) {
                                    dialog.dismiss();
                                    openFile(adjacent);
                                }
                            }, 300);
                        }
                    } else {
                        player.pause();
                    }
                }
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                play.setImageResource(isPlaying ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
                play.setContentDescription(t(isPlaying ? "Pause" : "Play"));
                updateVideoNotification(item, isPlaying);
                if (isPlaying) {
                    poster.setVisibility(View.GONE);
                    placeholder.setVisibility(View.GONE);
                    status.setText(item.name);
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                status.setText(t("Cannot play") + ": " + item.name + "\n" + error.getErrorCodeName());
                poster.setVisibility(View.VISIBLE);
                placeholder.setVisibility(View.VISIBLE);
                if (safe(positionKey).startsWith("sftp:")) {
                    Toast.makeText(MainActivity.this, t("Disconnected") + ": " + item.name, Toast.LENGTH_LONG).show();
                    stopActiveVideo();
                }
            }

            @Override
            public void onRenderedFirstFrame() {
                renderedFrame[0] = true;
                poster.setVisibility(View.GONE);
                placeholder.setVisibility(View.GONE);
                status.setText(item.name);
            }
        };
        player.addListener(videoListener);
        activeVideoListener = videoListener;
        dialog.setOnDismissListener(d -> {
            revokeRemoteStream(item);
            main.removeCallbacks(progressUpdater[0]);
            saveMediaPosition(positionKey, player.getCurrentPosition(), player.getDuration());
            if (activeVideoPlayer == player) {
                activeVideoPlayer = null;
                activeVideoListener = null;
                activeVideoDialog = null;
                activeVideoItem = null;
                activeVideoPositionKey = "";
            }
            if (!activeVideoStopping) {
                player.removeListener(videoListener);
                player.stop();
                player.release();
                releasePlaybackLocks();
            }
            if (activeAudioPlayer == null) clearPlaybackNotificationAndService();
            updateBottomStatus(dataRows(filtered(lastEntries)).size(), dataRows(visibleEntries(lastEntries)).size());
        });
        dialog.setContentView(frame);
        dialog.show();
        applyViewerWindow(dialog, playerChrome);
        updateVideoNotification(item, false);
        acquirePlaybackLocks();
        player.prepare();
        player.setPlaybackSpeed(videoSpeeds[speedIndex[0]]);
        player.setRepeatMode(repeatMode[0] == 1 ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        player.play();
        main.post(progressUpdater[0]);
    }

    private void attachVideoGestureControls(Dialog dialog, View target, View topBar, LinearLayout playbackPanel, ExoPlayer player, TextView status, TextView gestureBadge, String name, int[] speedIndex, ImageButton playButton) {
        if (target == null || player == null) return;
        final float[] downX = new float[1];
        final float[] downY = new float[1];
        final long[] downAt = new long[1];
        final long[] lastTapAt = new long[] {0};
        final float[] lastTapX = new float[] {0};
        final boolean[] longPressActive = new boolean[] {false};
        final boolean[] verticalAdjusting = new boolean[] {false};
        final boolean[] horizontalSeeking = new boolean[] {false};
        final float[] startVolume = new float[] {1f};
        final float[] startBrightness = new float[] {0.5f};
        final long[] startPosition = new long[] {0};
        final Runnable[] longPress = new Runnable[1];
        target.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX[0] = event.getX();
                    downY[0] = event.getY();
                    downAt[0] = System.currentTimeMillis();
                    longPressActive[0] = false;
                    verticalAdjusting[0] = false;
                    horizontalSeeking[0] = false;
                    startVolume[0] = player.getVolume();
                    Window window = dialog != null ? dialog.getWindow() : null;
                    if (window != null) {
                        float brightness = window.getAttributes().screenBrightness;
                        startBrightness[0] = brightness >= 0f ? brightness : 0.5f;
                    }
                    startPosition[0] = Math.max(0, player.getCurrentPosition());
                    longPress[0] = () -> {
                        longPressActive[0] = true;
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                        player.setPlaybackSpeed(2.0f);
                        if (status != null) status.setText(name + "  2x");
                        showGestureBadge(gestureBadge, "2x  " + t("Hold"));
                    };
                    main.postDelayed(longPress[0], 420);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (longPressActive[0]) return true;
                    float dx = event.getX() - downX[0];
                    float dy = event.getY() - downY[0];
                    if (Math.abs(dx) > dp(24) || Math.abs(dy) > dp(24)) main.removeCallbacks(longPress[0]);
                    if (!verticalAdjusting[0] && Math.abs(dx) > dp(52) && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                        horizontalSeeking[0] = true;
                    }
                    if (horizontalSeeking[0]) {
                        long duration = player.getDuration();
                        long deltaMs = Math.round((dx / Math.max(1f, view.getWidth())) * 90_000f);
                        long targetPosition = Math.max(0, startPosition[0] + deltaMs);
                        targetPosition = safeVideoSeekTarget(targetPosition, duration);
                        player.seekTo(targetPosition);
                        if (status != null) {
                            String prefix = deltaMs >= 0 ? "+" : "";
                            status.setText(name + "  " + prefix + formatTime(Math.abs(deltaMs)) + "  " + formatTime(targetPosition));
                        }
                        showGestureBadge(gestureBadge, (deltaMs >= 0 ? "+" : "-") + formatTime(Math.abs(deltaMs)));
                        return true;
                    }
                    if (!horizontalSeeking[0] && Math.abs(dy) > dp(52) && Math.abs(dy) > Math.abs(dx) * 1.2f) {
                        verticalAdjusting[0] = true;
                        float delta = dy / Math.max(1f, view.getHeight());
                        if (downX[0] < view.getWidth() / 2f) {
                            Window gestureWindow = dialog != null ? dialog.getWindow() : null;
                            float nextBrightness = Math.max(0.05f, Math.min(1f, startBrightness[0] - delta));
                            if (gestureWindow != null) {
                                WindowManager.LayoutParams attrs = gestureWindow.getAttributes();
                                attrs.screenBrightness = nextBrightness;
                                gestureWindow.setAttributes(attrs);
                            }
                            if (status != null) status.setText(name + "  " + t("Brightness") + " " + Math.round(nextBrightness * 100) + "%");
                            showGestureBadge(gestureBadge, t("Brightness") + " " + Math.round(nextBrightness * 100) + "%");
                        } else {
                            float nextVolume = Math.max(0f, Math.min(1f, startVolume[0] - delta));
                            player.setVolume(nextVolume);
                            if (status != null) status.setText(name + "  " + t("Volume") + " " + Math.round(nextVolume * 100) + "%");
                            showGestureBadge(gestureBadge, t("Volume") + " " + Math.round(nextVolume * 100) + "%");
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    main.removeCallbacks(longPress[0]);
                    if (longPressActive[0]) {
                        int index = Math.max(0, Math.min(videoSpeeds.length - 1, speedIndex[0]));
                        player.setPlaybackSpeed(videoSpeeds[index]);
                        if (status != null) status.setText(name + "  " + formatSpeed(videoSpeeds[index]));
                        hideGestureBadgeSoon(gestureBadge);
                        return true;
                    }
                    if (horizontalSeeking[0]) {
                        hideGestureBadgeSoon(gestureBadge);
                        return true;
                    }
                    if (verticalAdjusting[0]) {
                        hideGestureBadgeSoon(gestureBadge);
                        return true;
                    }
                    float totalDx = event.getX() - downX[0];
                    float totalDy = event.getY() - downY[0];
                    long now = System.currentTimeMillis();
                    boolean tap = now - downAt[0] < 260 && Math.abs(totalDx) < dp(24) && Math.abs(totalDy) < dp(24);
                    if (tap) {
                        view.performClick();
                        boolean doubleTap = now - lastTapAt[0] < 320 && Math.abs(event.getX() - lastTapX[0]) < dp(96);
                        lastTapAt[0] = now;
                        lastTapX[0] = event.getX();
                        if (doubleTap) {
                            long delta = event.getX() < view.getWidth() / 2f ? -10_000 : 10_000;
                            long duration = player.getDuration();
                            long targetPosition = safeVideoSeekTarget(player.getCurrentPosition() + delta, duration);
                            player.seekTo(targetPosition);
                            if (status != null) status.setText(name + "  " + (delta < 0 ? "-10s" : "+10s"));
                            showGestureBadge(gestureBadge, delta < 0 ? "-10s" : "+10s");
                            hideGestureBadgeSoon(gestureBadge);
                        } else {
                            if (playbackPanel != null) {
                                boolean showControls = playbackPanel.getVisibility() != View.VISIBLE;
                                playbackPanel.setVisibility(showControls ? View.VISIBLE : View.GONE);
                                if (topBar != null) topBar.setVisibility(showControls ? View.VISIBLE : View.GONE);
                                if (showControls && player.isPlaying()) {
                                    main.postDelayed(() -> {
                                        if (playbackPanel != null && player.isPlaying()) playbackPanel.setVisibility(View.GONE);
                                        if (topBar != null && player.isPlaying()) topBar.setVisibility(View.GONE);
                                    }, 2600);
                                }
                                showGestureBadge(gestureBadge, showControls ? t("Controls") : t("Fullscreen"));
                            }
                            if (status != null) status.setText(name);
                            hideGestureBadgeSoon(gestureBadge);
                        }
                    }
                    return true;
                default:
                    return false;
            }
        });
    }

    private long safeVideoSeekTarget(long targetPosition, long duration) {
        long target = Math.max(0, targetPosition);
        if (duration > 1200) return Math.min(duration - 800, target);
        if (duration > 0) return Math.min(Math.max(0, duration - 1), target);
        return target;
    }

    private void showGestureBadge(TextView badge, String text) {
        if (badge == null) return;
        badge.setText(text);
        badge.setVisibility(View.VISIBLE);
    }

    private void hideGestureBadgeSoon(TextView badge) {
        if (badge == null) return;
        badge.postDelayed(() -> {
            if (badge != null) badge.setVisibility(View.GONE);
        }, 520);
    }

    private void updateVideoPlaybackLayout(FrameLayout stage, LinearLayout playbackPanel, int videoWidth, int videoHeight) {
        if (stage == null || videoWidth <= 0 || videoHeight <= 0) return;
        FrameLayout.LayoutParams params = stage.getLayoutParams() instanceof FrameLayout.LayoutParams
            ? (FrameLayout.LayoutParams) stage.getLayoutParams()
            : new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        params.width = FrameLayout.LayoutParams.MATCH_PARENT;
        params.height = FrameLayout.LayoutParams.MATCH_PARENT;
        params.gravity = Gravity.CENTER;
        params.topMargin = 0;
        params.bottomMargin = 0;
        if (playbackPanel != null) {
            FrameLayout.LayoutParams controls = playbackPanel.getLayoutParams() instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) playbackPanel.getLayoutParams()
                : new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            controls.width = FrameLayout.LayoutParams.MATCH_PARENT;
            controls.height = FrameLayout.LayoutParams.WRAP_CONTENT;
            controls.gravity = Gravity.BOTTOM;
            controls.topMargin = 0;
            controls.bottomMargin = 0;
            playbackPanel.setLayoutParams(controls);
        }
        stage.setLayoutParams(params);
    }

    private Bitmap videoPreview(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            return thumbnailFrame(retriever);
        } catch (Exception ignored) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception ex) {
                Log.d(TAG, "Video preview retriever release failed: " + ex.getClass().getSimpleName());
            }
        }
    }

    private Bitmap remoteVideoPreview(FileItem item) throws Exception {
        return videoPreview(remoteStreamUri(item));
    }

    private Bitmap remoteStreamVideoPreview(FileItem item) throws Exception {
        boolean acquired = false;
        RemoteClient client = null;
        MediaDataSource source = null;
        try {
            remoteVideoPreviewSlot.acquire();
            acquired = true;
            client = connectActiveRemoteClient();
            source = client.openMediaDataSource(item.path);
            if (source != null) return videoPreview(source);
            return remoteVideoPreview(item);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ex;
        } finally {
            if (source != null) {
                try {
                    source.close();
                } catch (Exception ignored) {
                }
            }
            if (client != null) {
                try {
                    client.close();
                } catch (Exception ignored) {
                }
            }
            if (acquired) remoteVideoPreviewSlot.release();
        }
    }

    private Bitmap videoPreview(MediaDataSource source) {
        if (source == null) return null;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(source);
            return thumbnailFrame(retriever);
        } catch (Exception ignored) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private Bitmap videoPreview(Uri uri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            if ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())) {
                retriever.setDataSource(uri.toString(), new java.util.HashMap<>());
            } else {
                retriever.setDataSource(this, uri);
            }
            return thumbnailFrame(retriever);
        } catch (Exception ignored) {
            return null;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private Bitmap thumbnailFrame(MediaMetadataRetriever retriever) {
        if (Build.VERSION.SDK_INT >= 27) {
            int width = parsePositiveInt(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), 0);
            int height = parsePositiveInt(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT), 0);
            int rotation = parsePositiveInt(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION), 0);
            if (rotation == 90 || rotation == 270) {
                int swap = width;
                width = height;
                height = swap;
            }
            if (width > 0 && height > 0) {
                float scale = Math.min((float) dp(260) / width, (float) dp(260) / height);
                int targetWidth = Math.max(1, Math.round(width * Math.min(1f, scale)));
                int targetHeight = Math.max(1, Math.round(height * Math.min(1f, scale)));
                Bitmap frame = retriever.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, targetWidth, targetHeight);
                if (frame == null) frame = retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST, targetWidth, targetHeight);
                if (frame != null) return frame;
            }
        }
        Bitmap frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        if (frame == null) frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST);
        return frame;
    }

    private Button compactButton(String text) {
        Button button = toolbarButton(text);
        button.setTextColor(Color.WHITE);
        button.setTextSize(shortScreen() ? 11 : 12);
        button.setBackground(translucentBg(155, 34, 39, 49, 12));
        button.setStateListAnimator(null);
        button.setElevation(0);
        return button;
    }

    private ImageButton videoIconButton(int iconRes, String description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(iconRes);
        button.setColorFilter(Ui.color(this, Ui.ON_SURFACE));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setPadding(dp(9), dp(9), dp(9), dp(9));
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setContentDescription(t(description));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        return button;
    }

    private void styleAudioButton(Button button) {
        button.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        button.setTextSize(shortScreen() ? 12 : 13);
        button.setAllCaps(false);
        button.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(18)));
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setMinWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setStateListAnimator(null);
        button.setElevation(0);
    }

    private ImageButton mediaIconButton(int iconRes, String description, boolean primary) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(iconRes);
        button.setContentDescription(t(description));
        if (primary) button.setBackground(filledRoundedBg(Ui.color(this, Ui.ON_SURFACE), dp(34)));
        else button.setBackgroundColor(Color.TRANSPARENT);
        button.setColorFilter(primary ? Ui.color(this, Ui.SURFACE) : Ui.color(this, Ui.ON_SURFACE));
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setPadding(dp(primary ? 16 : 12), dp(primary ? 16 : 12), dp(primary ? 16 : 12), dp(primary ? 16 : 12));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        button.setStateListAnimator(null);
        button.setElevation(0);
        return button;
    }

    private void addAudioControl(LinearLayout row, Button button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), 1f);
        params.setMargins(dp(3), dp(3), dp(3), dp(3));
        row.addView(button, params);
    }

    private String formatSpeed(float speed) {
        if (speed == (int) speed) return (int) speed + "x";
        return String.format(Locale.US, "%.2fx", speed).replace(".00", "").replace("0x", "x");
    }

    private String formatTime(long millis) {
        if (millis < 0) millis = 0;
        long totalSeconds = millis / 1000;
        long seconds = totalSeconds % 60;
        long minutes = (totalSeconds / 60) % 60;
        long hours = totalSeconds / 3600;
        if (hours > 0) return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    private long savedMediaPosition(File file) {
        return prefs().getLong(mediaPositionKey(file), 0L);
    }

    private long savedMediaPosition(String key) {
        return prefs().getLong(key, 0L);
    }

    private void saveMediaPosition(File file, long position, long duration) {
        saveMediaPosition(mediaPositionKey(file), position, duration);
    }

    private void saveMediaPosition(String key, long position, long duration) {
        if (position < 5000 || (duration > 0 && position > duration - 5000)) {
            prefs().edit().remove(key).apply();
            return;
        }
        prefs().edit().putLong(key, position).apply();
    }

    private String mediaPositionKey(File file) {
        return PREF_MEDIA_POS_PREFIX + file.getAbsolutePath();
    }

    private synchronized void acquirePlaybackLocks() {
        playbackLockHolders++;
        if (playbackLockHolders > 1) return;
        try {
            if (playbackWakeLock == null) {
                PowerManager power = (PowerManager) playbackContext().getSystemService(Context.POWER_SERVICE);
                if (power != null) playbackWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FILNIO:Playback");
            }
            if (playbackWakeLock != null && !playbackWakeLock.isHeld()) playbackWakeLock.acquire(PLAYBACK_WAKE_LOCK_TIMEOUT_MS);
        } catch (Exception ignored) {
        }
        try {
            if (playbackWifiLock == null) {
                WifiManager wifi = (WifiManager) playbackContext().getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wifi != null) playbackWifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "FILNIO:PlaybackWifi");
            }
            if (playbackWifiLock != null && !playbackWifiLock.isHeld()) playbackWifiLock.acquire();
        } catch (Exception ignored) {
        }
    }

    private synchronized void releasePlaybackLocks() {
        if (playbackLockHolders > 0) playbackLockHolders--;
        if (playbackLockHolders > 0) return;
        releasePhysicalPlaybackLocks();
        main.post(this::queueThumbnailRefresh);
    }

    private synchronized void forceReleasePlaybackLocks() {
        playbackLockHolders = 0;
        releasePhysicalPlaybackLocks();
        main.post(this::queueThumbnailRefresh);
    }

    private void releasePhysicalPlaybackLocks() {
        try {
            if (playbackWakeLock != null && playbackWakeLock.isHeld()) playbackWakeLock.release();
        } catch (Exception ignored) {
        }
        try {
            if (playbackWifiLock != null && playbackWifiLock.isHeld()) playbackWifiLock.release();
        } catch (Exception ignored) {
        }
    }

    private void createAudioNotificationChannel() {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(AUDIO_CHANNEL_ID, "FILNIO playback", NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("FILNIO audio playback");
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(channel);
    }

    /**
     * 音声の通知・ロック画面・メディアボタンは PlaybackService の MediaSession が担当する。
     * 以前はここから自前のMediaStyle通知を出しており、FGSの通知(同一ID 4107)を上書きして
     * フォアグラウンド状態が崩れる／通知が二重管理になる原因だった。UI更新だけ行う。
     */
    private void updateAudioNotification() {
        if (activeAudioItem == null) return;
        rememberActiveAudioSnapshot();
        updateMiniPlayer();
    }

    private void updateVideoNotification(FileItem item, boolean playing) {
        if (item == null || activeAudioItem != null) return;
        if (activeVideoPlayer == null || activeVideoDialog == null || !activeVideoDialog.isShowing()) {
            if (!activeVideoStopping && activeVideoPlayer != null) stopActiveVideo();
            else clearPlaybackNotificationAndService();
            return;
        }
        boolean serviceJustStarted = startPlaybackKeepAliveService();
        if (!ensureAudioNotificationPermission()) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        PendingIntent pendingIntent = videoNotificationIntent("open", 51);
        PendingIntent toggleIntent = videoNotificationIntent("toggle", 52);
        PendingIntent stopIntent = playbackStopServiceIntent();
        Notification.Builder builder = new Notification.Builder(this, AUDIO_CHANNEL_ID);
        builder.setSmallIcon(R.drawable.ic_filehub_video)
            .setContentTitle(item.name)
            .setContentText(t(playing ? "Video playing" : "Video paused"))
            .setContentIntent(pendingIntent)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setPriority(Notification.PRIORITY_DEFAULT)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(new Notification.Action.Builder(playing ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play, t(playing ? "Pause" : "Play"), toggleIntent).build())
            .addAction(new Notification.Action.Builder(R.drawable.ic_filehub_delete, t("Stop"), stopIntent).build());
        builder.setStyle(new Notification.MediaStyle().setShowActionsInCompactView(0, 1));
        manager.notify(AUDIO_NOTIFICATION_ID, builder.build());
        if (serviceJustStarted) main.postDelayed(() -> updateVideoNotification(item, activeVideoPlayer != null && activeVideoPlayer.isPlaying()), 500);
    }

    private boolean ensureAudioNotificationPermission() {
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            promptPlaybackNotificationSettings();
            return false;
        }
        if (Build.VERSION.SDK_INT < 33) return true;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, 104);
        Toast.makeText(this, t("Allow notifications for playback controls"), Toast.LENGTH_LONG).show();
        return false;
    }

    private void promptPlaybackNotificationSettings() {
        if (promptedPlaybackNotificationSettings || isFinishing()) return;
        promptedPlaybackNotificationSettings = true;
        main.post(() -> {
            if (isFinishing()) return;
            List<MoreAction> actions = new ArrayList<>();
            actions.add(new MoreAction("Open settings", t("Notifications are blocked for FILNIO. Allow notifications to show playback controls on the lock screen and notification shade."), "settings", this::openNotificationSettings));
            actions.add(new MoreAction("Later", t("Keep using FILNIO without notification controls for now."), "view", () -> {}));
            showActionList("Playback controls are hidden", actions);
        });
    }

    private void openNotificationSettings() {
        Intent intent = new Intent();
        intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        try {
            startActivity(intent);
        } catch (Exception ex) {
            openAppSettings();
        }
    }

    private PendingIntent audioNotificationIntent(String action, int requestCode) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setData(Uri.parse("filnio://player/audio?action=" + action));
        return PendingIntent.getActivity(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent videoNotificationIntent(String action, int requestCode) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setData(Uri.parse("filnio://player/video?action=" + action + "&type=video"));
        return PendingIntent.getActivity(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent playbackStopServiceIntent() {
        Intent intent = new Intent(this, PlaybackKeepAliveService.class);
        intent.setAction(PlaybackKeepAliveService.ACTION_STOP_PLAYBACK);
        return PendingIntent.getService(this, 43, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /*
     * 撤去済み: Media3 MediaSession（Activity所有） + プラットフォーム android.media.session.MediaSession の二重運用。
     * セッション/通知/メディアボタン/キューは PlaybackService の MediaSession 一本に統合した。
     * 二重にあると通知が2枚出たり、ロック画面がどちらの状態を見るかで挙動が揺れていた。
     */
    private boolean startPlaybackKeepAliveService() {
        if (playbackServiceStarted) return false;
        Intent service = new Intent(this, PlaybackKeepAliveService.class);
        try {
            startForegroundService(service);
            playbackServiceStarted = true;
            return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    private void stopPlaybackKeepAliveService() {
        try {
            stopService(new Intent(this, PlaybackKeepAliveService.class));
        } catch (Exception ignored) {
        }
        playbackServiceStarted = false;
    }

    private void clearAudioNotification() {
        if (activeVideoItem != null && activeVideoPlayer != null) {
            updateVideoNotification(activeVideoItem, activeVideoPlayer.isPlaying());
            return;
        }
        clearPlaybackNotificationAndService();
    }

    private void clearPlaybackNotificationAndService() {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(AUDIO_NOTIFICATION_ID);
        stopPlaybackKeepAliveService();
        if (activeAudioPlayer == null) releaseAllPlaybackSessions();
    }

    private void releaseAllPlaybackSessions() {
    }

    private Context playbackContext() {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                return createAttributionContext("playback");
            } catch (Exception ignored) {
            }
        }
        return this;
    }

    private void configureMediaPlayer(ExoPlayer player, boolean audioOnly) {
        if (player == null) return;
        try {
            player.setWakeMode(C.WAKE_MODE_LOCAL);
        } catch (Exception ignored) {
        }
        try {
            AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(audioOnly ? C.AUDIO_CONTENT_TYPE_MUSIC : C.AUDIO_CONTENT_TYPE_MOVIE)
                .build();
            player.setAudioAttributes(attributes, true);
            player.setHandleAudioBecomingNoisy(true);
        } catch (Exception ignored) {
        }
    }

    /**
     * 音声プレーヤーを PlaybackService から受け取る（無ければサービスを起動して待つ）。
     * プレーヤーの寿命をActivityから切り離すのが目的なので、ここで new はしない。
     */
    /**
     * 音声プレーヤーを取得し、Activity から独立した寿命にする。
     * プレーヤー自体は同期で手に入る（{@link PlaybackEngine}）ので待ちは無い。
     * サービスは通知・ロック画面・メディアボタンと「画面が無くても生き続ける」ための器。
     */
    private ExoPlayer audioPlayerFromService() {
        ExoPlayer player = PlaybackEngine.get(this);
        if (audioControllerFuture == null) {
            androidx.media3.session.SessionToken token = new androidx.media3.session.SessionToken(this,
                new android.content.ComponentName(this, PlaybackService.class));
            audioControllerFuture = new androidx.media3.session.MediaController.Builder(getApplicationContext(), token).buildAsync();
        }
        return player;
    }

    private ExoPlayer newPlaybackPlayer(boolean audioOnly) {
        // 再開閾値は「詰まった後にどれだけ溜め直すか」。3秒だと溜まった直後に再生を始めて
        // すぐまた枯れる往復（＝ぶつぶつ）になるため、10秒溜め直してから再生を再開する。
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                audioOnly ? 20_000 : 30_000,
                audioOnly ? 180_000 : 240_000,
                2_500,
                10_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build();
        ExoPlayer player = new ExoPlayer.Builder(playbackContext())
            .setLoadControl(loadControl)
            // 動画もリモート/Driveはディスクキャッシュ経由（ローカルは素通し）。
            // 一度読んだ範囲は回線が荒れても影響を受けず、見直しは即時になる。
            .setMediaSourceFactory(new DefaultMediaSourceFactory(PlaybackCache.dataSourceFactory(this)))
            .build();
        configureMediaPlayer(player, audioOnly);
        // 詰まり回数・停止秒数を計測（診断画面で前後比較するため）
        (audioOnly ? PlaybackStats.AUDIO : PlaybackStats.VIDEO).attach(player);
        return player;
    }

    private void updateMiniPlayer() {
        if (miniPlayerBar == null) return;
        if (activeAudioItem == null || activeAudioPlayer == null) {
            miniPlayerBar.setVisibility(View.GONE);
            return;
        }
        miniPlayerBar.setVisibility(View.VISIBLE);
        miniPlayerTitle.setText(audioDisplayTitle(activeAudioItem, activeAudioUri, activeAudioMetadata));
        miniPlayerMeta.setText(audioDisplayMeta(activeAudioItem, activeAudioMetadata));
        miniPlayerPlay.setImageResource(activeAudioPlayer.getPlayWhenReady() ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
        miniPlayerPlay.setContentDescription(t(activeAudioPlayer.getPlayWhenReady() ? "Pause" : "Play"));
        if (miniPlayerClose != null) miniPlayerClose.setContentDescription(t("Stop and close"));
    }

    private void showPlaybackDiagnostics() {
        StringBuilder status = new StringBuilder();
        status.append(t("Playback")).append('\n');
        status.append(statusLine("Audio player", activeAudioPlayer != null ? "Active" : "Inactive"));
        status.append(statusLine("Audio dialog", activeAudioDialog != null && activeAudioDialog.isShowing() ? "Showing" : activeAudioDetached ? "Minimized" : "Closed"));
        status.append(statusLine("Audio playing", activeAudioPlayer != null && activeAudioPlayer.isPlaying() ? "Yes" : "No"));
        status.append(statusLine("Audio speed", formatSpeed(audioSpeeds[Math.max(0, Math.min(audioSpeeds.length - 1, audioSpeedIndex))])));
        status.append(statusLine("Audio repeat", loopModeLabel(audioRepeatMode)));
        status.append(statusLine("Current audio", activeAudioItem == null ? "-" : activeAudioItem.name));
        status.append(statusLine("Video player", activeVideoPlayer != null ? "Active" : "Inactive"));
        status.append(statusLine("Video dialog", activeVideoDialog != null && activeVideoDialog.isShowing() ? "Showing" : "Closed"));
        status.append(statusLine("Video playing", activeVideoPlayer != null && activeVideoPlayer.isPlaying() ? "Yes" : "No"));
        status.append(statusLine("Current video", activeVideoPositionKey == null || activeVideoPositionKey.isEmpty() ? "-" : activeVideoPositionKey));
        status.append('\n').append(t("System playback")).append('\n');
        status.append(statusLine("Wake lock", playbackWakeLock != null && playbackWakeLock.isHeld() ? "Held" : "Not held"));
        status.append(statusLine("Wi-Fi lock", playbackWifiLock != null && playbackWifiLock.isHeld() ? "Held" : "Not held"));
        status.append(statusLine("Lock holders", String.valueOf(playbackLockHolders)));
        status.append('\n').append(t("Playback quality")).append('\n');
        status.append(statusLine("Audio stalls", PlaybackStats.AUDIO.summary()));
        status.append(statusLine("Video stalls", PlaybackStats.VIDEO.summary()));
        status.append(statusLine("Media cache", formatBytes(PlaybackCache.usedBytes()) + " · " + PlaybackCache.openSummary()));
        status.append(statusLine("Keep-alive service", playbackServiceStarted ? "Active" : "Inactive"));
        status.append(statusLine("Media session", PlaybackService.session() != null ? "Active (service)" : "Inactive"));
        status.append(statusLine("Audio service", PlaybackService.isRunning() ? "Running" : "Stopped"));
        status.append(statusLine("Notifications", NotificationManagerCompat.from(this).areNotificationsEnabled() ? "Allowed" : "Missing"));
        status.append(statusLine("Battery optimization", isIgnoringBatteryOptimizations() ? "Allowed" : "Missing"));
        status.append('\n').append(t("Remote stream")).append('\n');
        status.append(statusLine("Browser connection", remote && sftp != null && sftp.isConnected() ? "Active" : "Inactive"));
        status.append(statusLine("Stream connection", streamRemoteClient != null && streamRemoteClient.isConnected() ? "Active" : "Inactive"));
        status.append(statusLine("Endpoint", safe(activeRemoteProtocol).toUpperCase(Locale.US) + " " + safe(activeRemoteUser) + "@" + safe(activeRemoteHost) + ":" + activeRemotePort));
        status.append(statusLine("Remote label", remoteLabel == null || remoteLabel.isEmpty() ? "-" : remoteLabel));
        status.append(statusLine("Current path", currentPath == null || currentPath.isEmpty() ? "-" : currentPath));
        status.append(statusLine("Stream registrations", String.valueOf(remoteStreamItems.size())));
        status.append(statusLine("Thumbnail loading", String.valueOf(thumbnailLoading.size())));
        status.append(statusLine("Thumbnail skipped", String.valueOf(thumbnailSkips.size())));
        String report = status.toString();
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Diagnostics", report, "view", () -> showInfoSheet("Playback diagnostics", report, () -> copyPlainText("FILNIO playback diagnostics", report))));
        actions.add(new MoreAction("Stop all playback", t("Close audio, video, notifications, and remote streams"), "media operate", this::stopAllPlayback));
        actions.add(new MoreAction("Measure speed", t("Read 32MB from the current remote file to measure throughput"), "media view", this::measureRemoteThroughput));
        actions.add(new MoreAction("Notifications", t("Open notification settings"), "settings", this::openNotificationSettings));
        actions.add(new MoreAction("Battery", t("Disable battery optimization for stable screen-off playback."), "settings", this::openBatteryOptimizationSettings));
        showActionList("Playback diagnostics", actions);
    }

    /**
     * 現在のリモート接続で実効スループットを測る。
     * 「ぶつぶつ止まる」が転送速度不足なのかを切り分けるための計測。
     */
    private void measureRemoteThroughput() {
        FileItem target = activeVideoItem != null ? activeVideoItem : activeAudioItem;
        if (target == null || safe(target.path).isEmpty() || !remote) {
            Toast.makeText(this, t("Open a remote video or track first"), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, t("Measuring..."), Toast.LENGTH_SHORT).show();
        playbackWorker.execute(() -> {
            final long wanted = 32L * 1024L * 1024L;
            long started = System.currentTimeMillis();
            final long[] read = new long[] {0L};
            String error = "";
            try {
                RemoteClient client = streamRemoteClient();
                OutputStream sink = new OutputStream() {
                    @Override public void write(int b) { read[0]++; }
                    @Override public void write(byte[] b, int off, int len) { read[0] += len; }
                };
                client.copyRange(target.path, sink, 0L, wanted);
            } catch (Exception ex) {
                error = safe(ex.getMessage());
            }
            long elapsed = Math.max(1L, System.currentTimeMillis() - started);
            double mbps = (read[0] * 8.0 / 1_000_000.0) / (elapsed / 1000.0);
            double mbPerSec = (read[0] / 1_048_576.0) / (elapsed / 1000.0);
            String report = t("Remote throughput") + "\n"
                + statusLine("File", target.name)
                + statusLine("Protocol", safe(activeRemoteProtocol).toUpperCase(Locale.US))
                + statusLine("Read", String.format(Locale.US, "%.1f MB", read[0] / 1_048_576.0))
                + statusLine("Elapsed", elapsed + " ms")
                + statusLine("Throughput", String.format(Locale.US, "%.1f MB/s (%.0f Mbps)", mbPerSec, mbps))
                + (error.isEmpty() ? "" : statusLine("Error", error));
            main.post(() -> showInfoSheet("Remote throughput", report, () -> copyPlainText("FILNIO throughput", report)));
        });
    }

    private void stopAllPlayback() {
        stopActiveVideo();
        stopActiveAudio();
        releaseAllPlaybackSessions();
        closeRemoteStreamServer();
        closeStreamRemoteClient();
        forceReleasePlaybackLocks();
        clearPlaybackNotificationAndService();
        Toast.makeText(this, t("Playback stopped"), Toast.LENGTH_SHORT).show();
    }

    private String statusLine(String label, String value) {
        return t(label) + ": " + t(value) + '\n';
    }

    private void toggleActiveAudioPlayback() {
        if (activeAudioPlayer == null) return;
        if (activeAudioPlayer.getPlayWhenReady()) activeAudioPlayer.pause();
        else resumeAudioQueueIndex(activeAudioPlayer.getCurrentMediaItemIndex());
        updateMiniPlayer();
        updateAudioNotification();
    }

    private void toggleActiveVideoPlayback() {
        if (activeVideoPlayer == null) return;
        if (activeVideoDialog == null || !activeVideoDialog.isShowing()) {
            stopActiveVideo();
            return;
        }
        if (activeVideoPlayer.isPlaying()) activeVideoPlayer.pause();
        else activeVideoPlayer.play();
        if (activeVideoItem != null) updateVideoNotification(activeVideoItem, activeVideoPlayer.isPlaying());
    }

    private void skipActiveAudio(int direction) {
        if (activeAudioItem == null) return;
        if (direction < 0 && activeAudioPlayer != null && activeAudioPlayer.getMediaItemCount() > 0
            && activeAudioPlayer.getCurrentPosition() > 3_000L) {
            seekActiveAudioToStartOrPrevious();
            PlaybackEngine.resume(activeAudioPlayer, activeAudioPlayer.getCurrentMediaItemIndex());
            updateMiniPlayer();
            updateAudioNotification();
            return;
        }
        if (activeAudioPlayer != null && activeAudioPlayer.getMediaItemCount() > 1) {
            if (direction > 0 && activeAudioPlayer.hasNextMediaItem()) {
                activeAudioPlayer.seekToNextMediaItem();
                PlaybackEngine.resume(activeAudioPlayer, activeAudioPlayer.getCurrentMediaItemIndex());
                updateMiniPlayer();
                updateAudioNotification();
                return;
            }
            if (direction < 0 && seekActiveAudioToStartOrPrevious()) {
                PlaybackEngine.resume(activeAudioPlayer, activeAudioPlayer.getCurrentMediaItemIndex());
                updateMiniPlayer();
                updateAudioNotification();
                return;
            }
            if (audioRepeatMode == 2) {
                int target = direction > 0 ? 0 : activeAudioPlayer.getMediaItemCount() - 1;
                activeAudioPlayer.seekToDefaultPosition(target);
                PlaybackEngine.resume(activeAudioPlayer, activeAudioPlayer.getCurrentMediaItemIndex());
                updateMiniPlayer();
                updateAudioNotification();
                return;
            }
        }
        FileItem adjacent = adjacentAudio(activeAudioItem, direction, audioRepeatMode == 2);
        if (adjacent == null) {
            notifyReachedEnd(t("End of audio list"));
            updateAudioNotification();
            return;
        }
        activeAudioDetached = false;
        stopActiveAudio();
        openFile(adjacent);
    }

    private boolean seekActiveAudioToStartOrPrevious() {
        if (activeAudioPlayer == null || activeAudioPlayer.getMediaItemCount() == 0) return false;
        // Match standard music-player behavior: restart the current track once playback
        // has progressed, and only move to the previous track near its beginning.
        if (activeAudioPlayer.getCurrentPosition() > 3_000L || !activeAudioPlayer.hasPreviousMediaItem()) {
            activeAudioPlayer.seekTo(activeAudioPlayer.getCurrentMediaItemIndex(), 0L);
            return true;
        }
        activeAudioPlayer.seekToPreviousMediaItem();
        return true;
    }

    private void reopenActiveAudioPlayer() {
        if (activeAudioItem == null || activeAudioPlayer == null) return;
        if (activeAudioUri != null) showAudioPlayer(activeAudioItem, activeAudioUri, activeAudioPositionKey, activeAudioMetadata);
    }

    private void detachAudioPlayerDialog() {
        activeAudioDetached = true;
        if (activeAudioDialog != null && activeAudioDialog.isShowing()) activeAudioDialog.dismiss();
        updateMiniPlayer();
        updateAudioNotification();
    }

    /**
     * Activityが壊れるときに、UI側の参照だけを長寿命プレーヤーから外す。
     * 再生は止めない（サービスが持っている）。リスナを外さないとActivityが漏れる。
     */
    private void detachAudioUiFromService() {
        if (audioControllerFuture != null) {
            androidx.media3.session.MediaController.releaseFuture(audioControllerFuture);
            audioControllerFuture = null;
        }
        // dismiss リスナに「UIを畳むだけで停止ではない」と伝える。先に立てないと停止扱いされる。
        activeAudioDetached = true;
        ExoPlayer player = activeAudioPlayer;
        Player.Listener listener = activeAudioListener;
        if (player != null && audioUiObserver != null) player.removeListener(audioUiObserver);
        audioUiObserver = null;
        PlaybackEngine.save();
        if (player != null && listener != null) {
            try {
                player.removeListener(listener);
            } catch (Exception ignored) {
            }
        }
        if (player != null) {
            saveMediaPosition(activeAudioPositionKey, player.getCurrentPosition(), player.getDuration());
        }
        activeAudioListener = null;
        activeAudioPlayer = null;
        Dialog dialog = activeAudioDialog;
        activeAudioDialog = null;
        if (dialog != null && dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (Exception ignored) {
            }
        }
    }

    /** 再生中のトラックを次回起動時に復元するための最小スナップショット。 */
    private void rememberActiveAudioSnapshot() {
        PlaybackEngine.save();
        if (activeAudioItem == null) return;
        prefs().edit()
            .putString(PREF_AUDIO_SNAP_NAME, safe(activeAudioItem.name))
            .putString(PREF_AUDIO_SNAP_PATH, safe(activeAudioItem.path))
            .putString(PREF_AUDIO_SNAP_URI, activeAudioUri == null ? "" : activeAudioUri.toString())
            .putString(PREF_AUDIO_SNAP_META, safe(activeAudioMetadata))
            .putString(PREF_AUDIO_SNAP_KEY, safe(activeAudioPositionKey))
            .apply();
    }

    /**
     * サービスがまだ音声を持っていれば、ミニプレーヤーを復元して操作できるようにする。
     * これが無いと「鳴っているのにアプリ内に何も出ない」状態になる。
     */
    private FileItem audioQueueFile(MediaItem media) {
        Bundle extras = media.mediaMetadata.extras;
        String path = media.mediaId;
        if (path.isEmpty() && media.localConfiguration != null) path = media.localConfiguration.uri.toString();
        String name = extras == null ? "" : extras.getString("filnio.name", "");
        if (name.isEmpty()) name = media.mediaMetadata.title == null ? new File(path).getName() : media.mediaMetadata.title.toString();
        return new FileItem(name, path, false, extras == null ? 0L : extras.getLong("filnio.size",0L),
            extras == null ? 0L : extras.getLong("filnio.modified",0L));
    }

    private void syncAudioUiFromPlayer(ExoPlayer player) {
        activeAudioQueue.clear();
        for (int i=0;i<player.getMediaItemCount();i++) activeAudioQueue.add(audioQueueFile(player.getMediaItemAt(i)));
        int index = player.getCurrentMediaItemIndex();
        if (index < 0 || index >= activeAudioQueue.size()) return;
        MediaItem media = player.getMediaItemAt(index);
        activeAudioItem = activeAudioQueue.get(index);
        activeAudioUri = media.localConfiguration == null ? null : media.localConfiguration.uri;
        activeAudioPositionKey = audioPositionKeyForQueueItem(activeAudioItem);
        activeAudioMetadata = audioMetadataSummary(activeAudioItem);
        audioRepeatMode = player.getRepeatMode() == Player.REPEAT_MODE_ONE ? 1 : player.getRepeatMode() == Player.REPEAT_MODE_ALL ? 2 : 0;
        float speed = player.getPlaybackParameters().speed;
        for (int i=0;i<audioSpeeds.length;i++) if (Math.abs(audioSpeeds[i]-speed)<.01f) audioSpeedIndex=i;
    }

    private void restoreAudioUiFromService() {
        ExoPlayer player = PlaybackEngine.restoreIfAvailable(this);
        if (player == null || player.getMediaItemCount() == 0) return;
        // Cold restoration must bind the service too: dialog/skip controls can be used
        // before the mini-player's resume action. Binding does not prepare the source.
        audioPlayerFromService();
        if (activeAudioPlayer != player || audioUiObserver == null) {
            if (activeAudioPlayer != null && audioUiObserver != null)
                try { activeAudioPlayer.removeListener(audioUiObserver); } catch (Exception ignored) { }
            boolean replaced = activeAudioPlayer != player;
            activeAudioPlayer = player;
            if (replaced && activeAudioDialog != null) {
                Dialog oldDialog = activeAudioDialog;
                activeAudioDialog = null;
                if (oldDialog.isShowing()) oldDialog.dismiss();
            }
            audioUiObserver = new Player.Listener() {
                @Override public void onEvents(Player current, Player.Events events) {
                    if (activeAudioPlayer != player || isDestroyed()) return;
                    syncAudioUiFromPlayer(player);
                    updateMiniPlayer();
                }
            };
            player.addListener(audioUiObserver);
        }
        syncAudioUiFromPlayer(player);
        activeAudioDetached = activeAudioDialog == null || !activeAudioDialog.isShowing();
        main.post(this::updateMiniPlayer);
    }

    private void stopActiveAudio() {
        if (activeAudioStopping) return;
        PlaybackEngine.save();
        activeAudioStopping = true;
        revokeRemoteStream(activeAudioItem);
        Dialog dialog = activeAudioDialog;
        ExoPlayer player = activeAudioPlayer;
        Player.Listener listener = activeAudioListener;
        String positionKey = activeAudioPositionKey;
        if (player != null && audioUiObserver != null) player.removeListener(audioUiObserver);
        audioUiObserver = null;
        activeAudioDialog = null;
        activeAudioPlayer = null;
        activeAudioListener = null;
        activeAudioItem = null;
        activeAudioQueue.clear();
        activeAudioUri = null;
        activeAudioPositionKey = "";
        activeAudioMetadata = "";
        activeAudioDetached = false;
        long savedPosition = 0L;
        long savedDuration = 0L;
        if (player != null) {
            try {
                savedPosition = player.getCurrentPosition();
                savedDuration = player.getDuration();
                player.pause();
                player.stop();
            } catch (Exception ignored) {
            }
        }
        saveMediaPosition(positionKey, savedPosition, savedDuration);
        if (dialog != null && dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (Exception ignored) {
            }
        }
        releasePlaybackLocks();
        clearAudioNotification();
        updateMiniPlayer();
        activeAudioStopping = false;
        if (player != null) {
            // プレーヤーは PlaybackService の所有物なので release しない。
            // UIのリスナだけ外し、キューを空にして待機状態に戻す。
            if (listener != null) {
                try {
                    player.removeListener(listener);
                } catch (Exception ignored) {
                }
            }
            try {
                player.clearMediaItems();
            } catch (Exception ignored) {
            }
        }
        clearActiveAudioSnapshot();
        if (audioControllerFuture != null) {
            androidx.media3.session.MediaController.releaseFuture(audioControllerFuture);
            audioControllerFuture = null;
        }
        // MediaSessionService owns foreground/background shutdown. Releasing the UI binding
        // must not race the library's foreground-service start intent.
    }
    private void clearActiveAudioSnapshot() {
        prefs().edit()
            .remove(PREF_AUDIO_SNAP_NAME)
            .remove(PREF_AUDIO_SNAP_PATH)
            .remove(PREF_AUDIO_SNAP_URI)
            .remove(PREF_AUDIO_SNAP_META)
            .remove(PREF_AUDIO_SNAP_KEY)
            .apply();
    }

    private String audioMetadataSummary(File file) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String extracted = extractedAudioMetadata(retriever);
            if (!extracted.isEmpty()) return extracted;
        } catch (Exception ignored) {
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        String ext = extension(file.getName()).toUpperCase(Locale.US);
        return (ext.isEmpty() ? "Audio" : ext) + "  " + formatBytesOrZero(file.length());
    }

    private void showAudioPlayer(FileItem item, File file) {
        showAudioPlayer(item, Uri.fromFile(file), mediaPositionKey(file), audioMetadataSummary(file));
    }

    private String audioMetadataSummary(Uri uri, FileItem item) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            if ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme())) {
                retriever.setDataSource(uri.toString(), new java.util.HashMap<>());
            } else {
                retriever.setDataSource(this, uri);
            }
            String extracted = extractedAudioMetadata(retriever);
            if (!extracted.isEmpty()) return extracted;
        } catch (Exception ignored) {
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
        return audioMetadataSummary(item);
    }

    private String audioMetadataSummary(FileItem item) {
        String ext = extension(item.name).toUpperCase(Locale.US);
        return (ext.isEmpty() ? "Audio" : ext) + "  " + formatBytesOrZero(item.size);
    }

    private String extractedAudioMetadata(MediaMetadataRetriever retriever) {
        String titleText = safe(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)).trim();
        String artist = safe(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)).trim();
        String album = safe(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)).trim();
        StringBuilder builder = new StringBuilder();
        if (!titleText.isEmpty()) builder.append(titleText);
        if (!artist.isEmpty()) {
            if (builder.length() > 0) builder.append(" / ");
            builder.append(artist);
        }
        if (!album.isEmpty()) {
            if (builder.length() > 0) builder.append('\n');
            builder.append(album);
        }
        return builder.toString();
    }

    private String audioDisplayTitle(FileItem item, String metadataText) {
        return audioDisplayTitle(item, null, metadataText);
    }

    private String audioDisplayTitle(FileItem item, Uri mediaUri, String metadataText) {
        String name = item == null ? "" : safe(item.name).trim();
        String screenTitle = title == null || title.getText() == null ? "" : title.getText().toString().trim();
        if (validAudioTitleCandidate(name, screenTitle)) return name;
        String uriName = audioFileNameFromUri(mediaUri);
        if (validAudioTitleCandidate(uriName, screenTitle)) return uriName;
        if (!name.isEmpty() && !name.equals(screenTitle)) return name;
        String meta = safe(metadataText).trim();
        if (!meta.isEmpty()) return meta.split("\\n", 2)[0].trim();
        return t("Audio");
    }

    private boolean validAudioTitleCandidate(String candidate, String screenTitle) {
        String value = safe(candidate).trim();
        if (value.isEmpty()) return false;
        if (!safe(screenTitle).trim().isEmpty() && value.equals(screenTitle.trim())) return false;
        return isAudio(value);
    }

    private String audioFileNameFromUri(Uri mediaUri) {
        if (mediaUri == null) return "";
        String name = "";
        if ("content".equalsIgnoreCase(mediaUri.getScheme())) {
            name = safe(displayName(mediaUri)).trim();
        }
        if (name.isEmpty()) {
            String path = Uri.decode(safe(mediaUri.getPath()));
            int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
            name = slash >= 0 && slash < path.length() - 1 ? path.substring(slash + 1) : path;
        }
        String screenTitle = title == null || title.getText() == null ? "" : title.getText().toString().trim();
        if (!screenTitle.isEmpty() && name.equals(screenTitle)) return "";
        return isAudio(name) ? name : "";
    }

    private String audioDisplayMeta(FileItem item, String metadataText) {
        String meta = safe(metadataText).trim();
        if (isGenericAudioSummary(item, meta)) return meta;
        if (!meta.isEmpty()) {
            String first = meta.split("\\n", 2)[0].trim();
            int slash = first.indexOf(" / ");
            if (slash > 0 && slash < first.length() - 3) return first.substring(slash + 3).trim();
            String[] lines = meta.split("\\n", 2);
            if (lines.length > 1 && !lines[1].trim().isEmpty()) return lines[1].trim();
        }
        return audioMetadataSummary(item);
    }

    private boolean isGenericAudioSummary(FileItem item, String metadataText) {
        String meta = safe(metadataText).trim();
        if (meta.isEmpty()) return false;
        String ext = extension(item.name).toUpperCase(Locale.US);
        String generic = (ext.isEmpty() ? "Audio" : ext) + "  " + formatBytesOrZero(item.size);
        return meta.equals(generic) || (!ext.isEmpty() && meta.startsWith(ext + "  "));
    }

    private String loopModeLabel(int mode) {
        return mode == 1 ? t("Repeat One") : mode == 2 ? t("Repeat Folder") : t("Repeat Off");
    }

    private int audioPlayerRepeatMode(int mode) {
        if (mode == 1) return Player.REPEAT_MODE_ONE;
        if (mode == 2) return Player.REPEAT_MODE_ALL;
        return Player.REPEAT_MODE_OFF;
    }

    private String videoLoopModeLabel(int mode) {
        return loopModeLabel(mode);
    }

    private String videoLoopButtonLabel(int mode) {
        if (mode == 1) return t("Repeat One");
        if (mode == 2) return t("Repeat Folder");
        return t("Repeat Off");
    }

    private String audioQueueLabel(FileItem item) {
        List<FileItem> visible = audioQueueFor(item);
        int audioCount = 0;
        int currentAudio = 0;
        for (FileItem candidate : visible) {
            audioCount++;
            if (candidate.path.equals(item.path)) currentAudio = audioCount;
        }
        if (audioCount <= 0 || currentAudio <= 0) return t("Now playing");
        if (activeAudioPlayer != null && activeAudioPlayer.getMediaItemCount() > 0 && activeAudioItem == item) {
            currentAudio = activeAudioPlayer.getCurrentMediaItemIndex() + 1;
            audioCount = activeAudioPlayer.getMediaItemCount();
        }
        if (japaneseUi()) return currentAudio + " / " + audioCount + " 曲";
        return currentAudio + " / " + audioCount + " tracks";
    }

    private String audioModeLine() {
        return formatSpeed(audioSpeeds[Math.max(0, Math.min(audioSpeeds.length - 1, audioSpeedIndex))]) + "  ·  " + loopModeLabel(audioRepeatMode);
    }

    private int audioQueueIndexOf(List<FileItem> queue, FileItem item) {
        if (queue == null || item == null) return -1;
        for (int i = 0; i < queue.size(); i++) {
            FileItem candidate = queue.get(i);
            if (candidate != null && safe(candidate.path).equals(safe(item.path))) return i;
        }
        return -1;
    }

    private Uri audioUriForQueueItem(FileItem candidate, FileItem currentItem, Uri currentUri) {
        if (candidate == null || safe(candidate.path).isEmpty()) return null;
        if (currentItem != null && safe(candidate.path).equals(safe(currentItem.path)) && currentUri != null) return currentUri;
        if (candidate.path.startsWith("content://")) return Uri.parse(candidate.path);
        if (candidate.path.startsWith("sftp:") || candidate.path.startsWith("ftp:") || candidate.path.startsWith("webdav:")) return null;
        boolean remoteQueue = currentUri != null
            && ("http".equalsIgnoreCase(currentUri.getScheme()) || "https".equalsIgnoreCase(currentUri.getScheme()))
            && ("127.0.0.1".equals(currentUri.getHost()) || "localhost".equalsIgnoreCase(currentUri.getHost()));
        if (remoteQueue || safe(activeAudioPositionKey).startsWith("sftp:")) {
            try {
                return remoteStreamUri(candidate);
            } catch (IOException ex) {
                Log.w(TAG, "Cannot register remote audio queue item: " + ex.getClass().getSimpleName());
                return null;
            }
        }
        return Uri.fromFile(new File(candidate.path));
    }

    private String audioPositionKeyForQueueItem(FileItem candidate) {
        if (candidate == null) return "";
        if (safe(candidate.path).startsWith("content://")) return "content:" + candidate.path;
        return mediaPositionKey(new File(candidate.path));
    }

    private MediaItem audioMediaItemForQueueItem(FileItem candidate, Uri uri, int trackNumber, int trackCount) {
        String titleText = audioDisplayTitle(candidate, uri, audioMetadataSummary(candidate));
        String metaText = audioDisplayMeta(candidate, audioMetadataSummary(candidate));
        Bundle source = new Bundle();
        source.putString("filnio.name", candidate.name);
        source.putLong("filnio.size", candidate.size);
        source.putLong("filnio.modified", candidate.modified);
        androidx.media3.common.MediaMetadata metadata = new androidx.media3.common.MediaMetadata.Builder()
            .setTitle(titleText)
            .setArtist(metaText)
            .setAlbumTitle(t("FILNIO"))
            .setTrackNumber(trackNumber)
            .setTotalTrackCount(trackCount)
            .setExtras(source)
            .build();
        MediaItem.Builder builder = new MediaItem.Builder()
            .setUri(uri)
            .setMediaId(safe(candidate.path))
            .setMediaMetadata(metadata);
        // ブリッジURLは http://127.0.0.1:<毎回変わるポート>/sftp/<毎回変わるトークン>/... なので、
        // URIをキャッシュキーにすると毎セッション別物になりキャッシュが効かない。
        // リモートのフルパス＋サイズを明示キーにして、次回起動でも同じ曲を当てる。
        String cacheKey = stableCacheKey(candidate, uri);
        if (cacheKey != null) builder.setCustomCacheKey(cacheKey);
        return builder.build();
    }

    /** キャッシュ対象（リモート/content）なら安定キー、ローカルなら null（素通し）。 */
    private String stableCacheKey(FileItem candidate, Uri uri) {
        String scheme = uri == null ? null : uri.getScheme();
        if (scheme == null) return null;
        if (!"http".equals(scheme) && !"https".equals(scheme) && !"content".equals(scheme)) return null;
        String path = safe(candidate.path);
        if (path.isEmpty()) return null;
        if ("content".equals(scheme)) return "content:" + uri;
        return safe(activeRemoteProtocol) + ":" + safe(activeRemoteHost) + ":" + activeRemotePort
            + ":" + path + ":" + candidate.size;
    }

    private void syncActiveAudioUi(FileItem nextItem, Uri nextUri, TextView name, TextView meta, TextView queue, Dialog dialog) {
        if (nextItem == null) return;
        activeAudioItem = nextItem;
        activeAudioUri = nextUri;
        activeAudioPositionKey = audioPositionKeyForQueueItem(nextItem);
        activeAudioMetadata = audioMetadataSummary(nextItem);
        String titleText = audioDisplayTitle(nextItem, nextUri, activeAudioMetadata);
        name.setText(titleText);
        meta.setText(audioDisplayMeta(nextItem, activeAudioMetadata));
        queue.setText(audioQueueLabel(nextItem));
        try {
            dialog.setTitle(titleText);
        } catch (Exception ignored) {
        }
        updateMiniPlayer();
        updateAudioNotification();
    }

    private void attachAudioMinimizeDrag(Dialog dialog, View... handles) {
        View.OnTouchListener listener = new View.OnTouchListener() {
            float startY;
            boolean dragging;
            boolean dismissed;
            View decor;

            @Override public boolean onTouch(View v, MotionEvent event) {
                if (dialog == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = event.getRawY();
                        dragging = false;
                        dismissed = false;
                        Window window = dialog.getWindow();
                        decor = window != null ? window.getDecorView() : null;
                        if (decor != null) decor.animate().cancel();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = event.getRawY() - startY;
                        dragging = dy > dp(10);
                        if (!dismissed && dy > dp(96)) {
                            dismissed = true;
                            if (decor != null) {
                                decor.setTranslationY(0);
                                decor.setAlpha(1f);
                            }
                            detachAudioPlayerDialog();
                            return true;
                        }
                        if (decor != null && dy > 0) {
                            float limited = Math.min(dy, dp(300));
                            decor.setTranslationY(limited * 0.62f);
                            decor.setAlpha(Math.max(0.62f, 1f - limited / dp(520)));
                        }
                        return dragging;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float releaseDy = event.getRawY() - startY;
                        if (releaseDy > dp(52)) {
                            if (decor != null) {
                                decor.setTranslationY(0);
                                decor.setAlpha(1f);
                            }
                            detachAudioPlayerDialog();
                            return true;
                        }
                        if (decor != null) {
                            decor.animate().translationY(0).alpha(1f).setDuration(140).start();
                        }
                        if (!dragging && event.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                        return dragging;
                    default:
                        return false;
                }
            }
        };
        for (View handle : handles) {
            if (handle != null) handle.setOnTouchListener(listener);
        }
    }

    private void showAudioPlayer(FileItem item, Uri mediaUri, String positionKey, String metadataText) {
        boolean reusingPlayer = activeAudioPlayer != null
            && activeAudioItem != null
            && safe(activeAudioItem.path).equals(safe(item.path))
            && activeAudioUri != null
            && activeAudioUri.equals(mediaUri);
        if (!reusingPlayer) {
            if (activeAudioDialog != null && activeAudioDialog.isShowing()) detachAudioPlayerDialog();
            captureAudioQueue(item);
        }
        int playerBg = Ui.color(this, Ui.BACKGROUND);
        int playerSurfaceVariant = Ui.color(this, Ui.SURFACE_VARIANT);
        int playerOutline = Ui.color(this, Ui.OUTLINE);
        int playerText = Ui.color(this, Ui.ON_SURFACE);
        int playerMuted = Ui.color(this, Ui.ON_SURFACE_VARIANT);
        int playerDangerBg = Ui.dark(this) ? Color.rgb(58, 34, 38) : Color.rgb(254, 242, 242);
        Dialog dialog = viewerDialog(audioDisplayTitle(item, mediaUri, metadataText), playerBg);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> detachAudioPlayerDialog());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(20));
        box.setBackgroundColor(playerBg);
        FrameLayout art = new FrameLayout(this);
        art.setBackground(roundedBg(playerSurfaceVariant, playerOutline, dp(28)));
        ImageView artIcon = new ImageView(this);
        artIcon.setImageResource(R.drawable.ic_filehub_audio);
        artIcon.setColorFilter(playerMuted);
        artIcon.setPadding(dp(64), dp(64), dp(64), dp(64));
        artIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        art.addView(artIcon, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        TextView name = label(audioDisplayTitle(item, mediaUri, metadataText), 21, true);
        name.setTextColor(playerText);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        TextView meta = label(audioDisplayMeta(item, metadataText), 14, false);
        meta.setTextColor(playerMuted);
        meta.setGravity(Gravity.CENTER);
        meta.setMaxLines(3);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        TextView queue = label(audioQueueLabel(item), 12, true);
        queue.setTextColor(playerMuted);
        queue.setGravity(Gravity.CENTER);
        queue.setOnClickListener(v -> showAudioQueueEditor());
        queue.setContentDescription(japaneseUi() ? "再生キューを編集" : "Edit playback queue");
        View dragHandle = new View(this);
        dragHandle.setBackground(filledRoundedBg(playerOutline, dp(3)));
        ImageButton minimize = mediaIconButton(R.drawable.ic_filehub_expand_more, "Minimize player", false);
        minimize.setBackground(filledRoundedBg(playerSurfaceVariant, dp(26)));
        minimize.setColorFilter(playerText);
        minimize.setContentDescription(t("Minimize player"));
        ImageButton stop = mediaIconButton(R.drawable.ic_filehub_stop, "Stop playback", false);
        stop.setBackground(filledRoundedBg(playerSurfaceVariant, dp(26)));
        stop.setColorFilter(playerText);
        ImageButton close = mediaIconButton(R.drawable.ic_filehub_close, "Close player", false);
        close.setBackground(filledRoundedBg(playerDangerBg, dp(26)));
        close.setColorFilter(Ui.color(this, Ui.ERROR));
        close.setContentDescription(t("Close player"));
        stop.setContentDescription(t("Stop playback"));
        ImageButton more = mediaIconButton(R.drawable.ic_filehub_more_vert, "More", false);
        ImageButton prev = mediaIconButton(R.drawable.ic_filehub_skip_previous, "Prev", false);
        ImageButton play = mediaIconButton(R.drawable.ic_filehub_pause, "Pause", true);
        ImageButton back = mediaIconButton(R.drawable.ic_filehub_replay_10, "Back 10 seconds", false);
        Button speed = toolbarButton("1x");
        ImageButton forward = mediaIconButton(R.drawable.ic_filehub_forward_10, "Forward 10 seconds", false);
        ImageButton next = mediaIconButton(R.drawable.ic_filehub_skip_next, "Next", false);
        Button loop = toolbarButton("↻");
        Button[] audioButtons = new Button[] {speed, loop};
        for (Button button : audioButtons) styleAudioButton(button);
        LinearLayout controlRows = new LinearLayout(this);
        controlRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout topActions = new LinearLayout(this);
        topActions.setOrientation(LinearLayout.HORIZONTAL);
        topActions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout transportControls = new LinearLayout(this);
        transportControls.setOrientation(LinearLayout.HORIZONTAL);
        transportControls.setGravity(Gravity.CENTER);
        LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.HORIZONTAL);
        options.setGravity(Gravity.CENTER);
        topActions.addView(minimize, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView nowPlaying = label(t("Now playing"), 14, true);
        nowPlaying.setTextColor(playerText);
        nowPlaying.setGravity(Gravity.CENTER);
        nowPlaying.setSingleLine(true);
        nowPlaying.setEllipsize(TextUtils.TruncateAt.END);
        nowPlaying.setText(t("Now playing"));
        topActions.addView(nowPlaying, new LinearLayout.LayoutParams(0, dp(52), 1f));
        topActions.addView(stop, new LinearLayout.LayoutParams(dp(52), dp(52)));
        topActions.addView(close, new LinearLayout.LayoutParams(dp(52), dp(52)));
        topActions.addView(more, new LinearLayout.LayoutParams(dp(52), dp(52)));
        transportControls.addView(prev, new LinearLayout.LayoutParams(dp(58), dp(54)));
        transportControls.addView(back, new LinearLayout.LayoutParams(dp(58), dp(54)));
        LinearLayout.LayoutParams playParams = new LinearLayout.LayoutParams(dp(76), dp(64));
        playParams.setMargins(dp(8), 0, dp(8), 0);
        transportControls.addView(play, playParams);
        transportControls.addView(forward, new LinearLayout.LayoutParams(dp(58), dp(54)));
        transportControls.addView(next, new LinearLayout.LayoutParams(dp(58), dp(54)));
        options.addView(speed, new LinearLayout.LayoutParams(dp(100), dp(48)));
        LinearLayout.LayoutParams loopParams = new LinearLayout.LayoutParams(dp(156), dp(48));
        loopParams.setMargins(dp(8), 0, 0, 0);
        options.addView(loop, loopParams);
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(44), dp(5));
        handleParams.setMargins(0, 0, 0, dp(7));
        box.addView(dragHandle, handleParams);
        box.addView(topActions, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)));
        box.addView(queue, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28)));
        int artSize = Math.min(dp(260), Math.max(dp(196), getResources().getDisplayMetrics().widthPixels - dp(132)));
        LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(artSize, artSize);
        artParams.setMargins(0, dp(10), 0, dp(22));
        box.addView(art, artParams);
        box.addView(name, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.setMargins(0, dp(7), 0, dp(18));
        box.addView(meta, metaParams);
        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView elapsed = label("0:00", 12, true);
        elapsed.setTextColor(playerMuted);
        TextView total = label("0:00", 12, true);
        total.setTextColor(playerMuted);
        total.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView time = label("0:00 / 0:00", 12, true);
        time.setTextColor(playerMuted);
        time.setGravity(Gravity.CENTER);
        TextView mode = label(audioModeLine(), 12, true);
        mode.setTextColor(playerMuted);
        mode.setGravity(Gravity.CENTER);
        SeekBar seek = new SeekBar(this);
        timeRow.addView(elapsed, new LinearLayout.LayoutParams(dp(58), dp(26)));
        timeRow.addView(time, new LinearLayout.LayoutParams(0, dp(26), 1));
        timeRow.addView(total, new LinearLayout.LayoutParams(dp(58), dp(26)));
        box.addView(timeRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(28)));
        box.addView(seek, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addSpacer(box, 12);
        controlRows.addView(transportControls, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams optionsParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        optionsParams.setMargins(0, dp(10), 0, 0);
        controlRows.addView(options, optionsParams);
        box.addView(controlRows, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        attachAudioMinimizeDrag(dialog, box, dragHandle, topActions, queue, art, name, meta);
        // 音声プレーヤーは PlaybackService が保持する（Activityが壊れても再生を続けるため）
        ExoPlayer player = reusingPlayer ? activeAudioPlayer : audioPlayerFromService();
        if (player == null) {
            Toast.makeText(this, t("Playback service is unavailable"), Toast.LENGTH_LONG).show();
            return;
        }
        if (activeAudioListener != null && player != null) {
            try {
                player.removeListener(activeAudioListener);
            } catch (Exception ignored) {
            }
            activeAudioListener = null;
        }
        activeAudioPlayer = player;
        activeAudioDialog = dialog;
        activeAudioItem = item;
        activeAudioUri = mediaUri;
        activeAudioPositionKey = positionKey;
        activeAudioMetadata = metadataText;
        activeAudioDetached = false;
        rememberActiveAudioSnapshot();
        if (miniPlayerBar != null) miniPlayerBar.setVisibility(View.GONE);
        if (!reusingPlayer) {
            List<FileItem> queueSnapshot = audioQueueFor(item);
            activeAudioQueue.clear();
            List<MediaItem> mediaItems = new ArrayList<>();
            int currentIndex = -1;
            int totalTracks = Math.max(1, queueSnapshot.size());
            for (int i = 0; i < queueSnapshot.size(); i++) {
                FileItem candidate = queueSnapshot.get(i);
                Uri candidateUri = audioUriForQueueItem(candidate, item, mediaUri);
                if (candidateUri == null) continue;
                if (safe(candidate.path).equals(safe(item.path))) currentIndex = mediaItems.size();
                activeAudioQueue.add(candidate);
                mediaItems.add(audioMediaItemForQueueItem(candidate, candidateUri, i + 1, totalTracks));
            }
            if (mediaItems.isEmpty()) {
                activeAudioQueue.add(item);
                mediaItems.add(audioMediaItemForQueueItem(item, mediaUri, 1, 1));
                currentIndex = 0;
            } else if (currentIndex < 0) {
                currentIndex = 0;
            }
            long resumePosition = savedMediaPosition(positionKey);
            player.setMediaItems(mediaItems, currentIndex, resumePosition);
            player.prepare();
            player.play();
            if (resumePosition > 0) Toast.makeText(this, t("Resumed") + " " + formatTime(resumePosition), Toast.LENGTH_SHORT).show();
        }
        boolean[] userSeeking = new boolean[] {false};
        Runnable[] progressUpdater = new Runnable[1];
        progressUpdater[0] = () -> {
            try {
                long duration = player.getDuration();
                long position = player.getCurrentPosition();
                if (!userSeeking[0] && duration > 0) seek.setProgress((int) Math.min(1000, position * 1000 / duration));
                elapsed.setText(formatTime(position));
                total.setText(duration > 0 ? formatTime(duration) : "--:--");
                time.setText(formatTime(position) + " / " + (duration > 0 ? formatTime(duration) : "--:--"));
                mode.setText(audioModeLine());
                main.postDelayed(progressUpdater[0], 500);
            } catch (Exception ignored) {
            }
        };
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                long duration = player.getDuration();
                if (duration > 0) {
                    elapsed.setText(formatTime(duration * progress / 1000));
                    total.setText(formatTime(duration));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                userSeeking[0] = true;
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                long duration = player.getDuration();
                if (duration > 0) player.seekTo(duration * bar.getProgress() / 1000);
                userSeeking[0] = false;
            }
        });
        back.setOnClickListener(v -> player.seekTo(Math.max(0, player.getCurrentPosition() - 10_000)));
        forward.setOnClickListener(v -> {
            long duration = player.getDuration();
            player.seekTo(duration > 0 ? Math.min(duration, player.getCurrentPosition() + 10_000) : player.getCurrentPosition() + 10_000);
        });
        prev.setOnClickListener(v -> {
            skipActiveAudio(-1);
        });
        next.setOnClickListener(v -> {
            skipActiveAudio(1);
        });
        int[] repeatMode = new int[] {audioRepeatMode};
        player.setRepeatMode(audioPlayerRepeatMode(repeatMode[0]));
        loop.setText(loopModeLabel(repeatMode[0]));
        loop.setContentDescription(t("Repeat mode") + ": " + loopModeLabel(repeatMode[0]));
        loop.setOnClickListener(v -> {
            repeatMode[0] = (repeatMode[0] + 1) % 3;
            audioRepeatMode = repeatMode[0];
            player.setRepeatMode(audioPlayerRepeatMode(repeatMode[0]));
            loop.setText(loopModeLabel(repeatMode[0]));
            loop.setContentDescription(t("Repeat mode") + ": " + loopModeLabel(repeatMode[0]));
            mode.setText(audioModeLine());
            updateAudioNotification();
        });
        more.setOnClickListener(v -> showViewerActions(item));
        play.setOnClickListener(v -> {
            if (player.getPlayWhenReady()) {
                player.pause();
                play.setImageResource(R.drawable.ic_filehub_play);
                play.setContentDescription(t("Play"));
            } else {
                PlaybackEngine.resume(player, player.getCurrentMediaItemIndex());
                play.setImageResource(R.drawable.ic_filehub_pause);
                play.setContentDescription(t("Pause"));
            }
            updateMiniPlayer();
            updateAudioNotification();
        });
        int[] speedIndex = new int[] {Math.max(0, Math.min(audioSpeeds.length - 1, audioSpeedIndex))};
        speed.setText(formatSpeed(audioSpeeds[speedIndex[0]]));
        player.setPlaybackSpeed(audioSpeeds[speedIndex[0]]);
        speed.setOnClickListener(v -> {
            speedIndex[0] = (speedIndex[0] + 1) % audioSpeeds.length;
            audioSpeedIndex = speedIndex[0];
            float nextSpeed = audioSpeeds[speedIndex[0]];
            boolean wasPlaying = player.isPlaying();
            player.setPlaybackSpeed(nextSpeed);
            if (!wasPlaying) player.pause();
            speed.setText(formatSpeed(nextSpeed));
            mode.setText(audioModeLine());
            updateAudioNotification();
        });
        Player.Listener audioListener = new Player.Listener() {
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    play.setImageResource(player.isPlaying() ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
                    play.setContentDescription(t(player.isPlaying() ? "Pause" : "Play"));
                    updateMiniPlayer();
                    updateAudioNotification();
                } else if (playbackState == Player.STATE_ENDED) {
                    PlaybackEngine.save();
                    play.setImageResource(R.drawable.ic_filehub_play);
                    play.setContentDescription(t("Play"));
                    updateMiniPlayer();
                    updateAudioNotification();
                }
            }
            @Override public void onMediaItemTransition(MediaItem mediaItem, int reason) {
                if (mediaItem == null || mediaItem.localConfiguration == null) return;
                int index = player.getCurrentMediaItemIndex();
                if (index < 0 || index >= activeAudioQueue.size()) return;
                FileItem transitioned = activeAudioQueue.get(index);
                Uri nextUri = mediaItem.localConfiguration.uri;
                syncActiveAudioUi(transitioned, nextUri, name, meta, queue, dialog);
            }
            @Override public void onIsPlayingChanged(boolean isPlaying) {
                play.setImageResource(isPlaying ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
                play.setContentDescription(t(isPlaying ? "Pause" : "Play"));
                updateMiniPlayer();
                updateAudioNotification();
            }
            @Override public void onPlayerError(PlaybackException error) {
                play.setImageResource(R.drawable.ic_filehub_play);
                play.setContentDescription(t("Play"));
                updateMiniPlayer();
                updateAudioNotification();
                Toast.makeText(MainActivity.this, t("Cannot play") + ": " + item.name, Toast.LENGTH_LONG).show();
                if (safe(positionKey).startsWith("sftp:")) {
                    main.postDelayed(() -> handleRemoteStreamFailure(item, error), 250);
                }
            }
        };
        player.addListener(audioListener);
        activeAudioListener = audioListener;
        play.setImageResource(player.getPlayWhenReady() ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
        play.setContentDescription(t(player.getPlayWhenReady() ? "Pause" : "Play"));
        minimize.setOnClickListener(v -> detachAudioPlayerDialog());
        stop.setOnClickListener(v -> {
            player.pause();
            player.seekTo(0);
            play.setImageResource(R.drawable.ic_filehub_play);
            play.setContentDescription(t("Play"));
            updateMiniPlayer();
            updateAudioNotification();
        });
        close.setOnClickListener(v -> {
            detachAudioPlayerDialog();
        });
        dialog.setOnDismissListener(d -> {
            main.removeCallbacks(progressUpdater[0]);
            if (activeAudioStopping || activeAudioPlayer != player) return;
            PlaybackEngine.save();
            saveMediaPosition(activeAudioPositionKey, player.getCurrentPosition(), player.getDuration());
            activeAudioDialog = null;
            activeAudioDetached = true;
            updateMiniPlayer();
            updateAudioNotification();
        });
        dialog.setContentView(box);
        dialog.show();
        applyViewerWindow(dialog, playerBg);
        updateMiniPlayer();
        updateAudioNotification();
        main.post(progressUpdater[0]);
    }

    private void showTextViewer(FileItem item, File file) throws Exception {
        showTextContentViewer(item, readTextPreview(file), true);
    }

    private void showTextContentViewer(FileItem item, String content, boolean monospace) {
        int surface = Ui.color(this, Ui.BACKGROUND);
        int chrome = Ui.color(this, Ui.SURFACE);
        int textColor = Ui.color(this, Ui.ON_SURFACE);
        int mutedColor = Ui.color(this, Ui.ON_SURFACE_VARIANT);
        Dialog dialog = viewerDialog(item.name, surface);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(surface);

        LinearLayout document = new LinearLayout(this);
        document.setOrientation(LinearLayout.VERTICAL);
        document.setPadding(dp(20), dp(82) + statusBarHeight(), dp(20), dp(104) + navigationBarHeight());
        TextView titleView = label(item.name, 19, true);
        titleView.setTextColor(textColor);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        TextView meta = label(fileMeta(item), 12, false);
        meta.setTextColor(mutedColor);
        meta.setPadding(0, dp(6), 0, dp(14));
        TextView text = label(content, monospace ? 13 : 15, false);
        text.setTextColor(textColor);
        text.setLineSpacing(dp(3), monospace ? 1.0f : 1.08f);
        if (monospace) text.setTypeface(Typeface.MONOSPACE);
        text.setTextIsSelectable(true);
        text.setPadding(dp(2), 0, dp(2), dp(28));
        document.addView(titleView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        document.addView(meta, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        document.addView(text, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(surface);
        scroll.addView(document);
        frame.addView(scroll, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(8) + statusBarHeight(), dp(8), dp(8));
        topBar.setBackgroundColor(chrome);
        ImageButton close = videoIconButton(R.drawable.ic_filehub_back, t("Close"));
        TextView name = label(item.name, 14, true);
        name.setTextColor(textColor);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        ImageButton find = videoIconButton(R.drawable.ic_filehub_search, t("Find"));
        ImageButton share = videoIconButton(R.drawable.ic_filehub_share, t("Share"));
        ImageButton more = videoIconButton(R.drawable.ic_filehub_more_vert, t("More"));
        topBar.addView(close, new LinearLayout.LayoutParams(dp(52), dp(52)));
        topBar.addView(name, new LinearLayout.LayoutParams(0, dp(52), 1f));
        topBar.addView(find, new LinearLayout.LayoutParams(dp(52), dp(52)));
        topBar.addView(share, new LinearLayout.LayoutParams(dp(52), dp(52)));
        topBar.addView(more, new LinearLayout.LayoutParams(dp(52), dp(52)));
        frame.addView(topBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        TextView footer = label(item.name + "  ·  " + readableLineCount(content), 12, false);
        footer.setTextColor(mutedColor);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(20), dp(8), dp(20), dp(8) + navigationBarHeight());
        footer.setBackgroundColor(chrome);
        frame.addView(footer, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(56) + navigationBarHeight(), Gravity.BOTTOM));

        find.setOnClickListener(v -> showFindInTextDialog(item.name, content));
        share.setOnClickListener(v -> shareText("FILNIO preview: " + item.name, content));
        more.setOnClickListener(v -> showViewerActions(item));
        close.setOnClickListener(v -> dialog.dismiss());
        attachViewerSwipeDownToDismiss(dialog, scroll, item.name);
        dialog.setContentView(frame);
        dialog.show();
        applyViewerWindow(dialog, surface);
    }

    private String readableLineCount(String content) {
        String value = content == null ? "" : content;
        int lines = value.isEmpty() ? 0 : value.split("\\r?\\n", -1).length;
        if (japaneseUi()) return lines + "行";
        return lines + " lines";
    }

    private void showFindInTextDialog(String title, String content) {
        showInputSheet("Find text", "", "Find text", "Find", value -> {
            String query = value.trim();
            if (!query.isEmpty()) showTextSearchResults(title, content, query);
        });
    }

    private void showTextSearchResults(String title, String content, String query) {
        String lowerQuery = query.toLowerCase(Locale.US);
        String[] lines = content.split("\\r?\\n", -1);
        StringBuilder result = new StringBuilder();
        int count = 0;
        for (int i = 0; i < lines.length && count < 80; i++) {
            if (lines[i].toLowerCase(Locale.US).contains(lowerQuery)) {
                result.append(i + 1).append(": ").append(lines[i].trim()).append('\n');
                count++;
            }
        }
        if (count == 0) result.append("No matches for ").append(query);
        else if (count == 80) result.append("\nShowing first 80 matches.");
        showInfoSheet("Find text", result.toString(), () -> shareText("FILNIO find: " + title, result.toString()));
    }

    private String readTextPreview(File file) throws Exception {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int count = 0;
            while ((line = reader.readLine()) != null && count < 4000) {
                builder.append(line).append('\n');
                count++;
            }
            if (line != null) builder.append("\n... truncated ...");
        }
        return builder.toString();
    }

    private void showTextEditor(FileItem item, File file, String remotePath) {
        if (file.length() > 1024 * 1024) {
            Toast.makeText(this, t("Text editor supports files up to 1 MB"), Toast.LENGTH_LONG).show();
            return;
        }
        String content;
        try {
            content = readFullText(file);
        } catch (Exception ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        int editorScreen = Ui.color(this, Ui.BACKGROUND);
        int editorPanel = Ui.color(this, Ui.SURFACE);
        int editorField = Ui.color(this, Ui.SURFACE_VARIANT);
        Dialog editDialog = viewerDialog(item.name, editorScreen);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(editorScreen);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(12), dp(10), dp(12), dp(10));
        controls.setBackgroundColor(editorPanel);
        TextView name = label(item.name, 13, true);
        name.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        Button cancel = toolbarButton("Cancel");
        Button save = toolbarButton("Save");
        cancel.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        cancel.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(18)));
        save.setTextColor(Color.WHITE);
        save.setBackground(filledRoundedBg(Ui.color(this, Ui.PRIMARY), dp(18)));
        save.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        controls.addView(name, new LinearLayout.LayoutParams(0, dp(48), 1));
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(dp(98), dp(48));
        cancelParams.setMargins(dp(8), 0, dp(8), 0);
        controls.addView(cancel, cancelParams);
        controls.addView(save, new LinearLayout.LayoutParams(dp(98), dp(48)));

        EditText editor = new EditText(this);
        editor.setText(content);
        editor.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        editor.setHintTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        editor.setTextSize(13);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setMinLines(20);
        editor.setPadding(dp(14), dp(14), dp(14), dp(14));
        editor.setBackground(roundedBg(editorField, Ui.color(this, Ui.OUTLINE), Ui.radiusCard(this)));
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(editorScreen);
        scroll.setPadding(dp(12), dp(12), dp(12), dp(12) + navigationBarHeight());
        scroll.addView(editor);
        box.addView(controls, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        cancel.setOnClickListener(v -> editDialog.dismiss());
        save.setOnClickListener(v -> worker.execute(() -> {
            String error = null;
            try {
                try (FileOutputStream out = new FileOutputStream(file, false)) {
                    out.write(editor.getText().toString().getBytes(StandardCharsets.UTF_8));
                }
                if (remotePath != null) remoteUpload(file.getAbsolutePath(), remotePath, transferProgress("Save " + item.name), file.length());
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            String finalError = error;
            main.post(() -> {
                if (finalError != null) {
                    addTransferLog("Text save failed: " + finalError);
                    Toast.makeText(this, finalError, Toast.LENGTH_LONG).show();
                } else {
                    addTransferLog(remotePath == null ? "Text saved: " + item.name : "Remote text uploaded: " + item.name);
                    Toast.makeText(this, t("Saved"), Toast.LENGTH_SHORT).show();
                    editDialog.dismiss();
                    refreshCurrentLocation();
                }
            });
        }));
        editDialog.setContentView(box);
        editDialog.show();
        applyViewerWindow(editDialog, editorScreen);
    }

    private String readFullText(File file) throws Exception {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1) builder.append(buffer, 0, read);
        }
        return builder.toString();
    }

    private void showHtmlViewer(FileItem item, File file) {
        int viewerBg = Ui.color(this, Ui.BACKGROUND);
        Dialog dialog = viewerDialog(item.name, viewerBg);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(viewerBg);
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setPadding(dp(8), dp(8), dp(8), dp(8));
        controls.setBackgroundColor(Ui.color(this, Ui.SURFACE));
        Button more = toolbarButton("More");
        Button close = toolbarButton("Close");
        controls.addView(more, new LinearLayout.LayoutParams(dp(92), dp(48)));
        controls.addView(close, new LinearLayout.LayoutParams(dp(98), dp(48)));
        WebView web = new WebView(this);
        web.setBackgroundColor(Color.WHITE);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        web.getSettings().setAllowFileAccess(true);
        web.getSettings().setJavaScriptEnabled(false);
        web.getSettings().setAllowFileAccessFromFileURLs(false);
        web.getSettings().setAllowUniversalAccessFromFileURLs(false);
        web.loadUrl(Uri.fromFile(file).toString());
        box.addView(controls, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        more.setOnClickListener(v -> showViewerActions(item));
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(box);
        dialog.show();
        applyViewerWindow(dialog, viewerBg);
    }

    private void showPdfViewer(FileItem item, File file) throws Exception {
        int readerBackground = Ui.dark(this) ? Color.rgb(24, 27, 31) : Color.rgb(247, 240, 225);
        int readerForeground = Ui.dark(this) ? Color.rgb(229, 231, 235) : Color.rgb(58, 47, 38);
        Dialog dialog = bookshelfMode ? viewerDialog(item.name, readerBackground) : viewerDialog(item.name);
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer renderer = new PdfRenderer(fd);
        int totalPages = renderer.getPageCount();
        PdfViewerSession session = new PdfViewerSession();
        session.file = file;
        session.item = item;
        session.fd = fd;
        session.renderer = renderer;
        session.pageCount = totalPages;
        session.cacheKeyBase = "pdf:" + file.getAbsolutePath() + ":";
        session.positionKey = PREF_MEDIA_POS_PREFIX + readingPositionKey("pdf", item);
        session.rtl = prefs().getBoolean(PREF_PDF_RTL, false);
        session.bookMode = bookshelfMode;
        int savedPage = Math.max(0, Math.min(totalPages - 1, shelfSavedPage(item, prefs().getInt(session.positionKey, 0))));
        rememberBookReading(item, session.positionKey, savedPage, totalPages);
        pdfPipeline(session).moveTo(savedPage);

        Window viewerWindow = dialog.getWindow();
        if (viewerWindow != null) viewerWindow.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(session.bookMode ? readerBackground : Color.BLACK);

        RecyclerView pager = new RecyclerView(this);
        activePdfSession = session;
        activePdfPager = pager;
        LinearLayoutManager pagerLayout = new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false);
        pager.setLayoutManager(pagerLayout);
        pager.setLayoutDirection(session.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        pager.setItemViewCacheSize(1);
        PagerSnapHelper snapHelper = new PagerSnapHelper();
        snapHelper.attachToRecyclerView(pager);
        frame.addView(pager, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), dp(8) + statusBarHeight(), dp(4), dp(8));
        topBar.setBackgroundColor(session.bookMode ? readerBackground : mediaViewerChromeColor());
        TextView nameView = label(item.name, 14, true);
        nameView.setTextColor(session.bookMode ? readerForeground : Color.WHITE);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        TextView counterView = label("", 13, false);
        counterView.setTextColor(session.bookMode ? readerForeground : mediaViewerMutedTextColor());
        counterView.setPadding(dp(10), 0, dp(10), 0);
        ImageButton closeButton = videoIconButton(R.drawable.ic_filehub_close, t("Close"));
        if (session.bookMode) closeButton.setColorFilter(readerForeground);
        topBar.addView(nameView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(counterView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        topBar.addView(closeButton, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        frame.addView(topBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setPadding(dp(8), dp(6), dp(8), dp(8) + navigationBarHeight());
        bottomBar.setBackgroundColor(session.bookMode ? readerBackground : mediaViewerChromeColor());
        attachViewerSwipeDownToDismiss(dialog, topBar, item.name);
        ImageButton prevButton = videoIconButton(R.drawable.ic_filehub_skip_previous, t("Previous page"));
        ImageButton moreButton = videoIconButton(R.drawable.ic_filehub_more_vert, t("More"));
        ImageButton nextButton = videoIconButton(R.drawable.ic_filehub_skip_next, t("Next page"));
        if (session.bookMode) {
            prevButton.setColorFilter(readerForeground);
            moreButton.setColorFilter(readerForeground);
            nextButton.setColorFilter(readerForeground);
        }
        SeekBar pageSeek = new SeekBar(this);
        pageSeek.setContentDescription(t("Page scrubber"));
        LinearLayout buttonRow = new LinearLayout(this);
        buttonRow.setOrientation(LinearLayout.HORIZONTAL);
        buttonRow.setGravity(Gravity.CENTER);
        buttonRow.addView(prevButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        buttonRow.addView(moreButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        buttonRow.addView(nextButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottomBar.addView(pageSeek, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)));
        bottomBar.addView(buttonRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        frame.addView(bottomBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        View pageIndicator = new View(this);
        pageIndicator.setBackgroundColor(Ui.color(this, Ui.PRIMARY));
        FrameLayout.LayoutParams indicatorParams = new FrameLayout.LayoutParams(dp(2), dp(2), Gravity.BOTTOM | Gravity.START);
        indicatorParams.setMargins(0, 0, 0, dp(68) + navigationBarHeight());
        frame.addView(pageIndicator, indicatorParams);

        int[] current = new int[] { savedPage };
        boolean[] seekingPage = new boolean[] {false};
        Runnable updatePageIndicator = () -> frame.post(() -> {
            int width = frame.getWidth();
            if (width <= 0 || session.pageCount <= 0) return;
            float ratio = (current[0] + 1f) / session.pageCount;
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) pageIndicator.getLayoutParams();
            params.width = Math.max(dp(12), Math.min(width, Math.round(width * ratio)));
            pageIndicator.setLayoutParams(params);
        });
        Runnable toggleBars = () -> {
            boolean visible = topBar.getVisibility() != View.VISIBLE;
            setViewerBarsVisible(topBar, bottomBar, visible);
        };
        Runnable[] pageChanged = new Runnable[1];
        pageChanged[0] = () -> {
            int pos = Math.max(0, Math.min(session.pageCount - 1, current[0]));
            counterView.setText((pos + 1) + " / " + session.pageCount);
            pageSeek.setMax(Math.max(0, session.pageCount - 1));
            pageSeek.setEnabled(session.pageCount > 1);
            if (!seekingPage[0]) pageSeek.setProgress(pos);
            updatePageIndicator.run();
            savePdfPagePosition(session.positionKey, pos, session.pageCount);
            rememberBookReading(item, session.positionKey, pos, session.pageCount);
            pdfPipeline(session).moveTo(pos);
        };

        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return;
                View snapView = snapHelper.findSnapView(pagerLayout);
                if (snapView == null) return;
                int pos = pagerLayout.getPosition(snapView);
                if (pos == RecyclerView.NO_POSITION || pos == current[0]) return;
                current[0] = pos;
                pageChanged[0].run();
            }
        });

        PdfPageAdapter adapter = new PdfPageAdapter(session, toggleBars,
            fraction -> handleBookPageTap(fraction, session.rtl, pager, current), dialog::dismiss);
        pager.setAdapter(adapter);
        pager.scrollToPosition(savedPage);
        pageSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) counterView.setText((progress + 1) + " / " + session.pageCount);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {
                seekingPage[0] = true;
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                seekingPage[0] = false;
                int targetPage = Math.max(0, Math.min(bar.getProgress(), session.pageCount - 1));
                pager.stopScroll();
                current[0] = targetPage;
                pagerLayout.scrollToPositionWithOffset(targetPage, 0);
                pageChanged[0].run();
            }
        });
        prevButton.setOnClickListener(v -> {
            if (current[0] > 0) pager.smoothScrollToPosition(current[0] - 1);
        });
        nextButton.setOnClickListener(v -> {
            if (current[0] < session.pageCount - 1) pager.smoothScrollToPosition(current[0] + 1);
        });
        moreButton.setOnClickListener(v -> showPdfPagerActions(session, dialog, () -> {
            pager.setLayoutDirection(session.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            int count = adapter.getItemCount();
            if (count > 0) adapter.notifyItemRangeChanged(0, count);
        }));
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            session.reads.cancel();
            if (activePdfSession == session) { activePdfSession = null; activePdfPager = null; }
            savePdfPagePosition(session.positionKey, current[0], session.pageCount);
            rememberBookReading(item, session.positionKey, current[0], session.pageCount);
            refreshListAdapters();
            synchronized (session.renderLock) {
                session.closed = true;
                try {
                    session.renderer.close();
                } catch (Exception ignored) {
                }
                try {
                    session.fd.close();
                } catch (Exception ignored) {
                }
            }
        });
        pageChanged[0].run();
        dialog.setContentView(frame);
        dialog.show();
    }

    private void showPdfPagerActions(PdfViewerSession session, Dialog dialog, Runnable applyDirection) {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Info", fileMeta(session.item), "view", () -> showFileInfo(session.item)));
        actions.add(new MoreAction("Share", session.item.name, "operate share", () -> shareFile(session.item)));
        actions.add(new MoreAction("Copy path", session.item.path, "operate copy", () -> copyPath(session.item)));
        actions.add(new MoreAction("Reading direction", session.rtl ? t("Right to left (book)") : t("Left to right"), "view media", () -> {
            session.rtl = !session.rtl;
            prefs().edit().putBoolean(PREF_PDF_RTL, session.rtl).apply();
            applyDirection.run();
            Toast.makeText(this, t("Reading direction") + ": " + (session.rtl ? t("Right to left (book)") : t("Left to right")), Toast.LENGTH_SHORT).show();
        }));
        actions.add(new MoreAction("Clear saved page", session.file.getName(), "view media", () -> {
            prefs().edit().remove(session.positionKey).apply();
            Toast.makeText(this, t("Cleared saved position"), Toast.LENGTH_SHORT).show();
        }));
        actions.add(new MoreAction("Reveal in folder", parentOf(session.item), "places view", () -> {
            dialog.dismiss();
            revealInFolder(session.item);
        }));
        showActionList(session.item.name, actions);
    }

    private ReaderPagePipeline pdfPipeline(PdfViewerSession session) {
        if (session.pipeline == null || session.pipeline.isCancelled()) {
            session.pipeline = new ReaderPagePipeline(session.reads, session.pageCount, readerWorker, readerPrefetchWorker,
                index -> renderPdfPage(session, index), new ReaderPagePipeline.Cache() {
                    public Bitmap get(int index) { return viewerBitmapCache.get(session.cacheKeyBase + index); }
                    public void put(int index, Bitmap bitmap) { viewerBitmapCache.put(session.cacheKeyBase + index, bitmap); }
                });
        }
        return session.pipeline;
    }

    private Bitmap renderPdfPage(PdfViewerSession session, int pageIndex) throws Exception {
        synchronized (session.renderLock) {
            ReadScope.checkCurrent();
            if (session.closed) return null;
            PdfRenderer.Page page = session.renderer.openPage(pageIndex);
            try {
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                int targetWidth = Math.max(1, Math.min(metrics.widthPixels * 2, dp(2560)));
                int targetHeight = (int)Math.min(Integer.MAX_VALUE, Math.max(1L, (long)targetWidth * page.getHeight() / Math.max(1, page.getWidth())));
                int[] size = ReaderBitmapBudget.renderSize(targetWidth, targetHeight, Math.max(1L, viewerBitmapCache.maxSize()/20L), 2560);
                Bitmap bitmap = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.WHITE);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return bitmap;
            } finally {
                page.close();
            }
        }
    }

    private void savePdfPagePosition(String key, int pageIndex, int pageCount) {
        if (pageIndex <= 0 || pageIndex >= pageCount - 1) prefs().edit().remove(key).apply();
        else prefs().edit().putInt(key, pageIndex).apply();
    }

    private final class PdfPageAdapter extends RecyclerView.Adapter<PdfPageAdapter.PageHolder> {
        private final PdfViewerSession session;
        private final Runnable onTap;
        private final java.util.function.DoublePredicate onPageTap;
        private final Runnable onClose;

        PdfPageAdapter(PdfViewerSession session, Runnable onTap, java.util.function.DoublePredicate onPageTap, Runnable onClose) {
            this.session = session;
            this.onTap = onTap;
            this.onPageTap = onPageTap;
            this.onClose = onClose;
        }

        @Override
        public int getItemCount() {
            return session.pageCount;
        }

        @Override
        public PageHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            FrameLayout cell = new FrameLayout(MainActivity.this);
            cell.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.MATCH_PARENT));
            ZoomImageView image = new ZoomImageView(MainActivity.this);
            if (session.bookMode) image.setBackgroundColor(Ui.dark(MainActivity.this) ? Color.rgb(24, 27, 31) : Color.rgb(247, 240, 225));
            cell.addView(image, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            TextView status = label("", 13, false);
            status.setTextColor(session.bookMode ? (Ui.dark(MainActivity.this) ? Color.rgb(166, 174, 184) : Color.rgb(111, 92, 72)) : mediaViewerMutedTextColor());
            status.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            cell.addView(status, statusParams);
            return new PageHolder(cell, image, status);
        }

        @Override
        public void onBindViewHolder(PageHolder holder, int position) {
            String key = session.cacheKeyBase + position;
            holder.bindKey = key;
            holder.image.onSingleTap = onTap;
            holder.image.onPageTap = session.bookMode ? onPageTap : null;
            holder.image.onSwipeDown = null;
            Bitmap cached = viewerBitmapCache.get(key);
            if (cached != null) {
                holder.image.setBitmapFit(cached);
                holder.status.setVisibility(View.GONE);
                return;
            }
            holder.image.setImageDrawable(null);
            holder.status.setVisibility(View.VISIBLE);
            holder.status.setText(t("Rendering page..."));
            pdfPipeline(session).request(position, (bitmap, error) -> {
                if (!key.equals(holder.bindKey)) return;
                if (bitmap != null) { holder.image.setBitmapFit(bitmap); holder.status.setVisibility(View.GONE); }
                else { holder.status.setVisibility(View.VISIBLE); holder.status.setText(error); }
            });
        }


        final class PageHolder extends RecyclerView.ViewHolder {
            final ZoomImageView image;
            final TextView status;
            String bindKey = "";

            PageHolder(View root, ZoomImageView image, TextView status) {
                super(root);
                this.image = image;
                this.status = status;
            }
        }
    }

    private void showArchiveViewer(FileItem item, File file) throws Exception {
        showTextContentViewer(item, readArchivePreview(file), true);
    }

    private void showOfficeViewer(FileItem item, File file) throws Exception {
        showTextContentViewer(item, readOfficePreview(item.name, file), false);
    }

    private void showEpubViewer(FileItem item, File file) throws Exception {
        List<EpubChapter> chapters = readEpubChapters(file);
        if (chapters.isEmpty()) {
            showTextContentViewer(item, readEpubPreview(file), false);
            return;
        }

        EpubViewerSession session = new EpubViewerSession();
        session.bookMode = bookshelfMode;
        session.file = file;
        session.chapters.addAll(chapters);
        session.textSize = Math.max(0, Math.min(2, prefs().getInt(PREF_EPUB_TEXT_SIZE, 1)));
        session.theme = Math.max(0, Math.min(2, prefs().getInt(PREF_EPUB_READER_THEME, Ui.dark(this) ? 2 : 0)));

        Dialog dialog = viewerDialog(item.name, epubReaderBackground(session.theme));
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(epubReaderBackground(session.theme));

        RecyclerView pager = new RecyclerView(this);
        LinearLayoutManager pagerLayout = new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false);
        pager.setLayoutManager(pagerLayout);
        pager.setItemViewCacheSize(1);
        PagerSnapHelper snapHelper = new PagerSnapHelper();
        snapHelper.attachToRecyclerView(pager);
        frame.addView(pager, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(12), dp(8) + statusBarHeight(), dp(4), dp(8));
        topBar.setBackgroundColor(epubReaderBackground(session.theme));
        TextView nameView = label(item.name, 14, true);
        nameView.setTextColor(epubReaderForeground(session.theme));
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        TextView counterView = label("", 13, false);
        counterView.setTextColor(epubReaderMuted(session.theme));
        counterView.setPadding(dp(10), 0, dp(10), 0);
        ImageButton closeButton = videoIconButton(R.drawable.ic_filehub_close, t("Close"));
        topBar.addView(nameView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        topBar.addView(counterView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        topBar.addView(closeButton, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        frame.addView(topBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        attachViewerSwipeDownToDismiss(dialog, topBar, item.name);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setPadding(dp(8), dp(6), dp(8), dp(14) + navigationBarHeight());
        bottomBar.setBackgroundColor(epubReaderBackground(session.theme));
        ImageButton prevButton = videoIconButton(R.drawable.ic_filehub_skip_previous, t("Previous chapter"));
        ImageButton contentsButton = videoIconButton(R.drawable.ic_filehub_list, t("Contents"));
        ImageButton nextButton = videoIconButton(R.drawable.ic_filehub_skip_next, t("Next chapter"));
        ImageButton settingsButton = videoIconButton(R.drawable.ic_filehub_edit, t("Reading settings"));
        ImageButton[] readerButtons = {prevButton, contentsButton, nextButton, settingsButton, closeButton};
        for (ImageButton button : readerButtons) button.setColorFilter(epubReaderForeground(session.theme));
        bottomBar.addView(prevButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottomBar.addView(contentsButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottomBar.addView(nextButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bottomBar.addView(settingsButton, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        frame.addView(bottomBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        String chapterKey = readingPositionKey("epub", item);
        int[] current = new int[] { Math.max(0, Math.min(chapters.size() - 1, shelfSavedPage(item, restoreMediaPagePosition(chapterKey)))) };
        EpubChapterAdapter adapter = new EpubChapterAdapter(session, () -> {
            int visibility = topBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE;
            topBar.setVisibility(visibility);
            bottomBar.setVisibility(visibility);
        }, fraction -> handleBookPageTap(fraction, pager.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL, pager, current));
        pager.setAdapter(adapter);
        pager.scrollToPosition(current[0]);

        Runnable updateHeader = () -> {
            EpubChapter chapter = session.chapters.get(current[0]);
            nameView.setText(chapter.title == null || chapter.title.isEmpty() ? item.name : chapter.title);
            counterView.setText((current[0] + 1) + " / " + session.chapters.size());
            saveMediaPagePosition(chapterKey, current[0]);
            rememberBookReading(item, PREF_MEDIA_POS_PREFIX + chapterKey, current[0], chapters.size());
        };

        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView recyclerView, int newState) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) return;
                View snapView = snapHelper.findSnapView(pagerLayout);
                if (snapView == null) return;
                int pos = pagerLayout.getPosition(snapView);
                if (pos == RecyclerView.NO_POSITION || pos == current[0]) return;
                current[0] = pos;
                updateHeader.run();
            }
        });

        prevButton.setOnClickListener(v -> {
            if (current[0] > 0) pager.smoothScrollToPosition(current[0] - 1);
        });
        nextButton.setOnClickListener(v -> {
            if (current[0] < session.chapters.size() - 1) pager.smoothScrollToPosition(current[0] + 1);
        });
        contentsButton.setOnClickListener(v -> showEpubContents(session, current[0], target -> { pager.stopScroll(); current[0] = target; pagerLayout.scrollToPositionWithOffset(target, 0); updateHeader.run(); }));
        settingsButton.setOnClickListener(v -> showEpubViewerActions(session, adapter, () -> {
            int background = epubReaderBackground(session.theme);
            frame.setBackgroundColor(background);
            topBar.setBackgroundColor(background);
            bottomBar.setBackgroundColor(background);
            nameView.setTextColor(epubReaderForeground(session.theme));
            counterView.setTextColor(epubReaderMuted(session.theme));
            for (ImageButton button : readerButtons) button.setColorFilter(epubReaderForeground(session.theme));
            applyViewerWindow(dialog, background);
        }));
        closeButton.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            saveMediaPagePosition(chapterKey, current[0]);
            rememberBookReading(item, PREF_MEDIA_POS_PREFIX + chapterKey, current[0], chapters.size());
            refreshListAdapters();
        });
        dialog.setContentView(frame);
        dialog.show();
        applyViewerWindow(dialog, epubReaderBackground(session.theme));
        updateHeader.run();
    }

    private int restoreMediaPagePosition(String key) {
        return prefs().getInt(PREF_MEDIA_POS_PREFIX + key, 0);
    }

    private void saveMediaPagePosition(String key, int page) {
        prefs().edit().putInt(PREF_MEDIA_POS_PREFIX + key, Math.max(0, page)).apply();
    }

    private void showEpubContents(EpubViewerSession session, int current, java.util.function.IntConsumer select) {
        List<MoreAction> actions = new ArrayList<>();
        for (int i = 0; i < session.chapters.size(); i++) {
            final int chapterIndex = i;
            String title = session.chapters.get(i).title;
            if (title == null || title.trim().isEmpty()) title = t("Chapter") + " " + (i + 1);
            actions.add(new MoreAction((i + 1) + ". " + title,
                i == current ? t("Reading now") : "", "view media", () -> select.accept(chapterIndex)));
        }
        showActionList("Contents", actions);
    }

    private void showEpubViewerActions(EpubViewerSession session, EpubChapterAdapter adapter, Runnable applyTheme) {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Small text", epubTextSizeLabel(0), "edit", () -> setEpubTextSize(session, adapter, 0)));
        actions.add(new MoreAction("Medium text", epubTextSizeLabel(1), "edit", () -> setEpubTextSize(session, adapter, 1)));
        actions.add(new MoreAction("Large text", epubTextSizeLabel(2), "edit", () -> setEpubTextSize(session, adapter, 2)));
        actions.add(new MoreAction("White paper", session.theme == 0 ? t("Selected") : "", "view media", () -> setEpubReaderTheme(session, adapter, 0, applyTheme)));
        actions.add(new MoreAction("Warm paper", session.theme == 1 ? t("Selected") : "", "view media", () -> setEpubReaderTheme(session, adapter, 1, applyTheme)));
        actions.add(new MoreAction("Dark paper", session.theme == 2 ? t("Selected") : "", "view media", () -> setEpubReaderTheme(session, adapter, 2, applyTheme)));
        showActionList("Reading settings", actions);
    }

    private void setEpubReaderTheme(EpubViewerSession session, EpubChapterAdapter adapter, int theme, Runnable applyTheme) {
        session.theme = Math.max(0, Math.min(2, theme));
        prefs().edit().putInt(PREF_EPUB_READER_THEME, session.theme).apply();
        applyTheme.run();
        int count = adapter.getItemCount();
        if (count > 0) adapter.notifyItemRangeChanged(0, count);
    }

    private int epubReaderBackground(int theme) {
        return theme == 1 ? Color.rgb(247, 240, 225) : theme == 2 ? Color.rgb(24, 27, 31) : Color.WHITE;
    }

    private int epubReaderForeground(int theme) {
        return theme == 1 ? Color.rgb(58, 47, 38) : theme == 2 ? Color.rgb(229, 231, 235) : Color.rgb(30, 32, 35);
    }

    private int epubReaderMuted(int theme) {
        return theme == 1 ? Color.rgb(111, 92, 72) : theme == 2 ? Color.rgb(166, 174, 184) : Color.rgb(104, 108, 113);
    }

    private void setEpubTextSize(EpubViewerSession session, EpubChapterAdapter adapter, int size) {
        session.textSize = Math.max(0, Math.min(2, size));
        prefs().edit().putInt(PREF_EPUB_TEXT_SIZE, session.textSize).apply();
        int count = adapter.getItemCount();
        if (count > 0) adapter.notifyItemRangeChanged(0, count);
    }

    private String epubTextSizeLabel(int size) {
        if (size <= 0) return "Small";
        if (size >= 2) return "Large";
        return "Medium";
    }

    private List<EpubChapter> readEpubChapters(File file) throws Exception {
        List<EpubChapter> chapters = new ArrayList<>();
        try (ZipFile zip = new ZipFile(file)) {
            String opfPath = epubOpfPath(zip);
            if (opfPath != null && !opfPath.isEmpty()) {
                chapters.addAll(readEpubSpineChapters(zip, opfPath));
            }
            if (chapters.isEmpty()) chapters.addAll(readEpubHtmlEntries(zip));
        }
        return chapters;
    }

    private String epubOpfPath(ZipFile zip) {
        ZipEntry container = zip.getEntry("META-INF/container.xml");
        if (container == null) return "";
        try {
            String xml = readZipEntryText(zip.getInputStream(container));
            java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("full-path\\s*=\\s*[\"']([^\"']+\\.opf)[\"']", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(xml);
            return matcher.find() ? matcher.group(1) : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private List<EpubChapter> readEpubSpineChapters(ZipFile zip, String opfPath) throws Exception {
        List<EpubChapter> chapters = new ArrayList<>();
        ZipEntry opfEntry = zip.getEntry(opfPath);
        if (opfEntry == null) return chapters;
        String opf = readZipEntryText(zip.getInputStream(opfEntry));
        String base = "";
        int slash = opfPath.lastIndexOf('/');
        if (slash >= 0) base = opfPath.substring(0, slash + 1);

        java.util.Map<String, String> manifest = new java.util.HashMap<>();
        java.util.regex.Matcher itemMatcher = java.util.regex.Pattern
            .compile("<item\\b[^>]*>", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(opf);
        while (itemMatcher.find()) {
            String tag = itemMatcher.group();
            String id = xmlAttr(tag, "id");
            String href = xmlAttr(tag, "href");
            String mediaType = xmlAttr(tag, "media-type").toLowerCase(Locale.US);
            if (id.isEmpty() || href.isEmpty()) continue;
            String lowerHref = href.toLowerCase(Locale.US);
            if (mediaType.contains("xhtml") || mediaType.contains("html") || lowerHref.endsWith(".xhtml") || lowerHref.endsWith(".html") || lowerHref.endsWith(".htm")) {
                manifest.put(id, normalizeZipPath(base + href));
            }
        }

        Set<String> added = new HashSet<>();
        java.util.regex.Matcher spineMatcher = java.util.regex.Pattern
            .compile("<itemref\\b[^>]*>", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(opf);
        while (spineMatcher.find() && chapters.size() < 300) {
            String idref = xmlAttr(spineMatcher.group(), "idref");
            String path = manifest.get(idref);
            if (path == null || !added.add(path)) continue;
            ZipEntry chapterEntry = zip.getEntry(path);
            if (chapterEntry == null) continue;
            String html = readZipEntryText(zip.getInputStream(chapterEntry));
            chapters.add(new EpubChapter(epubChapterTitle(path, html), path, html));
        }
        return chapters;
    }

    private List<EpubChapter> readEpubHtmlEntries(ZipFile zip) throws Exception {
        List<EpubChapter> chapters = new ArrayList<>();
        Enumeration<? extends ZipEntry> entries = zip.entries();
        while (entries.hasMoreElements() && chapters.size() < 300) {
            ZipEntry entry = entries.nextElement();
            if (entry.isDirectory()) continue;
            String lower = entry.getName().toLowerCase(Locale.US);
            if (!lower.endsWith(".xhtml") && !lower.endsWith(".html") && !lower.endsWith(".htm")) continue;
            String html = readZipEntryText(zip.getInputStream(entry));
            if (xmlText(html).trim().isEmpty()) continue;
            chapters.add(new EpubChapter(epubChapterTitle(entry.getName(), html), entry.getName(), html));
        }
        return chapters;
    }

    private String xmlAttr(String tag, String name) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
            .compile("\\b" + java.util.regex.Pattern.quote(name) + "\\s*=\\s*[\"']([^\"']*)[\"']", java.util.regex.Pattern.CASE_INSENSITIVE)
            .matcher(tag);
        return matcher.find() ? matcher.group(1) : "";
    }

    private String normalizeZipPath(String path) {
        String[] parts = path.replace('\\', '/').split("/");
        List<String> stack = new ArrayList<>();
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part)) continue;
            if ("..".equals(part)) {
                if (!stack.isEmpty()) stack.remove(stack.size() - 1);
            } else {
                stack.add(part);
            }
        }
        return TextUtils.join("/", stack);
    }

    private String epubChapterTitle(String path, String html) {
        java.util.regex.Matcher titleMatcher = java.util.regex.Pattern
            .compile("<title[^>]*>(.*?)</title>", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL)
            .matcher(html);
        if (titleMatcher.find()) {
            String titleText = xmlText(titleMatcher.group(1));
            if (!titleText.isEmpty()) return titleText;
        }
        java.util.regex.Matcher headingMatcher = java.util.regex.Pattern
            .compile("<h[1-3][^>]*>(.*?)</h[1-3]>", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.DOTALL)
            .matcher(html);
        if (headingMatcher.find()) {
            String heading = xmlText(headingMatcher.group(1));
            if (!heading.isEmpty()) return heading;
        }
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private String styledEpubHtml(EpubViewerSession session, EpubChapter chapter) {
        int fontPercent = session.textSize <= 0 ? 104 : session.textSize >= 2 ? 134 : 118;
        String background = htmlColor(epubReaderBackground(session.theme));
        String foreground = htmlColor(epubReaderForeground(session.theme));
        String muted = htmlColor(epubReaderMuted(session.theme));
        int topPadding = Math.max(132, pxToCss(statusBarHeight() + dp(72)));
        int bottomPadding = Math.max(116, pxToCss(navigationBarHeight() + dp(78)));
        String viewport = "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=3\">";
        String css = viewport + "<style>html,body{margin:0;padding:0;background:" + background + ";color:" + foreground + ";}" +
            "body{font-family:sans-serif;font-size:" + fontPercent + "%;line-height:1.72;padding:" + topPadding + "px 20px " + bottomPadding + "px;box-sizing:border-box;}" +
            "img,svg,video{max-width:100%;height:auto;}a{color:" + htmlColor(Ui.color(this, Ui.PRIMARY)) + ";}" +
            "p{margin:0 0 1em;}h1,h2,h3{line-height:1.32;margin:1.2em 0 .65em;}small,figcaption{color:" + muted + ";}" +
            "</style>";
        String html = chapter.html == null ? "" : chapter.html;
        if (html.toLowerCase(Locale.US).contains("<head")) {
            return html.replaceFirst("(?i)<head([^>]*)>", "<head$1>" + css);
        }
        if (html.toLowerCase(Locale.US).contains("<html")) {
            return html.replaceFirst("(?i)<html([^>]*)>", "<html$1><head>" + css + "</head>");
        }
        return "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" + css + "</head><body>" + html + "</body></html>";
    }

    private String htmlColor(int color) {
        return String.format(Locale.US, "#%06X", 0xFFFFFF & color);
    }

    private int pxToCss(int px) {
        float density = Math.max(1f, getResources().getDisplayMetrics().density);
        return Math.round(px / density);
    }

    private String epubChapterBaseUrl(EpubChapter chapter) {
        String path = chapter == null ? "" : safe(chapter.path);
        int slash = path.lastIndexOf('/');
        String base = slash >= 0 ? path.substring(0, slash + 1) : "";
        return "https://filehub.local/epub/" + Uri.encode(base, "/") + "/";
    }

    private android.webkit.WebViewClient epubResourceClient(EpubViewerSession session) {
        return new android.webkit.WebViewClient() {
            @Override
            public android.webkit.WebResourceResponse shouldInterceptRequest(WebView view, android.webkit.WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return null;
                return epubResourceResponse(session, request.getUrl());
            }
        };
    }

    private android.webkit.WebResourceResponse epubResourceResponse(EpubViewerSession session, Uri uri) {
        if (session == null || session.file == null || uri == null) return null;
        if (!"filehub.local".equalsIgnoreCase(safe(uri.getHost()))) return null;
        String requestPath = safe(uri.getPath());
        if (!requestPath.startsWith("/epub/")) return null;
        String entryPath = normalizeZipPath(Uri.decode(requestPath.substring("/epub/".length())));
        if (entryPath.isEmpty()) return null;
        try (ZipFile zip = new ZipFile(session.file)) {
            ZipEntry entry = zip.getEntry(entryPath);
            if (entry == null || entry.isDirectory()) return null;
            byte[] bytes = readZipEntryBytes(zip.getInputStream(entry), 4 * 1024 * 1024);
            return new android.webkit.WebResourceResponse(mimeFor(entryPath), "UTF-8", new ByteArrayInputStream(bytes));
        } catch (Exception ex) {
            return null;
        }
    }

    private byte[] readZipEntryBytes(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        int read;
        int total = 0;
        while ((read = in.read(buffer)) != -1) {
            if (total + read > maxBytes) read = Math.max(0, maxBytes - total);
            if (read > 0) out.write(buffer, 0, read);
            total += read;
            if (total >= maxBytes) break;
        }
        return out.toByteArray();
    }

    private void attachEpubWebViewGestureBridge(WebView web, boolean bookMode, java.util.function.DoublePredicate onPageTap) {
        android.view.GestureDetector taps = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                if (!bookMode || web.getWidth() <= 0) return false;
                WebView.HitTestResult hit = web.getHitTestResult();
                if (hit != null && hit.getType() != WebView.HitTestResult.UNKNOWN_TYPE
                        && hit.getType() != WebView.HitTestResult.IMAGE_TYPE) return false;
                double fraction = event.getX() / web.getWidth();
                int delta = BookTapNavigation.pageDelta(fraction, web.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
                if (delta == 0) { web.performClick(); return true; }
                if (web.canScrollVertically(delta)) {
                    web.scrollBy(0, delta * Math.max(1, Math.round(web.getHeight() * .85f)));
                    return true;
                }
                return onPageTap.test(fraction);
            }
        });
        web.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            boolean horizontalPaging;
            boolean verticalReading;

            @Override public boolean onTouch(View view, MotionEvent event) {
                taps.onTouchEvent(event);
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        horizontalPaging = false;
                        verticalReading = false;
                        if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(false);
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        float absDx = Math.abs(dx);
                        float absDy = Math.abs(dy);
                        if (!verticalReading && absDx > dp(28) && absDx > absDy * 1.18f) {
                            horizontalPaging = true;
                            if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(false);
                            return false;
                        }
                        if (!horizontalPaging && absDy > dp(18) && absDy > absDx * 1.08f) {
                            verticalReading = true;
                            if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        return false;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (view.getParent() != null) view.getParent().requestDisallowInterceptTouchEvent(false);
                        horizontalPaging = false;
                        verticalReading = false;
                        return false;
                    default:
                        return false;
                }
            }
        });
    }

    private final class EpubChapterAdapter extends RecyclerView.Adapter<EpubChapterAdapter.ChapterHolder> {
        private final EpubViewerSession session;
        private final Runnable onTap;
        private final java.util.function.DoublePredicate onPageTap;

        EpubChapterAdapter(EpubViewerSession session, Runnable onTap, java.util.function.DoublePredicate onPageTap) {
            this.session = session;
            this.onTap = onTap;
            this.onPageTap = onPageTap;
        }

        @Override
        public ChapterHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            FrameLayout root = new FrameLayout(MainActivity.this);
            int pageWidth = Math.max(getResources().getDisplayMetrics().widthPixels, parent.getMeasuredWidth());
            root.setLayoutParams(new RecyclerView.LayoutParams(pageWidth, ViewGroup.LayoutParams.MATCH_PARENT));
            WebView web = new WebView(MainActivity.this);
            web.setBackgroundColor(epubReaderBackground(session.theme));
            web.getSettings().setJavaScriptEnabled(false);
            web.getSettings().setBuiltInZoomControls(true);
            web.getSettings().setDisplayZoomControls(false);
            web.getSettings().setLoadWithOverviewMode(false);
            web.getSettings().setUseWideViewPort(false);
            web.setWebViewClient(epubResourceClient(session));
            attachEpubWebViewGestureBridge(web, session.bookMode, onPageTap);
            web.setOnClickListener(v -> onTap.run());
            root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            return new ChapterHolder(root, web);
        }

        @Override
        public void onBindViewHolder(ChapterHolder holder, int position) {
            EpubChapter chapter = session.chapters.get(position);
            holder.web.setBackgroundColor(epubReaderBackground(session.theme));
            holder.web.loadDataWithBaseURL(epubChapterBaseUrl(chapter), styledEpubHtml(session, chapter), "text/html", "UTF-8", null);
        }

        @Override
        public int getItemCount() {
            return session.chapters.size();
        }

        final class ChapterHolder extends RecyclerView.ViewHolder {
            final WebView web;

            ChapterHolder(View root, WebView web) {
                super(root);
                this.web = web;
            }
        }
    }

    private String readEpubPreview(File file) throws Exception {
        StringBuilder builder = new StringBuilder();
        builder.append(file.getName()).append('\n').append(formatBytes(file.length())).append(" EPUB preview\n\n");
        int sections = 0;
        try (ZipInputStream zip = new ZipInputStream(new FileInputStream(file))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null && sections < 80 && builder.length() < 500_000) {
                String entryName = entry.getName().toLowerCase(Locale.US);
                if ((entryName.endsWith(".xhtml") || entryName.endsWith(".html") || entryName.endsWith(".htm")) && !entry.isDirectory()) {
                    String text = xmlText(readZipEntryText(zip));
                    if (!text.trim().isEmpty()) {
                        builder.append("[").append(entry.getName()).append("]\n");
                        builder.append(text.trim()).append("\n\n");
                        sections++;
                    }
                }
                zip.closeEntry();
            }
        }
        if (sections == 0) builder.append("No readable EPUB text found.\n");
        return builder.toString();
    }

    private String readOfficePreview(String name, File file) throws Exception {
        String safeName = name == null || name.trim().isEmpty() ? file.getName() : name;
        String lower = safeName == null ? "" : safeName.toLowerCase(Locale.US);
        StringBuilder builder = new StringBuilder();
        builder.append(safeName).append('\n').append(formatBytes(file.length())).append(" Office preview\n\n");
        int extracted = 0;
        try (ZipInputStream zip = new ZipInputStream(new FileInputStream(file))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null && extracted < 120) {
                String entryName = entry.getName();
                boolean useful = (lower.endsWith(".docx") && "word/document.xml".equals(entryName)) ||
                    (lower.endsWith(".xlsx") && (entryName.startsWith("xl/worksheets/") || "xl/sharedStrings.xml".equals(entryName))) ||
                    (lower.endsWith(".pptx") && entryName.startsWith("ppt/slides/")) ||
                    ((lower.endsWith(".odt") || lower.endsWith(".ods") || lower.endsWith(".odp")) && "content.xml".equals(entryName));
                if (useful) {
                    String text = xmlText(readZipEntryText(zip));
                    if (!text.trim().isEmpty()) {
                        builder.append("[").append(entryName).append("]\n");
                        builder.append(text.trim()).append("\n\n");
                        extracted++;
                    }
                }
                zip.closeEntry();
            }
        }
        if (extracted == 0) builder.append("No readable text found.\n");
        return builder.toString();
    }

    private String readZipEntryText(InputStream in) throws Exception {
        // Keep the decoder across reads: UTF-8 characters can span buffer boundaries.
        java.io.Reader reader = new java.io.InputStreamReader(in, StandardCharsets.UTF_8);
        StringBuilder builder = new StringBuilder();
        char[] buffer = new char[4096];
        final int limit = 512 * 1024;
        int read;
        while (builder.length() < limit && (read = reader.read(buffer, 0, Math.min(buffer.length, limit - builder.length()))) != -1) {
            builder.append(buffer, 0, read);
        }
        return builder.toString();
    }

    private String xmlText(String xml) {
        String text = xml
            .replaceAll("<[^>]+>", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'");
        return text.replaceAll("\\s+", " ").trim();
    }

    private String readArchivePreview(File file) throws Exception {
        StringBuilder builder = new StringBuilder();
        if (!isZipCompatibleArchive(file.getName())) {
            builder.append(file.getName()).append('\n');
            builder.append(formatBytes(file.length())).append(" archive\n\n");
            builder.append("Format: ").append(extension(file.getName()).toUpperCase(Locale.US)).append('\n');
            builder.append("This compressed format can be kept, copied, renamed, moved, deleted, and shared in FILNIO.\n");
            builder.append("Entry listing is available for ZIP, CBZ, JAR, and APK archives.");
            return builder.toString();
        }
        int total = 0;
        int shown = 0;
        long bytes = 0;
        StringBuilder entries = new StringBuilder();
        try (ZipInputStream zip = new ZipInputStream(new FileInputStream(file))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                total++;
                if (!entry.isDirectory() && entry.getSize() > 0) bytes += entry.getSize();
                if (shown < 1000) {
                    String size = entry.isDirectory() ? "<DIR>" : entry.getSize() >= 0 ? formatBytes(entry.getSize()) : "?";
                    entries.append(String.format(Locale.US, "%-10s  %s\n", size, entry.getName()));
                    shown++;
                }
                zip.closeEntry();
            }
        }
        builder.append(file.getName()).append('\n');
        builder.append(formatBytes(file.length())).append(" archive\n");
        builder.append("Entries: ").append(total).append('\n');
        builder.append("Known uncompressed size: ").append(formatBytes(bytes)).append("\n\n");
        if (total == 0) builder.append("(empty archive)");
        else builder.append(entries);
        if (total > shown) builder.append("\n... ").append(total - shown).append(" more entries");
        return builder.toString();
    }

    private boolean isZipCompatibleArchive(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.US);
        return lower.endsWith(".zip") || lower.endsWith(".cbz") || lower.endsWith(".jar") || lower.endsWith(".apk");
    }

    private void showR3dViewer(FileItem item, File file) throws Exception {
        File preview = localR3dPreviewFile(file);
        if (preview != null) {
            FileItem previewItem = new FileItem(preview.getName(), preview.getAbsolutePath(), false, preview.length(), preview.lastModified());
            showVideoViewer(previewItem, preview);
            return;
        }
        showTextContentViewer(item, r3dPreviewInfo(item.name, file.length(), file.getParent()), false);
    }

    private File localR3dPreviewFile(File file) {
        if (file == null) return null;
        File parent = file.getParentFile();
        if (parent == null) return null;
        for (String name : r3dPreviewCandidateNames(file.getName())) {
            File candidate = new File(parent, name);
            if (candidate.isFile()) return candidate;
        }
        File[] files = parent.listFiles();
        if (files == null) return null;
        String base = baseName(file.getName()).toLowerCase(Locale.US);
        for (File candidate : files) {
            String lower = candidate.getName().toLowerCase(Locale.US);
            if (candidate.isFile() && lower.endsWith(".mp4") && lower.contains(base) && lower.contains("preview")) return candidate;
        }
        return null;
    }

    private void openRemoteR3dPreview(FileItem item) {
        if (bottomStatus != null) bottomStatus.setText(t("Looking for R3D preview") + " " + item.name);
        ReadScope reads = beginPreviewRead();
        reads.execute(browseWorker, () -> {
            FileItem preview = null;
            String error = null;
            try {
                preview = remoteR3dPreviewItem(item);
            } catch (Exception ex) {
                error = ex.getMessage();
            }
            FileItem finalPreview = preview;
            String finalError = error;
            postRead(reads, () -> {
                if (finalPreview != null) {
                    addTransferLog("R3D preview open: " + item.name + " -> " + finalPreview.name);
                    openRemotePlayable(finalPreview, true);
                    return;
                }
                if (finalError != null) addTransferLog("R3D preview lookup failed: " + finalError);
                if (bottomStatus != null) bottomStatus.setText(t("R3D preview not found") + " " + item.name);
                showTextContentViewer(item, r3dPreviewInfo(item.name, item.size, remoteParent(item.path)), false);
            });
        });
    }

    private FileItem remoteR3dPreviewItem(FileItem item) throws Exception {
        String parent = remoteParent(item.path);
        List<FileItem> entries = remoteList(parent);
        Set<String> names = new HashSet<>(r3dPreviewCandidateNames(item.name));
        for (FileItem entry : entries) {
            if (!entry.directory && names.contains(entry.name)) return entry;
        }
        String base = baseName(item.name).toLowerCase(Locale.US);
        for (FileItem entry : entries) {
            String lower = entry.name == null ? "" : entry.name.toLowerCase(Locale.US);
            if (!entry.directory && lower.endsWith(".mp4") && lower.contains(base) && lower.contains("preview")) return entry;
        }
        return null;
    }

    private Set<String> r3dPreviewCandidateNames(String name) {
        Set<String> names = new LinkedHashSet<>();
        String safe = name == null ? "video.r3d" : name;
        String base = baseName(safe);
        names.add(base + "_r3dpreview.mp4");
        names.add(base + "_preview.mp4");
        names.add(safe + "_r3dpreview.mp4");
        return names;
    }

    private String baseName(String name) {
        String safe = name == null ? "" : name;
        int dot = safe.lastIndexOf('.');
        return dot > 0 ? safe.substring(0, dot) : safe;
    }

    private String r3dPreviewInfo(String name, long size, String location) {
        StringBuilder builder = new StringBuilder();
        builder.append(name == null ? "R3D" : name).append('\n');
        builder.append(formatBytesOrZero(size)).append("  RED R3D\n\n");
        if (japaneseUi()) {
            builder.append("R3DはAndroid端末側の標準デコーダでは直接再生できません。\n");
            builder.append("同じフォルダにプレビューMP4があれば、FILNIOはその動画をアプリ内で再生します。\n\n");
            builder.append("探す候補:\n");
        } else {
            builder.append("Android cannot decode RED R3D directly on this device.\n");
            builder.append("When a preview MP4 exists next to the R3D file, FILNIO opens that video in-app.\n\n");
            builder.append("Preview candidates:\n");
        }
        for (String candidate : r3dPreviewCandidateNames(name)) builder.append("- ").append(candidate).append('\n');
        if (location != null && !location.trim().isEmpty()) builder.append("\n").append(location);
        return builder.toString();
    }

    // --- FILNIO内蔵の3Dビューアへの受け渡し -----------------------------------

    /** 端末内のモデルファイルをアプリ内の3Dビューアで開く。 */
    private boolean openIn3dViewer(File file, String displayName) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", file);
            Intent intent = new Intent(this, ModelViewerActivity.class);
            intent.setAction(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "model/gltf-binary");
            intent.putExtra("filnio.name", displayName);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return true;
        } catch (Exception ex) {
            Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    /**
     * .blend をPCでGLBに変換させてから端末にダウンロードし、内蔵3Dビューアに渡す。
     * 変換はPC側のBlenderが行う（Blenderは端末では動かないため）。
     */
    private void showBlendIn3d(FileItem item) {
        String base = blenderViewerBaseUrl();
        if (base.isEmpty()) {
            showBlenderUnavailable(item);
            return;
        }
        if (bottomStatus != null) bottomStatus.setText(t("Converting for 3D view") + " " + item.name);
        worker.execute(() -> {
            try {
                JSONObject request = new JSONObject();
                request.put("path", item.path);
                request.put("quality", "mobile");
                JSONObject started = blenderViewerRequest(base, "/model", request);
                String job = started.optString("job", "");
                if (job.isEmpty()) throw new Exception("変換ジョブを開始できませんでした");

                JSONObject state = started;
                for (int i = 0; i < 240 && !"done".equals(state.optString("state")); i++) {
                    if ("error".equals(state.optString("state"))) {
                        throw new Exception(state.optString("error", "変換に失敗しました"));
                    }
                    Thread.sleep(1_000);
                    state = blenderViewerRequest(base, "/model/state?job=" + job, null);
                    final JSONObject snapshot = state;
                    main.post(() -> {
                        if (bottomStatus == null) return;
                        String step = snapshot.optString("step", "");
                        bottomStatus.setText(t("Converting for 3D view") + " " + item.name
                                + (step.isEmpty() ? "" : " (" + step + ")"));
                    });
                }
                if (!"done".equals(state.optString("state"))) throw new Exception("変換がタイムアウトしました");

                File folder = new File(getCacheDir(), "models-3d");
                if (!folder.exists() && !folder.mkdirs()) throw new Exception("キャッシュを作成できません");
                String name = state.optString("name", stripExtension(item.name) + ".glb");
                File target = new File(folder, safeFileName(name));
                downloadToFile(base + "/model/file?job=" + job, target);

                main.post(() -> {
                    if (bottomStatus != null) bottomStatus.setText(t("Opening") + " " + name);
                    openIn3dViewer(target, name);
                });
            } catch (Exception ex) {
                main.post(() -> {
                    Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
                    showBlenderViewer(item); // PC側レンダリング（従来方式）にフォールバック
                });
            }
        });
    }

    private void downloadToFile(String url, File target) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(120_000);
        connection.setUseCaches(false);
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new Exception("HTTP " + status);
            try (InputStream input = connection.getInputStream();
                 OutputStream output = new FileOutputStream(target)) {
                byte[] buffer = new byte[256 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            }
        } finally {
            connection.disconnect();
        }
    }

    private String stripExtension(String name) {
        int dot = safe(name).lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : safe(name);
    }

    private void showBlenderUnavailable(FileItem item) {
        showInfoSheet(
            item.name,
            t("Blender files are viewed through the read-only viewer on the PC that stores the file.") + "\n\n" +
                t("Open this file from its configured network share."),
            null
        );
    }

    private String blenderViewerBaseUrl() {
        String host = safe(activeRemoteHost).trim();
        if (host.isEmpty()) host = remoteHostOnly(activeRemoteHostSpec);
        if (host.contains(":")) host = "[" + host.replace("[", "").replace("]", "") + "]";
        return host.isEmpty() ? "" : "http://" + host + ":8788";
    }

    private JSONObject blenderViewerRequest(String base, String path, JSONObject body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(base + path).openConnection();
        connection.setConnectTimeout(5_000);
        connection.setReadTimeout(20_000);
        connection.setUseCaches(false);
        if (body != null) {
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
            }
        }
        int status = connection.getResponseCode();
        InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
        String text = stream == null ? "" : readText(stream);
        connection.disconnect();
        JSONObject result = text.trim().isEmpty() ? new JSONObject() : new JSONObject(text);
        if (status < 200 || status >= 300) throw new Exception(result.optString("error", "Blender viewer HTTP " + status));
        return result;
    }

    private Bitmap blenderViewerFrame(String base, String session) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(base + "/frame.jpg?session=" + session + "&t=" + System.nanoTime()).openConnection();
        connection.setConnectTimeout(5_000);
        connection.setReadTimeout(20_000);
        connection.setUseCaches(false);
        if (connection.getResponseCode() != 200) {
            connection.disconnect();
            return null;
        }
        try (InputStream input = connection.getInputStream()) {
            return BitmapFactory.decodeStream(input);
        } finally {
            connection.disconnect();
        }
    }

    private void sendBlenderCommand(String base, String session, String action, String name, Boolean visible, Integer frame) {
        worker.execute(() -> {
            try {
                JSONObject command = new JSONObject();
                command.put("session", session);
                command.put("action", action);
                if (name != null) command.put("name", name);
                if (visible != null) command.put("visible", visible);
                if (frame != null) command.put("frame", frame);
                blenderViewerRequest(base, "/command", command);
            } catch (Exception ex) {
                main.post(() -> Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void showBlenderViewer(FileItem item) {
        String base = blenderViewerBaseUrl();
        if (base.isEmpty()) {
            Toast.makeText(this, t("Blender viewer host is unavailable"), Toast.LENGTH_LONG).show();
            return;
        }
        Dialog dialog = viewerDialog(item.name, Color.rgb(14, 17, 20));
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(Color.rgb(14, 17, 20));
        shell.setPadding(dp(12), statusBarHeight() + dp(8), dp(12), navigationBarHeight() + dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton close = videoIconButton(R.drawable.ic_filehub_close, "Close");
        TextView title = new TextView(this);
        title.setText(item.name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(close, new LinearLayout.LayoutParams(dp(52), dp(52)));
        top.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1f));
        shell.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        FrameLayout viewport = new FrameLayout(this);
        ImageView frame = new ImageView(this);
        frame.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.setBackgroundColor(Color.BLACK);
        TextView loading = new TextView(this);
        loading.setText(t("Opening Blender view…"));
        loading.setGravity(Gravity.CENTER);
        loading.setTextColor(Color.LTGRAY);
        viewport.addView(frame, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        viewport.addView(loading, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shell.addView(viewport, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView frameLabel = new TextView(this);
        frameLabel.setGravity(Gravity.CENTER);
        frameLabel.setTextColor(Color.LTGRAY);
        frameLabel.setTextSize(12);
        shell.addView(frameLabel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)));
        SeekBar timeline = new SeekBar(this);
        timeline.setEnabled(false);
        shell.addView(timeline, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        ImageButton play = mediaIconButton(R.drawable.ic_filehub_play, "Play", true);
        Button layers = compactButton(t("Layers"));
        layers.setEnabled(false);
        controls.addView(play, new LinearLayout.LayoutParams(dp(72), dp(64)));
        LinearLayout.LayoutParams layerParams = new LinearLayout.LayoutParams(dp(132), dp(52));
        layerParams.setMargins(dp(18), 0, 0, 0);
        controls.addView(layers, layerParams);
        shell.addView(controls, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(74)));
        dialog.setContentView(shell);

        final String[] session = {""};
        final JSONObject[] latestState = {new JSONObject()};
        final boolean[] polling = {false};
        final boolean[] playing = {false};
        final long[] lastUpdated = {-1L};
        final Runnable[] poll = new Runnable[1];

        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) { }
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) {
                if (!session[0].isEmpty()) sendBlenderCommand(base, session[0], "seek", null, null, bar.getProgress());
            }
        });
        play.setOnClickListener(v -> {
            if (session[0].isEmpty()) return;
            playing[0] = !playing[0];
            play.setImageResource(playing[0] ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
            play.setContentDescription(t(playing[0] ? "Pause" : "Play"));
            sendBlenderCommand(base, session[0], playing[0] ? "play" : "pause", null, null, null);
        });
        layers.setOnClickListener(v -> {
            org.json.JSONArray values = latestState[0].optJSONArray("collections");
            if (values == null || values.length() == 0) return;
            String[] names = new String[values.length()];
            boolean[] checked = new boolean[values.length()];
            for (int i = 0; i < values.length(); i++) {
                JSONObject value = values.optJSONObject(i);
                names[i] = value == null ? "" : value.optString("name");
                checked[i] = value != null && value.optBoolean("visible", true);
            }
            new AlertDialog.Builder(this)
                .setTitle(t("Layers"))
                .setMultiChoiceItems(names, checked, (d, which, enabled) -> {
                    if (which >= 0 && which < names.length) sendBlenderCommand(base, session[0], "collection", names[which], enabled, null);
                })
                .setPositiveButton(t("Done"), null)
                .show();
        });

        poll[0] = () -> {
            if (!dialog.isShowing() || session[0].isEmpty() || polling[0]) return;
            polling[0] = true;
            worker.execute(() -> {
                try {
                    JSONObject state = blenderViewerRequest(base, "/state?session=" + session[0], null);
                    long updated = Math.round(state.optDouble("updated", 0) * 1000d);
                    Bitmap bitmap = state.optBoolean("ready") && updated != lastUpdated[0] ? blenderViewerFrame(base, session[0]) : null;
                    main.post(() -> {
                        polling[0] = false;
                        latestState[0] = state;
                        playing[0] = state.optBoolean("playing", false);
                        play.setImageResource(playing[0] ? R.drawable.ic_filehub_pause : R.drawable.ic_filehub_play);
                        int start = state.optInt("start", 1);
                        int end = Math.max(start, state.optInt("end", start));
                        int current = Math.max(start, Math.min(end, state.optInt("frame", start)));
                        timeline.setMin(start);
                        timeline.setMax(end);
                        if (!timeline.isPressed()) timeline.setProgress(current);
                        timeline.setEnabled(state.optBoolean("ready"));
                        layers.setEnabled(state.optJSONArray("collections") != null);
                        frameLabel.setText(current + " / " + end);
                        if (bitmap != null) {
                            lastUpdated[0] = updated;
                            frame.setImageBitmap(bitmap);
                            loading.setVisibility(View.GONE);
                        } else if (!state.optString("error").isEmpty()) {
                            loading.setText(state.optString("error"));
                        } else {
                            loading.setText(state.optString("status", t("Opening Blender view…")));
                        }
                        main.postDelayed(poll[0], playing[0] ? 250 : 650);
                    });
                } catch (Exception ex) {
                    main.post(() -> {
                        polling[0] = false;
                        loading.setText(ex.getMessage());
                        main.postDelayed(poll[0], 1500);
                    });
                }
            });
        };

        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            main.removeCallbacks(poll[0]);
            if (!session[0].isEmpty()) worker.execute(() -> {
                try {
                    blenderViewerRequest(base, "/close", new JSONObject().put("session", session[0]));
                } catch (Exception ignored) { }
            });
        });
        dialog.show();
        worker.execute(() -> {
            try {
                JSONObject opened = blenderViewerRequest(base, "/open", new JSONObject().put("path", item.path));
                session[0] = opened.getString("session");
                main.post(poll[0]);
            } catch (Exception ex) {
                main.post(() -> loading.setText(ex.getMessage()));
            }
        });
    }

    private void showUnsupportedViewer(FileItem item) {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Smart preview", "Text when readable, HEX otherwise", "view", () -> {
            try {
                showSmartPreview(item, new File(item.path));
            } catch (Exception ex) {
                Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        actions.add(new MoreAction("HEX preview", "Inspect first 64 KB", "view", () -> {
            try {
                showHexViewer(item, new File(item.path));
            } catch (Exception ex) {
                Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        actions.add(new MoreAction("Info", formatBytesOrZero(item.size), "view", () -> showFileInfo(item)));
        actions.add(new MoreAction("Calculate size", item.directory ? "Scan folder" : formatBytesOrZero(item.size), "view search", () -> calculateSize(item)));
        actions.add(new MoreAction("SHA-256", "Calculate checksum", "view copy", () -> calculateSha256(item)));
        actions.add(new MoreAction("Parent folder", parentOf(item), "places", () -> openPath(parentOf(item), "Parent")));
        actions.add(new MoreAction("Reveal in folder", item.name, "places", () -> revealInFolder(item)));
        actions.add(new MoreAction("Copy path", item.path, "copy", () -> copyPath(item)));
        actions.add(new MoreAction("Share", item.name, "share", () -> shareFile(item)));
        actions.add(new MoreAction("Duplicate", item.name, "copy", () -> duplicateItem(item)));
        actions.add(new MoreAction("Rename", item.name, "edit", () -> renameItem(item)));
        actions.add(new MoreAction("Delete", item.name, "delete", () -> deleteItem(item)));
        showActionList(item.name, actions);
    }

    private void showSmartPreview(FileItem item, File file) throws Exception {
        if (looksTextual(file)) showTextViewer(item, file);
        else showHexViewer(item, file);
    }

    private boolean looksTextual(File file) throws Exception {
        int limit = (int) Math.min(file.length(), 4096);
        if (limit <= 0) return true;
        int control = 0;
        int total = 0;
        try (InputStream in = new FileInputStream(file)) {
            for (int i = 0; i < limit; i++) {
                int value = in.read();
                if (value < 0) break;
                total++;
                if (value == 0) return false;
                if (value < 32 && value != '\n' && value != '\r' && value != '\t') control++;
            }
        }
        return total == 0 || control < Math.max(8, total / 20);
    }

    private void showHexViewer(FileItem item, File file) throws Exception {
        showTextContentViewer(item, readHexPreview(file), true);
    }

    private String readHexPreview(File file) throws Exception {
        StringBuilder builder = new StringBuilder();
        builder.append(file.getName()).append('\n');
        builder.append(formatBytes(file.length())).append("  HEX preview first 64 KB\n\n");
        byte[] buffer = new byte[(int) Math.min(file.length(), 64 * 1024)];
        int length;
        try (InputStream in = new FileInputStream(file)) {
            length = in.read(buffer);
        }
        if (length <= 0) return builder.append("(empty)").toString();
        for (int offset = 0; offset < length; offset += 16) {
            builder.append(String.format(Locale.US, "%08X  ", offset));
            StringBuilder ascii = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                int index = offset + i;
                if (index < length) {
                    int value = buffer[index] & 0xff;
                    builder.append(String.format(Locale.US, "%02X ", value));
                    ascii.append(value >= 32 && value < 127 ? (char) value : '.');
                } else {
                    builder.append("   ");
                    ascii.append(' ');
                }
                if (i == 7) builder.append(' ');
            }
            builder.append(" |").append(ascii).append("|\n");
        }
        return builder.toString();
    }

    private String mimeFor(String name) {
        return FileTypes.mimeFor(name);
    }

    private String remoteParent(String path) {
        if (path == null || path.isEmpty() || "/".equals(path)) return "/";
        int index = path.lastIndexOf('/');
        return index <= 0 ? "/" : path.substring(0, index);
    }

    private void rememberSmbShare(String path) {
        if (!"smb".equals(normalizeRemoteProtocol(activeRemoteProtocol))) return;
        String clean = normalizeRemoteFolderPath(path);
        if ("/".equals(clean)) return;
        int end = clean.indexOf('/', 1);
        activeSmbShare = end < 0 ? clean : clean.substring(0, end);
    }

    private String remoteTitle(String path) {
        if (path == null || path.isEmpty() || "/".equals(path)) return t("Server root");
        if (path.matches("^/[A-Za-z]:$")) return path.substring(1) + " drive";
        int index = path.lastIndexOf('/');
        String name = index >= 0 ? path.substring(index + 1) : path;
        return name == null || name.isEmpty() ? path : name;
    }

    private boolean shouldReturnHomeForLocal(String path) {
        if (path == null || path.isEmpty() || "/".equals(path)) return true;
        String normalized = new File(path).getAbsolutePath();
        String storageRoot = Environment.getExternalStorageDirectory().getAbsolutePath();
        return !normalized.equals(storageRoot) && storageRoot.startsWith(normalized + File.separator);
    }

    private String formatBytes(long bytes) {
        if (bytes <= 0) return "";
        String[] units = {"B", "KB", "MB", "GB"};
        double value = bytes;
        int unit = 0;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(Locale.US, unit == 0 ? "%.0f %s" : "%.1f %s", value, units[unit]);
    }

    private String formatBytesOrZero(long bytes) {
        return bytes <= 0 ? "0 B" : formatBytes(bytes);
    }

    private boolean hasSharedFileAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE)
            && granted(Manifest.permission.WRITE_EXTERNAL_STORAGE);
    }

    private boolean ensureLegacyWriteAccess(String path) {
        if (Build.VERSION.SDK_INT >= 30 || path == null || granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)) return true;
        File location = new File(path);
        String root = Environment.getExternalStorageDirectory().getAbsolutePath();
        String own = "/Android/data/" + getPackageName();
        // Resolve legacy aliases for the primary shared volume.
        String absolute;
        try {
            absolute = location.getCanonicalPath();
        } catch (IOException ignored) {
            absolute = location.getAbsolutePath();
        }
        if (!absolute.equals(root) && !absolute.startsWith(root + "/")) return true;
        if (absolute.equals(root + own) || absolute.startsWith(root + own + "/")) return true;
        showLegacyStorageAccess();
        return false;
    }

    private void showLegacyStorageAccess() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Allow file access", "Allow reading and changing files", "settings storage", this::requestMediaPermissions));
        actions.add(new MoreAction("App settings", "Open storage permission settings", "settings storage", this::openAppSettings));
        showActionList("Storage permission needed", actions);
    }

    private void requestMediaPermissions() {
        if (Build.VERSION.SDK_INT >= 33) {
            List<String> missing = new ArrayList<>();
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.READ_MEDIA_IMAGES);
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.READ_MEDIA_VIDEO);
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.READ_MEDIA_AUDIO);
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.POST_NOTIFICATIONS);
            if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 100);
        } else {
            List<String> missing = new ArrayList<>();
            if (!granted(Manifest.permission.READ_EXTERNAL_STORAGE)) missing.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            if (Build.VERSION.SDK_INT < 30 && !granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                missing.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
            if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 100);
        }
    }

    private void requestAllFilesAccess() {
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Open Settings", t("All-files access message"), "settings storage", this::openAllFilesSettings));
        actions.add(new MoreAction("Permissions", t("Review current Android access"), "view storage", this::showPermissionStatus));
        showActionList("Allow all-files access", actions);
    }

    private void showFolderAccessError(String path) {
        boolean androidMedia = path != null && path.contains("/Android/media");
        StringBuilder message = new StringBuilder();
        message.append(t("Cannot open")).append(":\n").append(path).append("\n\n");
        if (androidMedia && Build.VERSION.SDK_INT >= 30) {
            message.append(t("Android restricts this folder. Enable all-files access for FILNIO, then try again."));
        } else {
            message.append(t("The folder may be blocked by Android storage permissions, missing, or unavailable."));
        }
        List<MoreAction> actions = new ArrayList<>();
        String report = message.toString();
        actions.add(new MoreAction("Details", report, "view", () -> showInfoSheet("Folder access blocked", report, () -> copyPlainText("FILNIO folder access", report))));
        actions.add(new MoreAction("Permissions", t("Review current Android access"), "view storage", this::showPermissionStatus));
        if (Build.VERSION.SDK_INT >= 30) {
            actions.add(new MoreAction("Open Settings", t("All-files access message"), "settings storage", this::openAllFilesSettings));
        } else {
            actions.add(new MoreAction("Allow file access", "Allow reading and changing files", "settings storage", this::showLegacyStorageAccess));
        }
        showActionList("Folder access blocked", actions);
    }

    private void showPermissionStatus() {
        StringBuilder status = new StringBuilder();
        status.append(t("Media permissions")).append('\n');
        if (Build.VERSION.SDK_INT >= 33) {
            status.append(t("Images")).append(": ").append(t(granted(Manifest.permission.READ_MEDIA_IMAGES) ? "Allowed" : "Missing")).append('\n');
            status.append(t("Videos")).append(": ").append(t(granted(Manifest.permission.READ_MEDIA_VIDEO) ? "Allowed" : "Missing")).append('\n');
            status.append(t("Audio")).append(": ").append(t(granted(Manifest.permission.READ_MEDIA_AUDIO) ? "Allowed" : "Missing")).append('\n');
        } else {
            status.append(t(Build.VERSION.SDK_INT < 30 ? "Read files" : "External storage")).append(": ").append(t(granted(Manifest.permission.READ_EXTERNAL_STORAGE) ? "Allowed" : "Missing")).append('\n');
        }
        if (Build.VERSION.SDK_INT >= 30) {
            status.append('\n').append(t("All-files access")).append('\n');
            status.append(t(Environment.isExternalStorageManager() ? "Allowed" : "Missing"));
        } else {
            status.append(t("Change files")).append(": ").append(t(granted(Manifest.permission.WRITE_EXTERNAL_STORAGE) ? "Allowed" : "Missing"));
        }
        status.append("\n\n").append(t("Battery optimization")).append('\n');
        status.append(t(isIgnoringBatteryOptimizations() ? "Allowed" : "Missing"));
        if (Build.VERSION.SDK_INT >= 30) status.append("\n\n").append(t("Android/media and some app folders may require all-files access."));
        status.append("\n\n").append(t("Disable battery optimization for stable screen-off playback."));
        String report = status.toString();
        List<MoreAction> actions = new ArrayList<>();
        actions.add(new MoreAction("Status", report, "view storage", () -> showInfoSheet("Permissions", report, () -> copyPlainText("FILNIO permissions", report))));
        actions.add(new MoreAction("App settings", t("Open Settings"), "settings", this::openAppSettings));
        if (Build.VERSION.SDK_INT >= 30) {
            actions.add(new MoreAction("Request media", t("Media permissions"), "settings storage", this::requestMediaPermissions));
        } else if (!hasSharedFileAccess()) {
            actions.add(new MoreAction("Allow file access", "Allow reading and changing files", "settings storage", this::requestMediaPermissions));
        }
        if (Build.VERSION.SDK_INT >= 30) actions.add(new MoreAction("All-files", t("All-files access"), "settings storage", this::openAllFilesSettings));
        actions.add(new MoreAction("Battery", t("Disable battery optimization for stable screen-off playback."), "settings", this::openBatteryOptimizationSettings));
        showActionList("Permissions", actions);
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isIgnoringBatteryOptimizations() {
        try {
            PowerManager manager = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return manager != null && manager.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception ignored) {
            return false;
        }
    }

    private void openBatteryOptimizationSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (android.content.ActivityNotFoundException | SecurityException ignored) {
            openAppSettings();
        }
    }

    private void openAllFilesSettings() {
        try {
            Intent intent;
            if (Build.VERSION.SDK_INT >= 30) {
                intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
            } else {
                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(Uri.parse("package:" + getPackageName()));
            }
            startActivity(intent);
        } catch (Exception ex) {
            openAppSettings();
        }
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private TextView label(String text, int sp, boolean bold) {
        TextView view = new TextView(this);
        view.setText(t(text));
        view.setTextSize(sp);
        view.setTextColor(Ui.color(this, bold ? Ui.ON_SURFACE : Ui.ON_SURFACE_VARIANT));
        view.setIncludeFontPadding(false);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return view;
    }

    private TextView section(String text) {
        TextView view = label(text, 11, true);
        view.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        view.setPadding(0, dp(8), 0, dp(6));
        return view;
    }

    private Button sideButton(String text) {
        Button button = new Button(this);
        button.setText(t(text));
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setPadding(dp(6), 0, dp(6), 0);
        button.setTextSize(shortScreen() ? 10 : phoneCompact() ? 11 : 12);
        button.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        button.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), dp(8)));
        return button;
    }

    private Button toolbarButton(String text) {
        Button button = new Button(this);
        button.setText(t(text));
        button.setAllCaps(false);
        button.setMinWidth(dp(48));
        button.setMinimumWidth(dp(48));
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(0, 0, 0, 0);
        button.setIncludeFontPadding(false);
        button.setGravity(Gravity.CENTER);
        button.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        button.setTextSize(shortScreen() ? 12 : phoneCompact() ? 13 : 14);
        button.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        button.setBackgroundColor(Color.TRANSPARENT);
        return button;
    }

    private void styleProtocolChoice(Button button, boolean selected) {
        if (button == null) return;
        button.setTextColor(selected ? Color.WHITE : Ui.color(this, Ui.ON_SURFACE));
        button.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        button.setBackground(filledRoundedBg(selected ? Ui.color(this, Ui.PRIMARY) : Ui.color(this, Ui.SURFACE_VARIANT), dp(18)));
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setStateListAnimator(null);
        button.setElevation(0);
    }

    private ImageButton iconButton(String text) {
        ImageButton button = new ImageButton(this);
        int icon = toolbarIconRes(text);
        if (icon != 0) {
            button.setImageResource(icon);
        }
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setAdjustViewBounds(false);
        button.setColorFilter(Ui.color(this, Ui.ON_SURFACE));
        button.setContentDescription(t(toolbarIconLabel(text)));
        button.setMinimumWidth(dp(48));
        button.setMinimumHeight(dp(48));
        return button;
    }

    private String toolbarIconLabel(String text) {
        if ("‹".equals(text) || "←".equals(text) || "↑".equals(text)) return "Back";
        if ("⌂".equals(text)) return "Home";
        if ("↻".equals(text)) return "Refresh";
        if ("⌕".equals(text)) return "Search";
        if ("▦".equals(text)) return "Grid view";
        if ("⋮".equals(text) || "⋯".equals(text)) return "More";
        return text;
    }

    private boolean japaneseUi() {
        return Locale.getDefault().getLanguage().equals(Locale.JAPANESE.getLanguage());
    }

    private String t(String text) {
        if (text == null || text.isEmpty() || !japaneseUi()) return text;
        if (text.startsWith("✓ ")) return "✓ " + t(text.substring(2));
        switch (text) {
            case "FILNIO": return "FILNIO";
            case "Open source licenses": return "オープンソースライセンス";
            case "Privacy": return "プライバシー";
            case "Files, connections and shared storage": return "ファイル・接続先・共有ストレージの扱い";
            case "Server list file": return "接続先一覧ファイル";
            case "Choose a file to import": return "取り込むファイルを選択";
            case "Export": return "書き出す";
            case "Other apps with storage access can read server names, hosts, ports, usernames and folders here.": return "共有ストレージに接続名、ホスト、ポート、ユーザー名、フォルダーを保存します。アクセス権のある他のアプリも読めます。";
            case "This will replace the existing file.": return "既存のファイルを上書きします。";
            case "Android libraries": return "Androidライブラリ";
            case "Filament dependencies": return "Filamentの依存ライブラリ";
            case "Cannot open license text": return "ライセンス本文を開けませんでした";
            case "Files": return "ファイル";
            case "Home": return "ホーム";
            case "Inbox": return "受信箱";
            case "Browse": return "参照";
            case "+ Remote": return "+ リモート";
            case "Pictures": return "画像";
            case "Music": return "音楽";
            case "DCIM": return "DCIM";
            case "▥ Dual": return "2ペイン";
            case "Location": return "場所";
            case "Main file manager screen": return "ファイルマネージャーのホーム";
            case "Edit path": return "パスを編集";
            case "Search files": return "ファイルを検索";
            case "Media library": return "メディアライブラリ";
            case "Search": return "検索";
            case "folder": return "フォルダ";
            case "Opening in FILNIO...": return "FILNIOで開いています...";
            case "Cannot open shared file": return "共有ファイルを開けません";
            case "Importing to FILNIO Inbox...": return "FILNIO Inboxへ取り込み中...";
            case "Stop": return "停止";
            case "Stop all playback": return "すべての再生を停止";
            case "Playback stopped": return "再生を停止しました";
            case "Stop and close": return "停止して閉じる";
            case "Stop playback": return "再生を停止";
            case "Close audio, video, notifications, and remote streams": return "音声、動画、通知、リモートストリームを閉じます";
            case "Close player": return "プレーヤーを閉じる";
            case "Minimize player": return "プレーヤーを最小化";
            case "Swipe down to minimize": return "下へスワイプで最小化";
            case "Swipe down to close": return "下へスワイプで閉じる";
            case "Hold": return "長押し";
            case "Volume": return "音量";
            case "Brightness": return "明るさ";
            case "Playback": return "再生";
            case "Audio player": return "音楽プレーヤー";
            case "Audio dialog": return "音楽プレーヤー画面";
            case "Audio playing": return "音楽再生";
            case "Audio speed": return "音楽の速度";
            case "Audio repeat": return "音楽のリピート";
            case "Current audio": return "再生中の音声";
            case "Video player": return "動画プレーヤー";
            case "Video dialog": return "動画プレーヤー画面";
            case "Video playing": return "動画再生";
            case "Video paused": return "動画一時停止";
            case "Current video": return "再生中の動画";
            case "Previous chapter": return "前の章";
            case "Next chapter": return "次の章";
            case "Chapter": return "章";
            case "Contents": return "目次";
            case "Reading now": return "読書中";
            case "Reading settings": return "読書設定";
            case "White paper": return "白い紙";
            case "Warm paper": return "あたたかい紙";
            case "Dark paper": return "暗い背景";
            case "Selected": return "選択中";
            case "Text size": return "文字サイズ";
            case "Small text": return "小さい文字";
            case "Medium text": return "標準の文字";
            case "Large text": return "大きい文字";
            case "Small": return "小";
            case "Medium": return "中";
            case "Large": return "大";
            case "System playback": return "システム再生";
            case "Wake lock": return "WakeLock";
            case "Wi-Fi lock": return "Wi-Fi Lock";
            case "Lock holders": return "ロック保持数";
            case "Keep-alive service": return "再生サービス";
            case "Media session": return "MediaSession";
            case "System media controls": return "システム再生コントロール";
            case "Notifications": return "通知";
            case "Playback controls are hidden": return "再生コントロールは非表示です";
            case "Allow notifications for playback controls": return "再生コントロール用の通知を許可してください";
            case "Notifications are blocked for FILNIO. Allow notifications to show playback controls on the lock screen and notification shade.": return "FILNIOの通知がブロックされています。ロック画面と通知シェードに再生コントロールを表示するには通知を許可してください。";
            case "Remote stream": return "リモートストリーム";
            case "Remote status": return "リモート状態";
            case "Connection failed": return "接続に失敗しました";
            case "Reconnect current remote": return "現在のリモートへ再接続";
            case "Checking remote...": return "リモートを確認中...";
            case "Remote pwd": return "リモート現在地";
            case "Current list": return "現在の一覧";
            case "Remote check": return "リモート確認";
            case "Browser connection": return "ブラウズ接続";
            case "Stream connection": return "再生用接続";
            case "Endpoint": return "接続先";
            case "Remote label": return "リモート名";
            case "Current path": return "現在のパス";
            case "Stream registrations": return "ストリーム登録";
            case "Thumbnail loading": return "サムネイル読込中";
            case "Thumbnail skipped": return "サムネイル保留";
            case "Active": return "有効";
            case "Inactive": return "無効";
            case "Showing": return "表示中";
            case "Closed": return "閉じています";
            case "Minimized": return "最小化";
            case "Yes": return "はい";
            case "No": return "いいえ";
            case "Held": return "保持中";
            case "Not held": return "未保持";
            case "Name filter": return "名前で絞り込み";
            case "Deep name search": return "サブフォルダも検索";
            case "Find text in files": return "ファイル内テキスト検索";
            case "Find text": return "テキスト検索";
            case "Text to find": return "検索するテキスト";
            case "Clear filters": return "絞り込みを解除";
            case "Filters cleared": return "絞り込みを解除しました";
            case "No active filters": return "有効な絞り込みはありません";
            case "Try loading this folder again": return "このフォルダをもう一度読み込みます";
            case "Allow file access": return "ファイルへのアクセスを許可";
            case "Android may be hiding files. Open settings to allow access.": return "Androidが一部のファイルを非表示にしています。設定からアクセスを許可してください";
            case "Remote loading is slow. Retry.": return "読み込みが遅れています。再読み込みしてください";
            case "No files in this folder": return "このフォルダにはファイルがありません";
            case "Filter the current folder": return "現在のフォルダを絞り込み";
            case "Show all files": return "すべて表示";
            case "Show folders": return "フォルダを表示";
            case "Show images": return "画像を表示";
            case "Show videos": return "動画を表示";
            case "Show audio": return "音声を表示";
            case "Show documents": return "ドキュメントを表示";
            case "Show archives": return "圧縮ファイルを表示";
            case "Search inside subfolders": return "サブフォルダ内も検索";
            case "Search readable text files": return "読めるテキストファイルを検索";
            case "Name or path": return "名前またはパス";
            case "Deep": return "深く検索";
            case "Open a folder to search deeply": return "深い検索はフォルダを開いてから使えます";
            case "Searching...": return "検索中...";
            case "Searching text...": return "テキストを検索中...";
            case "Not in a result list": return "検索結果リストではありません";
            case "No media visible. Check media permission.": return "表示できるメディアがありません。メディア権限を確認してください";
            case "No files": return "ファイルはありません";
            case "No books here": return "ここに表示できる本はありません";
            case "This folder is empty": return "このフォルダは空です";
            case "Reload": return "再読み込み";
            case "Reload this folder": return "このフォルダを再読み込み";
            case "Text search is available in local folders": return "テキスト検索はローカルフォルダで使えます";
            case "Largest files is available in local folders": return "大きいファイルの検索はローカルフォルダで使えます";
            case "Folder analysis is available in local folders": return "フォルダ分析はローカルフォルダで使えます";
            case "Recently modified is available in local folders": return "最近更新されたファイルの検索はローカルフォルダで使えます";
            case "Empty folders is available in local folders": return "空フォルダの検索はローカルフォルダで使えます";
            case "Duplicate candidates is available in local folders": return "重複候補の検索はローカルフォルダで使えます";
            case "Scanning largest files...": return "大きいファイルをスキャン中...";
            case "Analyzing folder...": return "フォルダを分析中...";
            case "Scanning recent files...": return "最近更新されたファイルをスキャン中...";
            case "Scanning empty folders...": return "空フォルダをスキャン中...";
            case "Scanning duplicate candidates...": return "重複候補をスキャン中...";
            case "Refreshing": return "更新中";
            case "Cache status": return "キャッシュ状態";
            case "Cache cleared": return "キャッシュを消去しました";
            case "Reload thumbnails": return "サムネイルを再読み込み";
            case "Clear playback": return "再生履歴を消去";
            case "Thumbnails reloaded": return "サムネイルを再読み込みしました";
            case "Saved left": return "左ペインを保存しました";
            case "Saved right": return "右ペインを保存しました";
            case "Swapped panes": return "左右ペインを入れ替えました";
            case "Cannot favorite this view": return "この表示はお気に入りに追加できません";
            case "Added favorite": return "お気に入りに追加しました";
            case "No favorites yet": return "お気に入りはまだありません";
            case "Hidden files visible": return "隠しファイルを表示します";
            case "Hidden files hidden": return "隠しファイルを隠します";
            case "Select files first": return "先にファイルを選択してください";
            case "Open a folder to organize files": return "整理するにはフォルダを開いてください";
            case "Open a folder to paste": return "貼り付けるにはフォルダを開いてください";
            case "Open a folder to duplicate files": return "複製するにはフォルダを開いてください";
            case "Open a folder to share selected files": return "共有するにはフォルダを開いてください";
            case "Open a folder to create folders": return "フォルダを作成するにはフォルダを開いてください";
            case "Open a folder to create files": return "ファイルを作成するにはフォルダを開いてください";
            case "Open a folder to rename files": return "名前を変更するにはフォルダを開いてください";
            case "Downloading preview...": return "プレビューを準備中...";
            case "Preparing preview": return "プレビューを準備中";
            case "Preview ready": return "プレビュー準備完了";
            case "Dual pane on": return "2ペイン表示にしました";
            case "Dual pane off": return "1ペイン表示にしました";
            case "Removed favorite": return "お気に入りから削除しました";
            case "Connect first": return "先に接続してください";
            case "Set the other pane first": return "先にもう一方のペインを設定してください";
            case "Copied to other pane": return "もう一方のペインへコピーしました";
            case "Selection cleared": return "選択を解除しました";
            case "Calculating checksums...": return "チェックサムを計算中...";
            case "Select media files first": return "先にメディアファイルを選択してください";
            case "No audio or video selected": return "音声または動画が選択されていません";
            case "Renamed": return "名前を変更しました";
            case "Moved": return "移動しました";
            case "Duplicated": return "複製しました";
            case "Trash is available for local files": return "ゴミ箱はローカルファイルで使えます";
            case "Moved to Trash": return "ゴミ箱へ移動しました";
            case "Trash is empty": return "ゴミ箱は空です";
            case "Restored": return "復元しました";
            case "Deleted permanently": return "完全に削除しました";
            case "Trash emptied": return "ゴミ箱を空にしました";
            case "Zip is available in local folders": return "ZIPはローカルフォルダで使えます";
            case "Preparing ZIP...": return "ZIPを準備中...";
            case "Unzip is available in local folders": return "展開はローカルフォルダで使えます";
            case "Select ZIP files first": return "先にZIPファイルを選択してください";
            case "Playback positions cleared": return "再生位置を消去しました";
            case "Stats are available in local folders": return "統計はローカルフォルダで使えます";
            case "Cannot create folder": return "フォルダを作成できません";
            case "Revealed": return "表示しました";
            case "Path copied": return "パスをコピーしました";
            case "Calculating size...": return "サイズを計算中...";
            case "Checksum is for files": return "チェックサムはファイルで使えます";
            case "Calculating SHA-256...": return "SHA-256を計算中...";
            case "Checksum copied": return "チェックサムをコピーしました";
            case "Text editing is for text/source files": return "テキスト編集はテキスト/ソースファイルで使えます";
            case "Preparing editor...": return "エディタを準備中...";
            case "Preparing share...": return "共有を準備中...";
            case "No file path for": return "ファイルパスがありません";
            case "End of slideshow": return "スライドショーの最後です";
            case "Loading image...": return "画像を読み込み中...";
            case "Image failed to load": return "画像を読み込めませんでした";
            case "Image preview unavailable": return "画像プレビューはこの端末で表示できません";
            case "RAW preview unavailable": return "RAWプレビューはこの端末で表示できません";
            case "End of folder": return "フォルダの最後です";
            case "Next folder": return "次のフォルダ";
            case "Searching next folder...": return "次のフォルダを探しています...";
            case "No next folder with images": return "画像がある次のフォルダはありません";
            case "Back to first image": return "最初の画像に戻る";
            case "Auto-advance to next folder": return "次のフォルダへ自動で進む";
            case "Reading direction": return "読み進める方向";
            case "Right to left (book)": return "右から左（本のように）";
            case "Left to right": return "左から右";
            case "Slideshow interval": return "スライドショーの間隔";
            case "Page scrubber": return "ページ送りバー";
            case "Custom slideshow interval": return "スライドショー間隔を入力";
            case "Seconds": return "秒数";
            case "Slideshow": return "スライドショー";
            case "Previous image": return "前の画像";
            case "Next image": return "次の画像";
            case "Previous page": return "前のページ";
            case "Next page": return "次のページ";
            case "Clear saved page": return "保存ページを消去";
            case "Cleared saved position": return "保存位置を消去しました";
            case "Rendering page...": return "ページを描画中...";
            case "Page failed to load": return "ページを読み込めません";
            case "Close": return "閉じる";
            case "Text editor supports files up to 1 MB": return "テキストエディタは1MBまでのファイルに対応しています";
            case "Saved": return "保存しました";
            case "Browse files, media, and remote servers": return "ファイル、メディア、リモートを参照";
            case "Remote locations": return "リモートの場所";
            case "Remote": return "リモート";
            case "Remote connection": return "リモート接続";
            case "Add a remote connection": return "リモート接続を追加";
            case "SMB, SFTP and FTP": return "SMB・SFTP・FTP";
            case "Remote servers": return "リモートサーバー";
            case "servers.txt": return "servers.txt";
            case "Protocol": return "プロトコル";
            case "SFTP": return "SFTP";
            case "FTP": return "FTP";
            case "FTPS": return "FTPS";
            case "Home folder": return "ホームフォルダ";
            case "Server root": return "サーバールート";
            case "Internal storage": return "内部ストレージ";
            case "Downloads": return "ダウンロード";
            case "Images": return "画像";
            case "Videos": return "動画";
            case "Audio": return "音声";
            case "Documents": return "ドキュメント";
            case "Recent files": return "最近のファイル";
            case "File types": return "ファイルの種類";
            case "Connections": return "接続先";
            case "This device": return "この端末";
            case "Media": return "ファイルの種類";
            case "Remote / Cloud": return "接続先";
            case "Tools": return "ツール";
            case "Starred": return "スター付き";
            case "SFTP servers": return "SFTPサーバー";
            case "Transfers": return "転送";
            case "Local storage": return "ローカルストレージ";
            case "FILNIO tools": return "FILNIOツール";
            case "FILNIO Inbox": return "FILNIO Inbox";
            case "Internal storage, downloads, media folders": return "内部ストレージ、ダウンロード、メディア";
            case "Trash, cache, permissions, playback": return "ゴミ箱、キャッシュ、権限、再生";
            case "No transfers yet": return "転送履歴はありません";
            case "Copy, move, upload, and download history appears here": return "コピー、移動、アップロード、ダウンロード履歴がここに表示されます";
            case "Clear transfer history": return "転送履歴を消去";
            case "Transfer history cleared": return "転送履歴を消去しました";
            case "Tap to copy this transfer log entry": return "タップでこの履歴をコピー";
            case "Copied": return "コピーしました";
            case "Android media": return "Androidメディア";
            case "Browse all files": return "すべてのファイル";
            case "Downloaded files": return "ダウンロード済み";
            case "Photos and pictures": return "写真と画像";
            case "Movies and clips": return "動画ファイル";
            case "Music and recordings": return "音楽と録音";
            case "PDF, text, Office": return "PDF、テキスト、Office";
            case "Recently opened": return "最近開いた項目";
            case "Favorites": return "お気に入り";
            case "SMB shares": return "SMB共有";
            case "Server config": return "サーバー設定";
            case "Copy and upload queue": return "コピーとアップロード";
            case "App media folder": return "アプリのメディアフォルダ";
            case "Folder": return "フォルダ";
            case "File": return "ファイル";
            case "Folders": return "フォルダ";
            case "Grid": return "グリッド";
            case "Name and details": return "名前と詳細";
            case "Archives": return "圧縮ファイル";
            case "All": return "すべて";
            case "None": return "解除";
            case "ZIP": return "ZIP";
            case "More": return "その他";
            case "Switch to list view": return "リスト表示に切り替え";
            case "Switch to grid view": return "グリッド表示に切り替え";
            case "Switch to comfort list": return "見やすいリストに切り替え";
            case "Switch to details list": return "詳細リストに切り替え";
            case "Details list": return "詳細リスト";
            case "Comfort list": return "ゆったりリスト";
            case "Grid tiles": return "グリッドタイル";
            case "Bookshelf view": return "本棚表示";
            case "Books: images, PDF, EPUB, CBZ": return "本棚：画像・PDF・EPUB・CBZ";
            case "Image folders, PDF, EPUB and CBZ. Open to read.": return "画像フォルダー・PDF・EPUB・CBZを並べ、タップして読みます。";
            case "Preparing book": return "本を準備しています";
            case "No readable pages": return "読めるページがありません";
            case "Open collection": return "作品を開く";
            case "Image folder": return "画像フォルダー";
            case "Small rows. Best for many files and exact dates.": return "小さい行。大量のファイルや正確な日付確認向け";
            case "Large file icons with size and modified date.": return "大きめのアイコンとサイズ・更新日";
            case "Folder tiles and media thumbnails.": return "フォルダタイルとメディアサムネイル";
            case "Compact rows with file details": return "詳細付きのコンパクトな行";
            case "Large icons with dates and sizes": return "大きめのアイコンと日付・サイズ";
            case "Tiles and media thumbnails": return "タイルとメディアのサムネイル";
            case "Sort, filter, search": return "並べ替え・絞り込み・検索";
            case "View mode": return "表示形式";
            case "Select items": return "項目を選択";
            case "File operations": return "ファイル操作";
            case "New, paste, archive": return "新規作成・貼り付け・圧縮";
            case "Analyze this folder": return "このフォルダを分析";
            case "Locations and SFTP": return "場所と接続";
            case "Locations and connections": return "場所と接続";
            case "Playback diagnostics": return "再生診断";
            case "Audio, video, notification, remote stream": return "音楽、動画、通知、リモート再生";
            case "Audio, notification, remote stream": return "音楽、通知、リモート再生";
            case "Video gestures": return "動画ジェスチャー";
            case "Controls": return "操作パネル";
            case "Fullscreen": return "全画面";
            case "Hold 2x, double tap seek, swipe seek, brightness, volume": return "長押し2x、ダブルタップ、スワイプ、明るさ、音量";
            case "Hold screen": return "画面を長押し";
            case "Temporary 2x playback while holding": return "押している間だけ2倍速";
            case "Double tap left or right": return "左右をダブルタップ";
            case "Seek backward or forward 10 seconds": return "10秒戻し/送り";
            case "Swipe horizontally": return "横にスワイプ";
            case "Precise seek through the video": return "動画内を細かくシーク";
            case "Swipe vertically left": return "左側を縦スワイプ";
            case "Adjust brightness": return "明るさを調整";
            case "Swipe vertically right": return "右側を縦スワイプ";
            case "Adjust volume": return "音量を調整";
            case "Find a command": return "コマンドを検索";
            case "List, grid, or details": return "リスト・グリッド・詳細表示";
            case "Order, narrow down, or find files": return "並び替え、絞り込み、検索";
            case "Bulk select and refine selection": return "まとめて選択・条件選択";
            case "Copy, move, rename, delete": return "コピー、移動、名前変更、削除";
            case "Create, paste, zip, export": return "作成、貼り付け、ZIP、書き出し";
            case "Sizes, recent changes, duplicates": return "容量、更新日、重複候補";
            case "Local, SFTP, Google Drive, favorites": return "ローカル、リモート、Drive、お気に入り";
            case "Local, remote, Drive, favorites": return "ローカル、リモート、Drive、お気に入り";
            case "Search all available actions": return "すべての操作から検索";
            case "Copy to another folder": return "別フォルダへコピー";
            case "Move to another folder": return "別フォルダへ移動";
            case "Make a copy here": return "この場所にコピーを作成";
            case "Create folder and move items": return "フォルダ作成後に移動";
            case "Copy in the same folder": return "同じフォルダに複製";
            case "Local files only": return "ローカルファイルのみ";
            case "Permanently remove items": return "完全に削除";
            case "Rename many items": return "複数項目をまとめてリネーム";
            case "Show count, size, and paths": return "件数、サイズ、パスを表示";
            case "Create in this folder": return "このフォルダに作成";
            case "Clipboard is empty": return "クリップボードは空です";
            case "Clipboard cleared": return "クリップボードを解除しました";
            case "Copy ready": return "コピー準備完了";
            case "Move ready": return "移動準備完了";
            case "Choose destination": return "貼り付け先を選ぶ";
            case "Open a location, then paste": return "場所を開いてから貼り付け";
            case "Clear clipboard": return "クリップボードを解除";
            case "Cancel copy or move": return "コピー/移動を取り消し";
            case "Archive selected items": return "選択項目を圧縮";
            case "Create temporary ZIP to share": return "共有用ZIPを一時作成";
            case "Unzip into this folder": return "このフォルダに展開";
            case "Save names and paths": return "名前とパスを書き出し";
            case "SHA-256 for selected files": return "選択ファイルのSHA-256";
            case "M3U for selected media": return "選択メディアのM3U";
            case "New": return "新規作成";
            case "New Folder": return "新規フォルダ";
            case "New File": return "新規ファイル";
            case "Folder name": return "フォルダ名";
            case "File name": return "ファイル名";
            case "Create": return "作成";
            case "Open folder": return "フォルダを開く";
            case "Current folder": return "現在のフォルダ";
            case "Open in FILNIO": return "FILNIOで開く";
            case "Add this item to selection": return "この項目を選択に追加";
            case "Send or export this file": return "このファイルを共有/書き出し";
            case "Download": return "ダウンロード";
            case "Download folder": return "フォルダをダウンロード";
            case "Save directly to Downloads": return "ダウンロードへすぐ保存";
            case "Choose download location": return "保存先を選ぶ";
            case "Open the Android save dialog": return "Androidの保存ダイアログを開く";
            case "Download started": return "ダウンロードを開始しました";
            case "Downloaded": return "ダウンロード完了";
            case "Download failed": return "ダウンロード失敗";
            case "Cannot open Downloads": return "ダウンロードフォルダを開けません";
            case "Cannot open save dialog": return "保存ダイアログを開けません";
            case "No documents found": return "ドキュメントが見つかりません";
            case "Add to selection": return "選択に追加";
            case "Send to another app": return "他のアプリへ共有";
            case "Size, type, dates, path": return "サイズ、種類、日付、パス";
            case "Hide from Recent": return "最近に表示しない";
            case "Hide this folder and its contents": return "このフォルダと中身を最近から隠す";
            case "Hide this file": return "このファイルを最近から隠す";
            case "Hidden from Recent": return "最近に表示しないようにしました";
            case "Shown in Recent": return "最近に表示します";
            case "Show in Recent": return "最近に表示";
            case "Manage hidden Recent items": return "最近の非表示を管理";
            case "Hidden Recent items": return "最近に表示しない項目";
            case "No hidden Recent items": return "非表示項目はありません";
            case "Hide files or folders from their action menu": return "ファイルやフォルダの操作メニューから非表示にできます";
            case "Pixel folder": return "Pixelフォルダ";
            case "Always hidden": return "常に非表示";
            case "Change file or folder name": return "ファイル/フォルダ名を変更";
            case "Scan folder contents": return "フォルダ内容をスキャン";
            case "Copy full path to clipboard": return "フルパスをコピー";
            case "Paste, duplicate, path, parent": return "貼り付け、複製、パス、親フォルダ";
            case "Size, path, parent, reveal": return "サイズ、パス、親フォルダ、場所表示";
            case "Duplicate, path, parent, checksum": return "複製、パス、親フォルダ、チェックサム";
            case "Checksum, duplicate, reveal": return "チェックサム、複製、場所表示";
            case "Select, share, path, checksum": return "選択、共有、パス、チェックサム";
            case "Parent, reveal, checksum, edit text": return "親フォルダ、場所表示、チェックサム、テキスト編集";
            case "Permanently remove this item": return "この項目を完全削除";
            case "Go up one level": return "1つ上の階層へ";
            case "Open parent and filter by name": return "親フォルダで名前を絞り込み";
            case "Open text/source editor": return "テキスト/ソースを編集";
            case "Calculate checksum": return "チェックサムを計算";
            case "Find action": return "操作を検索";
            case "Enter an action name": return "操作名を入力してください";
            case "Find": return "検索";
            case "All actions": return "すべての操作";
            case "Actions": return "操作";
            case "No matching actions": return "一致する操作がありません";
            case "Back": return "戻る";
            case "Refresh": return "更新";
            case "Clear": return "消去";
            case "Sort, Filter, Search": return "並べ替え・絞り込み・検索";
            case "New, Paste, Archive": return "新規作成・貼り付け・圧縮";
            case "Analyze Folder": return "フォルダ分析";
            case "Sort": return "並べ替え";
            case "Switch details, list, or grid": return "詳細、リスト、グリッドを切り替え";
            case "Show only folders, media, docs, or archives": return "フォルダ、メディア、文書、圧縮だけ表示";
            case "Dotfiles are visible": return "ドットファイルを表示中";
            case "Dotfiles are hidden": return "ドットファイルを非表示中";
            case "Jump to a parent folder": return "親フォルダへすばやく移動";
            case "Name A-Z": return "名前 A-Z";
            case "Name Z-A": return "名前 Z-A";
            case "Date new-old": return "更新日 新しい順";
            case "Date old-new": return "更新日 古い順";
            case "Size large-small": return "サイズ 大きい順";
            case "Size small-large": return "サイズ 小さい順";
            case "Type A-Z": return "種類 A-Z";
            case "Type Z-A": return "種類 Z-A";
            case "Folders first, then file names ascending": return "フォルダ優先、名前の昇順";
            case "Folders first, then file names descending": return "フォルダ優先、名前の降順";
            case "Newest modified items first": return "更新が新しい項目から表示";
            case "Oldest modified items first": return "更新が古い項目から表示";
            case "Largest files first": return "大きいファイルから表示";
            case "Smallest files first": return "小さいファイルから表示";
            case "Group by extension A to Z": return "拡張子A-Zでまとめる";
            case "Group by extension Z to A": return "拡張子Z-Aでまとめる";
            case "Filter by type": return "種類で絞り込み";
            case "Search in this folder": return "このフォルダを検索";
            case "Hide hidden files": return "隠しファイルを非表示";
            case "Show hidden files": return "隠しファイルを表示";
            case "Breadcrumb path": return "パスを表示";
            case "Select Items": return "項目を選択";
            case "Select all": return "すべて選択";
            case "Clear selection": return "選択を解除";
            case "Invert": return "反転";
            case "Invert selection": return "選択を反転";
            case "More selection actions": return "選択操作をさらに表示";
            case "Nothing selected": return "未選択";
            case "Swap selected and unselected items": return "選択/未選択を入れ替え";
            case "Keep folders unselected": return "フォルダは選択しない";
            case "Keep files unselected": return "ファイルは選択しない";
            case "Match names like jpg, mp4, pdf": return "jpg、mp4、pdfなどに一致";
            case "Choose files above a size": return "指定サイズ以上のファイルを選択";
            case "Choose files changed after a date": return "指定日以降に変更されたファイルを選択";
            case "Select files only": return "ファイルのみ選択";
            case "Select folders only": return "フォルダのみ選択";
            case "Select by extension": return "拡張子で選択";
            case "Select by size": return "サイズで選択";
            case "Select by date": return "日付で選択";
            case "Large > 100 MB": return "大きい > 100 MB";
            case "Medium > 10 MB": return "中くらい > 10 MB";
            case "Tiny < 1 MB": return "小さい < 1 MB";
            case "Zero byte": return "0バイト";
            case "Modified today": return "今日変更";
            case "Modified this week": return "今週変更";
            case "Modified this month": return "今月変更";
            case "Older than 1 year": return "1年以上前";
            case "File Operations": return "ファイル操作";
            case "New folder or file": return "フォルダ/ファイルを作成";
            case "Create ZIP from selection": return "選択項目からZIP作成";
            case "Share selection as ZIP": return "選択項目をZIPで共有";
            case "Extract selected archive": return "選択した圧縮ファイルを展開";
            case "Export selected list": return "選択リストを書き出し";
            case "Export checksums": return "チェックサムを書き出し";
            case "Export playlist": return "プレイリストを書き出し";
            case "Copy": return "コピー";
            case "Move": return "移動";
            case "Copy selected": return "選択項目をコピー";
            case "Move selected": return "選択項目を移動";
            case "Move to new folder": return "新しいフォルダへ移動";
            case "Duplicate selected": return "選択項目を複製";
            case "Move to Trash": return "ゴミ箱へ移動";
            case "Delete selected": return "選択項目を削除";
            case "Batch rename": return "一括リネーム";
            case "Add prefix": return "先頭に追加";
            case "Add suffix": return "末尾に追加";
            case "Number sequence": return "連番に変更";
            case "Find and replace": return "検索して置換";
            case "Prefix": return "先頭に追加する文字";
            case "Suffix": return "末尾に追加する文字";
            case "Base name": return "ベース名";
            case "old=>new": return "古い文字=>新しい文字";
            case "Selected info": return "選択項目の情報";
            case "Copy selected paths": return "選択項目のパスをコピー";
            case "Copy selected names": return "選択項目の名前をコピー";
            case "Share selected text": return "選択項目をテキスト共有";
            case "Select files": return "ファイルを選択";
            case "Select folders": return "フォルダを選択";
            case "Filter type": return "種類で絞り込み";
            case "New file": return "新規ファイル";
            case "New folder": return "新規フォルダ";
            case "Create ZIP": return "ZIPを作成";
            case "Share ZIP": return "ZIPで共有";
            case "Extract ZIP": return "ZIPを展開";
            case "Back history": return "戻る履歴";
            case "Forward history": return "進む履歴";
            case "Return to source folder": return "元フォルダに戻る";
            case "Path breadcrumbs": return "パス階層";
            case "No back history": return "戻る履歴がありません";
            case "No forward history": return "進む履歴がありません";
            case "Paste here": return "ここに貼り付け";
            case "All files": return "すべてのファイル";
            case "Image files": return "画像ファイル";
            case "Video files": return "動画ファイル";
            case "Audio files": return "音声ファイル";
            case "Document files": return "ドキュメント";
            case "Archive files": return "圧縮ファイル";
            case "Storage stats": return "ストレージ情報";
            case "Free space and current location size": return "空き容量と現在の場所の容量";
            case "Break down files by type": return "ファイルを種類別に集計";
            case "Find heavy files in this folder": return "このフォルダの大きいファイルを探す";
            case "Newest changes first": return "新しい変更から表示";
            case "Find folders with no files": return "空のフォルダを探す";
            case "Same size and similar names": return "同サイズや似た名前の候補";
            case "Folder analysis": return "フォルダ分析";
            case "Largest files": return "大きいファイル";
            case "Recently modified": return "最近変更された項目";
            case "Empty folders": return "空フォルダ";
            case "Duplicate candidates": return "重複候補";
            case "Connect SFTP": return "リモートサーバー";
            case "Saved SFTP": return "保存済みリモート";
            case "Saved remote connections": return "保存済みリモート";
            case "No saved remote connections": return "保存済みリモートがありません";
            case "Connect remote": return "リモート接続";
            case "Test connection": return "接続テスト";
            case "New SFTP connection": return "新しいSFTP接続";
            case "New remote connection": return "新しいリモート接続";
            case "SFTP, FTP, FTPS": return "SFTP、FTP、FTPS";
            case "Add SFTP, FTP, or FTPS": return "SFTP、FTP、FTPSを追加";
            case "Add SMB share": return "SMB共有を追加";
            case "SMB share": return "SMB共有";
            case "Sync shared remotes": return "共有リモートを同期";
            case "Read shared FILNIO sources": return "共有FILNIOソースを読み込み";
            case "Read FILNIO/Download server list": return "FILNIO/Downloadのサーバー一覧を読み込み";
            case "Write current saved remotes": return "保存済みリモートを書き出し";
            case "Syncing shared remotes...": return "共有リモートを同期中...";
            case "Synced shared remotes": return "共有リモートを同期しました";
            case "Remote sync failed": return "リモート同期に失敗しました";
            case "Not saved": return "未保存";
            case "Saved on this device": return "この端末に保存済み";
            case "Token is not saved on this device.": return "この端末にトークンは保存されていません。";
            case "Token is saved on this device. Enter a new value to replace it.": return "この端末にトークンは保存済みです。新しい値を入れると置き換えます。";
            case "Open saved Drive folders": return "保存済みDriveフォルダを開く";
            case "Continue recent Drive folder": return "最近のDriveフォルダを続ける";
            case "Manage saved remote entries": return "保存済みリモートを管理";
            case "Manage saved remote folders": return "保存済みリモートを削除";
            case "Pinned local and remote folders": return "固定したローカル/リモート";
            case "Recently opened files and folders": return "最近開いたファイルとフォルダ";
            case "Copy, download, upload history": return "コピー、ダウンロード、アップロード履歴";
            case "Local deleted items": return "ローカルの削除済み項目";
            case "Preview and temporary files": return "プレビューと一時ファイル";
            case "Storage access status": return "ストレージ権限の状態";
            case "Dual pane locations": return "2ペインの場所";
            case "Saved remote": return "保存済みリモート";
            case "Saved connection": return "保存済み接続";
            case "Saved connections": return "保存済み接続";
            case "Credentials not saved": return "認証未設定";
            case "Add SSH, SFTP, FTP, or FTPS": return "SSH / SFTP / FTP / FTPSを追加";
            case "Check reachability": return "接続できるか確認";
            case "Import or edit server list": return "サーバー一覧を取り込み・編集";
            case "Delete saved connection": return "保存済み接続を削除";
            case "Test saved remotes": return "保存済みリモートをテスト";
            case "Testing saved remotes...": return "保存済みリモートをテスト中...";
            case "Remote test": return "リモート接続テスト";
            case "saved": return "保存済み";
            case "Open last remote": return "前回のリモートを開く";
            case "Open last SFTP": return "前回のSFTPを開く";
            case "Current remote locations": return "接続中の場所を表示";
            case "Import servers.txt": return "servers.txtを取り込み";
            case "Edit servers.txt": return "servers.txtを編集";
            case "Export saved to servers.txt": return "保存済みをservers.txtへ書き出し";
            case "Export saved": return "保存済みを書き出し";
            case "Save and import": return "保存して取り込み";
            case "Saved servers.txt": return "servers.txtを保存しました";
            case "Imported servers": return "サーバーを取り込みました";
            case "Invalid server at line": return "接続設定を読み取れません。行番号";
            case "Check the server name, host and username in connection settings.": return "接続設定でサーバー名、ホスト名、ユーザー名を確認してください。";
            case "A server field cannot be represented in servers.txt.": return "項目に区切り文字か改行が含まれているため、servers.txt に保存できません。";
            case "Cannot open the servers.txt folder.": return "servers.txt の保存先を開けません。";
            case "Cannot replace servers.txt.": return "servers.txt を更新できません。";
            case "Cannot read servers.txt.": return "servers.txt を読み込めません。";
            case "Cannot save encrypted connections.": return "接続設定を暗号化して保存できません。";
            case "Connections imported. Could not update servers.txt. Retry saving.": return "接続設定を取り込みました。servers.txt の更新に失敗したため、もう一度保存してください。";
            case "No servers.txt found": return "servers.txtが見つかりません";
            case "Remove saved SFTP": return "保存済みリモートを削除";
            case "Remove saved remote": return "保存済みリモートを削除";
            case "Remove SFTP": return "SFTP接続を削除";
            case "Remove": return "削除";
            case "Removed SFTP connection": return "SFTP接続を削除しました";
            case "Removed remote connection": return "リモート接続を削除しました";
            case "Invalid": return "無効";
            case "Host is required": return "ホストを入力してください";
            case "Test": return "テスト";
            case "Testing...": return "テスト中...";
            case "Testing connection...": return "接続をテスト中...";
            case "Connection test succeeded": return "接続テスト成功";
            case "Connection test failed": return "接続テスト失敗";
            case "Unknown error": return "不明なエラー";
            case "items": return "件";
            case "Apply": return "適用";
            case "Filter": return "絞り込み";
            case "Add current to favorites": return "現在の場所をお気に入りに追加";
            case "Recent": return "最近";
            case "No recent items yet": return "最近使った項目はありません";
            case "Open files to see them here": return "ファイルを開くと、ここに表示されます";
            case "Open": return "開く";
            case "OK": return "OK";
            case "Select": return "選択";
            case "Info": return "情報";
            case "Share": return "共有";
            case "Rename": return "名前を変更";
            case "Cannot rename": return "名前を変更できません";
            case "Copy path": return "パスをコピー";
            case "Calculate size": return "サイズを計算";
            case "Delete": return "削除";
            case "Deleted": return "削除しました";
            case "Parent folder": return "親フォルダ";
            case "Reveal in folder": return "フォルダ内で表示";
            case "Duplicate": return "複製";
            case "Edit text": return "テキスト編集";
            case "Trash": return "ゴミ箱";
            case "Empty trash": return "ゴミ箱を空にする";
            case "Delete all items in Trash.": return "ゴミ箱内のすべての項目を削除します。";
            case "Delete permanently": return "完全に削除";
            case "Cannot be undone": return "元に戻せません";
            case "Restore": return "復元";
            case "Cache": return "キャッシュ";
            case "Permissions": return "権限";
            case "Media permissions": return "メディア権限";
            case "External storage": return "外部ストレージ";
            case "Storage permission needed": return "ストレージの許可が必要です";
            case "Read files": return "ファイルの読み取り";
            case "Change files": return "ファイルの変更";
            case "Allow reading and changing files": return "ファイルの読み取りと変更を許可";
            case "All-files access": return "全ファイルアクセス";
            case "Open storage permission settings": return "ストレージ権限設定を開く";
            case "Battery optimization": return "バッテリー最適化";
            case "Battery": return "バッテリー";
            case "Stable screen-off playback": return "画面オフ再生を安定化";
            case "Disable battery optimization for stable screen-off playback.": return "画面オフ再生を安定させるには、バッテリー最適化を無効にしてください。";
            case "Review current Android access": return "現在のAndroid権限を確認";
            case "Keep using FILNIO without notification controls for now.": return "今は通知コントロールなしでFILNIOを使う";
            case "Open notification settings": return "通知設定を開く";
            case "Allowed": return "許可済み";
            case "Missing": return "未許可";
            case "Not required on this Android version": return "このAndroidバージョンでは不要です";
            case "Android/media and some app folders may require all-files access.": return "Android/mediaや一部のアプリフォルダには全ファイルアクセスが必要です。";
            case "App settings": return "アプリ設定";
            case "Request media": return "メディア権限を要求";
            case "All-files": return "全ファイル";
            case "File access blocked": return "ファイルアクセスがブロックされています";
            case "Folder access blocked": return "フォルダアクセスがブロックされています";
            case "Cannot open": return "開けません";
            case "Request": return "要求";
            case "FILNIO cannot read this file with the current Android storage permission.": return "現在のAndroidストレージ権限では、このファイルをFILNIOで読み取れません。";
            case "Documents in shared storage usually require all-files access on this Android version.": return "このAndroidバージョンでは、共有ストレージ内のPDF、Office、ZIPなどの文書ファイルに全ファイルアクセスが必要になることがあります。";
            case "Android restricts this folder. Enable all-files access for FILNIO, then try again.": return "Androidがこのフォルダへのアクセスを制限しています。FILNIOに全ファイルアクセスを許可してからもう一度開いてください。";
            case "The folder may be blocked by Android storage permissions, missing, or unavailable.": return "Androidのストレージ権限でブロックされているか、フォルダが存在しない、または利用できない可能性があります。";
            case "Pane slots": return "ペイン";
            case "Grid view": return "グリッド表示";
            case "List view": return "リスト表示";
            case "Card view": return "カード表示";
            case "Current view": return "現在の表示";
            case "Name": return "名前";
            case "Host": return "ホスト";
            case "Port": return "ポート";
            case "User": return "ユーザー";
            case "Password": return "パスワード";
            case "Private Key": return "秘密鍵";
            case "Start Folder": return "開始フォルダ";
            case "Password, optional": return "パスワード（任意）";
            case "Private key paste, optional": return "秘密鍵を貼り付け（任意）";
            case "Private key paste, SFTP only": return "秘密鍵を貼り付け（SFTPのみ）";
            case "Remote URL, host, or IP": return "URL、ホスト名、IPアドレス";
            case "Start folder, optional": return "開始フォルダ（任意）";
            case "Mute": return "消音";
            case "Muted": return "消音中";
            case "Sound": return "音声";
            case "Prev": return "前へ";
            case "Next": return "次へ";
            case "Play": return "再生";
            case "Pause": return "一時停止";
            case "Back 10 seconds": return "10秒戻る";
            case "Forward 10 seconds": return "10秒進む";
            case "Preparing video": return "動画を読み込み中";
            case "Opening": return "開いています";
            case "Loading": return "読み込み中";
            case "Paused": return "一時停止";
            case "Ended": return "再生終了";
            case "Zoom": return "拡大";
            case "Fit": return "全体";
            case "Fill": return "フィル";
            case "Loop": return "ループ";
            case "Loop On": return "ループ中";
            case "Repeat Off": return "リピートなし";
            case "Repeat One": return "1曲リピート";
            case "Repeat Folder": return "フォルダリピート";
            case "Repeat mode": return "リピート設定";
            case "Cannot play": return "再生できません";
            case "Resumed": return "再開";
            case "Speed requires Android 6+": return "速度変更にはAndroid 6以上が必要です";
            case "End of audio list": return "音声リストの最後です";
            case "Details view": return "詳細リスト";
            case "Google Drive": return "Google Drive";
            case "Google Drive folders": return "Google Drive";
            case "Open file": return "Driveのファイルを開く";
            case "Add folder": return "フォルダを追加";
            case "Drive permission needs renewal": return "フォルダへのアクセス許可を確認できません";
            case "Folder access unavailable": return "フォルダを開けません";
            case "Renew permission": return "権限を更新";
            case "Cannot access this folder. Renew permission to open it.": return "「権限を更新」からアクセスを許可";
            case "Select the same folder and allow access": return "同じフォルダを選び直してアクセスを許可";
            case "Select the same folder to renew access": return "権限を更新する元のフォルダを選択してください";
            case "Folder access could not be renewed": return "アクセス許可を保存できませんでした。もう一度お試しください。";
            case "Cannot open folder permission settings": return "フォルダの許可画面を開けませんでした";
            case "Cloud folder": return "クラウドフォルダ";
            case "Add or choose Drive folder": return "Driveフォルダを追加または選択";
            case "Open last Google Drive folder": return "前回のGoogle Driveフォルダを開く";
            case "Add Google Drive folder": return "Google Driveフォルダを追加";
            case "Add another Google Drive folder": return "Google Driveフォルダを追加";
            case "Remove Google Drive folder": return "Google Driveフォルダを削除";
            case "Pick any Drive or document folder": return "Driveやドキュメントフォルダを選択";
            case "Add Drive or document folders": return "Driveやドキュメントフォルダを追加";
            case "Keep multiple Drive locations": return "複数のDrive場所を登録";
            case "Open Drive folder": return "Driveフォルダを開く";
            case "Open saved Drive folder": return "保存済みDriveフォルダを開く";
            case "Manage saved Drive folders": return "保存済みDriveフォルダを管理";
            case "Remove saved Drive folder": return "保存済みDriveフォルダを削除";
            case "Now playing": return "再生中";
            case "Minimize": return "最小化";
            case "Device": return "この端末";
            case "Other pane": return "別ペイン";
            case "result": return "件";
            case "results": return "件";
            case "Allow all-files access": return "全ファイルアクセスを許可";
            case "All-files access message": return "Androidの制限により、全ファイルアクセスがないと一部のフォルダやファイルが表示されません。設定を開いてFILNIOに許可してください。";
            case "Open Settings": return "設定を開く";
            case "Open settings": return "設定を開く";
            case "Later": return "後で";
            case "No Google Drive folders": return "Google Driveフォルダがありません";
            case "Removed": return "削除しました";
            case "Untitled": return "名称未設定";
            case "Up one folder": return "親フォルダへ移動";
            case "Cancel": return "キャンセル";
            case "Save": return "保存";
            case "Connect": return "接続";
            case "Save & Connect": return "保存して接続";
            case "Connected": return "接続しました";
            case "Disconnected": return "切断されました";
            case "Connecting...": return "接続中...";
            case "Authentication required": return "認証情報が必要です";
            case "Connection timed out": return "接続がタイムアウトしました";
            case "Remote connect failed": return "リモート接続に失敗しました";
            case "Disconnect": return "切断";
            case "Offline": return "オフライン";
            case "Dual pane": return "2ペイン";
            case "Single pane": return "1ペイン";
            default: return text;
        }
    }

    private int toolbarIconRes(String text) {
        if ("‹".equals(text) || "←".equals(text) || "↑".equals(text)) return R.drawable.ic_filehub_back;
        if ("⌂".equals(text)) return R.drawable.ic_filehub_home;
        if ("↻".equals(text)) return R.drawable.ic_filehub_refresh;
        if ("⌕".equals(text)) return R.drawable.ic_filehub_search;
        if ("▦".equals(text)) return R.drawable.ic_filehub_grid;
        if ("⋮".equals(text) || "⋯".equals(text)) return R.drawable.ic_filehub_more_vert;
        return 0;
    }

    private void updateViewButtonIcon() {
        if (viewButton == null) return;
        viewButton.setImageResource(gridMode ? R.drawable.ic_filehub_list_detail : thumbnailMode ? R.drawable.ic_filehub_grid : R.drawable.ic_filehub_list);
        viewButton.setContentDescription(t("Current view") + ": " + t(viewModeLabel()) + ". " + t(nextViewModeActionLabel()));
    }

    private void updateToolbarMode() {
        if (title == null) return;
        if (bookshelfMode && !browseHome) {
            if (toolbarSearchBox != null) toolbarSearchBox.setVisibility(View.VISIBLE);
            if (toolbarTitleBox != null) toolbarTitleBox.setVisibility(View.GONE);
            if (upButton != null) upButton.setVisibility(View.VISIBLE);
            if (homeButton != null) homeButton.setVisibility(View.GONE);
            if (refreshButton != null) refreshButton.setVisibility(View.GONE);
            if (viewButton != null) viewButton.setVisibility(View.GONE);
            if (moreButton != null) moreButton.setVisibility(View.VISIBLE);
            if (inlineSearch != null) { inlineSearch.setHint("本棚を検索"); inlineSearch.setContentDescription("本棚を検索"); }
            return;
        }

        if (toolbarSearchBox != null) toolbarSearchBox.setVisibility(View.VISIBLE);
        if (toolbarTitleBox != null) toolbarTitleBox.setVisibility(View.GONE);
        if (browseHome) {
            title.setText("FILNIO");
            if (upButton != null) upButton.setVisibility(View.GONE);
            if (homeButton != null) homeButton.setVisibility(View.GONE);
            if (refreshButton != null) refreshButton.setVisibility(View.GONE);
            if (viewButton != null) viewButton.setVisibility(View.GONE);
            if (moreButton != null) moreButton.setVisibility(View.VISIBLE);
        } else {
            if (upButton != null) upButton.setVisibility(View.VISIBLE);
            if (homeButton != null) homeButton.setVisibility(View.VISIBLE);
            if (refreshButton != null) refreshButton.setVisibility(View.GONE);
            if (viewButton != null) viewButton.setVisibility(View.GONE);
            if (moreButton != null) moreButton.setVisibility(View.VISIBLE);
        }
    }

    private GradientDrawable roundedBg(int color, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        drawable.setStroke(Math.max(1, dp(1)), stroke);
        return drawable;
    }

    private int selectedBg() {
        return Ui.dark(this) ? Color.rgb(38, 48, 78) : Color.rgb(232, 240, 254);
    }

    private GradientDrawable filledRoundedBg(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private GradientDrawable topRoundedBg(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        float r = radius;
        drawable.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        return drawable;
    }


    private Drawable selectableItemBackground() {
        TypedValue value = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return getResources().getDrawable(value.resourceId, getTheme());
    }

    private GradientDrawable translucentBg(int alpha, int red, int green, int blue, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(Color.argb(alpha, red, green, blue));
        drawable.setCornerRadius(dp(radius));
        drawable.setStroke(dp(1), Color.argb(Math.min(255, alpha + 35), 255, 255, 255));
        return drawable;
    }

    private TextView column(String text, int weight) {
        TextView view = label(text, 11, true);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        view.setText(text.toUpperCase(Locale.US));
        view.setLayoutParams(new LinearLayout.LayoutParams(weight == 1 ? 0 : dp(text.equals("Size") ? 88 : 132), LinearLayout.LayoutParams.MATCH_PARENT, weight));
        return view;
    }

    private TextView value(String text) {
        TextView view = label(text, 13, false);
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        view.setSingleLine(true);
        return view;
    }

    private EditText input(String value) {
        EditText input = new EditText(this);
        input.setSingleLine(false);
        input.setText(value);
        return input;
    }

    private void addFormField(LinearLayout form, String label, EditText input) {
        TextView labelView = label(label, 12, true);
        labelView.setTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        labelView.setPadding(dp(4), dp(10), dp(4), dp(2));
        form.addView(labelView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(30)));
        input.setTextColor(Ui.color(this, Ui.ON_SURFACE));
        input.setHintTextColor(Ui.color(this, Ui.ON_SURFACE_VARIANT));
        input.setBackground(roundedBg(Ui.color(this, Ui.SURFACE_VARIANT), Ui.color(this, Ui.OUTLINE), Ui.radiusCard(this)));
        input.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        params.setMargins(0, 0, 0, dp(2));
        form.addView(input, params);
    }

    private void addSpacer(LinearLayout layout, int height) {
        addSpacer(layout, height, 0);
    }

    private void addSpacer(LinearLayout layout, int height, int weight) {
        View spacer = new View(this);
        layout.addView(spacer, new LinearLayout.LayoutParams(1, dp(height), weight));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private int statusBarHeight() {
        int resourceTop = androidStatusBarHeightResource();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsets insets = getWindow().getDecorView().getRootWindowInsets();
            if (insets != null) {
                int top = insets.getInsets(WindowInsets.Type.statusBars()).top;
                if (insets.getDisplayCutout() != null) {
                    top = Math.max(top, insets.getDisplayCutout().getSafeInsetTop());
                }
                top = Math.max(top, resourceTop);
                if (top >= dp(48)) top = Math.max(top, dp(68));
                if (top > 0) return top;
            }
        }
        Rect visible = new Rect();
        getWindow().getDecorView().getWindowVisibleDisplayFrame(visible);
        int top = Math.max(Math.max(visible.top, resourceTop), dp(24));
        if (top >= dp(48)) top = Math.max(top, dp(68));
        return top;
    }

    private int androidStatusBarHeightResource() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

}
