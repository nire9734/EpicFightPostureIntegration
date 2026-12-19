package dev.nire9734.epicfightposture;

/** Do not block a stop, damping, or a smaller same-axis velocity. */
final class ExecutionVelocityPolicy {
    static boolean addsMotion(double x, double y, double z, double nx, double ny, double nz) {
        return adds(x, nx) || adds(y, ny) || adds(z, nz);
    }

    private static boolean adds(double current, double next) {
        if (!Double.isFinite(current) || !Double.isFinite(next)) return false;
        double epsilon = 1.0E-7D;
        return Math.abs(next) > epsilon && (Math.abs(next) > Math.abs(current) + epsilon
                || (current > epsilon && next < -epsilon) || (current < -epsilon && next > epsilon));
    }

    private ExecutionVelocityPolicy() {}
}
