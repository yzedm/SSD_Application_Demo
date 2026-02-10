package com.example.ssd_test;
import static com.example.ssd_test.MediaBackupActivity.PREFS_NAME;
import static com.example.ssd_test.MediaBackupActivity.SSD_URI_KEY;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.MenuItem;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;


import com.example.models.FileAdapter;
import com.example.models.FileItem;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import android.provider.Settings;
public class FileManagerActivity extends AppCompatActivity {


    private RecyclerView recyclerView;
    private TextView tvCurrentPath;
    private String fileType;
    private String currentPath;
    private FileAdapter adapter;
    private List<FileItem> fileList = new ArrayList<>();
    private DocumentFile currentDirectory;

    /**/
    private static final String IMAGE_URI_KEY = "Images";
    private static final String VIDEO_URI_KEY = "Videos";
    private static final String AUDIO_URI_KEY = "Musics";
    private static final String DOCUMENT_URI_KEY = "Documents";

    /**/
    private static final int PERMISSION_REQUEST_CODE = 1001;
    /*后台加载文件列表*/
    //用于后台加载目录，避免 UI 线程卡死（ANR）
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    //用于防止快速切目录导致“旧任务回写 UI”
    private final AtomicInteger browseSeq = new AtomicInteger(0);
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_file_manager);

        // 获取传递过来的文件类型
        fileType = getIntent().getStringExtra("FILE_TYPE");

        // 设置标题
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);


        String title = "";
        switch (fileType) {
            case "images":
                title = "图片浏览";
                break;
            case "videos":
                title = "视频浏览";
                break;
            case "musics":
                title = "音乐浏览";
                break;
            case "documents":
                title = "文档浏览";
                break;
        }

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
        }

        recyclerView = findViewById(R.id.recycler_view);
        tvCurrentPath = findViewById(R.id.tv_current_path);

        adapter = new  FileAdapter(fileList, this, file -> {
            if (file.isDirectory()) {
                browseTo(file);  // 这里现在已经是传递DocumentFile类型了
            } else {
                // 处理文件的操作，如打开文件
                openFile(file);  // 同样需要修改openFile方法来接受DocumentFile
            }
        });

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);
        /*文件管理*/
        // 请求存储权限
