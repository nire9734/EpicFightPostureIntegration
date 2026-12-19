package dev.nire9734.epicfightposture;

import java.lang.annotation.Annotation;
import java.lang.annotation.AnnotationFormatError;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Optional;

/**
 * Optional More Hitboxes bridge for Forge and NeoForge.
 *
 * More Hitboxes adds both multipart methods to Mob, not just to entities
 * implementing its MultiPartEntity API. For non-implementors those methods
 * delegate to the original superclass. Only that exact, verified shared
 * override is exempt from EFPI's structural veto.
 */
public final class MoreHitboxesMultipartCompatibility {
    private static final String MARKER = "com.github.darkpred.morehitboxes.api.MultiPartEntity";
    private static final String MIXIN_MERGED = "org.spongepowered.asm.mixin.transformer.meta.MixinMerged";
    // No hard dependency or class initialization. Cache absence as well, per
    // shared Mob class, so ordinary spawns never repeat optional class loading.
    private static final ClassValue<Optional<Class<?>>> MARKERS = new ClassValue<>() {
        @Override protected Optional<Class<?>> computeValue(Class<?> mobClass) {
            try {
                Class<?> marker = Class.forName(MARKER, false, mobClass.getClassLoader());
                return marker.isInterface() ? Optional.of(marker) : Optional.empty();
            } catch (ClassNotFoundException | RuntimeException | LinkageError failure) {
                return Optional.empty();
            }
        }
    };

    public static boolean hasCustomMultipartContract(Class<?> entityClass, Class<?> baseEntityClass,
                                                     Class<?> mobClass) {
        if (mobClass == null) return AutomaticPatchSafety.hasCustomMultipartContract(entityClass, baseEntityClass);
        return AutomaticPatchSafety.hasCustomMultipartContract(entityClass, baseEntityClass, mobClass,
                MARKERS.get(mobClass).orElse(null), MoreHitboxesMultipartCompatibility::isVerifiedSharedMethod);
    }

    private static boolean isVerifiedSharedMethod(Method method) {
        // Mixin marks merged methods with runtime-visible provenance. Require
        // it for both methods: mere library presence must not authorize
        // another mod's override of the same shared Mob class.
        try {
            for (Annotation annotation : method.getDeclaredAnnotations()) {
                Class<? extends Annotation> type = annotation.annotationType();
                if (MIXIN_MERGED.equals(type.getName())) {
                    Object origin = readMixinOrigin(annotation, type.getMethod("mixin"));
                    return origin instanceof String name && isKnownMixin(name);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | AnnotationFormatError failure) {
            // Missing/changed metadata cannot establish safe provenance.
        }
        return false;
    }

    private static Object readMixinOrigin(Annotation metadata, Method member)
            throws ReflectiveOperationException {
        try {
            return member.invoke(metadata);
        } catch (IllegalAccessException inaccessible) {
            // Mixin's named module does not export transformer.meta. Java's
            // annotation proxy can expose the public annotation member via
            // InvocationHandler without opening a package or setting access.
            if (!Proxy.isProxyClass(metadata.getClass())) return null;
            try {
                return Proxy.getInvocationHandler(metadata).invoke(metadata, member, null);
            } catch (RuntimeException | LinkageError | AnnotationFormatError failure) {
                return null;
            } catch (Error fatal) {
                throw fatal;
            } catch (Throwable failure) {
                return null;
            }
        }
    }

    static boolean isKnownMixin(String name) {
        // Forge 1.20.1 (1.9.2 / 1.10.1) and the NeoForge 1.21.1 bridge.
        return "com.github.darkpred.morehitboxes.mixin.MobMixin".equals(name)
                || "com.github.darkpred.morehitboxes.mixin.NeoForgeMobMixin".equals(name);
    }

    private MoreHitboxesMultipartCompatibility() {}
}
