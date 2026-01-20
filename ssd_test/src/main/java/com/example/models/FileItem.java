package com.example.models;

import androidx.documentfile.provider.DocumentFile;

public class FileItem {
    private DocumentFile file;
    private boolean isParent;
    private String displayName; // 用于显示的名称

    public FileItem(DocumentFile file, boolean isParent) {
        this.file = file;
        this.isParent = isParent;
        this.displayName = null; // 使用默认文件名
    }
    public FileItem(DocumentFile file, boolean isParent, String displayName) {
        this.file = file;
        this.isParent = isParent;
        this.displayName = displayName; // 使用默认文件名
    }
    public String getName() {
        if (isParent) {
            if (displayName != null) {
                return displayName; // 使用自定义名称
            }
            return ".."; // 默认返回上级显示
        }
        return file.getName();
    }

    public boolean isParent() {
        return isParent;
    }

    public boolean isDirectory() {
        return file.isDirectory();
    }

    public String getMimeType() {
        return file.getType();
    }

    public long getSize() {
        return file.length()-1;
    }

    public long getLastModified() {
        return file.lastModified();
    }

    public DocumentFile getFile() {
        return file;
    }
}
