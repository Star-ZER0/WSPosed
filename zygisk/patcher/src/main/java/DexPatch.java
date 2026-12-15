import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.android.tools.smali.dexlib2.AccessFlags;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.builder.BuilderInstruction;
import com.android.tools.smali.dexlib2.builder.MethodImplementationBuilder;
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation;
import com.android.tools.smali.dexlib2.builder.instruction.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.reference.*;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

/** Runs on the host JVM and Android ART. Never loads or executes target classes. */
public final class DexPatch {
    private static final String PATH = "Ljava/nio/file/Path;";
    private static final String PFD = "Landroid/os/ParcelFileDescriptor;";
    private static final String BOOTSTRAP = "Lcc/star0/zygisk/wearlspm/bootstrap/Main;";
    private static final String DAEMON_MAIN = "Lorg/lsposed/lspd/Main;";
    private static final String DAEMON_MAIN_METHOD =
        "Lorg/lsposed/lspd/Main;->main([Ljava/lang/String;)V";
    private static final Opcodes OPCODES = Opcodes.forApi(28);

    private static ImmutableMethodReference method(String cls, String name, String ret, String... args) {
        return new ImmutableMethodReference(cls, name, Arrays.asList(args), ret);
    }

    private static BuilderInstruction invoke(Opcode op, MethodReference ref, int... regs) {
        int[] r = new int[5];
        System.arraycopy(regs, 0, r, 0, regs.length);
        return new BuilderInstruction35c(op, regs.length, r[0], r[1], r[2], r[3], r[4], ref);
    }

    private static Reference reference(Instruction i) {
        return i instanceof ReferenceInstruction ? ((ReferenceInstruction) i).getReference() : null;
    }

    private static boolean call(Instruction i, String cls, String name, String ret, String... args) {
        Reference ref = reference(i);
        return ref instanceof MethodReference && method(cls, name, ret, args).equals(ref);
    }

    private static int[] registers(Instruction i) {
        if (i instanceof FiveRegisterInstruction) {
            FiveRegisterInstruction f = (FiveRegisterInstruction) i;
            return Arrays.copyOf(new int[] {f.getRegisterC(), f.getRegisterD(), f.getRegisterE(),
                f.getRegisterF(), f.getRegisterG()}, f.getRegisterCount());
        }
        if (i instanceof RegisterRangeInstruction) {
            RegisterRangeInstruction r = (RegisterRangeInstruction) i;
            int[] result = new int[r.getRegisterCount()];
            for (int n = 0; n < result.length; n++) result[n] = r.getStartRegister() + n;
            return result;
        }
        throw new IllegalStateException("Unsupported invoke format");
    }

    private static List<Instruction> instructions(Method m) {
        MethodImplementation impl = m.getImplementation();
        List<Instruction> result = new ArrayList<>();
        if (impl != null) {
            for (Instruction i : impl.getInstructions()) result.add(i);
        }
        return result;
    }

    private static boolean sameField(Reference a, Reference b) {
        return a instanceof FieldReference && a.equals(b);
    }

