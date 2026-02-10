package com.example.ssd_test;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 备份：
 * - 一键全部备份（沿用你现在的 MediaStore + File 路径方案）
 * - 选择文件备份（通过 SAF 选择单/多文件，仅备份已选择的文件）
 */
public class MediaBackupActivity extends Activity {
    private static final String TAG = "SimpleBackup";

    private static final int REQUEST_SSD_DIR = 1001;
    private static final int REQ_CONTACTS = 2001;

    // SAF 选择文件 requestCode
    private static final int REQ_PICK_IMAGES = 3001;
    private static final int REQ_PICK_VIDEOS = 3002;
    private static final int REQ_PICK_MUSIC  = 3003;
    private static final int REQ_PICK_DOCS   = 3004;

    static final String DEFAULT_BACKUP_FOLDER = "备份";

    // prefs
    public static final String PREFS_NAME = "BackupPrefs";
    public static final String SSD_URI_KEY = "ssd_uri";
    private static final String PREFS_SELECT = "backup_selected_files";
    private static final String KEY_SEL_IMAGES = "sel_images";
    private static final String KEY_SEL_VIDEOS = "sel_videos";
    private static final String KEY_SEL_MUSIC  = "sel_music";
    private static final String KEY_SEL_DOCS   = "sel_docs";

    private enum PickType { IMAGES, VIDEOS, MUSIC, DOCS }
    private PickType currentPickType;

    // UI
    private Button btnStartBackupAll;
    private Button btnStartSelected;
    private Button btnExit;

    private ProgressBar progressImages, progressVideos, progressMusic, progressDocs, progressContacts;
    private TextView textImages, textVideos, textMusic, textDocs, textContacts;
    private TextView statusText;
    private TextView textTotalProgress;

    // pick buttons
    private Button btnPickImages, btnPickVideos, btnPickMusic, btnPickDocs;

    // 备份目标目录
    private DocumentFile backupRoot;
    private DocumentFile imageDir, videoDir, audioDir, docDir, contactsDir;

    // 计数器
    private final AtomicInteger completedTasks = new AtomicInteger(0);
    private final AtomicInteger newFiles = new AtomicInteger(0);

    // 总进度
    private final Object totalProgressLock = new Object();
    private final AtomicInteger totalProgressPercent = new AtomicInteger(0);

    // 当前运行模式
    private boolean selectedMode = false;

