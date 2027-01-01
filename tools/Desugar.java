import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Handle;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;

/**
 * Turns the lambdas of Java 8 class files into small classes, in place, because Android's runtime
 * and the dx tool have none. Google's own tool for this is not on Maven Central.
 * Usage: java --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED tools/Desugar.java CLASSES_DIR
 * It handles what javac emits for `--release 8`, and stops on anything else.
 */
public final class Desugar {
    private static final int API = Opcodes.ASM8;

    public static void main(String[] args) throws IOException {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> all = Files.walk(Path.of(args[0]))) { all.filter(p -> p.toString().endsWith(".class")).forEach(files::add); }
        int made = 0;
        for (Path file : files) made += convert(file);
        System.out.println(made + " lambdas in " + files.size() + " classes");
    }

    private static int convert(Path file) throws IOException {
        ClassReader in = new ClassReader(Files.readAllBytes(file));
        String owner = in.getClassName();
        // Private methods behind a lambda. The new classes call them, so they lose `private`.
        Set<String> opened = new HashSet<>();
        in.accept(new ClassVisitor(API) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] thrown) {
                return new MethodVisitor(API) {
                    @Override
                    public void visitInvokeDynamicInsn(String call, String type, Handle bootstrap, Object... with) {
                        Handle body = (Handle) with[1];
                        if (body.getOwner().equals(owner)) opened.add(body.getName() + body.getDesc());
                    }
                };
            }
        }, 0);
        if (opened.isEmpty() && !uses(in)) return 0;

        ClassWriter out = new ClassWriter(0);
        int[] count = {0};
        IOException[] failed = {null};
        in.accept(new ClassVisitor(API, out) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] thrown) {
                boolean open = opened.contains(name + desc) && (access & Opcodes.ACC_PRIVATE) != 0;
                if (open) {
                    access &= ~Opcodes.ACC_PRIVATE;
                    // `final` keeps a subclass from replacing it by accident.
                    if (!name.equals("<init>")) access |= Opcodes.ACC_FINAL;
                }
                return new MethodVisitor(API, super.visitMethod(access, name, desc, signature, thrown)) {
                    @Override
                    public void visitMethodInsn(int op, String target, String call, String type, boolean isInterface) {
                        boolean direct = op == Opcodes.INVOKESPECIAL && target.equals(owner) && !call.equals("<init>") && opened.contains(call + type);
                        super.visitMethodInsn(direct ? Opcodes.INVOKEVIRTUAL : op, target, call, type, isInterface);
                    }

                    @Override
                    public void visitInvokeDynamicInsn(String call, String type, Handle bootstrap, Object... with) {
                        if (!bootstrap.getOwner().equals("java/lang/invoke/LambdaMetafactory") || !bootstrap.getName().equals("metafactory"))
                            throw new IllegalStateException(owner + ": " + bootstrap);
                        String made = owner + "$$Lambda" + count[0]++;
                        try {
                            Files.write(file.resolveSibling(made.substring(made.lastIndexOf('/') + 1) + ".class"),
                                    lambda(made, call, Type.getMethodType(type), (Type) with[0], (Handle) with[1], (Type) with[2], opened));
                        } catch (IOException e) {
                            failed[0] = e;
                        }
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, made, "make", type, false);
                    }
                };
            }
        }, 0);
        if (failed[0] != null) throw failed[0];
        Files.write(file, out.toByteArray());
        return count[0];
    }

    private static boolean uses(ClassReader in) {
        boolean[] found = {false};
        in.accept(new ClassVisitor(API) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] thrown) {
                return new MethodVisitor(API) {
                    @Override
                    public void visitInvokeDynamicInsn(String call, String type, Handle bootstrap, Object... with) { found[0] = true; }
                };
            }
        }, 0);
        return found[0];
    }

    /** A class that holds the captured values and forwards the interface's one method to `body`. */
    private static byte[] lambda(String name, String call, Type site, Type erased, Handle body, Type actual, Set<String> opened) {
        Type[] held = site.getArgumentTypes();
        ClassWriter out = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        out.visit(Opcodes.V1_8, Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC, name, null, "java/lang/Object", new String[] {site.getReturnType().getInternalName()});
        for (int i = 0; i < held.length; i++) out.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "f" + i, held[i].getDescriptor(), null, null).visitEnd();

        String init = Type.getMethodDescriptor(Type.VOID_TYPE, held);
        MethodVisitor m = out.visitMethod(Opcodes.ACC_PRIVATE, "<init>", init, null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        int at = 1;
        for (int i = 0; i < held.length; i++) {
            m.visitVarInsn(Opcodes.ALOAD, 0);
            m.visitVarInsn(held[i].getOpcode(Opcodes.ILOAD), at);
            m.visitFieldInsn(Opcodes.PUTFIELD, name, "f" + i, held[i].getDescriptor());
            at += held[i].getSize();
        }
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();

        m = out.visitMethod(Opcodes.ACC_STATIC, "make", site.getDescriptor(), null, null);
        m.visitCode();
        m.visitTypeInsn(Opcodes.NEW, name);
        m.visitInsn(Opcodes.DUP);
        at = 0;
        for (Type t : held) {
            m.visitVarInsn(t.getOpcode(Opcodes.ILOAD), at);
            at += t.getSize();
        }
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, name, "<init>", init, false);
        m.visitInsn(Opcodes.ARETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();

        m = out.visitMethod(Opcodes.ACC_PUBLIC, call, erased.getDescriptor(), null, null);
        m.visitCode();
        boolean fresh = body.getTag() == Opcodes.H_NEWINVOKESPECIAL;
        if (fresh) {
            m.visitTypeInsn(Opcodes.NEW, body.getOwner());
            m.visitInsn(Opcodes.DUP);
        }
        // What the body takes: for an instance method the receiver comes first.
        List<Type> wanted = new ArrayList<>();
        if (body.getTag() != Opcodes.H_INVOKESTATIC && !fresh) wanted.add(Type.getObjectType(body.getOwner()));
        wanted.addAll(List.of(Type.getArgumentTypes(body.getDesc())));
        for (int i = 0; i < held.length; i++) {
            m.visitVarInsn(Opcodes.ALOAD, 0);
            m.visitFieldInsn(Opcodes.GETFIELD, name, "f" + i, held[i].getDescriptor());
        }
        Type[] given = erased.getArgumentTypes();
        Type[] real = actual.getArgumentTypes();
        at = 1;
        for (int i = 0; i < given.length; i++) {
            m.visitVarInsn(given[i].getOpcode(Opcodes.ILOAD), at);
            at += given[i].getSize();
            if (!given[i].equals(real[i])) m.visitTypeInsn(Opcodes.CHECKCAST, real[i].getInternalName());
            adapt(m, real[i], wanted.get(held.length + i));
        }
        boolean own = opened.contains(body.getName() + body.getDesc());
        int op = switch (body.getTag()) {
            case Opcodes.H_INVOKESTATIC -> Opcodes.INVOKESTATIC;
            case Opcodes.H_INVOKEVIRTUAL -> Opcodes.INVOKEVIRTUAL;
            case Opcodes.H_INVOKEINTERFACE -> Opcodes.INVOKEINTERFACE;
            case Opcodes.H_NEWINVOKESPECIAL -> Opcodes.INVOKESPECIAL;
            case Opcodes.H_INVOKESPECIAL -> {
                if (!own) throw new IllegalStateException(body.toString());
                yield Opcodes.INVOKEVIRTUAL;
            }
            default -> throw new IllegalStateException(body.toString());
        };
        m.visitMethodInsn(op, body.getOwner(), body.getName(), body.getDesc(), body.isInterface());
        Type got = fresh ? Type.getObjectType(body.getOwner()) : Type.getReturnType(body.getDesc());
        Type back = erased.getReturnType();
        if (back.getSort() == Type.VOID) {
            if (got.getSize() == 2) m.visitInsn(Opcodes.POP2);
            else if (got.getSize() == 1) m.visitInsn(Opcodes.POP);
        } else {
            adapt(m, got, back);
        }
        m.visitInsn(back.getOpcode(Opcodes.IRETURN));
        m.visitMaxs(0, 0);
        m.visitEnd();
        out.visitEnd();
        return out.toByteArray();
    }

    private static boolean primitive(Type t) { return t.getSort() < Type.ARRAY; }

    private static String box(Type t) {
        return "java/lang/" + switch (t.getSort()) {
            case Type.BOOLEAN -> "Boolean";
            case Type.CHAR -> "Character";
            case Type.BYTE -> "Byte";
            case Type.SHORT -> "Short";
            case Type.INT -> "Integer";
            case Type.LONG -> "Long";
            case Type.FLOAT -> "Float";
            default -> "Double";
        };
    }

    private static void adapt(MethodVisitor m, Type from, Type to) {
        if (from.equals(to) || !primitive(from) && !primitive(to)) return;
        if (primitive(from) && !primitive(to)) {
            m.visitMethodInsn(Opcodes.INVOKESTATIC, box(from), "valueOf", "(" + from.getDescriptor() + ")L" + box(from) + ";", false);
        } else if (!primitive(from) && from.getInternalName().equals(box(to))) {
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, box(to), to.getClassName() + "Value", "()" + to.getDescriptor(), false);
        } else {
            throw new IllegalStateException(from + " to " + to);
        }
    }
}
