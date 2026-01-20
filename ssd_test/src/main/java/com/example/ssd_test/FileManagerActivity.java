package com.example.ssd_test;
import static com.example.ssd_test.MediaBackupActivity.PREFS_NAME;
import static com.example.ssd_test.MediaBackupActivity.SSD_URI_KEY;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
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

public class FileManagerActivity extends AppCompatActivity {

    private static final int PERMISSION_REQUEST_CODE = 1;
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
        if (checkPermission()) {
            initialBrowse();
        } else {
            requestPermission();
        }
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

    private void browseTo(DocumentFile directory) {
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
        // 如果不是根目录，返回上一级目录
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
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                initialBrowse();
            } else {
                Toast.makeText(this, "需要存储权限才能浏览文件", Toast.LENGTH_LONG).show();
                finish();
            }
        }
    }
}