    // Follow register moves, invoke results and same-class static field assignments.
    // Refuse branches rather than guess which incoming definition reaches a use.
    private static int producer(List<Instruction> code, int before, int register, int depth) {
        if (depth > 32) throw new IllegalStateException("Path data flow is too complex");
        for (int n = before - 1; n >= 0; n--) {
            Instruction i = code.get(n);
            if (i instanceof OffsetInstruction) throw new IllegalStateException("Branched path construction");
            if (!i.getOpcode().setsRegister() || !(i instanceof OneRegisterInstruction)
                    || ((OneRegisterInstruction) i).getRegisterA() != register) continue;
            switch (i.getOpcode()) {
                case CHECK_CAST:
                    continue;
                case MOVE_OBJECT:
                case MOVE_OBJECT_FROM16:
                case MOVE_OBJECT_16:
                    return producer(code, n, ((TwoRegisterInstruction) i).getRegisterB(), depth + 1);
                case MOVE_RESULT_OBJECT:
                    if (n == 0 || !(reference(code.get(n - 1)) instanceof MethodReference))
                        throw new IllegalStateException("Unrecognized invoke result");
                    return n - 1;
                case SGET_OBJECT:
                    for (int p = n - 1; p >= 0; p--) {
                        Instruction put = code.get(p);
                        if (put instanceof OffsetInstruction)
                            throw new IllegalStateException("Branched static path assignment");
                        if (put.getOpcode() == Opcode.SPUT_OBJECT && sameField(reference(i), reference(put)))
                            return producer(code, p, ((OneRegisterInstruction) put).getRegisterA(), depth + 1);
                    }
                    throw new IllegalStateException("Path field has no local initializer");
                default:
                    return n;
            }
        }
        throw new IllegalStateException("Register has no recognized producer");
    }

    private static Method initializer(ClassDef cls) {
        Method found = null;
        for (Method m : cls.getMethods()) if (m.getName().equals("<clinit>")) {
            if (found != null || m.getImplementation() == null)
                throw new IllegalStateException("Ambiguous class initializer");
            found = m;
        }
        if (found == null) throw new IllegalStateException("Missing class initializer");
        return found;
    }

    private static final class PathInitialization {
        final int assignment;
        final int daemonProperty;
        PathInitialization(int a, int p) { assignment = a; daemonProperty = p; }
    }

    private static PathInitialization pathAssignment(ClassDef cls, FieldReference path) {
        List<Instruction> code = instructions(initializer(cls));
        int assignment = -1;
        for (int n = 0; n < code.size(); n++) {
            Instruction i = code.get(n);
            if (i.getOpcode() != Opcode.SPUT_OBJECT || !sameField(reference(i), path)) continue;
            if (assignment != -1) throw new IllegalStateException("Multiple manager path assignments");
            assignment = n;
        }
        if (assignment == -1) throw new IllegalStateException("Missing manager path assignment");
        int resolve = producer(code, assignment,
            ((OneRegisterInstruction) code.get(assignment)).getRegisterA(), 0);
        if (!call(code.get(resolve), PATH, "resolve", PATH, "Ljava/lang/String;"))
            throw new IllegalStateException("Manager path is not parent.resolve(String)");
        int[] args = registers(code.get(resolve));
        int name = producer(code, resolve, args[1], 0);
        Reference nameRef = reference(code.get(name));
        if (nameRef instanceof StringReference
                && !((StringReference) nameRef).getString().equals("manager.apk"))
            throw new IllegalStateException("Resolved file is not manager.apk");
        // Encrypted strings remain data: the decryptor is never invoked here.
        if (!(nameRef instanceof StringReference) && !(nameRef instanceof MethodReference))
            throw new IllegalStateException("Unrecognized manager filename producer");
        int parent = producer(code, resolve, args[0], 0);
        if (!call(code.get(parent), PATH, "getParent", PATH))
            throw new IllegalStateException("Manager path does not use daemon parent");
        int get = producer(code, parent, registers(code.get(parent))[0], 0);
        if (!call(code.get(get), "Ljava/nio/file/Paths;", "get", PATH,
                "Ljava/lang/String;", "[Ljava/lang/String;"))
            throw new IllegalStateException("Unrecognized daemon path constructor");
        int property = producer(code, get, registers(code.get(get))[0], 0);
        if (!call(code.get(property), "Ljava/lang/System;", "getProperty", "Ljava/lang/String;",
                "Ljava/lang/String;") && !call(code.get(property), "Ljava/lang/System;", "getProperty",
                "Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/String;"))
            throw new IllegalStateException("Daemon path does not come from a system property");
        int key = producer(code, property, registers(code.get(property))[0], 0);
        Reference keyRef = reference(code.get(key));
        if (keyRef instanceof StringReference
                && !((StringReference) keyRef).getString().equals("java.class.path"))
            throw new IllegalStateException("Daemon path uses a different system property");
        return new PathInitialization(assignment, property);
    }

