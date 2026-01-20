package com.example.models;

import android.content.Context;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.documentfile.provider.DocumentFile;
import androidx.recyclerview.widget.RecyclerView;

import com.example.ssd_test.R;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class FileAdapter extends RecyclerView.Adapter<FileAdapter.FileViewHolder> {

    private List<FileItem> fileList;
    private Context context;
    private OnFileClickListener listener;

    public interface OnFileClickListener {
        void onFileClick(DocumentFile file);
    }

    public FileAdapter(List<FileItem> fileList, Context context, OnFileClickListener listener) {
        this.fileList = fileList;
        this.context = context;
        this.listener = listener;
    }

    @NonNull
    @Override
    public FileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_file, parent, false);
        return new FileViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FileViewHolder holder, int position) {
        FileItem fileItem = fileList.get(position);
        holder.tvFileName.setText(fileItem.getName());

        if (fileItem.isParent()) {
            holder.ivFileIcon.setImageResource(R.mipmap.ic_revers);
            holder.tvFileInfo.setText("返回上级目录");
        } else if (fileItem.isDirectory()) {
            holder.ivFileIcon.setImageResource(R.mipmap.ic_forlder);
            holder.tvFileInfo.setText("文件夹");
        } else {
            // 根据MIME类型设置不同的图标
            String mimeType = fileItem.getMimeType();
            String fileName = fileItem.getName().toLowerCase();
            Log.d("mimeType", mimeType);
            if (mimeType != null && mimeType.startsWith("image/")
                    || fileName.endsWith("jpg")
                    || fileName.endsWith("png")
                    || fileName.endsWith("bmp")
            ) {
                holder.ivFileIcon.setImageResource(R.mipmap.ic_forlder_image);
            } else if (mimeType != null && mimeType.startsWith("video/")) {
                holder.ivFileIcon.setImageResource(R.mipmap.ic_video);
            } else if (mimeType != null && mimeType.startsWith("audio/")) {
                holder.ivFileIcon.setImageResource(R.mipmap.ic_music);
            } else if ((mimeType != null && (mimeType.contains("pdf") || mimeType.contains("document") ||
                    mimeType.contains("text"))) ||
                    (fileName.endsWith(".pdf") || fileName.endsWith(".doc") ||
                            fileName.endsWith(".docx") || fileName.endsWith(".txt"))) {
                holder.ivFileIcon.setImageResource(R.mipmap.ic_forlder_doc);
            } else {
                holder.ivFileIcon.setImageResource(R.mipmap.ic_forlder);
            }

            // 显示文件大小和修改日期
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
            String fileSize = formatFileSize(fileItem.getSize());
            String fileDate = sdf.format(new Date(fileItem.getLastModified()));
            holder.tvFileInfo.setText(fileSize + " | " + fileDate);
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onFileClick(fileItem.getFile());
            }
        });
    }

    @Override
    public int getItemCount() {
        return fileList.size();
    }

    static class FileViewHolder extends RecyclerView.ViewHolder {
        ImageView ivFileIcon;
        TextView tvFileName;
        TextView tvFileInfo;

        FileViewHolder(@NonNull View itemView) {
            super(itemView);
            ivFileIcon = itemView.findViewById(R.id.iv_file_icon);
            tvFileName = itemView.findViewById(R.id.tv_file_name);
            tvFileInfo = itemView.findViewById(R.id.tv_file_info);
        }
    }

    private String formatFileSize(long size) {
        if (size < 1024) {
            return size + " B";
        } else if (size < 1024 * 1024) {
            return String.format(Locale.getDefault(), "%.2f KB", size / 1024.0);
        } else if (size < 1024 * 1024 * 1024) {
            return String.format(Locale.getDefault(), "%.2f MB", size / (1024.0 * 1024));
        } else {
            return String.format(Locale.getDefault(), "%.2f GB", size / (1024.0 * 1024 * 1024));
        }
    }
}
