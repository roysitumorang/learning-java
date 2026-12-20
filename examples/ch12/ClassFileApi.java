import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.AccessFlag;

/**
 * JEP 484 (Java 24): the Class-File API — parse, generate and transform .class files with the JDK,
 * without ASM. Useful for frameworks, agents and code generators (think go/ast + go/types for bytecode).
 * Run: java examples/ch12/ClassFileApi.java
 */
public class ClassFileApi {

    public static void main(String[] args) throws Throwable {
        // --- generate: public class Adder { public static int add(int a, int b) { return a + b; } } ---
        ClassDesc adder = ClassDesc.of("Adder");
        MethodTypeDesc intIntToInt = MethodTypeDesc.of(ConstantDescs.CD_int, ConstantDescs.CD_int, ConstantDescs.CD_int);
        byte[] bytes = ClassFile.of().build(adder, cb -> cb
                .withFlags(AccessFlag.PUBLIC)
                .withMethodBody("add", intIntToInt, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, code -> code
                        .iload(0)
                        .iload(1)
                        .iadd()
                        .ireturn()));
        System.out.println("generated Adder.class: " + bytes.length + " bytes");

        // --- load and call it -------------------------------------------------------------------
        Class<?> cls = MethodHandles.lookup().defineHiddenClass(bytes, true).lookupClass();
        int sum = (int) cls.getMethod("add", int.class, int.class).invoke(null, 40, 2);
        System.out.println("Adder.add(40, 2) = " + sum);

        // --- parse an existing class from the JDK --------------------------------------------------
        try (var in = Object.class.getResourceAsStream("/java/lang/Integer.class")) {
            ClassModel model = ClassFile.of().parse(in.readAllBytes());
            long methods = model.methods().size();
            String someMethods = model.methods().stream().map(MethodModel::methodName)
                    .map(Object::toString).filter(n -> n.startsWith("parse")).distinct().toList().toString();
            System.out.println("java.lang.Integer: " + methods + " methods, e.g. " + someMethods);
        }
    }
}
