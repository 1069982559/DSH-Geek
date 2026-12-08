package dev.dshgeek.probe;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application.ActivityLifecycleCallbacks;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.net.ssl.HttpsURLConnection;

/** Conversation state belongs to this workspace pane and stays in memory. */
public final class ChatPane extends LinearLayout {
    private static final int BG = 0xff10181b, CARD = 0xff1b292c, LINE = 0xff344649;
    private static final int INK = 0xffe6eee9, MUTED = 0xffadc2ba, MINT = 0xff84d9bc;
    private static final int MAX_TEXT = 4096;
    private static final int MAX_TURNS = 8, APPROVAL_MS = 60000, TURN_MS = 360000;
    private final Activity activity;
    private final File project;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinearLayout history, actions;
    private final ScrollView scroll;
    private final TextView hint;
    private final EditText input;
    private final Button mode, send;
    private final ArrayDeque<String> conversation = new ArrayDeque<>();
    private AlertDialog setup, approval;
    private String key, model = "deepseek-flash";
    private Job running;
    private boolean closed, paused;

    public ChatPane(Activity activity, File project) {
        super(activity);
        this.activity = activity;
        this.project = project;
        setOrientation(VERTICAL);
        setPadding(dp(12), dp(8), dp(12), dp(8));
        setBackgroundColor(BG);
        setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label("项目手记", 22, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(title, new LayoutParams(0, -2, 1));
        mode = button("", "chat.mode", false);
        header.addView(mode);
        addView(header);
        hint = label("", 13, MUTED);
        addView(hint);

        actions = new LinearLayout(activity);
        Button list = button("项目目录", "chat.offline.list", false);
        Button read = button("预览 README", "chat.offline.readme", false);
        actions.addView(list, new LayoutParams(0, -2, 1));
        LayoutParams second = new LayoutParams(0, -2, 1);
        second.leftMargin = dp(6);
        actions.addView(read, second);
        addView(actions);

        scroll = new ScrollView(activity);
        history = new LinearLayout(activity);
        history.setOrientation(VERTICAL);
        scroll.addView(history);
        addView(scroll, new LayoutParams(-1, 0, 1));

        LinearLayout composer = new LinearLayout(activity);
        composer.setGravity(Gravity.BOTTOM);
        input = field(MAX_TEXT);
        input.setContentDescription("chat.input");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMaxLines(3);
        composer.addView(input, new LayoutParams(0, -2, 1));
        send = button("发送", "chat.send", true);
        LayoutParams end = new LayoutParams(-2, -2);
        end.leftMargin = dp(6);
        composer.addView(send, end);
        addView(composer);
        setFocusableInTouchMode(true);
        requestFocus();

        mode.setOnClickListener(v -> {
            if (key == null) configure();
            else { resetSession(); card("本机", "已退出在线并清除会话。手动保存的加密密钥不受影响。"); }
        });
        list.setOnClickListener(v -> start("/list", false));
        read.setOnClickListener(v -> start("/readme", false));
        send.setOnClickListener(v -> {
            if (running != null) {
                cancel();
                card("本机", key == null ? "已取消本地操作。" : "已停止等待。已发出的在线请求无法撤回。");
                return;
            }
            String text = input.getText().toString().trim();
            if (text.isEmpty()) { input.setError("请先输入内容"); return; }
            start(text, true);
        });
        refresh();
        card("使用说明", "离线只读取项目，不调用模型。点上方按钮，或输入 /list、/readme。\n在线向 DeepSeek 发送对话；每次读取并上传项目文件前都会询问。");
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private GradientDrawable surface(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(10));
        d.setStroke(dp(1), color == MINT ? MINT : LINE);
        return d;
    }

    private TextView label(String text, int sp, int color) {
        TextView v = new TextView(activity);
        v.setText(text);
        v.setTextSize(sp);
        v.setTextColor(color);
        return v;
    }

    private Button button(String text, String id, boolean primary) {
        Button b = new Button(activity);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTextColor(primary ? BG : MINT);
        b.setBackground(surface(primary ? MINT : CARD));
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setMinHeight(dp(48));
        b.setContentDescription(id);
        return b;
    }

    private EditText field(int limit) {
        EditText e = new EditText(activity);
        e.setTextColor(INK);
        e.setHintTextColor(MUTED);
        e.setTextSize(16);
        e.setBackground(surface(CARD));
        e.setMinHeight(dp(48));
        e.setPadding(dp(12), dp(6), dp(12), dp(6));
        e.setSaveEnabled(false);
        e.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        e.setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        return e;
    }

    private void refresh() {
        boolean local = key == null;
        mode.setText(local ? "启用在线" : "退出在线");
        hint.setText(local ? "离线工作区  ·  只读，不联网" : "DeepSeek 直连  ·  附最近 8 轮对话  ·  文件逐次授权  ·  可能计费");
        actions.setVisibility(local ? VISIBLE : GONE);
        for (int i = 0; i < actions.getChildCount(); i++) actions.getChildAt(i).setEnabled(!closed && running == null);
        input.setHint(local ? "输入本地命令…" : "继续当前对话…");
        send.setText(running == null ? "发送" : "取消");
        send.setEnabled(!closed);
        mode.setEnabled(!closed && (!local || running == null));
        input.setEnabled(!closed);
    }

    private void card(String role, String body) {
        if (history.getChildCount() >= 16) history.removeViewAt(0);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(10));
        box.setBackground(surface(CARD));
        box.addView(label(role, 12, MINT));
        TextView text = label(body.length() > MAX_TEXT ? body.substring(0, MAX_TEXT) + "\n（已截断）" : body, 15, INK);
        text.setTextIsSelectable(true);
        box.addView(text);
        LayoutParams lp = new LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        history.addView(box, lp);
        scroll.post(() -> scroll.scrollTo(0, history.getHeight()));
    }

