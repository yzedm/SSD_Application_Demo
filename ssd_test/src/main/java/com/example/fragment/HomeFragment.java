package com.example.fragment;

import com.bumptech.glide.load.engine.DiskCacheStrategy;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;


import com.bumptech.glide.GenericTransitionOptions;
import com.bumptech.glide.Glide;
import com.example.ssd_test.FileManagerActivity;
import com.example.ssd_test.R;
import com.google.android.material.progressindicator.LinearProgressIndicator;

public class HomeFragment extends Fragment {


    private Button connectButton;
    private SSDViewModel  viewModel;
    private ImageView statusAnim;
    private ImageView sdddevice;
    private ImageView sdddeviceled;
    private ImageView ssdplug;
    private LinearProgressIndicator progressBar;
    private TextView progressText;

    private TextView ssdStatusString;

    public static class SSDViewModel extends ViewModel {
        public boolean isButtonEnabled = true;
        public boolean isButtonDisabled = false;
    }


    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(SSDViewModel.class);
        view.findViewById(R.id.btn_images).setOnClickListener(v -> openFileManager("images"));
        view.findViewById(R.id.btn_videos).setOnClickListener(v -> openFileManager("videos"));
        view.findViewById(R.id.btn_music).setOnClickListener(v -> openFileManager("musics"));
        view.findViewById(R.id.btn_docs).setOnClickListener(v -> openFileManager("documents"));
        ssdStatusString = view.findViewById(R.id.ssd_status_String);
/*        sendDataButton = view.findViewById(R.id.sendDataButton);
        sendDataButtonC9 =view.findViewById(R.id.sendDataButtonC9);*/

        /*连接按钮*/
        connectButton = view.findViewById(R.id.connectButton);
        connectButton.setEnabled(viewModel.isButtonEnabled);

        /*状态灯*/
        statusAnim = view.findViewById(R.id.status_Anim);

        /*ssd展示图*/
        sdddevice = view.findViewById(R.id.ssd);
        sdddeviceled = view.findViewById(R.id.ssd_led);
        ssdplug = view.findViewById(R.id.ssd_plug);


        /*进度条*/
        progressBar =view.findViewById(R.id.ProgressBar);
        progressText = view.findViewById(R.id.progressText);


    }

    private void openFileManager(String type) {
        Intent intent = new Intent(getContext(), FileManagerActivity.class);
        intent.putExtra("FILE_TYPE", type);
        startActivity(intent);
    }
    // 暴露给外部的公共方法 连接成功
    public  void setButtonsEnabled(Boolean connected) {
        if (connected){
            if (getActivity() != null) { // 确保视图存在
                getActivity().runOnUiThread(() -> {

                    connectButton.setEnabled(false);
//                sendDataButton.setEnabled(true);
//                sendDataButtonC9.setEnabled(true);
                    /*插头动画*/
                    updateSsdPlugStatus(true);
                    /*设置右上角状态变化*/
                    updateStatusAnim(true);
                    sdddeviceled.setBackgroundColor(Color.parseColor("#00E676"));
                    ssdStatusString.setText(R.string.ssd_status_on);
                    int color = ContextCompat.getColor(requireContext(), R.color.ssd_status_on);
                    ssdStatusString.setTextColor(color);
                });
            }
        }else{
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> {
                    connectButton.setEnabled(true);
//                sendDataButton.setEnabled(false);
//                sendDataButtonC9.setEnabled(false);

                    /*设置右上角状态变化*/
                    updateSsdPlugStatus(false);
                    /*插头动画*/
                    updateStatusAnim(false);
                    sdddeviceled.setBackgroundColor(Color.parseColor("#ffffff"));
                    ssdStatusString.setText(R.string.ssd_status_off);
                    int color = ContextCompat.getColor(requireContext(), R.color.ssd_status_off);
                    ssdStatusString.setTextColor(color);
                });
            }
        }

    }

    /*右上角状态灯切换动画*/
    private void updateStatusAnim(boolean isOn) {
        int resourceId = isOn ? R.mipmap.status_on : R.mipmap.status_off;

        Glide.with(this)
                .load(resourceId)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .skipMemoryCache(true)
                .transition(new GenericTransitionOptions<>().transition(R.anim.zoom_fade_in))
                .into(statusAnim);
    }

    /*固态盘插头动画*/
    private void updateSsdPlugStatus(boolean isConnected) {
        // 水平移动动画
        if(isConnected){
            ObjectAnimator translateX = ObjectAnimator.ofFloat(
                    ssdplug, "translationX",
                    0,  // 起始位置：插头起始位置
                    ssdplug.getWidth() * 0.3f  // 结束位置：向右偏移30%自身宽度
            );
            /*平滑效果*/
            translateX.setInterpolator(new OvershootInterpolator(2f)); // 参数控制回弹幅度
            //translateX.setInterpolator(new AccelerateDecelerateInterpolator());
            translateX.setDuration(300);
            translateX.start();

        } else{
            ObjectAnimator translateX = ObjectAnimator.ofFloat(
                    ssdplug, "translationX",
                    ssdplug.getWidth() * 0.3f,  // 起始位置：插入位置
                    0 // 结束位置：向右偏移30%自身宽度
            );
            translateX.setInterpolator(new AccelerateDecelerateInterpolator());
            translateX.setDuration(300);
            translateX.start();
        }

    }
    // 公共方法控制进度条提供Activity调用
    public void updateProgress(int progress) {
        if (progressBar != null) {
            progressBar.setIndeterminate(false);
            progressBar.setProgressCompat(progress,true);
            progressText.setText(progress + "%");

        }
    }
    // 公共方法控制进度条是否可见
    public void ProgressVisible() {
        if (progressBar != null) {
            progressBar.setVisibility(View.VISIBLE);
        }
    }
    public void ProgressInVisible() {
        if (progressBar != null) {
            progressBar.setVisibility(View.INVISIBLE);
        }
    }
    public void updateProgressReset() {
        if (progressBar != null) {
            progressBar.setIndeterminate(false); // 必须加，确保在 determinate 模式
            progressBar.setProgress(0,false);
            progressText.setText(0 + "%");

        }
    }
    public void updateProgressESucc() {
        if (progressBar != null) {
            progressBar.setIndicatorColor(ContextCompat.getColor(requireContext(), R.color.ssd_status_on));

        }
    }
}