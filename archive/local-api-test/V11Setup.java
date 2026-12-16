package com.dshtermux.apitest;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** Match known settings controls only. No hierarchy dump, key overwrite, IME typing, or clipboard. */
final class V11Setup {
    private UiAutomation ui;
    private AccessibilityNodeInfo exact(String... labels) {
        ui.clearCache(); AccessibilityNodeInfo root=ui.getRootInActiveWindow();
        if(root==null || !"com.dshtermux".contentEquals(String.valueOf(root.getPackageName()))) return null;
        for(String label:labels) for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(label)) {
            if(n.isPassword() || !n.isVisibleToUser()) continue;
            if(label.contentEquals(String.valueOf(n.getContentDescription())) || label.contentEquals(String.valueOf(n.getText()))) return n;
        }
        return null;
    }
    boolean tap(AccessibilityNodeInfo n) {
        for(;n!=null;n=n.getParent()) if(n.isClickable() && n.isEnabled()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }
    void run(Instrumentation runner,Bundle out) throws Exception {
        Context ctx=runner.getTargetContext(); KeyguardManager km=ctx.getSystemService(KeyguardManager.class);
        PowerManager power=ctx.getSystemService(PowerManager.class);
        if(km.isKeyguardLocked() || !power.isInteractive()){out.putString("setup_screen","LOCKED");return;}
        ui=runner.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        try(ParcelFileDescriptor launch=ui.executeShellCommand("am start -n com.dshtermux/io.github.ccch1mneyyy.dsh_app.LauncherMist")) {
            // Drain the launch result without relaying activity/intent state.
            try(java.io.InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(launch)){while(in.read()!=-1) {}}
        }
        Set<String> visited=new HashSet<>();
        for(int i=0;i<28;i++) {
            SystemClock.sleep(450); if(km.isKeyguardLocked()) {out.putString("setup_screen","LOCKED");return;}
            if(exact("Replace API key","\u66f4\u6362 API Key")!=null || exact("Replace key","\u66f4\u6362 Key")!=null) {out.putString("existing_key_preserved","PASS");return;}
            if(exact("Enter API key","\u8f93\u5165 API Key")!=null && exact("platform.deepseek.com","Get API key","\u83b7\u53d6 API Key")!=null) {
                // Only a settings form reached from an absent-key tile is eligible for provisioning.
                if(!visited.contains("tile")) {out.putString("setup_screen","FORM_ONLY");return;}
                AccessibilityNodeInfo field=findPassword(ui.getRootInActiveWindow());
                if(field==null) throw new Exception();
                String key=(String)ctx.getClassLoader().loadClass("dev.dshgeek.probe.CredentialStore").getMethod("load",Context.class).invoke(null,ctx);
                if(key==null) throw new Exception(); Bundle b=new Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,key);
                if(!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b)) throw new Exception();
                SystemClock.sleep(350); if(!tap(exact("Save","\u4fdd\u5b58"))) throw new Exception();
                SystemClock.sleep(1200); if(exact("Enter API key","\u8f93\u5165 API Key")!=null) throw new Exception(); out.putString("setup_submit","PASS");return;
            }
            AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root!=null && "com.dshtermux".contentEquals(String.valueOf(root.getPackageName())))out.putString("app_foreground","PASS");
            String[][] steps={{"tile","DeepSeek API Key","DeepSeek API Key\n\u672a\u8bbe\u7f6e","DeepSeek API Key\nNot set"},{"account","Account","\u8d26\u53f7","\u767b\u5f55 DeepSeek \u8d26\u53f7"},{"settings","Settings","\u8bbe\u7f6e"}};
            for(String[] s:steps) if(!visited.contains(s[0]) && tap(exact(Arrays.copyOfRange(s,1,s.length)))) {visited.add(s[0]);out.putString("ui_"+s[0],"PASS");break;}
            if (!visited.contains("account") && visited.contains("settings") && root!=null && "com.dshtermux".contentEquals(String.valueOf(root.getPackageName()))) {
                for(String p:new String[]{"\u8d26\u53f7\uff1a","Account:"}) for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(p)) {
                    if(n.isVisibleToUser() && String.valueOf(n.getContentDescription()).startsWith(p) && tap(n)){visited.add("account");out.putString("ui_account","PASS");break;}
                }
            }
        }
        out.putString("setup_screen","NO_MATCH");
    }
    private AccessibilityNodeInfo findPassword(AccessibilityNodeInfo n) {
        if(n==null || !"com.dshtermux".contentEquals(String.valueOf(n.getPackageName())))return null;
        if(n.isPassword() && n.isEditable() && n.isVisibleToUser()) return n;
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo match=findPassword(n.getChild(i));if(match!=null)return match;}return null;
    }
}