    private static final class Target {
        final ClassDef cls;
        final Method manager;
        final FieldReference path;
        final FieldReference cache;
        final int assignment;
        final int daemonProperty;
        Target(ClassDef c, Method m, FieldReference p, FieldReference f, PathInitialization init) {
            cls = c; manager = m; path = p; cache = f;
            assignment = init.assignment; daemonProperty = init.daemonProperty;
        }
    }

    private static Target candidate(ClassDef cls, Method m) {
        if (!AccessFlags.STATIC.isSet(m.getAccessFlags()) || !m.getParameterTypes().isEmpty()
                || !m.getReturnType().equals(PFD) || m.getImplementation() == null) return null;
        List<Instruction> code = instructions(m);
        boolean cert = false, equals = false, selinux = false, apkResult = false;
        int opens = 0, dups = 0, puts = 0, cacheReads = 0, pathReads = 0;
        FieldReference path = null, cache = null;
        for (int n = 0; n < code.size(); n++) {
            Instruction i = code.get(n);
            cert |= call(i, "Ljava/security/cert/Certificate;", "getEncoded", "[B")
                || call(i, "Ljava/security/cert/X509Certificate;", "getEncoded", "[B");
            equals |= call(i, "Ljava/util/Arrays;", "equals", "Z", "[B", "[B");
            selinux |= call(i, "Landroid/os/SELinux;", "setFileContext", "Z",
                "Ljava/lang/String;", "Ljava/lang/String;");
            apkResult |= i.getOpcode() == Opcode.IGET_BOOLEAN;
            if (call(i, PFD, "open", PFD, "Ljava/io/File;", "I")) {
                opens++;
                int mode = producer(code, n, registers(i)[1], 0);
                if (!(code.get(mode) instanceof NarrowLiteralInstruction)
                        || ((NarrowLiteralInstruction) code.get(mode)).getNarrowLiteral() != 0x10000000)
                    return null;
                if (n + 2 >= code.size() || code.get(n + 1).getOpcode() != Opcode.MOVE_RESULT_OBJECT
                        || code.get(n + 2).getOpcode() != Opcode.SPUT_OBJECT
                        || ((OneRegisterInstruction) code.get(n + 1)).getRegisterA()
                            != ((OneRegisterInstruction) code.get(n + 2)).getRegisterA()) return null;
                Reference f = reference(code.get(n + 2));
                if (!(f instanceof FieldReference)) return null;
                cache = (FieldReference) f;
            }
            if (call(i, PFD, "dup", PFD)) dups++;
            Reference ref = reference(i);
            if (!(ref instanceof FieldReference)) continue;
            FieldReference f = (FieldReference) ref;
            if (!f.getDefiningClass().equals(cls.getType())) continue;
            if (i.getOpcode() == Opcode.SGET_OBJECT && f.getType().equals(PATH)) {
                path = f; pathReads++;
            }
            if (f.getType().equals(PFD)) {
                if (i.getOpcode() == Opcode.SPUT_OBJECT) puts++;
                if (i.getOpcode() == Opcode.SGET_OBJECT) cacheReads++;
            }
        }
        if (!cert || !equals || !selinux || !apkResult || opens != 1 || dups != 2
                || puts != 1 || cacheReads != 1 || pathReads != 1 || cache == null || path == null
                || !cache.getDefiningClass().equals(cls.getType()) || !cache.getType().equals(PFD)) return null;
        boolean readSameCache = false;
        for (Instruction i : code) if (i.getOpcode() == Opcode.SGET_OBJECT
                && sameField(reference(i), cache)) readSameCache = true;
        if (!readSameCache) return null;
        return new Target(cls, m, path, cache, pathAssignment(cls, path));
    }

