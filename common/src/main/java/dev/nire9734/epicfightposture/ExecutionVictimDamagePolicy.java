package dev.nire9734.epicfightposture;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Pure attribution precedence and outgoing-attack gate. */
final class ExecutionVictimDamagePolicy {
    static <T> T attacker(T attributedLiving, Supplier<T> projectileOwner) {
        return attributedLiving != null ? attributedLiving : projectileOwner.get();
    }

    static <T> boolean suppress(T damaged, T attacker, boolean sameLevel,
            Predicate<T> protectedVictim, BooleanSupplier confirmedExecutionDamage) {
        return attacker != null && damaged != attacker && sameLevel
                && protectedVictim.test(attacker) && !confirmedExecutionDamage.getAsBoolean();
    }

    private ExecutionVictimDamagePolicy() {}
}