//        if (checkPermission()) {
//            initialBrowse();
//        } else {
//            requestPermission();
//        }
        ensureSsdUriPermissionAndBrowse();
    }
    private void ensureSsdUriPermissionAndBrowse() {
        String savedUri = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(SSD_URI_KEY, null);
        if (savedUri == null) {
            ToastUtils.show(this, "请先在备份页面选择SSD路径（SAF授权）");
            finish();
            return;
        }

        Uri treeUri = Uri.parse(savedUri);

        if (!hasPersistedReadPermission(treeUri)) {
            // 说明你没有“持久化授权”，下次进来必然可能读不了
            new AlertDialog.Builder(this)
                    .setTitle("需要访问SSD权限")
                    .setMessage("未检测到已保存的SSD访问授权，请重新选择备份路径。")
                    .setPositiveButton("去选择", (d, w) -> {
                        // ✅ 这里建议跳转到你选择路径的页面，比如 MediaBackupActivity
                        startActivity(new Intent(this, MediaBackupActivity.class));
                        finish();
                    })
                    .setNegativeButton("取消", (d, w) -> finish())
                    .show();
            return;
        }

        // ✅ 有持久化授权，直接浏览
        initialBrowse();
    }

    private boolean hasPersistedReadPermission(Uri treeUri) {
        for (android.content.UriPermission p : getContentResolver().getPersistedUriPermissions()) {
            if (p.getUri().equals(treeUri) && p.isReadPermission()) return true;
        }
        return false;
    }

    private void initialBrowse() {

        String subfolder;

        switch (fileType) {
            case "images":
                subfolder = IMAGE_URI_KEY;
                break;
            case "videos":
                subfolder = VIDEO_URI_KEY;
                break;
            case "musics":
                subfolder = AUDIO_URI_KEY;
                break;
            case "documents":
                subfolder = DOCUMENT_URI_KEY;
                break;
            default:
                subfolder = "";
        }
        String savedUri = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getString(SSD_URI_KEY, null);
        if (savedUri != null) {
            Log.d("FileManager", "Saved URI: " + savedUri);
            try {
                Uri treeUri = Uri.parse(savedUri);
                DocumentFile rootDir = DocumentFile.fromTreeUri(this, treeUri);

                if (rootDir != null && rootDir.exists() && rootDir.canRead()) {
                    // 找到 "备份" 文件夹
                    DocumentFile backupFolder = null;
                    for (DocumentFile file : rootDir.listFiles()) {
                        if (file.isDirectory() && "备份".equals(file.getName())) {
                            backupFolder = file;
                            break;
                        }
                    }

                    if (backupFolder == null) {
                        ToastUtils.show(this, "未找到 '备份' 文件夹");
                        return;
                    }

                    // 找到 "备份/subfolder" 文件夹
                    DocumentFile targetFolder = null;
                    for (DocumentFile file : backupFolder.listFiles()) {
                        if (file.isDirectory() && file.getName().equals(subfolder)) {
                            targetFolder = file;
                            break;
                        }
                    }

                    if (targetFolder != null && targetFolder.exists()) {
                        currentDirectory = targetFolder;
                        browseTo(currentDirectory);
                    } else {
                        ToastUtils.show(this, "未找到子目录: " + subfolder);
                    }

                } else {
                    ToastUtils.show(this, "无法读取 SSD 根目录");
                }

            } catch (Exception e) {
                Log.e("FileManager", "Error parsing saved URI: " + e.getMessage());
                ToastUtils.show(this, "出错了");
            }
        } else {
            ToastUtils.show(this, "请先备份文件，选择备份路径");
        }
    }

    /*private void browseTo(DocumentFile directory) {
        if (directory != null && directory.exists() && directory.isDirectory()) {

            currentDirectory = directory;

            //创建友好的路径显示
            String friendlyPath = buildFriendlyPath(directory);
            if (directory.getParentFile()==null){
                tvCurrentPath.setText("加密固态盘根路径");
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            }else{
                tvCurrentPath.setText(friendlyPath);
            }


            fileList.clear();

            // 如果不是根目录，添加返回上级目录选项
            DocumentFile parent = directory.getParentFile();
            if (parent != null) {
                FileItem fileItem = new FileItem(parent,true,directory.getName());
                fileList.add(fileItem);
            }

            // 获取并过滤目录内容
            DocumentFile[] files = directory.listFiles();
            //List<DocumentFile> filteredFiles = filterDocumentFilesByType(files);
            List<DocumentFile> filteredFiles = Arrays.asList(files); // 不过滤任何文件
            // 对文件进行排序：目录在前，然后按名称排序
            Arrays.sort(filteredFiles.toArray(new DocumentFile[0]), (f1, f2) -> {
                if (f1.isDirectory() && !f2.isDirectory()) {
                    return -1;
                } else if (!f1.isDirectory() && f2.isDirectory()) {
                    return 1;
                } else {
                    return f1.getName().compareToIgnoreCase(f2.getName());
                }
            });

            // 添加到列表
            for (DocumentFile file : filteredFiles) {
                fileList.add(new FileItem(file, false));
            }

            adapter.notifyDataSetChanged();
        }
    }*/

    private void browseTo(DocumentFile directory) {
        if (directory == null || !directory.exists() || !directory.isDirectory()) return;

        currentDirectory = directory;

        // 先更新路径（如果这个也卡，就也丢到后台算）
        String friendlyPath = buildFriendlyPath(directory);
        if (directory.getParentFile() == null) {
            tvCurrentPath.setText("加密固态盘根路径");
            if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        } else {
            tvCurrentPath.setText(friendlyPath);
        }

        final int token = browseSeq.incrementAndGet();

        // 可选：显示 loading（比如 ProgressBar）
        // showLoading(true);

        ioExecutor.execute(() -> {
            List<FileItem> newList = new ArrayList<>();

            DocumentFile parent = directory.getParentFile();
            if (parent != null) {
                newList.add(new FileItem(parent, true, directory.getName()));
            }

            DocumentFile[] files = directory.listFiles(); // ✅ 后台线程执行
            Arrays.sort(files, (f1, f2) -> {
                if (f1.isDirectory() && !f2.isDirectory()) return -1;
                if (!f1.isDirectory() && f2.isDirectory()) return 1;
                String n1 = f1.getName() == null ? "" : f1.getName();
                String n2 = f2.getName() == null ? "" : f2.getName();
                return n1.compareToIgnoreCase(n2);
            });

            for (DocumentFile f : files) {
                newList.add(new FileItem(f, false));
            }

            runOnUiThread(() -> {
                // 防止快速切目录导致“旧任务回写 UI”
                if (token != browseSeq.get() || isFinishing() || isDestroyed()) return;

                fileList.clear();
                fileList.addAll(newList);
                adapter.notifyDataSetChanged();

            });
        });
    }

    /**
     * 构建友好的路径显示
     */
    public String buildFriendlyPath(DocumentFile directory) {
        StringBuilder path = new StringBuilder("加密固态盘根路径");

        // 尝试构建路径
        List<String> pathSegments = new ArrayList<>();
        DocumentFile current = directory;

        // 收集路径段
        while (current != null) {
            String name = current.getName();
            if (name != null && !name.isEmpty()) {
              {
                    pathSegments.add(0, name);
                }

            }
            current = current.getParentFile();

        }

        // 从备份开始显示路径
        int startIndex = -1;
        for (int i = 0; i < pathSegments.size(); i++) {
            if ("备份".equals(pathSegments.get(i))) {
                startIndex = i;
                break;
            }
        }

        // 如果找到备份文件夹，显示从备份开始的路径
        if (startIndex >= 0) {
            for (int i = startIndex; i < pathSegments.size(); i++) {
                path.append("/").append(pathSegments.get(i));
            }
        }
        // 如果没找到备份文件夹，但至少有最后一个文件夹名
        else if (!pathSegments.isEmpty()) {
            path.append("/").append(pathSegments.get(pathSegments.size() - 1));
        }

        return path.toString();
    }


    // 修改openFile方法接受DocumentFile参数
    private void openFile(DocumentFile file) {
        // 使用Intent和DocumentFile的URI打开文件
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(file.getUri(), file.getType());
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "无法打开文件: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            Log.e("FileManager", "Error opening file: " + e.getMessage());
        }
    }

    @Override
    public void onBackPressed() {
        if (currentDirectory == null) {
            super.onBackPressed();
            return;
        }

        DocumentFile parent = currentDirectory.getParentFile();
        if (parent != null) {
            browseTo(parent);
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private boolean checkPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermission() {
        ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, PERMISSION_REQUEST_CODE);
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdownNow();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == PERMISSION_REQUEST_CODE) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;

            if (granted) {
                initialBrowse();
            } else {
                // ✅ 是否还能再次弹窗询问
                boolean canAskAgain = ActivityCompat.shouldShowRequestPermissionRationale(
                        this, Manifest.permission.READ_EXTERNAL_STORAGE
                );

                if (canAskAgain) {
                    Toast.makeText(this, "未授予权限，点击重试可再次申请", Toast.LENGTH_LONG).show();

                } else {
                    // ✅ 用户勾选了“不再询问” 或系统判定永久拒绝
                    AlertDialog alertDialog = new AlertDialog.Builder(this)
                            .setTitle("需要存储权限")
                            .setMessage("你已选择“不再询问”，请到系统设置中手动开启权限。")
                            .setPositiveButton("去设置", (d, w) -> {
                                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                                i.setData(Uri.parse("package:" + getPackageName()));
                                startActivity(i);
                            })
                            .setNegativeButton("取消", null)
                            .create();
                    alertDialog.setOnShowListener(d -> {
                        alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xFF000000); // 黑色
                        alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(0xFF000000);
                    });
                    alertDialog.show();
                }
            }
        }
    }

}