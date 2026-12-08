package dev.dshgeek.probe;

import android.app.Instrumentation;
import android.os.Bundle;

public final class ProbeRunner extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        String report = ProbeActivity.probe(getTargetContext());
        Bundle result = new Bundle();
        result.putString("stream", report);
        finish(report.startsWith("Native process exit: 0\n") && report.contains("PASS: JSONL write and fresh-process recovery") ? -1 : 0, result);
    }
}
