package dev.nire9734.epicfightposture;

import java.lang.annotation.Annotation;
import java.lang.annotation.AnnotationFormatError;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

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
    private record MarkerLookup(Class<?> marker, String status) {}
    private static final ClassValue<MarkerLookup> MARKERS = new ClassValue<>() {
        @Override protected MarkerLookup computeValue(Class<?> mobClass) {
            return lookupMarker(mobClass.getClassLoader());
        }
    };

    private static MarkerLookup lookupMarker(ClassLoader loader) {
        try {
            Class<?> marker = Class.forName(MARKER, false, loader);
            return marker.isInterface() ? new MarkerLookup(marker, "FOUND")
                    : new MarkerLookup(null, "NOT_INTERFACE");
        } catch (ClassNotFoundException | RuntimeException | LinkageError failure) {
            return new MarkerLookup(null, failure.getClass().getName());
        }
    }

    public static boolean hasCustomMultipartContract(Class<?> entityClass, Class<?> baseEntityClass,
                                                     Class<?> mobClass) {
        if (mobClass == null) return AutomaticPatchSafety.hasCustomMultipartContract(entityClass, baseEntityClass);
        return AutomaticPatchSafety.hasCustomMultipartContract(entityClass, baseEntityClass, mobClass,
                MARKERS.get(mobClass).marker(), MoreHitboxesMultipartCompatibility::isVerifiedSharedMethod);
    }

    /** Read-only trace of the exact structural evidence; never invokes an entity method. */
    public static String describe(Class<?> entityClass, Class<?> baseEntityClass, Class<?> mobClass) {
        try {
            MarkerLookup lookup = MARKERS.get(mobClass);
            String alternate = lookup.marker() != null ? "" :
                    " markerViaEntityLoader=" + lookupMarker(entityClass.getClassLoader()).status()
                    + " markerViaEfpiLoader=" + lookupMarker(
                            MoreHitboxesMultipartCompatibility.class.getClassLoader()).status();
            return "marker=" + lookup.status() + alternate
                    + " implementsMarker=" + (lookup.marker() != null && lookup.marker().isAssignableFrom(entityClass))
                    + " mobLoader=" + loaderName(mobClass)
                    + " entityLoader=" + loaderName(entityClass)
                    + " baseIsMultipart=" + describeMethod(baseEntityClass, "isMultipartEntity")
                    + " baseGetParts=" + describeMethod(baseEntityClass, "getParts")
                    + " isMultipart=" + describeMethod(entityClass, "isMultipartEntity")
                    + " getParts=" + describeMethod(entityClass, "getParts");
        } catch (RuntimeException | LinkageError | AnnotationFormatError failure) {
            return "describeFailed=" + failure.getClass().getName();
        }
    }

    private static String loaderName(Class<?> type) {
        ClassLoader loader = type.getClassLoader();
        return loader == null ? "bootstrap" : loader.getClass().getName();
    }

    private static String describeMethod(Class<?> type, String name) {
        try {
            Method method = type.getMethod(name);
            String origin = "absent";
            for (Annotation annotation : method.getDeclaredAnnotations()) {
                Class<? extends Annotation> annotationType = annotation.annotationType();
                if (MIXIN_MERGED.equals(annotationType.getName())) {
                    Object value = readMixinOrigin(annotation, annotationType.getMethod("mixin"));
                    origin = value == null ? "unreadable" : String.valueOf(value);
                    break;
                }
            }
            return method.getDeclaringClass().getName() + "[mixin=" + origin + ",verified="
                    + isVerifiedSharedMethod(method) + "]";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | AnnotationFormatError failure) {
            return "inspectionFailed=" + failure.getClass().getName();
        }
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
