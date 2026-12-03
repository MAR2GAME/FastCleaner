package com.fastcleaner.build;

import com.android.build.api.instrumentation.AsmClassVisitorFactory;
import com.android.build.api.instrumentation.ClassContext;
import com.android.build.api.instrumentation.ClassData;
import com.android.build.api.instrumentation.InstrumentationParameters;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public abstract class NotificationIconVisitorFactory
        implements AsmClassVisitorFactory<InstrumentationParameters.None> {
    private static final String SENDER = "com.mar2sdk.core.notify.app.AppNotificationUtil";
    private static final String METHOD = "sendNotificationAttempt";
    private static final String STRING = "Ljava/lang/String;";
    private static final String DESCRIPTOR =
            "(Landroid/content/Context;I" + STRING + STRING + STRING + "I"
            + STRING + STRING + STRING + STRING + "ILcom/mar2sdk/core/notify/NotificationTrace;)"
            + "Lcom/mar2sdk/core/notify/app/NotificationSendResult;";
    private static final String ICONS =
            "com/fastcleaner/storagemanager/advertise/FastCleanerNotificationIcons";

    @Override
    public boolean isInstrumentable(ClassData classData) {
        return SENDER.equals(classData.getClassName());
    }

    @Override
    public ClassVisitor createClassVisitor(ClassContext context, ClassVisitor next) {
        int api = getInstrumentationContext().getApiVersion().get();
        return new ClassVisitor(api, next) {
            private boolean foundSender;

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (!METHOD.equals(name) || !DESCRIPTOR.equals(descriptor)
                        || (access & Opcodes.ACC_STATIC) != 0) return method;
                foundSender = true;
                return new MethodVisitor(api, method) {
                    @Override
                    public void visitCode() {
                        super.visitCode();
                        // In 2.0.19 the instance method receives icon at slot 6 and route at 10.
                        super.visitVarInsn(Opcodes.ALOAD, 10);
                        super.visitVarInsn(Opcodes.ILOAD, 6);
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, ICONS, "forRoute",
                                "(Ljava/lang/String;I)I", false);
                        super.visitVarInsn(Opcodes.ISTORE, 6);
                    }

                    @Override
                    public void visitMaxs(int maxStack, int maxLocals) {
                        super.visitMaxs(Math.max(2, maxStack), maxLocals);
                    }
                };
            }

            @Override
            public void visitEnd() {
                if (!foundSender) {
                    throw new IllegalStateException("Mar2SDK " + SENDER + "." + METHOD
                            + " signature changed. Verify the notification icon and route arguments.");
                }
                super.visitEnd();
            }
        };
    }
}