    private void configure() {
        if (!available() || setup != null) return;
        if (activity.checkSelfPermission(android.Manifest.permission.INTERNET) != PackageManager.PERMISSION_GRANTED) {
            card("无法启用在线", "当前应用没有联网权限。无需输入密钥，离线命令仍可使用。");
            return;
        }
        LinearLayout form = new LinearLayout(activity);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        form.setOrientation(VERTICAL);
        form.addView(label("点发送后才连接官方 api.deepseek.com，可能计费。发送本条消息及本工作区最近最多 8 轮成功问答。模型请求文件时会逐次询问；允许后才读取并上传内容，拒绝不会上传文件。回答可能引用文件内容，并随之后的对话发送。退出在线会清除对话。", 14, INK));
        EditText secret = field(512);
        secret.setSingleLine();
        secret.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        // Suppress Android's optional brief reveal of the last typed character.
        secret.setTransformationMethod(new PasswordTransformationMethod() {
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
        });
        boolean saved;
        try { saved = CredentialStore.has(activity); }
        catch (Exception e) { saved = false; card("本机提示", "无法检查已存密钥，仍可输入本次密钥。"); }
        secret.setHint(saved ? "留空使用已存密钥" : "本次会话 API 密钥");
        secret.setContentDescription("chat.secret");
        form.addView(secret);
        CheckBox remember = new CheckBox(activity);
        remember.setText("在本机加密保存本次输入的密钥");
        remember.setContentDescription("chat.remember");
        form.addView(remember);
        form.addView(label("模型名称", 13, MUTED));
        EditText name = field(80);
        name.setSingleLine();
        name.setContentDescription("chat.model");
        name.setText(model);
        form.addView(name);
        ScrollView wrap = new ScrollView(activity);
        wrap.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("DeepSeek 模型直连").setView(wrap).setNegativeButton("取消", null)
                .setNeutralButton("删除已存密钥", null)
                .setPositiveButton("启用（不发送）", null).create();
        setup = dialog;
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> { secret.getText().clear(); if (setup == dialog) setup = null; });
        dialog.show();
        Button forget = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        forget.setEnabled(saved);
        forget.setOnClickListener(v -> {
            try {
                CredentialStore.forget(activity);
                forget.setEnabled(false);
                remember.setChecked(false);
                secret.setHint("本次会话 API 密钥");
                forget.setText("已删除已存密钥");
                card("本机", "已删除已存密钥。");
            } catch (Exception e) { secret.setError("无法删除已存密钥"); }
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!available()) { dialog.dismiss(); return; }
            Editable value = secret.getText();
            for (int i = 0; i < value.length(); i++) {
                if (value.charAt(i) < 33 || value.charAt(i) > 126) { secret.setError("密钥包含无效字符"); return; }
            }
            String id = name.getText().toString().trim();
            if (!id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")) { name.setError("请输入有效的模型名称"); return; }
            try {
                String candidate = value.length() == 0 ? CredentialStore.load(activity) : value.toString();
                if (candidate == null || candidate.isEmpty()) { secret.setError("请输入密钥"); return; }
                if (id.contains(candidate)) { name.setError("模型名称不能包含密钥"); return; }
                if (remember.isChecked() && value.length() != 0) CredentialStore.save(activity, candidate);
                key = candidate;
            } catch (Exception e) { secret.setError("无法使用密钥存储，请重新输入或取消保存"); return; }
            model = id;
            value.clear();
            input.setText("");
            dialog.dismiss();
            refresh();
            card("在线已启用", "尚未发送消息。发送时会附上最近 8 轮成功问答；工具读取并上传文件须逐次允许。");
        });
    }

    private void start(String message, boolean typed) {
        if (!available() || running != null) return;
        String token = key, id = model;
        if (token != null && !typed) return;
        boolean list = message.equals("/list") || message.equals("项目目录");
        if (token == null && !list && !message.equals("/readme") && !message.equals("预览 README")) {
            card("离线命令", "不支持此命令。输入 /list 查看项目目录，或 /readme 预览说明。不会执行其他命令。");
            return;
        }
        if (token != null && message.contains(token)) {
            input.setText("");
            card("本机提示", "未发送：消息包含会话密钥。");
            return;
        }
        if (typed) input.setText("");
        card(token == null ? "本地操作" : "你", message);
        String[] previous = conversation.toArray(new String[0]);
        int timeout = token == null ? 45000 : TURN_MS;
        Job job = new Job(SystemClock.elapsedRealtime() + timeout);
        running = job;
        refresh();
        String role = token == null ? "项目" : "DeepSeek";
        job.thread = new Thread(() -> {
            String result, author = role;
            try {
                if (token == null) result = Local.read(project, list);
                else {
                    JSONArray messages = new JSONArray();
                    for (int i = 0; i < previous.length; i++) {
                        messages.put(new JSONObject().put("role", i % 2 == 0 ? "user" : "assistant")
                                .put("content", previous[i]));
                    }
                    // Leave room in AgentTurn's 128 KiB request for this prompt and an approved file.
                    while (messages.toString().getBytes(StandardCharsets.UTF_8).length > 72 * 1024) {
                        messages.remove(0);
                        messages.remove(0);
                    }
                    result = AgentTurn.run(token, id, messages, message, project, job);
                    if (result == null || result.trim().isEmpty()) throw new IOException();
                    result = result.replace(token, "[已隐藏]");
                }
            } catch (Exception error) {
                author = "本机提示";
                result = token == null ? "无法读取项目，请检查目录和读取权限。"
                        : job.approvalExpired ? "等待工具授权超时，已停止本轮请求。"
                        : error instanceof SocketTimeoutException ? "连接超时，请稍后重试。" : "请求未完成，请检查联网权限、网络或模型设置。";
            }
            String body = result, source = author;
            main.post(() -> {
                if (running != job) return;
                finishJob();
                if (!available()) return;
                if (job.cancelled()) { card("本机提示", "等待超时，已停止接收结果。"); return; }
                if (job.rejected && source.equals(role)) return;
                if (token != null && source.equals(role)) {
                    if (conversation.size() == MAX_TURNS * 2) {
                        conversation.removeFirst();
                        conversation.removeFirst();
                    }
                    conversation.addLast(message);
                    conversation.addLast(body.length() > MAX_TEXT ? body.substring(0, MAX_TEXT) : body);
                }
                card(source, body);
            });
        }, "chat-pane-request");
        job.thread.start();
        main.postDelayed(deadline, timeout);
    }

    private final Runnable deadline = () -> {
        if (running == null) return;
        cancel();
        if (!activityGone()) card("本机提示", "等待超时，已停止接收结果。");
    };

    private boolean activityGone() { return closed || activity.isFinishing() || activity.isDestroyed(); }

    private boolean available() {
        return !activityGone() && !paused && isShown() && getWindowVisibility() == VISIBLE;
    }

    private void finishJob() {
        main.removeCallbacks(deadline);
        running = null;
        if (approval != null) { approval.dismiss(); approval = null; }
        refresh();
    }

    private void cancel() {
        Job job = running;
        if (job == null) return;
        job.cancelled = true;
        job.thread.interrupt();
        HttpsURLConnection c = job.connection;
        if (c != null) new Thread(c::disconnect, "chat-pane-cancel").start();
        finishJob();
    }

    private void resetSession() {
        cancel();
        key = null;
        conversation.clear();
        if (setup != null) setup.dismiss();
        input.setText("");
        history.removeAllViews();
        refresh();
    }

    private void hideDialogsAndCancel() {
        if (setup != null) setup.dismiss();
        if (running != null) {
            cancel();
            if (!activityGone()) card("本机", "聊天已离开前台，本轮操作已取消。");
        }
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) hideDialogsAndCancel();
    }

    private final ActivityLifecycleCallbacks lifecycle = new ActivityLifecycleCallbacks() {
        public void onActivityPaused(Activity a) { paused = true; hideDialogsAndCancel(); }
        public void onActivityResumed(Activity a) { paused = false; }
        public void onActivityCreated(Activity a, Bundle b) { }
        public void onActivityStarted(Activity a) { }
        public void onActivityStopped(Activity a) { }
        public void onActivitySaveInstanceState(Activity a, Bundle b) { }
        public void onActivityDestroyed(Activity a) { close(); }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        paused = false;
        activity.registerActivityLifecycleCallbacks(lifecycle);
    }

    @Override protected void onDetachedFromWindow() {
        activity.unregisterActivityLifecycleCallbacks(lifecycle);
        resetSession();
        super.onDetachedFromWindow();
    }

    public void close() {
        closed = true;
        resetSession();
    }

    static final class Local {
        static String read(File project, boolean list) throws IOException {
            if (project == null || !project.isDirectory()) return "项目目录不可用。";
            Path root = project.toPath();
            if (list) {
                ArrayList<String> names = new ArrayList<>();
                boolean more = false;
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
                    for (Path entry : entries) {
                        if (names.size() == 60) { more = true; break; }
                        String name = entry.getFileName().toString().replaceAll("[\\p{Cntrl}\\p{Cf}]", "?");
                        names.add(name + (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS) ? "/" : ""));
                    }
                }
                Collections.sort(names);
                return names.isEmpty() ? "项目目录为空。" : String.join("\n", names) + (more ? "\n（仅列出 60 项）" : "");
            }
            for (String name : new String[]{"README.md", "README", "README.txt", "readme.md"}) {
                Path path = root.resolve(name);
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) continue;
                try (InputStream in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    byte[] bytes = new byte[4097];
                    int size = 0, n;
                    while (size < bytes.length && (n = in.read(bytes, size, bytes.length - size)) != -1) size += n;
                    if (size == 0) return name + " 为空。";
                    return name + "\n" + new String(bytes, 0, Math.min(size, 4096), StandardCharsets.UTF_8)
                            + (size > 4096 ? "\n（仅预览开头）" : "");
                }
            }
            return "项目根目录没有可预览的 README。";
        }
    }

    private final class Job implements AgentTurn.Hooks {
        final long expires;
        Thread thread;
        boolean rejected, approvalExpired;
        volatile boolean cancelled;
        volatile HttpsURLConnection connection;

        Job(long expires) { this.expires = expires; }

        @Override public boolean cancelled() {
            return cancelled || SystemClock.elapsedRealtime() >= expires;
        }

        @Override public void connection(HttpsURLConnection c) {
            connection = c;
            if (c != null && cancelled()) {
                c.disconnect();
                throw new java.util.concurrent.CancellationException();
            }
        }

        @Override public boolean approve(String filename) throws Exception {
            if (cancelled()) throw new InterruptedException();
            CompletableFuture<Boolean> decision = new CompletableFuture<>();
            long until = Math.min(expires, SystemClock.elapsedRealtime() + APPROVAL_MS);
            main.post(() -> {
                if (running != this || !available() || cancelled() || SystemClock.elapsedRealtime() >= until) {
                    decision.cancel(false);
                    return;
                }
                AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("允许读取并上传文件？")
                        .setMessage("文件：" + filename + "\n允许后，本次工具请求将读取此文件并将内容上传至 DeepSeek 官方 api.deepseek.com。授权仅限这一次。")
                        .setPositiveButton("允许", null).setNegativeButton("拒绝", null).create();
                approval = dialog;
                dialog.setOnDismissListener(d -> {
                    if (approval == dialog) approval = null;
                    decision.cancel(false);
                });
                dialog.setOnCancelListener(d -> {
                    if (running == this) { cancel(); card("本机", "已取消工具请求。"); }
                });
                dialog.show();
                for (boolean allow : new boolean[]{true, false}) {
                    dialog.getButton(allow ? AlertDialog.BUTTON_POSITIVE : AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
                        if (running == this && available() && !cancelled() && SystemClock.elapsedRealtime() < until
                                && decision.complete(allow)) card(allow ? "工具已允许" : "工具已拒绝", filename);
                        dialog.dismiss();
                    });
                }
            });
            try {
                boolean allowed = decision.get(Math.max(0, until - SystemClock.elapsedRealtime()), TimeUnit.MILLISECONDS);
                if (cancelled()) throw new InterruptedException();
                rejected = !allowed;
                return allowed;
            } catch (TimeoutException expired) {
                approvalExpired = true;
                throw expired;
            } finally { decision.cancel(false); }
        }
    }
}
