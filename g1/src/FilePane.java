package dev.dshgeek.probe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.StructStat;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.json.JSONArray;
import org.json.JSONObject;

import static android.system.OsConstants.*;

public class FilePane extends LinearLayout {
    private static final int BG = 0xff10181b, FG = 0xffe6eee9, ACCENT = 0xff84d9bc;
    private static final int LIMIT = 32768, ENTRIES = 100, DEPTH = 24;
    private static final String BACKUP = "旧版-";
    private final Activity activity;
    private final Path project;
    private final ArrayList<String> folders = new ArrayList<>();
    private final TextView path, status;
    private final LinearLayout actions, body;
    private String name;
    private Version original;
    private EditText editor;
    private boolean busy;
    final boolean termux;
    private volatile boolean closed;
    private volatile ServerSocket listener;
    private volatile Socket client;

    public FilePane(Activity activity, File project) {
        this(activity, project, false);
    }

    FilePane(Activity activity, File project, boolean termux) {
        super(activity);
        this.activity = activity;
        this.project = project.toPath().toAbsolutePath();
        this.termux = termux;
        setOrientation(VERTICAL);
        setPadding(dp(12), dp(8), dp(12), dp(4));
        setBackgroundColor(BG);
        setFocusableInTouchMode(true);
        setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        setContentDescription("files.pane");
        path = label("files.path", 18, FG);
        path.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        path.setSingleLine();
        path.setEllipsize(TextUtils.TruncateAt.START);
        addView(path);
        actions = new LinearLayout(activity);
        addView(actions);
        status = label("files.status", 14, ACCENT);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(status);
        body = new LinearLayout(activity);
        body.setOrientation(VERTICAL);
        addView(body, new LayoutParams(-1, 0, 1));
        refresh();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView label(String id, int size, int color) {
        TextView v = new TextView(activity);
        v.setTextColor(color);
        v.setTextSize(size);
        v.setContentDescription(id);
        return v;
    }

    private Button action(String text, String id, Runnable click) {
        Button b = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextColor(ACCENT);
        b.setMinWidth(0);
        b.setContentDescription("files." + id);
        b.setOnClickListener(v -> { if (!busy) click.run(); });
        actions.addView(b);
        return b;
    }

    private void message(String text, boolean error) {
        status.setTextColor(error ? 0xffffb39d : ACCENT);
        status.setText(text);
    }

    private static class Problem extends Exception {
        Problem(String text) { super(text); }
    }

    private static String failure(Exception e) {
        if (e instanceof Problem) return e.getMessage();
        if (e instanceof CharacterCodingException) return "不是有效的 UTF-8 文本。";
        if (e instanceof ErrnoException) {
            int code = ((ErrnoException)e).errno;
            if (code == EEXIST) return "同名项目已存在，未覆盖。";
            if (code == ENOENT) return "文件或目录已不存在。";
            return "文件操作失败（" + errnoName(code) + "）。";
        }
        return "文件操作失败，请检查权限及剩余空间。";
    }

    private <T> void runIO(Callable<T> task, Consumer<T> done) {
        busy = true;
        message(termux ? "正在读取 Termux 目录…" : "正在读取或写入…", false);
        new Thread(() -> {
            try {
                T value = task.call();
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (!closed && !activity.isDestroyed() && !activity.isFinishing()) done.accept(value);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (closed || activity.isDestroyed() || activity.isFinishing()) return;
                    if (editor != null) editor.setEnabled(true);
                    message(termux && !(e instanceof Problem) ? "无法读取 Termux 目录。请确认已安装 Termux 和 Node、允许外部命令，且主页工作目录已存在，然后刷新。" : failure(e), true);
                });
            }
        }, "project-files").start();
    }

    private static boolean allowed(String n) {
        if (n.isEmpty() || n.startsWith(".") || !n.equals(n.trim()) || n.contains("/") || n.contains("\\")
                || !StandardCharsets.UTF_8.newEncoder().canEncode(n)
                || n.getBytes(StandardCharsets.UTF_8).length > 255) return false;
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                    || c == '\u2028' || c == '\u2029' || c == '\ufffd') return false;
        }
        String s = n.toLowerCase(Locale.ROOT);
        return !(s.equals("id_rsa") || s.equals("id_ed25519") || s.equals("credentials")
                || s.endsWith(".pem") || s.endsWith(".key") || s.endsWith(".keystore")
                || s.endsWith(".p12") || s.endsWith(".jks"));
    }

    // Each procfs prefix refers to our own live descriptor, not a project-controlled link.
    private static String pinned(ParcelFileDescriptor fd) { return "/proc/self/fd/" + fd.getFd(); }

    private static ParcelFileDescriptor directory(String path) throws Exception {
        FileDescriptor fd = Os.open(path, O_RDONLY | O_NONBLOCK | O_NOFOLLOW | O_CLOEXEC, 0);
        try {
            if (!S_ISDIR(Os.fstat(fd).st_mode)) throw new Problem("不是可访问的目录。");
            return ParcelFileDescriptor.dup(fd);
        } finally { Os.close(fd); }
    }

    private ParcelFileDescriptor current() throws Exception {
        Path privateDir = activity.getFilesDir().toPath().toRealPath();
        if (!project.startsWith(privateDir) || project.equals(privateDir) || !project.equals(project.normalize()))
            throw new Problem("项目必须位于应用的私有文件目录内。");
        ArrayList<String> parts = new ArrayList<>();
        for (Path part : privateDir.relativize(project)) parts.add(part.toString());
        parts.addAll(folders);
        ParcelFileDescriptor dir = directory(privateDir.toString());
        try {
            for (String part : parts) {
                if (!allowed(part)) throw new Problem("不安全的目录名称。");
                ParcelFileDescriptor next = directory(pinned(dir) + "/" + part);
                dir.close();
                dir = next;
            }
            return dir;
        } catch (Exception e) { dir.close(); throw e; }
    }

    private static class Version {
        final StructStat stat;
        final String text;
        Version(StructStat stat, String text) { this.stat = stat; this.text = text; }
        boolean same(Version other) {
            return stat.st_dev == other.stat.st_dev && stat.st_ino == other.stat.st_ino
                    && stat.st_mtim.equals(other.stat.st_mtim) && text.equals(other.text);
        }
    }

    private static void textOnly(String text) throws Problem {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')
                throw new Problem("含有二进制控制字符，不能作为文本编辑。");
        }
    }

    private static Version read(String file) throws Exception {
        FileDescriptor fd = Os.open(file, O_RDONLY | O_NONBLOCK | O_NOFOLLOW | O_CLOEXEC, 0);
        try {
            StructStat st = Os.fstat(fd);
            if (!S_ISREG(st.st_mode) || st.st_nlink != 1) throw new Problem("仅支持无链接的普通文件。");
            if (st.st_size > LIMIT) throw new Problem("文件超过 32 KiB，未打开。");
            byte[] buf = new byte[(int)st.st_size + 1];
            int size = 0;
            while (size < buf.length) {
                int n = Os.read(fd, buf, size, buf.length - size);
                if (n == 0) break;
                size += n;
            }
            if (size != st.st_size || !st.st_ctim.equals(Os.fstat(fd).st_ctim))
                throw new Problem("读取时文件发生变化，请重试。");
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(buf, 0, size)).toString();
            textOnly(text);
            return new Version(st, text);
        } finally { Os.close(fd); }
    }

    private Version load(String n) throws Exception {
        if (!allowed(n)) throw new Problem("不安全的文件名。");
        try (ParcelFileDescriptor dir = current()) { return read(pinned(dir) + "/" + n); }
    }

    private boolean archive() {
        for (String part : folders) if (part.startsWith(BACKUP)) return true;
        return false;
    }

    private void header() {
        path.setText((termux ? "Termux · workspace / " : "项目 / ") + TextUtils.join(" / ", folders) + (name == null ? "" : (folders.isEmpty() ? "" : " / ") + name));
        actions.removeAllViews();
        body.removeAllViews();
    }

    /** Called on the UI thread when the host opens the tab. Never discards a draft. */
    public void refresh() {
        if (busy) return;
        if (name == null) { browse(); return; }
        runIO(() -> load(name), disk -> {
            if (!dirty()) showFile(name, disk);
            else message(original.same(disk) ? "草稿尚未保存。" : "磁盘文件已更改；草稿已保留，不能覆盖。", !original.same(disk));
        });
    }

    private static class Listing {
        final ArrayList<String> rows = new ArrayList<>();
        boolean more;
        int skipped;
    }

    private static int remaining(long deadline) throws SocketTimeoutException {
        long ms = deadline - SystemClock.elapsedRealtime();
        if (ms <= 0) throw new SocketTimeoutException();
        return (int)ms;
    }

    private Listing termuxListing() throws Exception {
        if (activity.checkSelfPermission("com.termux.permission.RUN_COMMAND") != PackageManager.PERMISSION_GRANTED)
            throw new Problem("未获 Termux 执行权限。请检查应用权限后刷新，或切回 Bionic。");
        String script;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(activity.getAssets().open("termux-files.js"), StandardCharsets.UTF_8))) {
            script = in.lines().collect(Collectors.joining("\n"));
        }
        String peer = UUID.randomUUID().toString(), proof = UUID.randomUUID().toString();
        byte[] expected = peer.getBytes(StandardCharsets.US_ASCII);
        try (ServerSocket server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            listener = server;
            if (closed) throw new IOException();
            Intent launch = new Intent("com.termux.RUN_COMMAND").setComponent(new ComponentName("com.termux", "com.termux.app.RunCommandService"))
                    .putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/node")
                    .putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                    .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                    .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-e", script, Integer.toString(server.getLocalPort()), peer, proof});
            if (activity.startForegroundService(launch) == null) throw new IOException();
            long until = SystemClock.elapsedRealtime() + 15000;
            while (!closed) {
                server.setSoTimeout(remaining(until));
                try (Socket socket = server.accept()) {
                    client = socket;
                    if (closed) throw new IOException();
                    InputStream in = socket.getInputStream();
                    byte[] supplied = new byte[expected.length];
                    long handshake = Math.min(until, SystemClock.elapsedRealtime() + 1000);
                    int count = 0;
                    try {
                        while (count < supplied.length) {
                            socket.setSoTimeout(remaining(handshake));
                            int n = in.read(supplied, count, supplied.length - count);
                            if (n < 0) break;
                            count += n;
                        }
                    } catch (IOException invalid) { continue; }
                    if (count != supplied.length || !MessageDigest.isEqual(supplied, expected)) continue;
                    server.close();
                    socket.getOutputStream().write((proof + new JSONArray(folders)).getBytes(StandardCharsets.UTF_8));
                    socket.shutdownOutput();
                    long deadline = SystemClock.elapsedRealtime() + 5000;
                    ByteArrayOutputStream buf = new ByteArrayOutputStream();
                    byte[] block = new byte[4096];
                    while (true) {
                        socket.setSoTimeout(remaining(deadline));
                        int n = in.read(block);
                        if (n < 0) break;
                        if (buf.size() + n > 65536) throw new IOException();
                        buf.write(block, 0, n);
                    }
                    JSONObject json = new JSONObject(buf.toString("UTF-8"));
                    JSONArray rows = json.getJSONArray("rows");
                    if (rows.length() > ENTRIES) throw new IOException();
                    Listing list = new Listing();
                    for (int i = 0; i < rows.length(); i++) {
                        String row = rows.getString(i);
                        if (row.length() < 2 || "01".indexOf(row.charAt(0)) < 0 || !allowed(row.substring(1))) throw new IOException();
                        list.rows.add(row);
                    }
                    list.more = json.getBoolean("more");
                    list.skipped = json.getBoolean("skipped") ? 1 : 0;
                    return list;
                } finally { client = null; }
            }
            throw new IOException();
        } finally { listener = null; }
    }

    void closeListing() {
        closed = true;
        ServerSocket server = listener;
        Socket socket = client;
        try { if (server != null) server.close(); } catch (IOException ignored) {}
        try { if (socket != null) socket.close(); } catch (IOException ignored) {}
    }

    private void browse() {
        name = null; editor = null; original = null;
        header();
        action("上一级", "up", () -> { folders.remove(folders.size() - 1); browse(); }).setEnabled(!folders.isEmpty());
        if (!termux) action("新建文件", "new", this::newFile).setEnabled(!archive());
        action("刷新", "refresh", this::refresh);
        runIO(() -> {
            if (termux) return termuxListing();
            Listing list = new Listing();
            try (ParcelFileDescriptor dir = current(); DirectoryStream<Path> stream = Files.newDirectoryStream(new File(pinned(dir)).toPath())) {
                int count = 0;
                for (Path entry : stream) {
                    if (++count > ENTRIES) { list.more = true; break; }
                    String n = entry.getFileName().toString();
                    if (allowed(n)) {
                        StructStat st = Os.lstat(entry.toString());
                        if (S_ISDIR(st.st_mode)) { list.rows.add("0" + n); continue; }
                        if (S_ISREG(st.st_mode) && st.st_nlink == 1) { list.rows.add("1" + n); continue; }
                    }
                    list.skipped++;
                }
            }
            list.rows.sort(String::compareTo);
            return list;
        }, list -> {
            ScrollView scroll = new ScrollView(activity);
            LinearLayout rows = new LinearLayout(activity);
            rows.setOrientation(VERTICAL);
            scroll.addView(rows);
            body.addView(scroll);
            for (String row : list.rows) {
                boolean folder = row.charAt(0) == '0';
                String n = row.substring(1);
                TextView item = label("files." + (folder ? "dir:" : "file:") + n, 16, folder ? ACCENT : FG);
                item.setText((folder ? "目录   /   " : "文件   ·   ") + n);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setMinHeight(dp(48));
                item.setSingleLine();
                item.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                rows.addView(item);
                if (termux && !folder) continue;
                item.setFocusable(true);
                item.setOnClickListener(v -> {
                    if (busy) return;
                    if (!folder) runIO(() -> load(n), ver -> showFile(n, ver));
                    else if (folders.size() >= DEPTH) message("已达到目录深度上限。", true);
                    else { folders.add(n); browse(); }
                });
            }
            message((termux ? "只读 · 仅显示名称 · " : "") + (list.rows.isEmpty() ? "没有可浏览的项目" : list.rows.size() + " 项")
                    + (list.more ? " · 仅检查前 100 项" : "") + (list.skipped > 0 ? " · 已略过隐藏或不安全的项目" : ""), false);
        });
    }

    private boolean dirty() { return !original.text.contentEquals(editor.getText()); }

    private EditText input(String id, int max, int type) {
        EditText e = new EditText(activity);
        e.setContentDescription("files." + id);
        e.setTextColor(FG);
        e.setHintTextColor(ACCENT);
        e.setBackgroundColor(0xff1b292c);
        e.setInputType(type | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setFilters(new InputFilter[]{ (src, start, end, dest, dstart, dend) -> {
            if (dest.length() - (dend - dstart) + (end - start) <= max) return null;
            e.post(() -> e.setError("输入过长，本次输入未添加。"));
            return dest.subSequence(dstart, dend);
        } });
        e.setSaveEnabled(false);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        return e;
    }

    private void showFile(String n, Version ver) {
        name = n; original = ver;
        header();
        action("返回目录", "back", () -> {
            if (!dirty()) { browse(); return; }
            new AlertDialog.Builder(activity, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                    .setMessage("要放弃未保存的更改吗？").setNegativeButton("继续编辑", null)
                    .setPositiveButton("放弃更改", (d, w) -> browse()).show();
        });
        action("保存", "save", this::save).setEnabled(!archive());
        editor = input("editor", LIMIT, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(16);
        editor.setText(ver.text);
        if (archive()) { editor.setKeyListener(null); editor.setTextIsSelectable(true); }
        body.addView(editor, new LayoutParams(-1, -1));
        message(archive() ? "历史版本 · 只读" : "UTF-8 · " + ver.stat.st_size + " 字节 · 手动保存", false);
    }

    private void newFile() {
        EditText field = input("name", 255, InputType.TYPE_CLASS_TEXT);
        field.setHint("例如：笔记.txt");
        AlertDialog dialog = new AlertDialog.Builder(activity, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("在当前目录新建文件").setView(field).setNegativeButton("取消", null)
                .setPositiveButton("创建", null).create();
        dialog.show();
        Button create = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        create.setContentDescription("files.create");
        create.setOnClickListener(v -> {
            String n = field.getText().toString();
            if (!allowed(n) || n.startsWith(BACKUP)) { field.setError("请输入安全、非隐藏的单个文件名"); return; }
            if (busy) return;
            dialog.dismiss();
            runIO(() -> {
                try (ParcelFileDescriptor dir = current()) {
                    String file = pinned(dir) + "/" + n;
                    Os.close(Os.open(file, O_WRONLY | O_CREAT | O_EXCL | O_NOFOLLOW | O_CLOEXEC, 0600));
                    return read(file);
                }
            }, ver -> showFile(n, ver));
        });
    }

    private void save() {
        if (!dirty()) { message("没有需要保存的更改。", false); return; }
        String draft = editor.getText().toString();
        editor.setEnabled(false);
        runIO(() -> {
            textOnly(draft);
            ByteBuffer data = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(draft));
            if (data.remaining() > LIMIT) throw new Problem("UTF-8 编码后超过 32 KiB，未保存。");
            try (ParcelFileDescriptor dir = current()) {
                String file = pinned(dir) + "/" + name;
                if (!original.same(read(file))) throw new Problem("文件已被其他程序更改，未覆盖；草稿已保留。");
                String archiveName = BACKUP + UUID.randomUUID();
                String backupDir = pinned(dir) + "/" + archiveName;
                Os.mkdir(backupDir, 0700);
                try (ParcelFileDescriptor backup = directory(backupDir)) {
                    String prior = pinned(backup) + "/" + name;
                    // Capture the actual displaced inode. A plain check followed by rename-over
                    // would lose a shell replacement in between, or a later write to an open fd.
                    Os.rename(file, prior);
                    try {
                        if (!original.same(read(prior))) throw new Problem("保存时检测到外部修改。");
                        // No hard links (blocked by Android SELinux), no truncation, and no
                        // rename-over rollback: an independently recreated name belongs to its writer.
                        FileDescriptor fd = Os.open(file, O_WRONLY | O_CREAT | O_EXCL | O_APPEND | O_NOFOLLOW | O_CLOEXEC, 0600);
                        try {
                            while (data.hasRemaining()) if (Os.write(fd, data) <= 0) throw new Problem("写入未完成。");
                            Os.fchmod(fd, (int)(original.stat.st_mode & 0700));
                            Os.fsync(fd);
                        } finally { Os.close(fd); }
                    } catch (Exception e) {
                        throw new Problem(failure(e) + " 磁盘旧文件保留在 " + archiveName + "，草稿未丢弃。");
                    }
                }
                Version saved = read(file);
                if (!draft.equals(saved.text)) throw new Problem("保存后文件再次变化；请重新打开，草稿已保留。");
                return saved;
            }
        }, saved -> { showFile(name, saved); message("已保存 · 上一版本保留在当前目录的“旧版”文件夹。", false); });
    }
}
