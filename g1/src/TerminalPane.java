package dev.dshgeek.probe;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.security.MessageDigest;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.DataInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** Line-oriented PTY console, not a screen emulator. Construct on the main thread. */
public final class TerminalPane extends LinearLayout {
    private static final int LIMIT = 65536;
    private final Activity activity;
    private final File project;
    private final boolean termux;
    private volatile Socket remote;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayBlockingQueue<byte[]> frames = new ArrayBlockingQueue<>(64);
    private final AtomicBoolean pending = new AtomicBoolean();
    private final StringBuilder log = new StringBuilder();
    private final TextView output, state;
    private final ScrollView scroll;
    private final EditText entry;
    private volatile boolean closed, ended;
    private volatile Process helper;
    private volatile String label = "正在连接";
    private int escape, lastCols, lastRows;

    private final Application.ActivityLifecycleCallbacks lifecycle = new Application.ActivityLifecycleCallbacks() {
        public void onActivityDestroyed(Activity a) { if (a == activity) close(); }
        public void onActivityCreated(Activity a, Bundle b) {}
        public void onActivityStarted(Activity a) {}
        public void onActivityResumed(Activity a) {}
        public void onActivityPaused(Activity a) {}
        public void onActivityStopped(Activity a) {}
        public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    };

    public TerminalPane(Activity activity, File project) {
        this(activity, project, false);
    }

