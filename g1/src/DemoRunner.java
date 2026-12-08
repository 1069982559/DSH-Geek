package dev.dshgeek.probe;

import android.app.Instrumentation;
import android.app.Activity;
import android.app.UiAutomation;
import android.os.ParcelFileDescriptor;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

public final class DemoRunner extends Instrumentation {
    private volatile DemoActivity demo;
    private View root;
    private TerminalPane terminal;

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void callActivityOnCreate(Activity activity, Bundle state) {
        super.callActivityOnCreate(activity, state);
        if (activity instanceof DemoActivity) demo = (DemoActivity)activity;
    }

    private <T> T ui(Callable<T> op) throws Exception {
        FutureTask<T> task = new FutureTask<>(op);
        runOnMainSync(task);
        return task.get();
    }

    private void await(String what, Callable<Boolean> condition) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 8000;
        do {
            if (condition.call()) return;
            SystemClock.sleep(50);
        } while (SystemClock.elapsedRealtime() < deadline);
        throw new AssertionError("Timed out: " + what);
    }

    private static View lookup(View v, String value, boolean byText) {
        if (byText ? v instanceof TextView && value.contentEquals(((TextView)v).getText())
                   : value.equals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup)v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = lookup(g.getChildAt(i), value, byText);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void tab(int n) throws Exception { ui(() -> root.findViewWithTag("tab." + n).performClick()); }
    private void click(String id) throws Exception {
        await(id, () -> ui(() -> {
            View v = lookup(root, id, false);
            return v != null && v.isShown() && v.isEnabled() && v.performClick();
        }));
    }

    private void dialogButton(int id) throws Exception {
        ui(() -> {
            for (View window : WindowInspector.getGlobalWindowViews()) {
                View b = window.findViewById(id);
                if (b != null && b.isShown()) return b.performClick();
            }
            throw new AssertionError("No close confirmation");
        });
    }

    @Override public void onStart() {
        StringBuilder log = new StringBuilder("\n");
        boolean ok = false;
        String name = "pty-" + UUID.randomUUID() + ".txt";
        File dir = new File(getTargetContext().getFilesDir(), "home/projects/demo");
        File file = new File(dir, name);
        try {
            // Launch as shell so OEM background-start policy doesn't hang startActivitySync at keyguard.
            try (ParcelFileDescriptor launch = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
                    .executeShellCommand("am start -n com.dshtermux/dev.dshgeek.probe.DemoActivity")) {
                await("demo activity creation", () -> demo != null);
            }
            root = ui(() -> demo.getWindow().getDecorView());
            if (!ui(() -> root.findViewWithTag("pane.0") != null && root.findViewWithTag("pane.1") == null
                    && root.findViewWithTag("pane.2") == null)) throw new AssertionError("Not lazy");
            tab(1);
            terminal = ui(() -> (TerminalPane)root.findViewWithTag("pane.1"));
            terminal.sendLine("if [[ ! -t 0 || ! -t 1 || ! -t 2 ]]; then echo 'missing TTY'; "
                    + "elif [[ ! . -ef $HOME/projects/demo ]]; then echo \"unexpected cwd: $PWD HOME=$HOME\"; "
                    + "else printf 'tty:%s\\n' OK > " + name + "; fi");
            await("TTY file", () -> file.isFile() && new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).equals("tty:OK\n"));
            log.append("PASS: lazy launch; packaged Bash with three TTY streams wrote a project file\n");

            terminal.sendLine("/system/bin/sh -c 'echo $$ >> " + name + "; exec /system/bin/sleep 120'");
            await("foreground job", () -> Files.readAllLines(file.toPath()).size() == 2);
            String pid = Files.readAllLines(file.toPath()).get(1);
            if (!pid.matches("[0-9]+")) throw new AssertionError("Invalid job PID");
            click("中断前台命令");
            await("interrupted child reaped", () -> !new File("/proc/" + pid).exists());
            terminal.sendLine("printf 'signal:%d\\n' \"$?\" >> " + name);
            await("SIGINT status 130", () -> Files.readAllLines(file.toPath()).contains("signal:130"));
            log.append("PASS: Ctrl+C interrupted the foreground job (130); same shell accepted another command\n");

            tab(2);
            click("files.file:" + name);
            String disk = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            await("shared file contents", () -> ui(() -> lookup(root.findViewWithTag("pane.2"), disk, true) instanceof EditText));
            ui(() -> { ((EditText)lookup(root,"files.editor",false)).append("draft"); return null; });
            tab(0);
            click("chat.offline.list");
            await("offline list includes terminal file", () -> ui(() -> {
                java.util.ArrayList<View> matches = new java.util.ArrayList<>();
                root.findViewWithTag("pane.0").findViewsWithText(matches, name, View.FIND_VIEWS_WITH_TEXT);
                return !matches.isEmpty();
            }));
            click("chat.offline.readme");
            String readme = ChatPane.Local.read(dir, false);
            if (!readme.startsWith("README.md\n")) throw new AssertionError("Expected seeded README");
            await("offline README preview", () -> ui(() -> lookup(root.findViewWithTag("pane.0"), readme, true) != null));
            tab(2);
            if (!ui(() -> lookup(root.findViewWithTag("pane.2"), disk + "draft", true) != null)) throw new AssertionError("Lost draft");
            tab(1);
            if (!ui(() -> root.findViewWithTag("pane.1") == terminal)) throw new AssertionError("Lost terminal");
            log.append("PASS: files opened PTY output; offline chat listed it and previewed README; draft and terminal retained\n");

            terminal.sendLine("/system/bin/sh -c 'echo $$ >> " + name + "; exec /system/bin/sleep 120'");
            await("job before close", () -> Files.readAllLines(file.toPath()).size() == 4);
            String closingPid = Files.readAllLines(file.toPath()).get(3);
            ui(() -> { demo.onBackPressed(); return null; });
            dialogButton(android.R.id.button2);
            if (!new File("/proc/" + closingPid).exists()) throw new AssertionError("Cancel closed job");
            ui(() -> { demo.onBackPressed(); return null; });
            dialogButton(android.R.id.button1);
            await("confirmed close reaped job", () -> ui(demo::isDestroyed) && !new File("/proc/" + closingPid).exists());
            log.append("PASS: cancel kept job alive; confirmed close destroyed activity and reaped foreground job\n");
            ok = true;
        } catch (Throwable e) {
            log.append("FAIL: ").append(e).append('\n');
            if (terminal != null) log.append(terminal.transcript());
        } finally {
            if (demo != null) runOnMainSync(() -> { if (!demo.isFinishing()) demo.finish(); });
            if (file.exists() && !file.delete()) { ok = false; log.append("FAIL: fixture cleanup\n"); }
        }
        Bundle result = new Bundle();
        result.putString("stream", log.toString());
        finish(ok ? -1 : 0, result);
    }
}
