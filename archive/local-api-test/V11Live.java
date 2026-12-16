package com.dshtermux.apitest;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;

/** No activity, no persistent test home, and no process command line containing credentials. */
public final class V11Live extends Instrumentation {
    private Bundle args;
    public void onCreate(Bundle b) { super.onCreate(b); args=b; start(); }
    public void onStart() {
        Bundle result=new Bundle(); String stage="target"; Path tmp=null; Process driver=null;
        boolean ok=false;
        try {
            Context app=getTargetContext();
            long version=app.getPackageManager().getPackageInfo(app.getPackageName(),0).getLongVersionCode();
            if (!app.getPackageName().equals("com.dshtermux") || (version!=11 && version!=12)) throw new Exception();
            result.putString("version_"+version,"PASS");
            String mode=args.getString("mode", "preflight");
            if(mode.equals("setup")) {
                new V11Setup().run(this, result);
                finish(result.containsKey("existing_key_preserved") || result.containsKey("setup_submit") ? -1 : 0,result); return;
            }
            if (!Arrays.asList("network","preflight","live","tools","allow").contains(mode)) throw new Exception();
            stage="private_home"; tmp=Files.createTempDirectory(app.getCacheDir().toPath(),"v11-probe-").toRealPath();
            Path ws=Files.createDirectory(tmp.resolve("workspace")), lib=Paths.get(app.getApplicationInfo().nativeLibraryDir),
                 engine=app.getFilesDir().toPath().resolve("runtime/bionic").toRealPath();
            for (String name:new String[]{"v11.cjs","v11-guard.cjs","v11.yml"}) try(InputStream in=getContext().getAssets().open(name)) { Files.copy(in,tmp.resolve(name)); }
            stage="engine_driver";
            ProcessBuilder pb=new ProcessBuilder(lib.resolve("libdshnode.so").toString(),tmp.resolve("v11.cjs").toString(),engine.toString(),mode);
            pb.directory(ws.toFile()); pb.redirectError(new File("/dev/null"));
            Map<String,String> env=pb.environment(); env.clear(); env.put("HOME",tmp.toString()); env.put("TMPDIR",Files.createDirectory(tmp.resolve("tmp")).toString());
            env.put("DSH_HOME",tmp.resolve(".dsh").toString()); env.put("DSH_GEEK_RUNTIME_ROOT",engine.toString()); env.put("LD_LIBRARY_PATH",lib.toString()); env.put("PATH",engine.resolve("bin")+":/system/bin");
            env.put("SHELL",lib.resolve("libdshbash.so").toString()); env.put("DSH_TELEMETRY_DISABLED","1");
            driver=pb.start();
            try(OutputStream out=driver.getOutputStream()) {
                if (mode.equals("live") || mode.equals("tools") || mode.equals("allow")) {
                    stage="v10_keystore"; Class<?> store=app.getClassLoader().loadClass("dev.dshgeek.probe.CredentialStore");
                    String key=(String)store.getMethod("load",Context.class).invoke(null,app);
                    if(key==null || !key.matches("[!-~]{1,512}")) throw new Exception();
                    byte[] value=key.getBytes("US-ASCII"); try {out.write(value);} finally {Arrays.fill(value,(byte)0);}
                    result.putString(stage,"PASS");
                }
            }
            stage="driver_timeout"; if(!driver.waitFor(150,TimeUnit.SECONDS)) throw new Exception();
            stage="driver_report";
            try(BufferedReader in=new BufferedReader(new InputStreamReader(driver.getInputStream()))) {
                for(String line;(line=in.readLine())!=null;) if(line.matches("(PASS|FAIL|NOTE) [a-z0-9_]{2,40}")) {
                    if(line.startsWith("PASS")) result.putString(line.substring(5),"PASS"); else if(line.startsWith("NOTE")) result.putString(line.substring(5),"OBSERVED"); else stage=line.substring(5);
                }
            }
            ok=driver.exitValue()==0;
        } catch(Throwable ignored) {} finally {
            if(!ok) result.putString("failure",stage);
            try { if(driver!=null && driver.isAlive()) driver.destroyForcibly().waitFor(4,TimeUnit.SECONDS);
                if(tmp!=null) try(Stream<Path> paths=Files.walk(tmp)) { for(Path p:(Iterable<Path>)paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(p); }
                result.putString("fixture_cleanup","PASS");
            } catch(Throwable ignored) { ok=false; result.putString("failure","fixture_cleanup"); }
        }
        finish(ok?-1:0,result);
    }
}
