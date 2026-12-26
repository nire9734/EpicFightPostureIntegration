package dev.nire9734.epicfightposture;

/**
 * Network compatibility epoch shared by both loaders. NeoForge prints it
 * verbatim on its mismatch screen, naming the first mod version in the epoch.
 * Update when the wire format or another synchronized contract changes,
 * including Epic Fight's animation registry. Compatible releases keep it
 * unchanged; the wording does not promise compatibility across future epochs.
 */
public final class NetworkProtocol {
    public static final String VERSION = "mod 3.5.0 (RUNTIME.4) or later";

    private NetworkProtocol() {
    }
}