    private static Target locate(MultiDexContainer<? extends DexBackedDexFile> container) throws Exception {
        List<Target> targets = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        for (String entry : container.getDexEntryNames()) {
            DexFile dex = container.getEntry(entry).getDexFile();
            for (ClassDef c : dex.getClasses()) for (Method m : c.getMethods()) {
                try {
                    Target t = candidate(c, m);
                    if (t != null) targets.add(t);
                } catch (IllegalStateException error) {
                    rejected.add(m.toString() + ": " + error.getMessage());
                }
            }
        }
        if (targets.size() != 1) throw new IllegalStateException("Expected one manager loader; found "
            + targets.size() + (rejected.isEmpty() ? "" : "; rejected: " + rejected));
        return targets.get(0);
    }

    private static ClassDef patchDaemonMain(MultiDexContainer<? extends DexBackedDexFile> container)
            throws Exception {
        ClassDef original = null;
        for (String entry : container.getDexEntryNames()) {
            DexFile dex = container.getEntry(entry).getDexFile();
            for (ClassDef cls : dex.getClasses()) if (cls.getType().equals(DAEMON_MAIN)) {
                if (original != null) throw new IllegalStateException("Duplicate LSPosed main class");
                original = cls;
            }
        }
        if (original == null) throw new IllegalStateException("Missing LSPosed main class");

        Method main = findMethod(original, DAEMON_MAIN_METHOD);
        if (!AccessFlags.STATIC.isSet(main.getAccessFlags()) || main.getImplementation() == null)
            throw new IllegalStateException("Invalid LSPosed main method");

        List<Instruction> code = instructions(main);
        int property = -1;
        for (int n = 0; n < code.size(); n++) {
            Instruction instruction = code.get(n);
            if (instruction.getOpcode() != Opcode.INVOKE_STATIC
                    || !call(instruction, "Ljava/lang/System;", "getProperty", "Ljava/lang/String;",
                        "Ljava/lang/String;")) continue;
            if (property != -1) throw new IllegalStateException("Ambiguous LSPosed native library path");
            property = n;
        }
        if (property == -1) throw new IllegalStateException("Missing LSPosed native library path");

        MutableMethodImplementation implementation = new MutableMethodImplementation(main.getImplementation());
        implementation.replaceInstruction(property, invoke(Opcode.INVOKE_STATIC,
            method(BOOTSTRAP, "daemonApk", "Ljava/lang/String;")));
        List<Method> methods = new ArrayList<>();
        for (Method candidate : original.getMethods()) {
            methods.add(signature(candidate).equals(DAEMON_MAIN_METHOD)
                ? replace(candidate, implementation) : candidate);
        }
        ClassDef patched = withMethods(original, methods);
        verifyMembers(original, patched, DAEMON_MAIN_METHOD);
        verifyPatchedDaemonMain(patched);
        return patched;
    }

    private static Method findMethod(ClassDef cls, String expectedSignature) {
        Method found = null;
        for (Method method : cls.getMethods()) if (signature(method).equals(expectedSignature)) {
            if (found != null) throw new IllegalStateException("Duplicate method: " + expectedSignature);
            found = method;
        }
        if (found == null) throw new IllegalStateException("Missing method: " + expectedSignature);
        return found;
    }

    private static void verifyPatchedDaemonMain(ClassDef cls) {
        Method main = findMethod(cls, DAEMON_MAIN_METHOD);
        int redirected = 0;
        for (Instruction instruction : instructions(main)) {
            redirected += call(instruction, BOOTSTRAP, "daemonApk", "Ljava/lang/String;") ? 1 : 0;
        }
        if (redirected != 1) throw new IllegalStateException("Invalid patched LSPosed main method");
    }

