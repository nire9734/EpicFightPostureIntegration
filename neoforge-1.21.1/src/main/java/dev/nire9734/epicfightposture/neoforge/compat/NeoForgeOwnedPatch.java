package dev.nire9734.epicfightposture.neoforge.compat;

import dev.nire9734.epicfightposture.PatchInitialization;

/** Implemented only by EFPI's final lightweight patch classes. */
public interface NeoForgeOwnedPatch {
    PatchInitialization initialization();
    NeoForgeRigContract.Proof rigProof();
}