    // 权限通过后要继续执行的动作
    private Runnable pendingAfterPermission;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_media_backup);

        initViews();
        bindActions();

        // 启动时刷新一次“已选择数量”
        updateSelectedCountUI();
    }

    private void initViews() {
        btnStartBackupAll = findViewById(R.id.btnStartBackup);
        btnStartSelected  = findViewById(R.id.btnStartSelected);
        btnExit = findViewById(R.id.btnExit);

        progressImages = findViewById(R.id.progressImages);
        progressVideos = findViewById(R.id.progressVideos);
        progressMusic = findViewById(R.id.progressMusic);
        progressDocs = findViewById(R.id.progressDocs);
        progressContacts = findViewById(R.id.progressContacts);

        textImages = findViewById(R.id.textImages);
        textVideos = findViewById(R.id.textVideos);
        textMusic = findViewById(R.id.textMusic);
        textDocs = findViewById(R.id.textDocs);
        textContacts = findViewById(R.id.textContacts);

        statusText = findViewById(R.id.statusText);
        textTotalProgress = findViewById(R.id.textTotalProgress);

        btnPickImages = findViewById(R.id.btnPickImages);
        btnPickVideos = findViewById(R.id.btnPickVideos);
        btnPickMusic  = findViewById(R.id.btnPickMusic);
        btnPickDocs   = findViewById(R.id.btnPickDocs);

        // 初始化状态
        textImages.setText("图片备份: 等待中");
        textVideos.setText("视频备份: 等待中");
        textMusic.setText("音乐备份: 等待中");
        textDocs.setText("文档备份: 等待中");
        textContacts.setText("联系人备份: 等待中");

        progressImages.setProgress(0);
        progressVideos.setProgress(0);
        progressMusic.setProgress(0);
        progressDocs.setProgress(0);
        progressContacts.setProgress(0);

        textTotalProgress.setText("0%");
    }

    private void bindActions() {
        btnExit.setOnClickListener(v -> {
            // 备份中退出二次确认
            if (completedTasks.get() < 5 && ("备份进行中...".contentEquals(statusText.getText()))) {
                confirmExit();
            } else {
                finish();
            }
        });

        // 选择文件按钮
        btnPickImages.setOnClickListener(v -> openPicker(PickType.IMAGES));
        btnPickVideos.setOnClickListener(v -> openPicker(PickType.VIDEOS));
        btnPickMusic.setOnClickListener(v -> openPicker(PickType.MUSIC));
        btnPickDocs.setOnClickListener(v -> openPicker(PickType.DOCS));

        // 备份已选择
        btnStartSelected.setOnClickListener(v -> {
            selectedMode = true;
            // 没有任何选择则提示
            if (getSelectedUris(PickType.IMAGES).isEmpty()
                    && getSelectedUris(PickType.VIDEOS).isEmpty()
                    && getSelectedUris(PickType.MUSIC).isEmpty()
                    && getSelectedUris(PickType.DOCS).isEmpty()) {
                Toast.makeText(this, "请先在上方选择要备份的文件", Toast.LENGTH_SHORT).show();
                return;
            }
            checkPermissionAndProceedSelected();
        });

        // 一键全部备份
        btnStartBackupAll.setOnClickListener(v -> {
            selectedMode = false;
            checkPermissionAndProceedAll();
        });
    }

    // -------------------- 选择文件（SAF） --------------------

    private void openPicker(PickType type) {
        currentPickType = type;

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);

        switch (type) {
            case IMAGES:
                intent.setType("image/*");
                break;
            case VIDEOS:
                intent.setType("video/*");
                break;
            case MUSIC:
                intent.setType("audio/*");
                break;
            case DOCS:
            default:
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                        "application/pdf",
                        "text/plain",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-powerpoint",
                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        "application/zip",
                        "application/x-rar-compressed",
                        "application/json"
                });
                break;
        }

        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);

        startActivityForResult(intent, pickReqCode(type));
    }

    private int pickReqCode(PickType type) {
        switch (type) {
            case IMAGES: return REQ_PICK_IMAGES;
            case VIDEOS: return REQ_PICK_VIDEOS;
            case MUSIC:  return REQ_PICK_MUSIC;
            case DOCS:
            default:     return REQ_PICK_DOCS;
        }
    }

    private String pickKey(PickType type) {
        switch (type) {
            case IMAGES: return KEY_SEL_IMAGES;
            case VIDEOS: return KEY_SEL_VIDEOS;
            case MUSIC:  return KEY_SEL_MUSIC;
            case DOCS:
            default:     return KEY_SEL_DOCS;
        }
    }

    private void saveSelectedUris(PickType type, List<Uri> uris) {
        Set<String> set = new HashSet<>();
        for (Uri u : uris) {
            if (u != null) set.add(u.toString());
        }
        getSharedPreferences(PREFS_SELECT, MODE_PRIVATE)
                .edit()
                .putStringSet(pickKey(type), set)
                .apply();
    }

    private List<Uri> getSelectedUris(PickType type) {
        Set<String> set = getSharedPreferences(PREFS_SELECT, MODE_PRIVATE)
                .getStringSet(pickKey(type), new HashSet<>());

        List<Uri> out = new ArrayList<>();
        if (set == null) return out;

        for (String s : set) {
            try {
                out.add(Uri.parse(s));
            } catch (Exception ignore) {
            }
        }
        return out;
    }

    private void updateSelectedCountUI() {
        int cImg = getSelectedUris(PickType.IMAGES).size();
        int cVid = getSelectedUris(PickType.VIDEOS).size();
        int cMus = getSelectedUris(PickType.MUSIC).size();
        int cDoc = getSelectedUris(PickType.DOCS).size();

        textImages.setText(String.format("图片备份: 等待中（已选 %d）", cImg));
        textVideos.setText(String.format("视频备份: 等待中（已选 %d）", cVid));
        textMusic.setText(String.format("音乐备份: 等待中（已选 %d）", cMus));
        textDocs.setText(String.format("文档备份: 等待中（已选 %d）", cDoc));
    }

    // -------------------- 权限与流程 --------------------

    private void checkPermissionAndProceedSelected() {
        // 选择文件备份：不需要“所有文件访问”，只需要（可选）联系人读取 + SSD 目录 SAF 权限。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                pendingAfterPermission = this::checkPermissionAndProceedSelected;
                showPermissionIntroDialog(
                        "需要权限",
                        "备份通讯录需要读取联系人权限，请在下一步允许",
                        "去授权",
                        () -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS)
                );
                return;
            }
        }

        Uri ssdUri = getSavedSsdUriIfValid();
        if (ssdUri != null) {
            startBackupProcessSelected(ssdUri);
            return;
        }
        openSSDDirectoryPicker();
    }

    private void checkPermissionAndProceedAll() {
        // 一键全部备份：沿用你当前方案（文件路径 + FileInputStream），Android 11+ 需要“所有文件访问”。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                showPermissionIntroDialog(
                        "需要权限",
                        "一键全部备份需要访问本机文件，请在下一步授予『所有文件访问』权限",
                        "去授权",
                        () -> {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            intent.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        }
                );
                return;
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                pendingAfterPermission = this::checkPermissionAndProceedAll;
                showPermissionIntroDialog(
                        "需要权限",
                        "备份通讯录需要读取联系人权限，请在下一步允许",
                        "去授权",
                        () -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS)
                );
                return;
            }
        }

        Uri ssdUri = getSavedSsdUriIfValid();
        if (ssdUri != null) {
            startBackupProcessAll(ssdUri);
            return;
        }
        openSSDDirectoryPicker();
    }

    private Uri getSavedSsdUriIfValid() {
        String saved = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(SSD_URI_KEY, null);
        if (saved == null) return null;

        try {
            Uri uri = Uri.parse(saved);
            DocumentFile test = DocumentFile.fromTreeUri(this, uri);
            if (test != null && test.exists() && test.canWrite()) return uri;
        } catch (Exception e) {
            Log.e(TAG, "Saved URI invalid", e);
        }
        return null;
    }

    private void showPermissionIntroDialog(String title, String message, String positiveText, Runnable onPositive) {
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(positiveText, (d, w) -> onPositive.run())
                .setNegativeButton("取消", (d, w) -> {
                    Toast.makeText(this, "未授予权限，无法备份（可再次点击重试）", Toast.LENGTH_SHORT).show();
                })
                .create();
        dlg.show();
    }

    private void openSSDDirectoryPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        intent.putExtra("android.content.extra.SHOW_ADVANCED", true);
        intent.putExtra("android.content.extra.FANCY", true);
        startActivityForResult(intent, REQUEST_SSD_DIR);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CONTACTS) {
            boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (!ok) {
                Toast.makeText(this, "未授予联系人权限，通讯录将跳过备份", Toast.LENGTH_SHORT).show();
            }
            // 继续流程
            if (pendingAfterPermission != null) {
                Runnable r = pendingAfterPermission;
                pendingAfterPermission = null;
                r.run();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (resultCode != RESULT_OK || data == null) return;

        // 1) 选择 SSD 目录
        if (requestCode == REQUEST_SSD_DIR) {
            Uri ssdUri = data.getData();
            if (ssdUri == null) {
                Toast.makeText(this, "无法访问选择的目录", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                getContentResolver().takePersistableUriPermission(
                        ssdUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                );
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                        .edit()
                        .putString(SSD_URI_KEY, ssdUri.toString())
                        .apply();

                if (selectedMode) startBackupProcessSelected(ssdUri);
                else startBackupProcessAll(ssdUri);

            } catch (SecurityException e) {
                Toast.makeText(this, "无法获取目录权限", Toast.LENGTH_SHORT).show();
                Log.e(TAG, "Permission error: " + e.getMessage());
            }
            return;
        }

        // 2) 选择文件（SAF）
        if (requestCode == REQ_PICK_IMAGES || requestCode == REQ_PICK_VIDEOS
                || requestCode == REQ_PICK_MUSIC || requestCode == REQ_PICK_DOCS) {

            PickType type;
            if (requestCode == REQ_PICK_IMAGES) type = PickType.IMAGES;
            else if (requestCode == REQ_PICK_VIDEOS) type = PickType.VIDEOS;
            else if (requestCode == REQ_PICK_MUSIC) type = PickType.MUSIC;
            else type = PickType.DOCS;

            List<Uri> uris = collectUrisFromResult(data);

            // persist 授权（关键：否则下次进来可能失效）
            for (Uri uri : uris) {
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignore) {
                }
            }

            saveSelectedUris(type, uris);
            updateSelectedCountUI();
        }
    }

    private List<Uri> collectUrisFromResult(Intent data) {
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            ClipData clip = data.getClipData();
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) uris.add(uri);
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        return uris;
    }

    // -------------------- 备份流程（共用初始化） --------------------

    private void resetAndLockUI() {
        btnStartBackupAll.setEnabled(false);
        btnStartSelected.setEnabled(false);
        statusText.setText("备份进行中...");

        completedTasks.set(0);
        newFiles.set(0);

        totalProgressPercent.set(0);
        updateTotalProgress(0);

        progressImages.setProgress(0);
        progressVideos.setProgress(0);
        progressMusic.setProgress(0);
        progressDocs.setProgress(0);
        progressContacts.setProgress(0);
    }

    private void ensureBackupDirs(Uri ssdUri) {
        DocumentFile ssdRoot = DocumentFile.fromTreeUri(this, ssdUri);
        if (ssdRoot == null || !ssdRoot.exists()) {
            Toast.makeText(this, "无法访问存储设备", Toast.LENGTH_SHORT).show();
            unlockUIWithError("备份失败: 无法访问存储设备");
            return;
        }

        DocumentFile backupDir = null;
        for (DocumentFile file : ssdRoot.listFiles()) {
            if (file.isDirectory() && DEFAULT_BACKUP_FOLDER.equals(file.getName())) {
                backupDir = file;
                break;
            }
        }
        if (backupDir == null) backupDir = ssdRoot.createDirectory(DEFAULT_BACKUP_FOLDER);

        if (backupDir == null) {
            Toast.makeText(this, "无法创建备份目录", Toast.LENGTH_SHORT).show();
            unlockUIWithError("备份失败: 无法创建备份目录");
            return;
        }

        backupRoot = backupDir;

        imageDir = getOrCreateSubDir(backupRoot, "Images");
        videoDir = getOrCreateSubDir(backupRoot, "Videos");
        audioDir = getOrCreateSubDir(backupRoot, "Musics");
        docDir = getOrCreateSubDir(backupRoot, "Documents");
        contactsDir = getOrCreateSubDir(backupRoot, "Contacts");

        if (imageDir == null || videoDir == null || audioDir == null || docDir == null || contactsDir == null) {
            Toast.makeText(this, "无法创建备份子目录", Toast.LENGTH_SHORT).show();
            unlockUIWithError("备份失败: 无法创建子目录");
        }
    }

    private void unlockUIWithError(String msg) {
        btnStartBackupAll.setEnabled(true);
        btnStartSelected.setEnabled(true);
        statusText.setText(msg);
    }

    private DocumentFile getOrCreateSubDir(DocumentFile parent, String dirName) {
        for (DocumentFile file : parent.listFiles()) {
            if (file.isDirectory() && dirName.equals(file.getName())) return file;
        }
        return parent.createDirectory(dirName);
    }

    // -------------------- 备份：一键全部备份（原逻辑） --------------------

    private void startBackupProcessAll(Uri ssdUri) {
        resetAndLockUI();
        ensureBackupDirs(ssdUri);

        // 启动五个备份线程（全量）
        new Thread(this::backupImagesAll).start();
        new Thread(this::backupVideosAll).start();
        new Thread(this::backupMusicAll).start();
        new Thread(this::backupDocumentsAll).start();
        new Thread(this::backupContacts).start();
    }

    private void backupImagesAll() {
        String[] projection = {MediaStore.Images.Media.DATA, MediaStore.Images.Media.DISPLAY_NAME};
        String selection = MediaStore.Images.Media.DATA + " LIKE ?";
        String[] selectionArgs = new String[]{"%/storage/emulated/0/DCIM/%"};

        Cursor cursor = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                MediaStore.Images.Media.DATE_TAKEN + " DESC"
        );

        backupMediaFilesByPath(imageDir, progressImages, textImages, "图片", cursor, projection[0]);
    }

    private void backupVideosAll() {
        String[] projection = {MediaStore.Video.Media.DATA, MediaStore.Video.Media.DISPLAY_NAME};
        String selection = MediaStore.Video.Media.DATA + " LIKE ?";
        String[] selectionArgs = new String[]{"%/storage/emulated/0/DCIM/%"};

        Cursor cursor = getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                MediaStore.Video.Media.DATE_TAKEN + " DESC"
        );

        backupMediaFilesByPath(videoDir, progressVideos, textVideos, "视频", cursor, projection[0]);
    }

    private void backupMusicAll() {
        String[] projection = {MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DISPLAY_NAME};

        Cursor cursor = getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                MediaStore.Audio.Media.DATE_MODIFIED + " DESC"
        );

        backupMediaFilesByPath(audioDir, progressMusic, textMusic, "音乐", cursor, projection[0]);
    }

    private void backupMediaFilesByPath(DocumentFile targetDir,
                                        ProgressBar progressBar,
                                        TextView statusTv,
                                        String fileType,
                                        Cursor cursor,
                                        String pathColumnName) {
        runOnUiThread(() -> statusTv.setText(fileType + "备份: 开始"));

        try {
            if (cursor == null) {
                runOnUiThread(() -> {
                    statusTv.setText(fileType + "备份: 无法读取媒体");
                    progressBar.setProgress(0);
                    checkAllTasksCompleted();
                });
                return;
            }

            Set<String> uniquePaths = new HashSet<>();
            int pathCol = cursor.getColumnIndex(pathColumnName);
            while (cursor.moveToNext()) {
                String path = cursor.getString(pathCol);
                if (path != null && new File(path).exists()) uniquePaths.add(path);
            }
            cursor.close();

            int total = uniquePaths.size();
            if (total == 0) {
                runOnUiThread(() -> {
                    statusTv.setText(fileType + "备份: 没有找到文件");
                    progressBar.setProgress(100);
                    updateTotalProgress(100);
                    checkAllTasksCompleted();
                });
                return;
            }

            // 目标目录现有文件：name -> size（用于去重 + 覆盖）
            Map<String, Long> existing = new HashMap<>();
            for (DocumentFile f : targetDir.listFiles()) {
                if (f.isFile() && f.getName() != null) existing.put(f.getName(), f.length());
            }

            int current = 0;
            int newCopied = 0;

            for (String path : uniquePaths) {
                File file = new File(path);
                if (!file.exists() || !file.isFile() || file.length() == 0) continue;

                String name = file.getName();
                long size = file.length();

                boolean copiedThis = false;

                if (existing.containsKey(name)) {
                    if (existing.get(name) != null && existing.get(name) == size) {
                        // same name + same size => skip
                    } else {
                        // delete old then copy new
                        DocumentFile old = targetDir.findFile(name);
                        if (old != null) old.delete();
                        if (copyFileToTarget(file, name, targetDir)) {
                            copiedThis = true;
                        }
                    }
                } else {
                    if (copyFileToTarget(file, name, targetDir)) {
                        copiedThis = true;
                    }
                }

                if (copiedThis) {
                    newCopied++;
                    // 关键：更新 map，避免同名文件在同一轮中被 createFile 自动变成 (1)
                    existing.put(name, size);
                }

                current++;
                final int progress = (int) (current * 100f / total);
                final int finalNewCopied = newCopied;

                runOnUiThread(() -> {
                    progressBar.setProgress(Math.min(progress, 100));
                    statusTv.setText(String.format("%s备份: %d%% (新增: %d)", fileType, Math.min(progress, 100), finalNewCopied));
                    updateTotalProgress(Math.min(progress, 100));
                });
            }

            int finalNewCopied = newCopied;
            newFiles.addAndGet(finalNewCopied);

            runOnUiThread(() -> {
                statusTv.setText(String.format("%s备份: 完成 (新增: %d)", fileType, finalNewCopied));
                progressBar.setProgress(100);
                updateTotalProgress(100);
                checkAllTasksCompleted();
            });

        } catch (Exception e) {
            Log.e(TAG, fileType + " backup failed", e);
            runOnUiThread(() -> {
                statusTv.setText(fileType + "备份: 错误");
                progressBar.setProgress(0);
                checkAllTasksCompleted();
            });
        }
    }

    private boolean copyFileToTarget(File sourceFile, String fileName, DocumentFile targetDir) {
        try {
            // 先尽可能删除同名文件，避免 createFile 自动 (1)
            DocumentFile old = targetDir.findFile(fileName);
            if (old != null) old.delete();

            String mimeType = getMimeType(sourceFile.getAbsolutePath());
            DocumentFile outFile = targetDir.createFile(mimeType, fileName);
            if (outFile == null) return false;

            try (InputStream in = new FileInputStream(sourceFile);
                 OutputStream out = getContentResolver().openOutputStream(outFile.getUri(), "wt")) {
                if (out == null) return false;
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) != -1) {
                    out.write(buffer, 0, len);
                }
            }
            Log.d(TAG, "已备份: " + fileName);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to copy: " + sourceFile.getAbsolutePath(), e);
            return false;
        }
    }

    private void backupDocumentsAll() {
        runOnUiThread(() -> textDocs.setText("文档备份: 扫描中..."));

        try {
            String[] docExtensions = {
                    ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx",
                    ".csv", ".html",
                    ".zip", ".rar",
                    ".txt", ".md", ".json", ".js",
                    ".apk",
            };

            File rootDir = new File("/storage/emulated/0");
            Set<String> docFiles = new HashSet<>();

            if (rootDir.exists()) {
                scanDirForDocsWithDepthLimit(rootDir, docExtensions, docFiles, 0, 3);
            }

            // 目标目录已有文件（name -> DocumentFile）
            Map<String, DocumentFile> existingFiles = new HashMap<>();
            for (DocumentFile f : docDir.listFiles()) {
                if (f.isFile() && f.getName() != null) existingFiles.put(f.getName(), f);
            }

            int total = docFiles.size();
            if (total == 0) {
                runOnUiThread(() -> {
                    textDocs.setText("文档备份: 未找到文件");
                    progressDocs.setProgress(100);
                    updateTotalProgress(100);
                    checkAllTasksCompleted();
                });
                return;
            }

            int current = 0;
            int newCopied = 0;

            for (String filePath : docFiles) {
                File file = new File(filePath);
                if (!file.exists() || !file.isFile() || file.length() == 0) continue;

                String fileName = file.getName();
                long fileSize = file.length();

                DocumentFile existing = existingFiles.get(fileName);
                boolean copiedThis = false;

                if (existing != null) {
                    if (existing.length() == fileSize) {
                        // same
                    } else {
                        existing.delete();
                        copiedThis = copyFileToTarget(file, fileName, docDir);
                    }
                } else {
                    copiedThis = copyFileToTarget(file, fileName, docDir);
                }

                if (copiedThis) {
                    newCopied++;
                    // 关键：更新 map，避免同名二次出现导致 (1)
                    existingFiles.put(fileName, docDir.findFile(fileName));
                }

                current++;
                final int progress = (int) (current * 100f / total);
                final int finalNewCopied = newCopied;

                runOnUiThread(() -> {
                    progressDocs.setProgress(Math.min(progress, 100));
                    textDocs.setText(String.format("文档备份: %d%% (新增: %d)", Math.min(progress, 100), finalNewCopied));
                    updateTotalProgress(Math.min(progress, 100));
                });
            }

            int finalNewCopied = newCopied;
            newFiles.addAndGet(finalNewCopied);

            runOnUiThread(() -> {
                textDocs.setText(String.format("文档备份: 完成 (新增: %d)", finalNewCopied));
                progressDocs.setProgress(100);
                updateTotalProgress(100);
                checkAllTasksCompleted();
            });

        } catch (Exception e) {
            Log.e(TAG, "Document backup error", e);
            runOnUiThread(() -> {
                textDocs.setText("文档备份: 错误");
                progressDocs.setProgress(0);
                checkAllTasksCompleted();
            });
        }
    }

    // -------------------- 备份：仅已选择（SAF Uri） --------------------

    private void startBackupProcessSelected(Uri ssdUri) {
        resetAndLockUI();
        ensureBackupDirs(ssdUri);

        // 选择模式：没有选择的分类直接跳过（也计为完成）
        new Thread(() -> backupFromSelectedUris(PickType.IMAGES, getSelectedUris(PickType.IMAGES), imageDir, progressImages, textImages, "图片")).start();
        new Thread(() -> backupFromSelectedUris(PickType.VIDEOS, getSelectedUris(PickType.VIDEOS), videoDir, progressVideos, textVideos, "视频")).start();
        new Thread(() -> backupFromSelectedUris(PickType.MUSIC,  getSelectedUris(PickType.MUSIC),  audioDir, progressMusic, textMusic, "音乐")).start();
        new Thread(() -> backupFromSelectedUris(PickType.DOCS,   getSelectedUris(PickType.DOCS),   docDir, progressDocs, textDocs, "文档")).start();
        new Thread(this::backupContacts).start();
    }

    private void backupFromSelectedUris(PickType type,
                                        List<Uri> selected,
                                        DocumentFile targetDir,
                                        ProgressBar progressBar,
                                        TextView statusTv,
                                        String typeName) {

        if (selected == null || selected.isEmpty()) {
            runOnUiThread(() -> {
                statusTv.setText(typeName + "备份: 跳过（未选择）");
                progressBar.setProgress(100);
                updateTotalProgress(100);
                checkAllTasksCompleted();
            });
            return;
        }

        runOnUiThread(() -> statusTv.setText(typeName + "备份: 开始（已选 " + selected.size() + "）"));

        try {
            ContentResolver resolver = getContentResolver();

            // 目标目录已有文件：name -> size
            Map<String, Long> existing = new HashMap<>();
            for (DocumentFile f : targetDir.listFiles()) {
                if (f.isFile() && f.getName() != null) existing.put(f.getName(), f.length());
            }

            int total = selected.size();
            int current = 0;
            int newCopied = 0;

            for (Uri uri : selected) {
                if (uri == null) continue;

                NameSize ns = queryNameSize(uri);
                String name = ns.name;
                long size = ns.size;

                if (name == null || name.trim().isEmpty()) {
                    name = "unknown_" + System.currentTimeMillis();
                }

                String mime = resolver.getType(uri);
                if (mime == null) mime = guessMimeFromName(name);

                boolean copiedThis = false;

                if (existing.containsKey(name)) {
                    Long es = existing.get(name);
                    if (es != null && size > 0 && es == size) {
                        // skip
                    } else {
                        DocumentFile old = targetDir.findFile(name);
                        if (old != null) old.delete();
                        copiedThis = copyUriToTarget(uri, mime, name, targetDir);
                    }
                } else {
                    copiedThis = copyUriToTarget(uri, mime, name, targetDir);
                }

                if (copiedThis) {
                    newCopied++;
                    existing.put(name, size);
                }

                current++;
                final int progress = (int) (current * 100f / total);
                final int finalNewCopied = newCopied;

                runOnUiThread(() -> {
                    progressBar.setProgress(Math.min(progress, 100));
                    statusTv.setText(String.format("%s备份: %d%% (新增: %d)", typeName, Math.min(progress, 100), finalNewCopied));
                    updateTotalProgress(Math.min(progress, 100));
                });
            }

            int finalNewCopied = newCopied;
            newFiles.addAndGet(finalNewCopied);

            runOnUiThread(() -> {
                statusTv.setText(String.format("%s备份: 完成 (新增: %d)", typeName, finalNewCopied));
                progressBar.setProgress(100);
                updateTotalProgress(100);
                checkAllTasksCompleted();
            });

        } catch (Exception e) {
            Log.e(TAG, typeName + " selected backup failed", e);
            runOnUiThread(() -> {
                statusTv.setText(typeName + "备份: 错误");
                progressBar.setProgress(0);
                checkAllTasksCompleted();
            });
        }
    }

    private static class NameSize {
        final String name;
        final long size;
        NameSize(String name, long size) {
            this.name = name;
            this.size = size;
        }
    }

    private NameSize queryNameSize(Uri uri) {
        String name = null;
        long size = -1;

        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIdx = c.getColumnIndex(OpenableColumns.SIZE);
                if (nameIdx >= 0) name = c.getString(nameIdx);
                if (sizeIdx >= 0) size = c.getLong(sizeIdx);
            }
        } catch (Exception ignore) {
        }

        // fallback
        if (name == null) {
            DocumentFile df = DocumentFile.fromSingleUri(this, uri);
            if (df != null) {
                name = df.getName();
                if (size <= 0) size = df.length();
            }
        }

        return new NameSize(name, size);
    }

    private boolean copyUriToTarget(Uri sourceUri, String mime, String fileName, DocumentFile targetDir) {
        try {
            // 删除同名，避免 (1)
            DocumentFile old = targetDir.findFile(fileName);
            if (old != null) old.delete();

            DocumentFile outFile = targetDir.createFile(mime, fileName);
            if (outFile == null) return false;

            try (InputStream in = getContentResolver().openInputStream(sourceUri);
                 OutputStream out = getContentResolver().openOutputStream(outFile.getUri(), "wt")) {

                if (in == null || out == null) return false;
                byte[] buffer = new byte[8192];
                int len;
                while ((len = in.read(buffer)) != -1) {
                    out.write(buffer, 0, len);
                }
            }
            return true;
        } catch (Exception e) {
            Log.e(TAG, "copyUriToTarget failed: " + sourceUri, e);
            return false;
        }
    }

    private String guessMimeFromName(String name) {
        String ext = MimeTypeMap.getFileExtensionFromUrl(name);
        if (ext != null) {
            ext = ext.toLowerCase();
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    // -------------------- 联系人备份（两种模式都执行） --------------------

    private void backupContacts() {
        runOnUiThread(() -> textContacts.setText("联系人备份: 开始"));

        // 没有权限就直接跳过
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> {
                    textContacts.setText("联系人备份: 跳过（无权限）");
                    progressContacts.setProgress(100);
                    updateTotalProgress(100);
                    checkAllTasksCompleted();
                });
                return;
            }
        }

        try {
            Cursor cursor = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, null, null, null, null);
            if (cursor == null) {
                runOnUiThread(() -> {
                    textContacts.setText("联系人备份: 无法读取");
                    progressContacts.setProgress(0);
                    checkAllTasksCompleted();
                });
                return;
            }

            StringBuilder sb = new StringBuilder();
            int total = cursor.getCount();
            int current = 0;

            while (cursor.moveToNext()) {
                @SuppressLint("Range")
                String id = cursor.getString(cursor.getColumnIndex(ContactsContract.Contacts._ID));
                @SuppressLint("Range")
                String name = cursor.getString(cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME));

                sb.append(name != null ? name : "未命名");

                @SuppressLint("Range")
                int hasPhone = cursor.getInt(cursor.getColumnIndex(ContactsContract.Contacts.HAS_PHONE_NUMBER));
                if (hasPhone > 0) {
                    Set<String> phoneSet = new HashSet<>();
                    Cursor pCursor = getContentResolver().query(
                            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                            null,
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
                            new String[]{id},
                            null
                    );

                    while (pCursor != null && pCursor.moveToNext()) {
                        @SuppressLint("Range")
                        String phone = pCursor.getString(pCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER));
                        if (phone != null) phoneSet.add(phone.replaceAll("[\\s-]", ""));
                    }
                    if (pCursor != null) pCursor.close();

                    for (String phone : phoneSet) sb.append(",").append(phone);
                }
                sb.append("\n");

                current++;
                int progress = total == 0 ? 100 : (int) (current * 100f / total);
                int finalCurrent = current;
                runOnUiThread(() -> {
                    progressContacts.setProgress(progress);
                    textContacts.setText("联系人备份: " + finalCurrent + "/" + total);
                    updateTotalProgress(progress);
                });
            }
            cursor.close();

            // 写入文件（覆盖旧的）
            DocumentFile oldFile = contactsDir.findFile("contacts_backup.txt");
            if (oldFile != null) oldFile.delete();

            DocumentFile backupFile = contactsDir.createFile("text/plain", "contacts_backup.txt");
            if (backupFile == null) {
                runOnUiThread(() -> {
                    textContacts.setText("联系人备份: 创建文件失败");
                    checkAllTasksCompleted();
                });
                return;
            }

            try (OutputStream os = getContentResolver().openOutputStream(backupFile.getUri(), "wt")) {
                if (os != null) os.write(sb.toString().getBytes());
            }

            runOnUiThread(() -> {
                textContacts.setText("联系人备份: 完成");
                progressContacts.setProgress(100);
                updateTotalProgress(100);
                checkAllTasksCompleted();
            });

        } catch (Exception e) {
            Log.e(TAG, "联系人备份失败", e);
            runOnUiThread(() -> {
                textContacts.setText("联系人备份: 出错");
                progressContacts.setProgress(0);
                checkAllTasksCompleted();
            });
        }
    }

    // -------------------- 扫描工具 & MIME --------------------

    private void scanDirForDocsWithDepthLimit(File dir, String[] extensions, Set<String> foundFiles, int currentDepth, int maxDepth) {
        try {
            if (currentDepth > maxDepth) return;

            String path = dir.getAbsolutePath();
            if (path.contains("/Android/data") ||
                    path.contains("/Android/obb") ||
                    path.contains("/.") ||
                    path.contains("/DCIM/Camera/.thumbnails")) {
                return;
            }

            File[] files = dir.listFiles();
            if (files == null) return;

            for (File f : files) {
                try {
                    if (f.isDirectory()) {
                        scanDirForDocsWithDepthLimit(f, extensions, foundFiles, currentDepth + 1, maxDepth);
                    } else {
                        String name = f.getName().toLowerCase();
                        for (String ext : extensions) {
                            if (name.endsWith(ext)) {
                                foundFiles.add(f.getAbsolutePath());
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error on file: " + f.getAbsolutePath(), e);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error scanning: " + dir.getAbsolutePath(), e);
        }
    }

    private String getMimeType(String filePath) {
        String extension = MimeTypeMap.getFileExtensionFromUrl(filePath);
        if (extension != null) {
            extension = extension.toLowerCase();
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    // -------------------- 总进度与完成 --------------------

    private void updateTotalProgress(int taskProgress) {
        synchronized (totalProgressLock) {
            // 5个任务，每个20%
            int completedPercent = completedTasks.get() * 20;
            int currentTaskContribution = (int) (taskProgress * 0.20);
            int totalPercent = completedPercent + currentTaskContribution;

            if (totalPercent > totalProgressPercent.get()) {
                totalProgressPercent.set(totalPercent);
                runOnUiThread(() -> textTotalProgress.setText(String.format("%d%%", totalPercent)));
            }
        }
    }

    private void checkAllTasksCompleted() {
        int completed = completedTasks.incrementAndGet();
        if (completed >= 5) {
            runOnUiThread(() -> {
                int totalNew = newFiles.get();

                statusText.setText(String.format("备份完成: 新增 %d 个文件", totalNew));
                btnStartBackupAll.setEnabled(true);
                btnStartSelected.setEnabled(true);

                if (totalNew > 0) {
                    Toast.makeText(this, String.format("备份完成: 新增 %d 个文件", totalNew), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "备份完成: 没有新文件需要备份", Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    // -------------------- UI 小功能 --------------------

    private void confirmExit() {
        AlertDialog alertDialog = new AlertDialog.Builder(this)
                .setTitle("确认退出")
                .setMessage("确定要退出吗？")
                .setPositiveButton("确定", (dialog, which) -> finish())
                .setNegativeButton("取消", null)
                .create();
        alertDialog.setOnShowListener(d -> {
            alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xFF000000);
            alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(0xFF000000);
        });
        alertDialog.show();
    }
}
