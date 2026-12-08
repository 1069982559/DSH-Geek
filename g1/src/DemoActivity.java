package dev.dshgeek.probe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

public final class DemoActivity extends Activity {
    private final View[] panes = new View[3];
    private final Button[] tabs = new Button[3];
    private FrameLayout deck;
    private File project;
    private int selected = -1;
    private AlertDialog confirm;
    private boolean bionic;
    // Flutter pins guestRoot and its engine for the process lifetime. The picker below
    // writes the *next* launch's selection, not the running workspace's selection.
    private static Boolean processTermux;
    private static final String TERMUX_PERMISSION = "com.termux.permission.RUN_COMMAND";
    private static final int REQUEST_CHAT_HOST = 73;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff10181b);
        getWindow().setNavigationBarColor(0xff192729);
        try {
            // The standalone launcher is exported: even a matching external action uses its old project.
            bionic = "dev.dshgeek.probe.OPEN_BIONIC_WORKSPACE".equals(getIntent().getAction())
                    && !getPackageManager().getActivityInfo(getComponentName(), 0).exported;
            if (bionic && processTermux == null) processTermux = getSharedPreferences("termux-host", MODE_PRIVATE).getBoolean("enabled", false);
            // Resolve Android's own /data/user/0 alias, not any project descendants.
            Path dir = getFilesDir().toPath().toRealPath();
            String[] parts = bionic ? new String[]{"runtime", "rootfs", "root", "workspace"}
                    : new String[]{"home", "projects", "demo"};
            for (String part : parts) {
                dir = dir.resolve(part);
                try { Files.createDirectory(dir); } catch (FileAlreadyExistsException exists) {
                    if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw exists;
                }
            }
            project = dir.toFile();
            if (!bionic && !getPreferences(MODE_PRIVATE).getBoolean("seeded", false)) {
                try {
                    Files.write(dir.resolve("README.md"), ("# 演示项目\n\n这里是聊天、终端与文件共用的工作目录。\n"
                            + "试试在终端创建笔记，然后在文件页打开它。\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
                } catch (FileAlreadyExistsException keepExisting) { /* Never replace a user's README. */ }
                getPreferences(MODE_PRIVATE).edit().putBoolean("seeded", true).apply();
            }
        } catch (IOException | PackageManager.NameNotFoundException e) {
            new AlertDialog.Builder(this).setMessage("无法打开私有项目目录。").setCancelable(false)
                    .setPositiveButton("关闭", (d,w) -> finish()).show();
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff192729);
        root.setFocusableInTouchMode(true);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("DSH / 原生工作区");
        title.setTextSize(17);
        title.setTextColor(0xffe6eee9);
        title.setPadding(Math.round(16 * getResources().getDisplayMetrics().density), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0,-2,1));
        if (bionic) header.addView(button("主页聊天引擎", v -> chooseChatHost()));
        Button close = button("关闭", v -> askClose());
        header.addView(close);
        root.addView(header);
        deck = new FrameLayout(this);
        root.addView(deck, new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav = new LinearLayout(this);
        String[] labels = {"聊天", bionic ? "Termux 终端" : "终端", "文件"};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i] = button(labels[i], v -> show(index));
            tabs[i].setTag("tab." + index);
            nav.addView(tabs[i], new LinearLayout.LayoutParams(0,-2,1));
        }
        root.addView(nav);
        setContentView(root);
        show(0);
    }

    private Button button(String label, View.OnClickListener listener) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setTextColor(0xffadc2ba);
        b.setOnClickListener(listener);
        return b;
    }

    private void show(int index) {
        if (selected == index && panes[index] != null) return;
        if (index == 1 && bionic && checkSelfPermission(TERMUX_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this).setTitle("连接本机 Termux")
                .setMessage("将在官方 Termux 中创建独立的 Bash 会话。此授权允许 DSH-Geek 以 Termux 身份运行命令，请只授予可信版本。Termux 还需启用 allow-external-apps=true。")
                .setNegativeButton("取消", null).setPositiveButton("请求权限", (d,w) -> requestPermissions(new String[]{TERMUX_PERMISSION}, 72)).show();
            return;
        }
        if (selected >= 0) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(deck.getWindowToken(), 0);
            if (panes[selected] != null) panes[selected].setVisibility(View.GONE);
            if (selected == 2) discardTermuxListing();
            tabs[selected].setSelected(false);
            tabs[selected].setBackgroundColor(0xff192729);
        }
        if (panes[index] == null) {
            panes[index] = index == 0 ? new ChatPane(this, project) : index == 1 ? new TerminalPane(this, project, bionic) : new FilePane(this, project, bionic && processTermux);
            panes[index].setTag("pane." + index);
            deck.addView(panes[index]);
        } else if (index == 2) ((FilePane)panes[index]).refresh();
        panes[index].setVisibility(View.VISIBLE);
        tabs[index].setSelected(true);
        tabs[index].setBackgroundColor(0xff304b47);
        selected = index;
    }

    private void chooseChatHost() {
        boolean enabled = getSharedPreferences("termux-host", MODE_PRIVATE).getBoolean("enabled", false);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Flutter 主页的本地聊天引擎")
                .setMessage("当前选择：" + (enabled ? "官方 Termux" : "应用私有 Bionic")
                        + "。此设置影响 Flutter 主页的本地聊天和本工作区的文件页。Termux 文件页只列出主页默认工作目录中的名称，不打开或修改文件；Bionic 文件页可编辑私有项目。旧版聊天和终端设置不变。\n\n"
                        + "选择官方 Termux 后，下次启动主页本地聊天时，已保存的服务商配置和 API 密钥（包括自定义服务商的密钥）可能同步到官方 Termux（com.termux）的 DSH 私有存储。以 Termux 身份运行的程序可能读取这些密钥。以往的聊天会话不会复制。\n\n"
                        + "请先在主页停止正在运行的本地引擎，再切换。Termux 需启用 allow-external-apps=true，并授权 DSH-Geek 以 Termux 身份执行命令。此处只保存选择，不执行外部命令。\n\n"
                        + "取消不会更改设置。可随时回到这里重新选择，或切回私有 Bionic；切回不会删除已同步的密钥。")
                .setNegativeButton("取消", null)
                .setPositiveButton("使用 Termux", (d,w) -> {
                    if (checkSelfPermission(TERMUX_PERMISSION) == PackageManager.PERMISSION_GRANTED) setChatHost(true);
                    else requestPermissions(new String[]{TERMUX_PERMISSION}, REQUEST_CHAT_HOST);
                });
        if (enabled) dialog.setNeutralButton("切回 Bionic", (d,w) -> setChatHost(false));
        dialog.show();
    }

    private void setChatHost(boolean enabled) {
        getSharedPreferences("termux-host", MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply();
        new AlertDialog.Builder(this).setTitle("已选择" + (enabled ? "官方 Termux" : "私有 Bionic"))
                .setMessage("选择将在下次启动应用进程时生效。请先停止主页本地引擎，在 Android 应用设置中停止 DSH-Geek，再重新打开并启动主页本地聊天。不必停止 Termux。")
                .setPositiveButton("知道了", null).show();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == REQUEST_CHAT_HOST && bionic) {
            if (permissions.length == 1 && TERMUX_PERMISSION.equals(permissions[0])
                    && grants.length == 1 && grants[0] == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(TERMUX_PERMISSION) == PackageManager.PERMISSION_GRANTED) setChatHost(true);
            else Toast.makeText(this, "未获授权，聊天引擎设置未更改。请确认已安装官方 Termux，可稍后在此重选。", Toast.LENGTH_LONG).show();
            return;
        }
        if (code != 72 || !bionic) return;
        if (grants.length == 1 && grants[0] == PackageManager.PERMISSION_GRANTED) show(1);
        else Toast.makeText(this,"未连接：请先安装官方 Termux，再在 DSH-Geek 应用权限中允许执行 Termux 命令。",Toast.LENGTH_LONG).show();
    }

    private void askClose() {
        if (confirm != null && confirm.isShowing()) return;
        confirm = new AlertDialog.Builder(this).setTitle("关闭工作区？")
                .setMessage("终端任务将结束，会话密钥和未保存的草稿将清除。已保存的文件会保留。")
                .setNegativeButton("继续工作", null).setPositiveButton("关闭", (d,w) -> finish()).show();
    }

    @Override public void onBackPressed() { askClose(); }

    private void discardTermuxListing() {
        FilePane files = (FilePane)panes[2];
        if (files == null || !files.termux) return;
        files.closeListing();
        deck.removeView(files);
        panes[2] = null;
    }

    @Override protected void onStop() {
        discardTermuxListing();
        super.onStop();
    }

    @Override protected void onStart() {
        super.onStart();
        if (selected == 2 && panes[2] == null) show(2);
    }

    @Override protected void onDestroy() {
        discardTermuxListing();
        if (confirm != null) confirm.dismiss();
        if (panes[0] != null) ((ChatPane)panes[0]).close();
        if (panes[1] != null) ((TerminalPane)panes[1]).close();
        super.onDestroy();
    }
}