    TerminalPane(Activity activity, File project, boolean termux) {
        super(activity);
        this.activity = activity;
        this.termux = termux;
        this.project = project.getAbsoluteFile();
        setOrientation(VERTICAL);
        setBackgroundColor(0xff10191b);
        int pad = dp(10);
        setPadding(pad, pad, pad, pad);
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(termux ? "Termux 独立终端" : "项目终端", 18, 0xffe9f3e9);
        head.addView(title, new LayoutParams(0, -2, 1));
        state = text(label, 13, 0xff98ddc5);
        head.addView(state);
        addView(head);
        TextView path = text(termux ? "com.termux  /  HOME  ·  行模式" : "BASH  /  行模式   ·   " + project.getName(), 12, 0xffb0c2bd);
        path.setSingleLine();
        addView(path);

        output = text("", 14, 0xffe1eee6);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextIsSelectable(true);
        output.setPadding(pad, pad, pad, pad);
        scroll = new ScrollView(activity);
        scroll.setBackgroundColor(0xff091112);
        scroll.addView(output);
        LayoutParams body = new LayoutParams(-1, 0, 1);
        body.setMargins(0, pad, 0, dp(6));
        addView(scroll, body);
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r <= l || b <= t || closed || ended) return;
            int cols = Math.max(1, (int)((r - l - 2 * pad) / output.getPaint().measureText("M")));
            int rows = Math.max(1, (b - t - 2 * pad) / output.getLineHeight());
            if (cols != lastCols || rows != lastRows) {
                try { resize(cols, rows); lastCols = cols; lastRows = rows; }
                catch (IllegalStateException ignored) { /* Retry on next layout. */ }
            }
        });

        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        entry = new EditText(activity);
        entry.setTextColor(0xffe1eee6);
        entry.setHintTextColor(0xffadc2ba);
        entry.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff87cbb4));
        entry.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        entry.setSingleLine();
        entry.setTypeface(Typeface.MONOSPACE);
        entry.setHint("输入命令");
        entry.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        entry.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) submit();
                return true;
            }
            if (action == EditorInfo.IME_ACTION_SEND) { submit(); return true; }
            return false;
        });
        bar.addView(entry, new LayoutParams(0, -2, 1));
        Button stop = button("^C");
        stop.setContentDescription("中断前台命令");
        stop.setOnClickListener(v -> {
            try { interrupt(); } catch (IllegalStateException e) { entry.setError(e.getMessage()); }
        });
        bar.addView(stop);
        Button send = button("发送");
        send.setOnClickListener(v -> submit());
        bar.addView(send);
        addView(bar);
        activity.registerActivityLifecycleCallbacks(lifecycle);
        new Thread(this::run, "project-pty").start();
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int size, int color) {
        TextView view = new TextView(activity);
        view.setText(value); view.setTextSize(size); view.setTextColor(color);
        return view;
    }
    private Button button(String value) {
        Button view = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        view.setText(value); view.setTextColor(0xff98ddc5);
        view.setMinWidth(dp(48)); view.setMinimumWidth(dp(48));
        view.setPadding(dp(6), 0, dp(6), 0);
        return view;
    }
    private void submit() {
        try { sendLine(entry.getText().toString()); entry.setText(""); }
        catch (IllegalArgumentException | IllegalStateException e) { entry.setError(e.getMessage()); }
    }

    /** Queue a UTF-8 line plus LF. Bounded to the canonical tty line limit. */
    public void sendLine(String line) {
        if (line.length() > 4095) throw new IllegalArgumentException("命令超过 4095 字节");
        byte[] data = (line + "\n").getBytes(StandardCharsets.UTF_8);
        if (data.length > 4096) throw new IllegalArgumentException("命令超过 4095 字节");
        enqueue('D', data);
    }
    public void interrupt() { enqueue('D', new byte[]{3}); }
    public void resize(int columns, int rows) {
        if (columns < 1 || columns > 65535 || rows < 1 || rows > 65535)
            throw new IllegalArgumentException("PTY size must be 1..65535");
        enqueue('R', new byte[]{(byte)(columns >> 8), (byte)columns, (byte)(rows >> 8), (byte)rows});
    }
    private synchronized void enqueue(char type, byte[] data) {
        if (closed || ended) throw new IllegalStateException("终端已关闭");
        byte[] frame = new byte[data.length + 3];
        frame[0] = (byte)type; frame[1] = (byte)(data.length >> 8); frame[2] = (byte)data.length;
        System.arraycopy(data, 0, frame, 3, data.length);
        if (!frames.offer(frame)) throw new IllegalStateException("输入队列已满，请重试");
    }
    public String transcript() { synchronized (log) { return log.toString(); } }

    private void refresh() {
        if (pending.compareAndSet(false, true)) main.postDelayed(() -> {
            pending.set(false);
            if (activity.isDestroyed()) return;
            boolean follow = !scroll.canScrollVertically(1);
            output.setText(transcript());
            state.setText(closed ? "已关闭" : label);
            entry.setEnabled(!closed && !ended);
            if (follow) scroll.post(() -> scroll.scrollTo(0, output.getBottom()));
        }, 60);
    }

    // Plain transcript: strip CSI/OSC styling and tty CRs; do not interpret cursor motion.
    private void append(char[] chars, int n) {
        synchronized (log) {
            for (int i = 0; i < n; i++) {
                char c = chars[i];
                if (escape == 1) { escape = c == '[' ? 2 : c == ']' ? 3 : 0; continue; }
                if (escape == 2) { if (c >= '@' && c <= '~') escape = 0; continue; }
                if (escape == 3) { if (c == 7) escape = 0; else if (c == 27) escape = 4; continue; }
                if (escape == 4) { escape = c == '\\' ? 0 : 3; continue; }
                if (c == 27) escape = 1;
                else if (c == '\n' || c == '\t' || !Character.isISOControl(c)) log.append(c);
            }
            if (log.length() > LIMIT) log.delete(0, log.length() - LIMIT + 4096);
        }
        refresh();
    }

    private void run() {
        Process p = null;
        Thread writer = null;
        try {
            if (closed) return;
            if (termux) { runTermux(); return; }
            File libs = new File(activity.getApplicationInfo().nativeLibraryDir);
            File home = new File(activity.getFilesDir(), "home");
            if (!home.isDirectory() && !home.mkdirs() && !home.isDirectory()) throw new IOException("无法创建 HOME");
            File bash = new File(libs, "libdshbash.so");
            ProcessBuilder pb = new ProcessBuilder(new File(libs, "libdshpty.so").getAbsolutePath(), bash.getAbsolutePath());
            pb.directory(project);
            Map<String, String> env = pb.environment();
            env.clear();
            env.put("HOME", home.getAbsolutePath()); env.put("TMPDIR", activity.getCacheDir().getAbsolutePath());
            env.put("PATH", "/system/bin"); env.put("TERM", "dumb"); env.put("LD_LIBRARY_PATH", libs.getAbsolutePath());
            env.put("SHELL", bash.getAbsolutePath()); env.put("HISTFILE", "/dev/null"); env.put("PS1", "\\W $ ");
            p = pb.start();
            helper = p;
            if (closed) { cancel(p); return; }
            final Process child = p;
            writer = new Thread(() -> {
                try (OutputStream in = child.getOutputStream()) {
                    while (!closed) { in.write(frames.take()); in.flush(); }
                } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                catch (IOException ignored) { /* Helper sees EOF and reaps jobs. */ }
            }, "project-pty-input");
            writer.start();
            label = "会话中"; refresh();
            try (InputStreamReader reader = new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8)) {
                char[] buf = new char[4096]; int n;
                while ((n = reader.read(buf)) != -1) append(buf, n);
            }
            label = "已退出 · " + p.waitFor();
            if (!closed) {
                try (InputStreamReader err = new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8)) {
                    char[] buf = new char[512]; int n;
                    while ((n = err.read(buf)) != -1) append(buf, n);
                }
            }
        } catch (IOException | RuntimeException e) {
            label = "连接失败";
            char[] msg = ("\n[终端] " + e + "\n").toCharArray();
            append(msg, msg.length);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            ended = true;
            if (writer != null) writer.interrupt();
            if (p != null) {
                cancel(p);
                try { p.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                try { p.getOutputStream().close(); } catch (IOException ignored) {}
                try { p.getInputStream().close(); } catch (IOException ignored) {}
            }
            helper = null;
            frames.clear();
            refresh();
        }
    }

    private void runTermux() throws IOException, InterruptedException {
        final String peer = UUID.randomUUID().toString(), proof = UUID.randomUUID().toString();
        try { activity.getPackageManager().getApplicationInfo("com.termux", 0); }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { throw new IOException("未安装官方 Termux"); }
        String script;
        try (InputStream in = activity.getAssets().open("termux-pty.js")) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream(); byte[] block = new byte[4096];
            for (int n; (n = in.read(block)) >= 0;) buf.write(block, 0, n);
            script = buf.toString("UTF-8");
        }
        String prefix = "/data/data/com.termux/files/usr";
        Intent launch = new Intent("com.termux.RUN_COMMAND").setComponent(new ComponentName("com.termux", "com.termux.app.RunCommandService"))
            .putExtra("com.termux.RUN_COMMAND_PATH", prefix + "/bin/node")
            .putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            .putExtra("com.termux.RUN_COMMAND_BACKGROUND", true);
        // Both one-time credentials go only to the explicit Termux service. Neither side
        // sends terminal bytes until the other demonstrates possession of its credential.
        try (ServerSocket server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            launch.putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{"-e", script, Integer.toString(server.getLocalPort()), peer, proof});
            if (closed) return;
            if (activity.startForegroundService(launch) == null) throw new IOException("Termux 服务不可用");
            server.setSoTimeout(300);
            long until = android.os.SystemClock.elapsedRealtime()+15000;
            while (!closed && android.os.SystemClock.elapsedRealtime() < until) {
                Socket accepted;
                try { accepted = server.accept(); } catch (SocketTimeoutException retry) { continue; }
                try (Socket socket = accepted) {
                    socket.setSoTimeout(1000);
                    byte[] supplied = new byte[36];
                    try { new DataInputStream(socket.getInputStream()).readFully(supplied); } catch (IOException invalid) { continue; }
                    if (!MessageDigest.isEqual(peer.getBytes(StandardCharsets.US_ASCII), supplied)) continue;
                    server.close();
                    remote = socket;
                    if (closed) return;
                    socket.setSoTimeout(5000);
                    OutputStream out = socket.getOutputStream(); out.write(proof.getBytes(StandardCharsets.US_ASCII));
                    byte[] ready = new byte[4]; new DataInputStream(socket.getInputStream()).readFully(ready);
                    if (!"PTY1".equals(new String(ready,StandardCharsets.US_ASCII))) throw new IOException("Termux PTY 握手失败");
                    socket.setSoTimeout(0);
                    Thread writer = new Thread(() -> {
                        try { while (!closed) out.write(frames.take()); }
                        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                        catch (IOException e) { try { socket.close(); } catch (IOException ignored) {} }
                    }, "termux-pty-input");
                    label = "已连接"; refresh(); writer.start();
                    try (InputStreamReader r = new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)) {
                        char[] buf = new char[4096]; for (int n; (n = r.read(buf)) != -1;) append(buf,n);
                    } finally { writer.interrupt(); }
                    label = "已断开"; return;
                } finally { remote = null; }
            }
            if (!closed) throw new IOException("等待 Termux 超时。请确认 allow-external-apps=true 已生效，且 Termux 已安装 Node 和 dsh-termux 的 node-pty。关闭工作区后可重试。");
        }
    }

    private static void cancel(Process p) {
        try { p.getErrorStream().close(); } catch (IOException ignored) {}
    }

    /** Idempotent, asynchronous shutdown, including when the input pipe is full. */
    public synchronized void close() {
        if (closed) return;
        closed = true;
        Socket socket = remote;
        if (socket != null) try { socket.close(); } catch (IOException ignored) {}
        frames.clear();
        Process p = helper;
        if (p != null) cancel(p);
        main.post(() -> activity.unregisterActivityLifecycleCallbacks(lifecycle));
        refresh();
    }
}
