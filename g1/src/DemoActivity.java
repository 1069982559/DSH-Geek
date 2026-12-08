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

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff10181b);
        getWindow().setNavigationBarColor(0xff192729);
        try {
            // The standalone launcher is exported: even a matching external action uses its old project.
            boolean bionic = "dev.dshgeek.probe.OPEN_BIONIC_WORKSPACE".equals(getIntent().getAction())
                    && !getPackageManager().getActivityInfo(getComponentName(), 0).exported;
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
        Button close = button("关闭", v -> askClose());
        header.addView(close);
        root.addView(header);
        deck = new FrameLayout(this);
        root.addView(deck, new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav = new LinearLayout(this);
        String[] labels = {"聊天", "终端", "文件"};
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
        if (selected == index) return;
        if (selected >= 0) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(deck.getWindowToken(), 0);
            panes[selected].setVisibility(View.GONE);
            tabs[selected].setSelected(false);
            tabs[selected].setBackgroundColor(0xff192729);
        }
        if (panes[index] == null) {
            panes[index] = index == 0 ? new ChatPane(this, project) : index == 1 ? new TerminalPane(this, project) : new FilePane(this, project);
            panes[index].setTag("pane." + index);
            deck.addView(panes[index]);
        } else if (index == 2) ((FilePane)panes[index]).refresh();
        panes[index].setVisibility(View.VISIBLE);
        tabs[index].setSelected(true);
        tabs[index].setBackgroundColor(0xff304b47);
        selected = index;
    }

    private void askClose() {
        if (confirm != null && confirm.isShowing()) return;
        confirm = new AlertDialog.Builder(this).setTitle("关闭工作区？")
                .setMessage("终端任务将结束，会话密钥和未保存的草稿将清除。已保存的文件会保留。")
                .setNegativeButton("继续工作", null).setPositiveButton("关闭", (d,w) -> finish()).show();
    }

    @Override public void onBackPressed() { askClose(); }

    @Override protected void onDestroy() {
        if (confirm != null) confirm.dismiss();
        if (panes[0] != null) ((ChatPane)panes[0]).close();
        if (panes[1] != null) ((TerminalPane)panes[1]).close();
        super.onDestroy();
    }
}
