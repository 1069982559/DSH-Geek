package com.termux.app;

import android.content.Context;
import android.system.Os;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.zip.*;

/** Private first-run installer for the pinned v0.118.0 bootstrap JNI payload. */
public final class TermuxInstaller {
    private static native byte[] getZip();
    static final File FILES = new File("/data/data/com.termux/files");

    public static synchronized void install(Context app) throws Exception {
        if (!Files.isSameFile(FILES.toPath(), app.getFilesDir().toPath()))
            throw new IOException("The bootstrap requires primary-user com.termux storage");
        File home = new File(FILES, "home"), prefix = new File(FILES, "usr");
        Files.createDirectories(home.toPath());
        if (new File(prefix, "bin/bash").canExecute()) return;
        if (prefix.exists()) throw new IOException("Incomplete existing prefix; refusing to replace it");
        System.loadLibrary("termux-bootstrap");
        Path stage = Files.createTempDirectory(FILES.toPath(), ".bootstrap-");
        try {
            ArrayList<String[]> links = new ArrayList<>();
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(getZip()))) {
                ZipEntry item;
                while ((item = zip.getNextEntry()) != null) {
                    String name = item.getName();
                    if (name.equals("SYMLINKS.txt")) {
                        BufferedReader reader = new BufferedReader(new InputStreamReader(zip, StandardCharsets.UTF_8));
                        for (String line; (line = reader.readLine()) != null;) {
                            String[] pair = line.split("\u2190", -1);
                            if (pair.length != 2) throw new IOException("Invalid bootstrap link");
                            links.add(pair);
                        }
                        continue;
                    }
                    Path target = child(stage, name);
                    Files.createDirectories(item.isDirectory() ? target : target.getParent());
                    if (item.isDirectory()) continue;
                    Files.copy(zip, target);
                    if (name.startsWith("bin/") || name.startsWith("libexec/") ||
                        name.startsWith("lib/apt/apt-helper") || name.startsWith("lib/apt/methods/"))
                        Os.chmod(target.toString(), 0700);
                }
            }
            if (links.isEmpty() || !Files.isExecutable(stage.resolve("bin/bash")))
                throw new IOException("Incomplete packaged bootstrap");
            for (String[] pair : links) {
                Path link = child(stage, pair[1]);
                Files.createDirectories(link.getParent());
                Files.createSymbolicLink(link, Paths.get(pair[0]));
            }
            Files.move(stage, prefix.toPath(), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            if (Files.exists(stage)) Files.walkFileTree(stage, new SimpleFileVisitor<Path>() {
                public FileVisitResult visitFile(Path p, java.nio.file.attribute.BasicFileAttributes a) throws IOException {
                    Files.delete(p); return FileVisitResult.CONTINUE;
                }
                public FileVisitResult postVisitDirectory(Path p, IOException e) throws IOException {
                    if (e != null) throw e;
                    Files.delete(p); return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    private static Path child(Path root, String name) throws IOException {
        Path p = root.resolve(name).normalize();
        if (!p.startsWith(root) || p.equals(root)) throw new IOException("Invalid bootstrap path");
        return p;
    }
}
