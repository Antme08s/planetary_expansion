import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

/**
 * 1.0.5.1: Cosmonautics cambió el constructor de JetpackItem entre la 26.12.310 (Properties) y la 26.12.332 (Properties,
 * ResourceLocation). Para compilar un solo jar que sirva para las dos, se saca JetpackItem de la versión nueva y se le añade
 * el constructor viejo; ese JetpackItem "con los dos constructores" solo se usa al compilar (va delante en el classpath)
 * y nunca entra en el jar. Uso: java -cp asm.jar:asm-tree.jar PatchJetpackStub.java <cosmonautics-nuevo.jar> <carpeta-salida>
 */
public class PatchJetpackStub {
    public static void main(String[] a) throws Exception {
        String cls = "dev/devce/rocketnautics/content/items/JetpackItem";
        byte[] in;
        try (ZipFile z = new ZipFile(a[0])) { in = z.getInputStream(z.getEntry(cls + ".class")).readAllBytes(); }
        ClassNode cn = new ClassNode();
        new ClassReader(in).accept(cn, 0);
        MethodNode m = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "(Lnet/minecraft/world/item/Item$Properties;)V", null, null);
        m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        m.instructions.add(new InsnNode(Opcodes.ACONST_NULL));
        m.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, cls, "<init>", "(Lnet/minecraft/world/item/Item$Properties;Lnet/minecraft/resources/ResourceLocation;)V", false));
        m.instructions.add(new InsnNode(Opcodes.RETURN));
        m.maxStack = 3; m.maxLocals = 2;
        cn.methods.add(m);
        ClassWriter cw = new ClassWriter(0);
        cn.accept(cw);
        Path out = Paths.get(a[1], cls + ".class");
        Files.createDirectories(out.getParent());
        Files.write(out, cw.toByteArray());
        System.out.println("stub escrito: " + out);
    }
}
