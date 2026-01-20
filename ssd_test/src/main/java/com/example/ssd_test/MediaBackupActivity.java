package com.example.ssd_test;
import android.annotation.SuppressLint;
import static androidx.core.content.ContentProviderCompat.requireContext;
import android.provider.ContactsContract;
import android.app.Activity;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Intent;
import android.app.AlertDialog;

import androidx.annotation.Nullable;
import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public class MediaBackupActivity   extends Activity {
    private static final String TAG = "SimpleBackup";
    private static final int REQUEST_SSD_DIR = 1001;
    static final String DEFAULT_BACKUP_FOLDER = "备份";

    // UI组件
    private Button btnStartBackup;
    private ProgressBar progressImages, progressVideos, progressMusic, progressDocs,progressContacts;
    private TextView textImages, textVideos, textMusic, textDocs,textContacts;
    private TextView statusText;
    private Button btnExit; // 添加退出按钮
    // 备份目标目录
    private DocumentFile backupRoot;
    private DocumentFile imageDir, videoDir, audioDir, docDir,contactsDir;

    // 计数器
    private AtomicInteger completedTasks = new AtomicInteger(0);
    private AtomicInteger skippedFiles = new AtomicInteger(0);
    private AtomicInteger newFiles = new AtomicInteger(0);

    // 保存上次选择的SSD根目录URI
    public static final String PREFS_NAME = "BackupPrefs";
    public static final String SSD_URI_KEY = "ssd_uri";
    /*总进度条*/
    private TextView textTotalProgress; // 总进度文本
    private Object totalProgressLock = new Object(); // 用于同步进度更新
    private AtomicInteger totalProgressPercent = new AtomicInteger(0); // 总进度百分比
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_media_backup);

        // 初始化UI组件
        initViews();

        // 设置退出按钮事件
        btnExit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 如果备份正在进行，弹出确认对话框
                if (completedTasks.get() < 4) {
                    confirmExit();
                } else {
                    // 如果所有备份已完成，直接退出
                    finish();
                }
            }
        });
        // 设置备份按钮点击事件
        btnStartBackup.setOnClickListener(v -> checkPermissionAndProceed());
    }
    // 确认退出对话框
    private void confirmExit() {
        new AlertDialog.Builder(this)
                .setTitle("确认退出")
                .setMessage("确定要退出吗？")
                .setPositiveButton("确定", (dialog, which) -> finish())
                .setNegativeButton("取消", null)
                .show();
    }
    private void initViews() {
        btnStartBackup = findViewById(R.id.btnStartBackup);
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


        textContacts.setText("联系人备份: 等待中");
        /*说明*/
        statusText = findViewById(R.id.statusText);
        //退出按钮
        btnExit = findViewById(R.id.btnExit);
        // 初始化状态文本
        textImages.setText("图片备份: 等待中");
        textVideos.setText("视频备份: 等待中");
        textMusic.setText("音乐备份: 等待中");
        textDocs.setText("文档备份: 等待中");
        /*总进度*/
        textTotalProgress = findViewById(R.id.textTotalProgress);

        // 初始化进度条
        progressContacts.setProgress(0);
        progressImages.setProgress(0);
        progressVideos.setProgress(0);
        progressMusic.setProgress(0);
        progressDocs.setProgress(0);
    }

    private void checkPermissionAndProceed() {
        // 检查存储权限
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                new AlertDialog.Builder(this)
                        .setTitle("需要权限")
                        .setMessage("备份需要访问所有文件权限，请在下一步授予")
                        .setPositiveButton("授权", (dialog, which) -> {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION );
                            intent.setData(Uri.parse("package:" +getPackageName()));
                            startActivity(intent);
                        })
                        .setNegativeButton("取消", (dialog, which) -> {})
                        .show();
                return;
            }
        }

        // 检查是否已经有保存的SSD URI
        /*  PREFS_NAME 是一个字符串常量，比如 "MyPrefs"，表示存储的配置文件名。
            MODE_PRIVATE 表示只有当前的应用程序可以访问这个文件*/
        /*表示从上面的 SharedPreferences 中获取名为 SSD_URI_KEY 的键所对应的 字符串值如果找不到对应的值，返回 null。
            SSD_URI_KEY 也是一个字符串常量，比如 "ssd_uri"。*/
        String savedUri = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(SSD_URI_KEY, null);
        if (savedUri != null) {
            try {
                Uri ssdUri = Uri.parse(savedUri);
                // 验证URI仍然有效
                DocumentFile testAccess = DocumentFile.fromTreeUri(this, ssdUri);
                if (testAccess != null && testAccess.exists() && testAccess.canWrite()) {
                    // URI有效，直接开始备份
                    startBackupProcess(ssdUri);
                    return;
                }
            } catch (Exception e) {
                Log.e(TAG, "Saved URI is invalid, requesting new one", e);
            }
        }

        // 需要选择SSD位置
        openSSDDirectoryPicker();
    }

    private void openSSDDirectoryPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION |
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQUEST_SSD_DIR);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_SSD_DIR && resultCode == RESULT_OK && data != null) {
            Uri ssdUri = data.getData();
            if (ssdUri == null) {
                Toast.makeText(this, "无法访问选择的目录", Toast.LENGTH_SHORT).show();
                return;
            }

            try {
                // 保存持久化权限
                getContentResolver().takePersistableUriPermission(ssdUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);

                // 保存选择的URI
                /* 访问 SSD 设备时曾保存它的 URI（比如通过 SAF 选择目录后），你可以将它保存到 SharedPreferences 中：*/
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                        .edit()
                        .putString(SSD_URI_KEY, ssdUri.toString())
                        .apply();
                startBackupProcess(ssdUri);
            } catch (SecurityException e) {
                Toast.makeText(this, "无法获取目录权限", Toast.LENGTH_SHORT).show();
                Log.e(TAG, "Permission error: " + e.getMessage());
            }
        }
    }
    // 添加更新总进度的方法
    private void updateTotalProgress(int taskProgress) {
        synchronized (totalProgressLock) {
            // 计算总进度：已完成任务 * 25(每个任务25%) + 当前任务的进度 * 0.25
            int completedPercent = completedTasks.get() * 20;
            int currentTaskContribution = (int)(taskProgress * 0.20);
            int totalPercent = completedPercent + currentTaskContribution;

            // 确保进度不会后退
            if (totalPercent > totalProgressPercent.get()) {
                totalProgressPercent.set(totalPercent);

                runOnUiThread(() -> {
                    textTotalProgress.setText(String.format("%d%%", totalPercent));

                    // 根据进度变化颜色（可选）
                    if (totalPercent < 30) {
                        textTotalProgress.setTextColor(getResources().getColor(android.R.color.holo_blue_dark));
                    } else if (totalPercent < 70) {
                        textTotalProgress.setTextColor(getResources().getColor(android.R.color.holo_orange_dark));
                    } else {
                        textTotalProgress.setTextColor(getResources().getColor(android.R.color.holo_green_dark));
                    }
                });
            }
        }
    }
    private void startBackupProcess(Uri ssdUri) {
        // 禁用备份按钮，防止重复点击
        btnStartBackup.setEnabled(false);
        statusText.setText("备份进行中...");

        // 初始化计数器 - 只关注新文件计数
        completedTasks.set(0);
        newFiles.set(0);
        // 重置总进度
        totalProgressPercent.set(0);
        updateTotalProgress(0);

        DocumentFile ssdRoot = DocumentFile.fromTreeUri(this, ssdUri);
        if (ssdRoot == null || !ssdRoot.exists()) {
            Toast.makeText(this, "无法访问存储设备", Toast.LENGTH_SHORT).show();
            btnStartBackup.setEnabled(true);
            statusText.setText("备份失败: 无法访问存储设备");
            return;
        }

        // 获取或创建"备份"文件夹
        DocumentFile backupDir = null;
        for (DocumentFile file : ssdRoot.listFiles()) {
            if (file.isDirectory() && DEFAULT_BACKUP_FOLDER.equals(file.getName())) {
                backupDir = file;
                break;
            }
        }

        if (backupDir == null) {
            backupDir = ssdRoot.createDirectory(DEFAULT_BACKUP_FOLDER);
        }

        if (backupDir == null) {
            Toast.makeText(this, "无法创建备份目录", Toast.LENGTH_SHORT).show();
            btnStartBackup.setEnabled(true);
            statusText.setText("备份失败: 无法创建备份目录");
            return;
        }

        backupRoot = backupDir;

        // 创建子文件夹
        createSubFolders();

        // 启动四个备份线程
        new Thread(this::backupImages).start();
        new Thread(this::backupVideos).start();
        new Thread(this::backupMusic).start();
        new Thread(this::backupDocuments).start();
        new Thread(this::backupContacts).start();
    }


    private void createSubFolders() {
        // 创建或获取子目录
        imageDir = getOrCreateSubDir(backupRoot, "Images");
        videoDir = getOrCreateSubDir(backupRoot, "Videos");
        audioDir = getOrCreateSubDir(backupRoot, "Musics");
        docDir = getOrCreateSubDir(backupRoot, "Documents");
        contactsDir = getOrCreateSubDir(backupRoot, "Contacts");

        if (imageDir == null || videoDir == null || audioDir == null || docDir == null||contactsDir == null) {
            Toast.makeText(this, "无法创建备份子目录", Toast.LENGTH_SHORT).show();
            btnStartBackup.setEnabled(true);
            statusText.setText("备份失败: 无法创建子目录");
        }
    }

    private DocumentFile getOrCreateSubDir(DocumentFile parent, String dirName) {
        for (DocumentFile file : parent.listFiles()) {
            if (file.isDirectory() && dirName.equals(file.getName())) {
                return file;
            }
        }
        return parent.createDirectory(dirName);
    }

    // 图片备份
    private void backupImages() {
        String[] projection = {
                MediaStore.Images.Media.DATA,
                MediaStore.Images.Media.DISPLAY_NAME
        };
        // 过滤条件：路径以 /storage/emulated/0/DCIM/ 开头
        String selection = MediaStore.Images.Media.DATA + " LIKE ?";
        String[] selectionArgs = new String[]{"%/storage/emulated/0/DCIM/%"};

        // 执行查询
        Cursor imageCursor = getContentResolver().query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                MediaStore.Images.Media.DATE_TAKEN + " DESC"  // 按时间倒序
        );
        backupMediaFiles(
                MediaStore.Images.Media.INTERNAL_CONTENT_URI,
                new String[]{MediaStore.Images.Media.DATA, MediaStore.Images.Media.DISPLAY_NAME},
                imageDir,
                progressImages,
                textImages,
                "图片",
                imageCursor
        );
    }

    // 视频备份
    private void backupVideos() {
        String[] projection = {
                MediaStore.Video.Media.DATA,
                MediaStore.Video.Media.DISPLAY_NAME
        };
        // 过滤条件：路径以 /storage/emulated/0/DCIM/ 开头
        String selection = MediaStore.Video.Media.DATA + " LIKE ?";
        String[] selectionArgs = new String[]{"%/storage/emulated/0/DCIM/%"};

        // 执行查询
        Cursor videoCursor = getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                MediaStore.Video.Media.DATE_TAKEN + " DESC"  // 按时间倒序
        );
        backupMediaFiles(
                MediaStore.Video.Media.INTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media.DATA, MediaStore.Video.Media.DISPLAY_NAME},
                videoDir,
                progressVideos,
                textVideos,
                "视频",
                videoCursor
        );
    }
    // 音乐备份
    private void backupMusic() {
        String[] projection = {
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.DISPLAY_NAME
        };
        // 执行查询
        Cursor audioCursor = getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                MediaStore.Audio.Media.DATE_TAKEN + " DESC"  // 按时间倒序
        );
        backupMediaFiles(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DISPLAY_NAME},
                audioDir,
                progressMusic,
                textMusic,
                "音乐",
                audioCursor
        );
    }

    // 通用媒体文件备份方法
    private void backupMediaFiles(Uri mediaUri, String[] projection, DocumentFile targetDir,
                                  ProgressBar progressBar, TextView statusText, String fileType, Cursor cursor) {
        runOnUiThread(() -> statusText.setText(fileType + "备份: 开始"));

        try {
            // 创建一个去重集合，确保相同路径的文件只处理一次
            Set<String> uniqueFilePaths = new HashSet<>();
            if (cursor == null) {
                runOnUiThread(() -> {
                    statusText.setText(fileType + "备份: 无法读取媒体");
                    progressBar.setProgress(0);
                    checkAllTasksCompleted();
                });
                return;
            }

            // 首先遍历cursor，收集唯一的文件路径
            int pathColumn = cursor.getColumnIndex(projection[0]); // DATA列
            while (cursor.moveToNext()) {
                String path = cursor.getString(pathColumn);
                if (path != null && new File(path).exists()) {
                    uniqueFilePaths.add(path);
                }
            }
            cursor.close();

            int total = uniqueFilePaths.size();

            if (total == 0) {
                runOnUiThread(() -> {
                    statusText.setText(fileType + "备份: 没有找到文件");
                    progressBar.setProgress(100);
                    checkAllTasksCompleted();
                });
                return;
            }
            // 获取现有文件列表，用于检查重复，现在使用Map存储文件名和文件大小
            Map<String, Long> existingFiles = new HashMap<>();
            for (DocumentFile file : targetDir.listFiles()) {
                if (file.isFile()) {
                    existingFiles.put(file.getName(), file.length());
                }
            }

            // 日志记录
            Log.d(TAG, String.format("%s备份: 总文件数: %d, 目标目录已有文件: %d",
                    fileType, total, existingFiles.size()));

            int current = 0;
            int newCopied = 0;

            // 处理每个唯一的文件路径
            for (String path : uniqueFilePaths) {
                File file = new File(path);
                if (!file.exists() || !file.isFile() || file.length() == 0) continue;

                String fileName = file.getName();
                long fileSize = file.length();

                // 检查文件是否已存在（通过文件名）
                if (existingFiles.containsKey(fileName)) {
                    // 如果存在同名文件，检查大小是否相同
                    if (existingFiles.get(fileName) == fileSize) {
                        // 文件已存在且大小相同，跳过但不计数
                        Log.d(TAG, "跳过文件(已存在): " + fileName);
                    } else {
                        // 文件名相同但大小不同，先删除旧文件
                        for (DocumentFile existingFile : targetDir.listFiles()) {
                            if (existingFile.getName().equals(fileName)) {
                                boolean deleted = existingFile.delete();
                                Log.d(TAG, "删除旧版本文件: " + fileName + ", 结果: " + deleted);

                                // 删除成功后，创建并复制新文件
                                if (deleted) {
                                    copyFileToTarget(file, fileName, targetDir, newCopied);
                                    newCopied++;
                                }
                                break;
                            }
                        }
                    }
                } else {
                    // 文件不存在，创建并复制
                    if (copyFileToTarget(file, fileName, targetDir, newCopied)) {
                        newCopied++;
                    }
                }

                current++;
                final int progress = (int) (current * 100f / total);
                final int finalNewCopied = newCopied;

                runOnUiThread(() -> {
                    progressBar.setProgress(Math.min(progress, 100));
                    statusText.setText(String.format("%s备份: %d%% (新增: %d)",
                            fileType, Math.min(progress, 100), finalNewCopied));
                    // 更新总进度
                    updateTotalProgress(Math.min(progress, 100));
                });
            }

            final int finalNewCopied = newCopied;
            newFiles.addAndGet(finalNewCopied);
            // 在更新进度的部分添加总进度更新

            runOnUiThread(() -> {
                statusText.setText(String.format("%s备份: 完成 (新增: %d)",
                        fileType, finalNewCopied));
                progressBar.setProgress(100);
                updateTotalProgress(100);
                checkAllTasksCompleted();
            });
        } catch (Exception e) {
            Log.e(TAG, fileType + " backup failed", e);
            runOnUiThread(() -> {
                statusText.setText(fileType + "备份: 错误");
                progressBar.setProgress(0);
                checkAllTasksCompleted();
            });
        }
    }
    // 抽取文件复制逻辑到单独的方法
    private boolean copyFileToTarget(File sourceFile, String fileName, DocumentFile targetDir, int newCopied) {
        try {
            String mimeType = getMimeType(sourceFile.getAbsolutePath());
            DocumentFile outFile = targetDir.createFile(mimeType, fileName);

            if (outFile != null) {
                try (InputStream in = new FileInputStream(sourceFile);
                     OutputStream out = getContentResolver().openOutputStream(outFile.getUri())) {

                    if (out != null) {
                        byte[] buffer = new byte[4096];
                        int len;
                        while ((len = in.read(buffer)) != -1) {
                            out.write(buffer, 0, len);
                        }
                        Log.d(TAG, "已备份: " + fileName);
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to copy: " + sourceFile.getAbsolutePath(), e);
        }
        return false;
    }

    // 文档备份方法
    private void backupDocuments() {
        runOnUiThread(() -> textDocs.setText("文档备份: 扫描中..."));

        try {
            String[] docExtensions = {
                    ".pdf", ".doc", ".docx", ".xls", ".xlsx",".ppt", ".pptx",
                    ".csv", ".html",
                    ".zip",".rar",
                    ".txt",".md",".json",".js",
                    "apk",
            };

            File rootDir = new File("/storage/emulated/0");
            Set<String> docFiles = new HashSet<>();

            if (rootDir.exists()) {
                scanDirForDocsWithDepthLimit(rootDir, docExtensions, docFiles, 0, 3);
            }

            // 获取目标目录中已有的文件，使用Map存储文件名和DocumentFile对象的映射
            Map<String, DocumentFile> existingFiles = new HashMap<>();
            for (DocumentFile file : docDir.listFiles()) {
                if (file.isFile()) {
                    existingFiles.put(file.getName(), file);
                }
            }

            Log.d(TAG, "文档备份: 找到文档文件: " + docFiles.size() + ", 目标目录已有文件: " + existingFiles.size());

            int total = docFiles.size();

            if (total == 0) {
                runOnUiThread(() -> {
                    textDocs.setText("文档备份: 未找到文件");
                    progressDocs.setProgress(100);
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

                // 检查文件是否已存在
                DocumentFile existingFile = existingFiles.get(fileName);

                if (existingFile != null) {
                    // 文件名已存在，检查文件大小
                    if (existingFile.length() == fileSize) {
                        // 文件大小相同，假定是同一个文件，跳过
                        Log.d(TAG, "跳过相同文档: " + fileName);
                    } else {
                        // 文件大小不同，删除旧文件并创建新文件
                        boolean deleted = existingFile.delete();
                        Log.d(TAG, "删除旧版本文档: " + fileName + ", 结果: " + deleted);

                        if (deleted) {
                            // 只有成功删除旧文件后才创建新文件
                            boolean copied = createAndCopyFile(file, fileName, docDir);
                            if (copied) {
                                newCopied++;
                                Log.d(TAG, "替换更新文档: " + fileName);
                            }
                        }
                    }
                } else {
                    // 文件不存在，直接创建并复制
                    boolean copied = createAndCopyFile(file, fileName, docDir);
                    if (copied) {
                        newCopied++;
                        Log.d(TAG, "新增文档: " + fileName);
                    }
                }

                // 更新进度
                current++;
                final int progress = (int) (current * 100f / total);
                final int finalNewCopied = newCopied;

                runOnUiThread(() -> {
                    progressDocs.setProgress(Math.min(progress, 100));
                    textDocs.setText(String.format("文档备份: %d%% (新增: %d)",
                            Math.min(progress, 100), finalNewCopied));

                    // 更新总进度
                    updateTotalProgress(Math.min(progress, 100));
                });
            }

            final int finalNewCopied = newCopied;
            newFiles.addAndGet(finalNewCopied);

            runOnUiThread(() -> {
                textDocs.setText(String.format("文档备份: 完成 (新增: %d)",
                        finalNewCopied));
                progressDocs.setProgress(100);

                // 确保此任务进度为100%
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
    //通讯录备份方法
    private void backupContacts() {
        runOnUiThread(() -> textContacts.setText("联系人备份: 开始"));

        try {
            // 查询联系人
            Cursor cursor = getContentResolver().query(
                    ContactsContract.Contacts.CONTENT_URI,
                    null, null, null, null);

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
                            new String[]{id}, null);
                    while (pCursor != null && pCursor.moveToNext()) {
                        @SuppressLint("Range")
                        String phone = pCursor.getString(
                                pCursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER));
                        if (phone != null) {
                            phoneSet.add(phone.replaceAll("[\\s-]", ""));
                        }
                    }
                    if (pCursor != null) pCursor.close();

                    for (String phone : phoneSet) {
                        sb.append(",").append(phone);
                    }
                }
                sb.append("\n");

                current++;
                int progress = (int) (current * 100f / total);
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
                runOnUiThread(() -> textContacts.setText("联系人备份: 创建文件失败"));
                return;
            }

            try (OutputStream os = getContentResolver().openOutputStream(backupFile.getUri())) {
                os.write(sb.toString().getBytes());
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

    // 创建并复制文件的辅助方法
    private boolean createAndCopyFile(File sourceFile, String fileName, DocumentFile targetDir) {
        try {
            // 获取MIME类型
            String mimeType = getMimeType(sourceFile.getAbsolutePath());
            if (mimeType == null) {
                mimeType = "application/octet-stream";
            }

            // 关键修改：指定确切的文件名，禁止系统自动添加(1)等后缀
            DocumentFile outFile = targetDir.createFile(mimeType, fileName);

            if (outFile != null) {
                try (InputStream in = new FileInputStream(sourceFile);
                     OutputStream out = getContentResolver().openOutputStream(outFile.getUri(), "wt")) { // "wt"模式表示覆写

                    if (out != null) {
                        byte[] buffer = new byte[4096];
                        int len;
                        while ((len = in.read(buffer)) != -1) {
                            out.write(buffer, 0, len);
                        }
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to copy document: " + sourceFile.getAbsolutePath(), e);

            // 如果复制过程中出错，尝试删除可能创建了一半的文件
            try {
                for (DocumentFile file : targetDir.listFiles()) {
                    if (file.getName() != null && file.getName().equals(sourceFile.getName())) {
                        file.delete();
                        break;
                    }
                }
            } catch (Exception cleanupEx) {
                Log.e(TAG, "Failed to clean up partial file: " + sourceFile.getName(), cleanupEx);
            }
        }
        return false;
    }

    // 带深度限制的文档扫描辅助方法
    private void scanDirForDocsWithDepthLimit(File dir, String[] extensions, Set<String> foundFiles, int currentDepth, int maxDepth) {
        try {
            // 如果已达到最大深度，停止递归
            if (currentDepth > maxDepth) {
                return;
            }

            // 排除一些系统文件夹，避免扫描过多或无用的文件
            String path = dir.getAbsolutePath();
            if (path.contains("/Android/data") ||
                    path.contains("/Android/obb") ||
                    path.contains("/.") ||  // 隐藏文件夹
                    path.contains("/DCIM/Camera/.thumbnails")) {
                return;
            }

            File[] files = dir.listFiles();
            if (files == null) return;

            for (File file : files) {
                try {
                    if (file.isDirectory()) {
                        // 递归扫描子目录，增加深度计数
                        scanDirForDocsWithDepthLimit(file, extensions, foundFiles, currentDepth + 1, maxDepth);
                    } else if (currentDepth <= maxDepth) { // 确保只在允许的深度内处理文件
                        String name = file.getName().toLowerCase();
                        for (String ext : extensions) {
                            if (name.endsWith(ext)) {
                                foundFiles.add(file.getAbsolutePath());
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error on file: " + file.getAbsolutePath(), e);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error scanning: " + dir.getAbsolutePath(), e);
        }
    }

    // 获取文件的MIME类型
    private String getMimeType(String filePath) {
        String extension = MimeTypeMap.getFileExtensionFromUrl(filePath);
        if (extension != null) {
            extension = extension.toLowerCase();
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        }
        return "application/octet-stream"; // 默认类型
    }

    // 检查是否所有任务都完成
    private void checkAllTasksCompleted() {
        int completed = completedTasks.incrementAndGet();
        if (completed >= 5) {
            runOnUiThread(() -> {
                int totalNew = newFiles.get();

                statusText.setText(String.format("备份完成: 新增 %d 个文件", totalNew));
                btnStartBackup.setEnabled(true);
                // 不再修改按钮文本为"再次备份"
                btnStartBackup.setText("开始备份");

                // 清理可能自动创建的空文件夹
                cleanEmptyDefaultFolders();

                // 显示完成信息
                if (totalNew > 0) {
                    Toast.makeText(this,
                            String.format("备份完成: 新增 %d 个文件", totalNew),
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this,
                            "备份完成: 没有新文件需要备份",
                            Toast.LENGTH_LONG).show();
                }
            });
        }
    }
    // 添加此方法来清理空文件夹
    private void cleanEmptyDefaultFolders() {
        try {
            Uri ssdUri = Uri.parse(getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(SSD_URI_KEY, ""));

            DocumentFile ssdRoot = DocumentFile.fromTreeUri(this, ssdUri);

            if (ssdRoot != null && ssdRoot.exists()) {
                String[] defaultFolders = {"Android", "Movies", "Music", "Picture", "Pictures", "Sound", "DCIM"};

                for (String folderName : defaultFolders) {
                    for (DocumentFile file : ssdRoot.listFiles()) {
                        if (file.isDirectory() && folderName.equals(file.getName())) {
                            // 检查是否为空文件夹
                            if (file.listFiles().length == 0) {
                                // 删除空文件夹
                                file.delete();
                                Log.d(TAG, "已删除空文件夹: " + folderName);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "清理空文件夹时出错", e);
        }
    }
}



