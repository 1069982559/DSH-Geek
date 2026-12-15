import java.util.*;
import java.io.File;
import org.jf.dexlib2.*;
import org.jf.dexlib2.builder.MutableMethodImplementation;
import org.jf.dexlib2.builder.instruction.BuilderInstruction10t;
import org.jf.dexlib2.builder.instruction.BuilderInstruction10x;
import org.jf.dexlib2.builder.instruction.BuilderInstruction11x;
import org.jf.dexlib2.builder.instruction.BuilderInstruction21c;
import org.jf.dexlib2.builder.instruction.BuilderInstruction21t;
import org.jf.dexlib2.builder.instruction.BuilderInstruction22c;
import org.jf.dexlib2.builder.instruction.BuilderInstruction22x;
import org.jf.dexlib2.builder.instruction.BuilderInstruction35c;
import org.jf.dexlib2.iface.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.instruction.*;
import org.jf.dexlib2.immutable.reference.ImmutableFieldReference;
import org.jf.dexlib2.immutable.reference.ImmutableMethodReference;
import org.jf.dexlib2.immutable.reference.ImmutableStringReference;
import org.jf.dexlib2.writer.pool.DexPool;
import org.jf.dexlib2.writer.io.FileDataStore;

/** Build-time only. Do not leave shadowed class definitions in an earlier dex. */
class ReplaceEngine {
    public static void main(String[] args) throws Exception {
        var ops = Opcodes.forApi(29);
        var src = DexFileFactory.loadDexFile(args[0], ops);
        var dst = new DexPool(ops);
        String ns = "Lio/github/ccch1mneyyy/dsh_app/runtime/";
        var expected = new HashSet<>(List.of(";", "$Companion;", "$Failure;", "$Response;", "$$ExternalSyntheticLambda0;"));
        int gates = 0, messages = 0, storageController = 0, storagePlugin = 0, storageBridge = 0;
        for (ClassDef c : src.getClasses()) {
            if (c.getType().startsWith(ns + "TermuxEngine")) {
                if (!expected.remove(c.getType().substring((ns + "TermuxEngine").length()))) throw new IllegalStateException(c.getType());
                continue;
            }
            if (c.getType().equals(ns + "RuntimeController;")) {
                List<Method> methods = new ArrayList<>();
                for (Method m : c.getMethods()) {
                    MethodImplementation body = null;
                    if (m.getName().equals("canRunTermux") && m.getParameterTypes().isEmpty() && m.getReturnType().equals("Z")) {
                        // This private V17 gate tests an inter-app permission. The only
                        // remaining launcher is internal; DirectHost checks UID and prefix.
                        gates++;
                        body = new ImmutableMethodImplementation(1, List.of(new ImmutableInstruction11n(Opcode.CONST_4, 0, 1),
                            new ImmutableInstruction11x(Opcode.RETURN, 0)), List.of(), List.of());
                    } else if (m.getName().equals("onReady")) {
                        var impl = new MutableMethodImplementation(m.getImplementation());
                        for (int i = 0; i < impl.getInstructions().size(); i++) {
                            if (impl.getInstructions().get(i) instanceof BuilderInstruction21c ins && ins.getOpcode() == Opcode.CONST_STRING &&
                                ins.getReference().toString().equals("[dsh-app] authenticated bionic bridge ready")) {
                                impl.replaceInstruction(i, new BuilderInstruction21c(Opcode.CONST_STRING, ins.getRegisterA(),
                                    new ImmutableStringReference("[dsh-app] authenticated direct Termux ready")));
                                messages++;
                            }
                        }
                        body = impl;
                    } else if (m.getName().equals("start") && m.getParameterTypes().size() == 4) {
                        var impl = new MutableMethodImplementation(m.getImplementation());
                        var insns = impl.getInstructions();
                        int phoneReg = -1;
                        for (var ins : insns) {
                            if (ins instanceof BuilderInstruction22c put && put.getOpcode() == Opcode.IPUT_BOOLEAN &&
                                put.getReference().toString().equals(ns + "RuntimeController;->pendingPhoneStorage:Z")) {
                                phoneReg = put.getRegisterA();
                            }
                        }
                        if (phoneReg >= 0) for (int i = 0; i < insns.size(); i++) {
                            if (insns.get(i) instanceof BuilderInstruction21t branch && branch.getOpcode() == Opcode.IF_NEZ &&
                                branch.getRegisterA() == phoneReg) {
                                var target = impl.newLabelForIndex(i + 1);
                                impl.replaceInstruction(i, new BuilderInstruction10t(Opcode.GOTO, target));
                                storageController++;
                                break;
                            }
                        }
                        body = impl;
                    }
                    if (body != null) {
                        m = new ImmutableMethod(c.getType(), m.getName(), m.getParameters(), m.getReturnType(), m.getAccessFlags(),
                            m.getAnnotations(), m.getHiddenApiRestrictions(), body);
                    }
                    methods.add(m);
                }
                c = new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(), c.getInterfaces(),
                    c.getSourceFile(), c.getAnnotations(), c.getFields(), methods);
            } else if (c.getType().equals(ns + "RuntimePlugin;")) {
                List<Method> methods = new ArrayList<>();
                for (Method m : c.getMethods()) {
                    if (m.getName().equals("onMethodCall")) {
                        var impl = new MutableMethodImplementation(m.getImplementation());
                        var insns = impl.getInstructions();
                        int phone = -1;
                        for (int i = 0; i < insns.size(); i++) {
                            if (insns.get(i) instanceof BuilderInstruction21c ins && ins.getOpcode() == Opcode.CONST_STRING &&
                                ins.getReference().toString().equals("phoneStorage")) { phone = i; break; }
                        }
                        if (phone >= 0) for (int i = phone + 1; i < insns.size(); i++) {
                            if (insns.get(i) instanceof BuilderInstruction21t branch && branch.getOpcode() == Opcode.IF_NEZ) {
                                var target = impl.newLabelForIndex(i + 1);
                                impl.replaceInstruction(i, new BuilderInstruction10t(Opcode.GOTO, target));
                                storagePlugin++;
                                break;
                            }
                        }
                        // The GEEK dispatch above owns the method names it knows and rejects every
                        // other name. Route the three storage calls past that dispatch into the
                        // normal RuntimePlugin branch, which already implements them with the
                        // attached Activity and the app context.
                        var calls = impl.getInstructions();
                        int firstSwitch = -1, normalMethod = -1, methodReads = 0;
                        for (int i = 0; i < calls.size(); i++) {
                            var op = calls.get(i).getOpcode();
                            if (firstSwitch < 0 && (op == Opcode.SPARSE_SWITCH || op == Opcode.PACKED_SWITCH)) {
                                firstSwitch = i;
                            }
                            if (calls.get(i) instanceof BuilderInstruction22c ins && ins.getOpcode() == Opcode.IGET_OBJECT &&
                                ins.getReference().toString().equals("Lio/flutter/plugin/common/MethodCall;->method:Ljava/lang/String;")) {
                                methodReads++;
                                if (methodReads == 2) normalMethod = i;
                            }
                        }
                        if (firstSwitch >= 0 && normalMethod >= 0) {
                            var normal = impl.newLabelForIndex(normalMethod);
                            var field = new ImmutableFieldReference("Lio/flutter/plugin/common/MethodCall;", "method", "Ljava/lang/String;");
                            var equals = new ImmutableMethodReference("Ljava/lang/String;", "equals",
                                List.of("Ljava/lang/Object;"), "Z");
                            int at = firstSwitch;
                            for (String name : List.of("storageStatus", "requestStorage", "openAllFilesAccess")) {
                                impl.addInstruction(at++, new BuilderInstruction22c(Opcode.IGET_OBJECT, 3, 1, field));
                                impl.addInstruction(at++, new BuilderInstruction21c(Opcode.CONST_STRING, 4,
                                    new ImmutableStringReference(name)));
                                impl.addInstruction(at++, new BuilderInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 3, 4, 0, 0, 0, equals));
                                impl.addInstruction(at++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 20));
                                impl.addInstruction(at++, new BuilderInstruction21t(Opcode.IF_NEZ, 20, normal));
                                storageBridge++;
                            }
                            // The GEEK switch cases compare against the method string in v4.
                            impl.addInstruction(at++, new BuilderInstruction22c(Opcode.IGET_OBJECT, 4, 1, field));
                        }
                        // Prepend the native stdio JSON-RPC channel. The donor keeps all
                        // existing runtime and storage methods; only native* requests
                        // are consumed by NativeBridge before the original dispatch.
                        var methodsField = new ImmutableFieldReference(ns + "RuntimePlugin;", "methods", "Lio/flutter/plugin/common/MethodChannel;");
                        var dispatch = new ImmutableMethodReference(ns + "NativeBridge;", "dispatch",
                            List.of("Lio/flutter/plugin/common/MethodChannel;", "Lio/flutter/plugin/common/MethodCall;",
                                    "Lio/flutter/plugin/common/MethodChannel$Result;"), "Z");
                        var original = impl.newLabelForIndex(0);
                        int at0 = 0;
                        impl.addInstruction(at0++, new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16, 1, 27));
                        impl.addInstruction(at0++, new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16, 2, 28));
                        impl.addInstruction(at0++, new BuilderInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, 29));
                        impl.addInstruction(at0++, new BuilderInstruction22c(Opcode.IGET_OBJECT, 0, 1, methodsField));
                        impl.addInstruction(at0++, new BuilderInstruction35c(Opcode.INVOKE_STATIC, 3, 0, 2, 3, 0, 0, dispatch));
                        impl.addInstruction(at0++, new BuilderInstruction11x(Opcode.MOVE_RESULT, 0));
                        impl.addInstruction(at0++, new BuilderInstruction21t(Opcode.IF_EQZ, 0, original));
                        impl.addInstruction(at0++, new BuilderInstruction10x(Opcode.RETURN_VOID));
                        m = new ImmutableMethod(c.getType(), m.getName(), m.getParameters(), m.getReturnType(), m.getAccessFlags(),
                            m.getAnnotations(), m.getHiddenApiRestrictions(), impl);
                    }
                    methods.add(m);
                }
                c = new ImmutableClassDef(c.getType(), c.getAccessFlags(), c.getSuperclass(), c.getInterfaces(),
                    c.getSourceFile(), c.getAnnotations(), c.getFields(), methods);
            }
            dst.internClass(c);
        }
        if (!expected.isEmpty() || gates != 1 || messages != 1 || storageController != 1 || storagePlugin != 1 || storageBridge != 3)
            throw new IllegalStateException("Unexpected donor classes/gates/ready/storage markers");
        var f = new FileDataStore(new File(args[1]));
        try { dst.writeTo(f); } finally { f.close(); }
    }
}
