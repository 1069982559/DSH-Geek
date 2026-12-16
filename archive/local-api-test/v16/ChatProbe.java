package com.dshtermux.v16test;

import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ChatProbe extends Instrumentation {
    static final String ROOT = "/data/data/com.termux/files/home/.local/share/dsh-geek/root/workspace";
    final Bundle out = new Bundle();
    String stage = "target", leaf, cookie;
    int port;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        leaf = args.getString("fixture");
        start();
    }

    static void check(boolean condition) {
        if (!condition) throw new IllegalStateException();
    }

    void pass(String key) { out.putString(key, "PASS"); }

    @Override public void onStart() {
        Object engine = null;
        Method close = null;
        try {
            Context app = getTargetContext();
            check("com.dshtermux".equals(app.getPackageName()) && app.getPackageManager()
                .getPackageInfo("com.dshtermux", 0).getLongVersionCode() == 16);
            check("com.dshtermux:input_probe".equals(Application.getProcessName()));
            check(leaf != null && leaf.matches("v16-chat-[0-9a-f]{32}"));
            pass(stage);
            stage = "engine";
            ClassLoader loader = app.getClassLoader();
            Class<?> type = loader.loadClass("io.github.ccch1mneyyy.dsh_app.runtime.TermuxEngine");
            Class<?> function = loader.loadClass("kotlin.jvm.functions.Function2");
            Object unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
            Object owned = engine = type.getConstructor().newInstance();
            Method stop = close = type.getMethod("close");
            Object callback = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{function}, (p, m, a) -> {
                check("invoke".equals(m.getName()) && port == 0);
                port = (Integer)a[0];
                try {
                    check(port > 0 && port <= 65535);
                    pass("engine"); // run only calls ready after its own negative and authenticated probes.
                    exercise((String)a[1]);
                } finally {
                    cookie = null;
                    stop.invoke(owned); // run joins its control monitor after the callback.
                }
                return unit;
            });
            type.getMethod("run", Context.class, function).invoke(owned, app, callback);
            check(out.containsKey("archive"));
        } catch (Throwable ignored) {
            out.putString("failure", stage);
        } finally {
            try {
                if (engine != null && close != null) {
                    close.invoke(engine);
                    if (port != 0) {
                        long until = SystemClock.elapsedRealtime() + 10000;
                        while (true) {
                            try (Socket s = new Socket(Proxy.NO_PROXY)) { s.connect(address(), 500); }
                            catch (ConnectException refused) { break; }
                            check(SystemClock.elapsedRealtime() < until);
                            SystemClock.sleep(100);
                        }
                        pass("endpoint_closed");
                    }
                }
            } catch (Throwable ignored) { out.putString("cleanup_failure", "stop"); }
        }
        finish(out.containsKey("failure") || out.containsKey("cleanup_failure") ? 0 : -1, out);
    }

    InetSocketAddress address() { return new InetSocketAddress("127.0.0.1", port); }

    // Direct close-delimited HTTP: no shared cookie jar, URL handler, redirects or proxy.
    String request(String target, String body) throws Exception {
        String wire = (body == null ? "GET " : "POST ") + target + " HTTP/1.0\r\nHost: 127.0.0.1:" + port
            + "\r\nConnection: close\r\nAccept-Encoding: identity\r\n" + (cookie == null ? "" : "Cookie: " + cookie + "\r\n")
            + (body == null ? "" : "Content-Type: application/json\r\nContent-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n")
            + "\r\n" + (body == null ? "" : body);
        try (Socket s = new Socket(Proxy.NO_PROXY)) {
            long until = SystemClock.elapsedRealtime() + 10000;
            s.connect(address(), 2000);
            s.getOutputStream().write(wire.getBytes(StandardCharsets.UTF_8));
            InputStream in = s.getInputStream();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] block = new byte[8192];
            while (true) {
                int left = (int)(until - SystemClock.elapsedRealtime());
                check(left > 0);
                s.setSoTimeout(left);
                int n = in.read(block);
                if (n < 0) break;
                check(bytes.size() + n <= (body == null ? 16384 : 1048576));
                bytes.write(block, 0, n);
            }
            String text = bytes.toString("UTF-8");
            int split = text.indexOf("\r\n\r\n");
            check(split > 0 && split <= 16384);
            String[] headers = text.substring(0, split).split("\r\n");
            check(headers[0].split(" ")[1].equals(body == null ? "303" : "200"));
            if (body == null) {
                String candidate = null;
                boolean local = false;
                for (String h : headers) {
                    if (h.equalsIgnoreCase("Location: ./")) local = true;
                    if (h.regionMatches(true, 0, "Set-Cookie: ", 0, 12)) {
                        check(candidate == null);
                        candidate = h.substring(12).split(";", 2)[0];
                    }
                }
                String hash = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(
                    ("127.0.0.1:" + port).getBytes(StandardCharsets.US_ASCII)), 11);
                check(local && candidate != null && candidate.matches("dsh-auth-" + hash + "=v1\\.[\\w-]+\\.[\\w-]+"));
                cookie = candidate;
            }
            return text.substring(split + 4);
        }
    }

    Object rpc(String method, JSONObject args) throws Exception {
        String id = UUID.randomUUID().toString();
        JSONObject message = new JSONObject().put("type", "client-request").put("rpcId", id).put("method", method)
            .put("payload", new JSONObject().put("args", args));
        JSONObject reply = new JSONObject(request("/api/" + method, message.toString()));
        check("server-response".equals(reply.getString("type")) && id.equals(reply.getString("rpcId")));
        JSONObject result = reply.getJSONObject("result");
        check(Boolean.TRUE.equals(result.get("ok")));
        return result.get("value");
    }

    void exercise(String token) throws Exception {
        stage = "login";
        check(token.matches("[A-Za-z0-9_-]{43}"));
        request("/?token=" + token, null);
        pass(stage);
        stage = "workspace";
        String cwd = ROOT + "/" + leaf;
        check(cwd.equals(rpc("directoryPicker/createDirectory", new JSONObject().put("path", ROOT).put("name", leaf))));
        pass(stage);
        stage = "create";
        out.putString("session_residue", "POSSIBLE");
        JSONObject created = (JSONObject)rpc("session/create", new JSONObject().put("request",
            new JSONObject().put("cwd", cwd).put("agentPreset", "standard")));
        String session = created.getString("sessionId");
        check(session.matches("session-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"));
        try {
            check("standard".equals(created.getString("agentPreset")));
            pass(stage);
            stage = "read_only";
            JSONObject args = new JSONObject().put("agentId", session).put("submittedAttachments", new JSONArray());
            JSONObject set = ((JSONObject)rpc("commands/execute", args.put("line", "/permission read-only"))).getJSONObject("result");
            check("success".equals(set.getString("kind")) && "preset read-only".equals(set.getString("text")));
            JSONObject get = ((JSONObject)rpc("commands/execute", args.put("line", "/permission"))).getJSONObject("result");
            check("success".equals(get.getString("kind")) && get.getString("text").startsWith("current preset read-only ("));
            pass(stage);
            stage = "list";
            JSONArray items = ((JSONObject)rpc("session/list", new JSONObject().put("_request", new JSONObject()))).getJSONArray("items");
            int matches = 0;
            for (int i = 0; i < items.length(); i++) {
                JSONObject row = items.getJSONObject(i);
                if (session.equals(row.optString("sessionId"))) {
                    check(cwd.equals(row.getString("cwd")) && row.getBoolean("blank") && !row.getBoolean("running"));
                    matches++;
                }
            }
            check(matches == 1);
            pass(stage);
        } finally {
            try {
                JSONArray ids = ((JSONObject)rpc("workspace/archiveSession", new JSONObject().put("request",
                    new JSONObject().put("sessionId", session)))).getJSONArray("archivedSessionIds");
                boolean archived = false;
                for (int i = 0; i < ids.length(); i++) archived |= session.equals(ids.getString(i));
                check(archived);
                pass("archive");
                out.putString("session_residue", "ARCHIVED");
            } catch (Throwable ignored) { out.putString("cleanup_failure", "archive"); }
        }
    }
}
