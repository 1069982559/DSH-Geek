package dev.dshgeek.probe;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipEntry;

public final class ProbeActivity extends Activity {
    private static final int MAX_OUTPUT = 32768;
    private static final int TIMEOUT_MS = 30000;
    private Thread worker;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        TextView text = new TextView(this);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(16);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        text.setPadding(pad, pad, pad, pad);
        text.setTextIsSelectable(true);
        text.setText("Preparing offline DSH plugin test...");
        ScrollView scroll = new ScrollView(this);
        scroll.addView(text);
        setContentView(scroll);
        worker = new Thread(() -> {
            String report = probe(this);
            runOnUiThread(() -> {
                if (!isDestroyed() && !isFinishing()) text.setText(report);
            });
        }, "native-probe");
        worker.start();
    }

    @Override protected void onDestroy() {
        worker.interrupt();
        super.onDestroy();
    }

    private static void remove(File file) throws IOException {
        if (file.isDirectory() && !java.nio.file.Files.isSymbolicLink(file.toPath())) {
            File[] entries = file.listFiles();
            if (entries == null) throw new IOException("Cannot list test directory");
            for (File entry : entries) remove(entry);
        }
        java.nio.file.Files.deleteIfExists(file.toPath());
    }

    static String probe(Context context) {
        File dir = new File(context.getCacheDir(), "probe-" + UUID.randomUUID());
        if (!dir.mkdir()) return "FAIL: could not create private probe directory";
        File script = new File(dir, "probe.js");
        Process child = null;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        boolean truncated = false;
        String status;
        try {
            byte[] buf = new byte[4096];
            File engine = new File(dir, "engine");
            if (!engine.mkdir()) throw new IOException("Cannot stage engine");
            String prefix = engine.getCanonicalPath() + File.separator;
            long bytes = 0;
            try (ZipInputStream zip = new ZipInputStream(context.getAssets().open("engine.zip"))) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    File file = new File(engine, entry.getName());
                    if (!file.getCanonicalPath().startsWith(prefix)) throw new IOException("Invalid engine path");
                    if (entry.isDirectory()) continue;
                    java.nio.file.Files.createDirectories(file.getParentFile().toPath());
                    try (FileOutputStream copy = new FileOutputStream(file)) {
                        int n;
                        while ((n = zip.read(buf)) != -1) {
                            if ((bytes += n) > 134217728) throw new IOException("Engine exceeds test budget");
                            copy.write(buf, 0, n);
                        }
                    }
                }
            }
            for (File file : new File[]{script, new File(engine, "engine-smoke.mjs"), new File(engine, "session-restart.mjs")}) {
                try (InputStream asset = context.getAssets().open(file.getName())) {
                    java.nio.file.Files.copy(asset, file.toPath());
                }
            }
            String libs = context.getApplicationInfo().nativeLibraryDir;
            ProcessBuilder pb = new ProcessBuilder(new File(libs, "libdshnode.so").getPath(),
                    "--max-old-space-size=96", script.getPath(), libs).directory(dir).redirectErrorStream(true);
            Map<String, String> env = pb.environment();
            env.clear();
            env.put("HOME", dir.getPath());
            env.put("TMPDIR", dir.getPath());
            env.put("PROBE_FILES_DIR", context.getFilesDir().getPath());
            env.put("PATH", "/system/bin");
            env.put("LD_LIBRARY_PATH", libs);
            if (Thread.interrupted()) throw new InterruptedException();
            long deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS;
            child = pb.start();
            child.getOutputStream().close();
            try (InputStream stream = child.getInputStream()) {
                boolean exited = false;
                while (true) {
                    if (Thread.interrupted()) throw new InterruptedException();
                    if (SystemClock.elapsedRealtime() >= deadline) {
                        status = "FAIL: native process timed out";
                        break;
                    }
                    int ready = stream.available();
                    if (ready > 0) {
                        int n = stream.read(buf, 0, Math.min(ready, buf.length));
                        if (n > 0) {
                            int keep = Math.min(n, MAX_OUTPUT - output.size());
                            output.write(buf, 0, keep);
                            truncated |= keep != n;
                            continue;
                        }
                    }
                    if (exited) {
                        status = "Native process exit: " + child.exitValue();
                        break;
                    }
                    try {
                        child.exitValue();
                        exited = true; // Check the pipe again for final diagnostics.
                    } catch (IllegalThreadStateException running) {
                        Thread.sleep(20);
                    }
                }
            }
        } catch (InterruptedException e) {
            status = "Probe cancelled";
        } catch (Exception e) {
            status = "FAIL: " + e;
        } finally {
            if (child != null) {
                if (Build.VERSION.SDK_INT >= 26) child.destroyForcibly();
                else child.destroy();
            }
        }
        try { remove(dir); } catch (IOException e) { status += "\nCleanup failed: " + e; }
        return status + "\n\n" + new String(output.toByteArray(), java.nio.charset.StandardCharsets.UTF_8)
                + (truncated ? "\n[output truncated]" : "");
    }
}