    private static MethodImplementation patchInitializer(Target t) {
        MutableMethodImplementation impl = new MutableMethodImplementation(initializer(t.cls).getImplementation());
        // The daemon APK also supplies notification resources. ART's classpath
        // contains override.dex:daemon.apk, which is not a single asset path.
        // Redirect the exact producer already traced from the manager path,
        // before inserting instructions so the recorded indices remain valid.
        impl.replaceInstruction(t.daemonProperty, invoke(Opcode.INVOKE_STATIC,
            method(BOOTSTRAP, "daemonApk", "Ljava/lang/String;")));
        int dest = ((OneRegisterInstruction) impl.getInstructions().get(t.assignment)).getRegisterA();
        // No scratch register or original register layout is required.
        impl.addInstruction(t.assignment, invoke(Opcode.INVOKE_STATIC, method(BOOTSTRAP, "managerPath", PATH)));
        impl.addInstruction(t.assignment + 1, new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, dest));
        return impl;
    }

    private static MethodImplementation managerImplementation(Target t) {
        MethodImplementationBuilder b = new MethodImplementationBuilder(3);
        b.addInstruction(new BuilderInstruction21c(Opcode.SGET_OBJECT, 0, t.cache));
        b.addInstruction(new BuilderInstruction21t(Opcode.IF_EQZ, 0, b.getLabel("open")));
        b.addInstruction(invoke(Opcode.INVOKE_VIRTUAL, method(PFD, "dup", PFD), 0));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
        b.addInstruction(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
        b.addLabel("open");
        b.addInstruction(new BuilderInstruction21c(Opcode.SGET_OBJECT, 0, t.path));
        b.addInstruction(invoke(Opcode.INVOKE_INTERFACE, method(PATH, "toString", "Ljava/lang/String;"), 0));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 1));
        b.addInstruction(new BuilderInstruction21c(Opcode.CONST_STRING, 2,
            new ImmutableStringReference("u:object_r:system_file:s0")));
        b.addInstruction(invoke(Opcode.INVOKE_STATIC,
            method("Landroid/os/SELinux;", "setFileContext", "Z", "Ljava/lang/String;", "Ljava/lang/String;"), 1, 2));
        b.addInstruction(invoke(Opcode.INVOKE_INTERFACE, method(PATH, "toFile", "Ljava/io/File;"), 0));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
        b.addInstruction(new BuilderInstruction31i(Opcode.CONST, 1, 0x10000000));
        b.addInstruction(invoke(Opcode.INVOKE_STATIC, method(PFD, "open", PFD, "Ljava/io/File;", "I"), 0, 1));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
        b.addInstruction(new BuilderInstruction21c(Opcode.SPUT_OBJECT, 0, t.cache));
        b.addInstruction(invoke(Opcode.INVOKE_VIRTUAL, method(PFD, "dup", PFD), 0));
        b.addInstruction(new BuilderInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
        b.addInstruction(new BuilderInstruction11x(Opcode.RETURN_OBJECT, 0));
        return b.getMethodImplementation();
    }

    private static Method replace(Method m, MethodImplementation impl) {
        return new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(), m.getReturnType(),
            m.getAccessFlags(), m.getAnnotations(), m.getHiddenApiRestrictions(), impl);
    }

    private static String signature(Method m) {
        return new ImmutableMethodReference(m.getDefiningClass(), m.getName(),
            m.getParameterTypes(), m.getReturnType()).toString();
    }

    private static ClassDef withMethods(ClassDef cls, Iterable<? extends Method> methods) {
        return new ImmutableClassDef(cls.getType(), cls.getAccessFlags(), cls.getSuperclass(),
            cls.getInterfaces(), cls.getSourceFile(), cls.getAnnotations(), cls.getFields(), methods);
    }

    // Normalize DEX indices before comparing every unmodified member, including
    // overloaded methods, flags, annotations, exception handlers and debug data.
    private static byte[] canonical(ClassDef cls, Iterable<? extends Method> methods) throws Exception {
        MemoryDataStore store = new MemoryDataStore();
        DexPool.writeTo(store, new ImmutableDexFile(OPCODES, Collections.singletonList(withMethods(cls, methods))));
        return store.getData();
    }

    // Ignore only the listed method bodies. Their signatures and metadata must still match.
    private static void verifyMembers(ClassDef original, ClassDef patched, String... changed) throws Exception {
        List<String> expected = Arrays.asList(changed);
        List<Method> before = new ArrayList<>(), after = new ArrayList<>();
        Map<String, Method> originals = new LinkedHashMap<>();
        for (Method m : original.getMethods()) originals.put(signature(m), m);
        int matched = 0;
        for (Method m : patched.getMethods()) {
            String id = signature(m);
            Method prior = originals.remove(id);
            if (prior == null) throw new IllegalStateException("Unexpected method: " + id);
            if (expected.contains(id)) {
                before.add(replace(prior, null));
                after.add(replace(m, null));
                matched++;
            } else {
                before.add(prior);
                after.add(m);
            }
        }
        if (!originals.isEmpty() || matched != expected.size()
                || !Arrays.equals(canonical(original, before), canonical(patched, after)))
            throw new IllegalStateException("Unrelated members changed in " + original.getType());
    }

    private static void verify(Target t, ClassDef patched) throws Exception {
        Method initializer = initializer(patched);
        verifyMembers(t.cls, patched, signature(t.manager), signature(initializer));
        List<Instruction> init = instructions(initializer);
        if (!call(init.get(t.daemonProperty), BOOTSTRAP, "daemonApk", "Ljava/lang/String;"))
            throw new IllegalStateException("Daemon resource path was not redirected");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException(
            "DexPatch <daemon.apk> <bootstrap.dex> <override.dex>");
        MultiDexContainer<? extends DexBackedDexFile> container =
            DexFileFactory.loadDexContainer(new File(args[0]), OPCODES);
        Target t = locate(container);
        List<Method> methods = new ArrayList<>();
        for (Method m : t.cls.getMethods()) {
            if (signature(m).equals(signature(t.manager))) methods.add(replace(m, managerImplementation(t)));
            else if (m.getName().equals("<clinit>")) methods.add(replace(m, patchInitializer(t)));
            else methods.add(m);
        }
        ClassDef patched = withMethods(t.cls, methods);
        ClassDef patchedDaemonMain = patchDaemonMain(container);
        List<ClassDef> classes = new ArrayList<>();
        classes.add(patched);
        classes.add(patchedDaemonMain);
        DexBackedDexFile bootstrap = new DexBackedDexFile(OPCODES, Files.readAllBytes(Paths.get(args[1])));
        if (bootstrap.getClasses().size() != 1 || !bootstrap.getClasses().iterator().next().getType().equals(BOOTSTRAP))
            throw new IllegalStateException("Unexpected bootstrap class inventory");
        classes.addAll(bootstrap.getClasses());
        DexPool.writeTo(args[2], new ImmutableDexFile(OPCODES, classes));
        DexBackedDexFile output = new DexBackedDexFile(OPCODES, Files.readAllBytes(Paths.get(args[2])));
        if (output.getClasses().size() != 3) throw new IllegalStateException("Unexpected output class inventory");
        boolean managerClass = false, daemonMainClass = false, bootstrapClass = false;
        for (ClassDef c : output.getClasses()) {
            if (c.getType().equals(t.cls.getType())) {
                verify(t, c);
                managerClass = true;
            }
            if (c.getType().equals(DAEMON_MAIN)) {
                verifyPatchedDaemonMain(c);
                daemonMainClass = true;
            }
            if (c.getType().equals(BOOTSTRAP)) bootstrapClass = true;
        }
        if (!managerClass || !daemonMainClass || !bootstrapClass)
            throw new IllegalStateException("Missing class from patched override");
        System.out.println("Verified override: " + signature(t.manager)
            + "; native path redirected; unrelated members preserved; 3 classes");
    }
}
