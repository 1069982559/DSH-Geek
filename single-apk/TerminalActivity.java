package com.termux.app;

import android.app.Activity;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import com.termux.terminal.*;
import com.termux.view.*;
import java.io.File;
import java.util.ArrayList;

/** Activity-scoped PTY; never accepts a caller-supplied command or environment. */
public final class TerminalActivity extends Activity implements TerminalSessionClient, TerminalViewClient {
    private TerminalView view;
    private TerminalSession session;
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView status = new TextView(this);
        status.setText("Preparing Termux bootstrap...");
        setContentView(status);
        new Thread(() -> {
            try {
                TermuxInstaller.install(getApplicationContext());
                runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) open(); });
            } catch (Exception | LinkageError e) {
                runOnUiThread(() -> status.setText("Termux setup failed: " + e));
            }
        }, "termux-bootstrap").start();
    }
    private void open() {
        String base = TermuxInstaller.FILES.getPath(), prefix = base + "/usr", home = base + "/home";
        ArrayList<String> env = new ArrayList<>();
        java.util.Collections.addAll(env, "TERM=xterm-256color", "COLORTERM=truecolor", "HOME="+home,
            "PREFIX="+prefix, "TMPDIR="+prefix+"/tmp", "PATH="+prefix+"/bin:/system/bin",
            "SHELL="+prefix+"/bin/bash", "LANG=en_US.UTF-8", "TERMUX_VERSION=0.118.0",
            "DSH_WORKSPACE="+home+"/.local/share/dsh-geek/root/workspace",
            "LD_PRELOAD="+prefix+"/lib/libtermux-exec.so");
        for (String key : new String[]{"ANDROID_ROOT", "ANDROID_DATA", "ANDROID_ART_ROOT", "ANDROID_I18N_ROOT", "ANDROID_TZDATA_ROOT", "EXTERNAL_STORAGE"})
            if (System.getenv(key) != null) env.add(key+"="+System.getenv(key));
        new File(prefix, "tmp").mkdir();
        view = new TerminalView(this, null);
        view.setTerminalViewClient(this);
        view.setTextSize(Math.round(14 * getResources().getDisplayMetrics().scaledDensity));
        view.setFocusableInTouchMode(true);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout keys = new LinearLayout(this);
        String[] labels = {"Esc", "Tab", "Ctrl-C", "Back"};
        String[] bytes = {"\033", "\t", "\003"};
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            Button b = new Button(this); b.setText(labels[i]); b.setFocusable(false);
            b.setOnClickListener(v -> { if (k == bytes.length) finish(); else session.write(bytes[k]); });
            keys.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        }
        column.addView(keys); setContentView(column);
        session = new TerminalSession(prefix+"/bin/bash", home, new String[]{"-bash"}, env.toArray(new String[0]), 3000, this);
        view.attachSession(session); view.requestFocus();
    }
    protected void onDestroy() { if (session != null && session.getPid() > 0) session.finishIfRunning(); super.onDestroy(); }
    public void onTextChanged(TerminalSession s) { view.onScreenUpdated(); }
    public void onSessionFinished(TerminalSession s) { if (!isDestroyed()) finish(); }
    public void onSingleTapUp(MotionEvent e) { getSystemService(InputMethodManager.class).showSoftInput(view, 0); }
    public void onCopyTextToClipboard(TerminalSession s, String t) {
        if (hasWindowFocus()) getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Terminal", t));
    }
    public void onPasteTextFromClipboard(TerminalSession s) {
        if (!hasWindowFocus()) return;
        ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
        if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null)
            s.getEmulator().paste(clip.getItemAt(0).getText().toString());
    }
    public boolean isTerminalViewSelected() { return true; }
    public void onColorsChanged(TerminalSession s) { view.invalidate(); }
    public void onTerminalCursorStateChange(boolean on) { view.invalidate(); }
    public Integer getTerminalCursorStyle() { return null; }
    public float onScale(float scale) { return 1f; }
    public void onTitleChanged(TerminalSession s) {}
    public void onBell(TerminalSession s) {}
    public void onEmulatorSet() {}
    public void copyModeChanged(boolean mode) {}
    public boolean onLongPress(MotionEvent e) { return false; }
    public boolean onKeyDown(int k, KeyEvent e, TerminalSession s) { return false; }
    public boolean onKeyUp(int k, KeyEvent e) { return false; }
    public boolean onCodePoint(int c, boolean ctrl, TerminalSession s) { return false; }
    public boolean shouldBackButtonBeMappedToEscape() { return false; }
    public boolean shouldEnforceCharBasedInput() { return false; }
    public boolean shouldUseCtrlSpaceWorkaround() { return false; }
    public boolean readControlKey() { return false; }
    public boolean readShiftKey() { return false; }
    public boolean readAltKey() { return false; }
    public boolean readFnKey() { return false; }
    // Do not log terminal input, output, clipboard or environment.
    public void logError(String t,String m) {}
    public void logWarn(String t,String m) {}
    public void logInfo(String t,String m) {}
    public void logDebug(String t,String m) {}
    public void logVerbose(String t,String m) {}
    public void logStackTraceWithMessage(String t,String m,Exception e) {}
    public void logStackTrace(String t,Exception e) {}
}
