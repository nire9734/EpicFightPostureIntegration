package dev.nire9734.epicfightposture;

/** Opt-in logging only. Never used to authorize, extend or cancel gameplay. */
public final class ExecutionDiagnostics {
    private static final boolean ENABLED = Boolean.getBoolean("efpi.executionDiagnostics");
    private static final boolean EFFECTS = ENABLED || Boolean.getBoolean("efpi.executionEffectDiagnostics");
    private static final boolean GOLEM = ENABLED || Boolean.getBoolean("efpi.golemExecutionDiagnostics");

    public static boolean enabled() { return ENABLED; }
    public static boolean effectsEnabled() { return EFFECTS; }
    public static boolean golemEnabled() { return GOLEM; }

    private ExecutionDiagnostics() {}
}
