package dev.nire9734.epicfightposture;

import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Entity-instance safety gate shared by Forge and NeoForge automatic patches.
 *
 * <p>Forge multipart children (PartEntity) reuse their parent's EntityType.
 * Looking up an Epic Fight patch by EntityType alone can therefore select a
 * LivingEntityPatch for a non-living child and throw during construction.
 * The multipart parent is also excluded conservatively: EFPI has not verified
 * that its animation and execution retargeting can preserve independent parts.
 */
public final class AutomaticPatchSafety {
    /**
     * Detects multipart contracts structurally, without invoking virtual
     * methods while a modded subclass constructor is still initializing.
     * A subclass may report false from isMultipartEntity() before its fields
     * are assigned; overriding the contract is therefore a conservative veto.
     */
    public static boolean hasCustomMultipartContract(Class<?> entityClass, Class<?> baseEntityClass) {
        return hasCustomMultipartContract(entityClass, baseEntityClass, null, null, null);
    }

    /**
     * A verified shared-class bridge may install both methods on every mob
     * even though only entities implementing its marker actually own parts.
     * Accept that narrow case, not arbitrary overrides: the exact declaring
     * class, both method origins and the marker contract must be known.
     * A marker implementation is unsafe even when its parts are uninitialized.
     */
    static boolean hasCustomMultipartContract(Class<?> entityClass, Class<?> baseEntityClass,
                                              Class<?> sharedOwner, Class<?> multipartMarker,
                                              Predicate<Method> verifiedSharedMethod) {
        if (entityClass == null || baseEntityClass == null
                || !baseEntityClass.isAssignableFrom(entityClass)) return true;
        try {
            if (multipartMarker != null && multipartMarker.isAssignableFrom(entityClass)) return true;
            Method multipart = publicMethod(entityClass, "isMultipartEntity");
            Method parts = publicMethod(entityClass, "getParts");
            boolean customMultipart = owner(multipart) != owner(publicMethod(baseEntityClass, "isMultipartEntity"));
            boolean customParts = owner(parts) != owner(publicMethod(baseEntityClass, "getParts"));
            if (!customMultipart && !customParts) return false;

            return !(customMultipart && customParts
                    && sharedOwner != null && owner(multipart) == sharedOwner && owner(parts) == sharedOwner
                    && sharedOwner != baseEntityClass && baseEntityClass.isAssignableFrom(sharedOwner)
                    && multipartMarker != null && multipartMarker.isInterface()
                    && verifiedSharedMethod != null
                    && verifiedSharedMethod.test(multipart) && verifiedSharedMethod.test(parts));
        } catch (RuntimeException | LinkageError failure) {
            return true;
        }
    }

    private static Class<?> owner(Method method) {
        return method == null ? null : method.getDeclaringClass();
    }

    private static Method publicMethod(Class<?> type, String name) {
        try {
            return type.getMethod(name);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    public static boolean canAttach(boolean isLivingEntity, boolean hasMultipartContract,
                                    BooleanSupplier multipartCheck) {
        return attachmentDecision(isLivingEntity, hasMultipartContract, multipartCheck)
                == AttachmentDecision.ALLOWED;
    }

    public enum AttachmentDecision {
        ALLOWED, NOT_LIVING, STRUCTURAL_MULTIPART, MISSING_PROBE, RUNTIME_MULTIPART, PROBE_FAILED
    }

    /** Same admission policy, with the reason exposed to diagnostic builds. */
    public static AttachmentDecision attachmentDecision(boolean isLivingEntity, boolean hasMultipartContract,
                                                        BooleanSupplier multipartCheck) {
        if (!isLivingEntity) return AttachmentDecision.NOT_LIVING;
        if (hasMultipartContract) return AttachmentDecision.STRUCTURAL_MULTIPART;
        if (multipartCheck == null) return AttachmentDecision.MISSING_PROBE;
        // Do not invoke a possibly uninitialized subclass contract twice.
        try {
            return multipartCheck.getAsBoolean() ? AttachmentDecision.RUNTIME_MULTIPART : AttachmentDecision.ALLOWED;
        } catch (RuntimeException | LinkageError ignored) {
            return AttachmentDecision.PROBE_FAILED;
        }
    }

    /** Forge's Epic Fight provider factory expects a non-null Supplier. */
    public static <T> Supplier<T> guardedSupplier(
            boolean isLivingEntity, boolean hasMultipartContract,
            BooleanSupplier multipartCheck, Supplier<T> patchFactory) {
        return canAttach(isLivingEntity, hasMultipartContract, multipartCheck) && patchFactory != null
                ? patchFactory : () -> null;
    }

    private AutomaticPatchSafety() {
    }
}
