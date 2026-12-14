package com.nuvio.vpn.android;

import android.content.Context;
import com.nuvio.vpn.core.OpenVpnDocument;
import com.nuvio.vpn.core.ProfileEnvelope;
import com.nuvio.vpn.core.ProfileImport;
import com.nuvio.vpn.core.ProtectionMode;
import com.nuvio.vpn.core.VpnPreferences;
import com.wireguard.crypto.KeyPair;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * For VPN providers the app signs in to itself (PIA): saves the WireGuard profile it was given
 * under a fixed id, through the same validation, encryption and selection as an imported file.
 * Call from a background thread.
 */
public final class ProviderProfiles {
    private ProviderProfiles() { }

    /** A fresh WireGuard key pair: {private, public}, base64. */
    public static String[] newKeyPair() {
        KeyPair pair = new KeyPair();
        return new String[] { pair.getPrivateKey().toBase64(), pair.getPublicKey().toBase64() };
    }

    /** Saves (or replaces) [config] as profile [id], named [name]. */
    public static void saveWireGuard(Context context, String id, String name, String config) throws Exception {
        Context app = context.getApplicationContext();
        byte[] bytes = config.getBytes(StandardCharsets.UTF_8);
        try (ProfileImport.Candidate candidate = OpenVpnDocument.read(new ByteArrayInputStream(bytes), ProfileImport.Protocol.WIREGUARD)) {
            WireGuardProfiles.parse(candidate);
            new AndroidProfileStore(app).save(id, name, candidate);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
        // A replaced profile that is in use reconnects with the new keys.
        VpnConnectionService.settingsChanged(app, false);
    }

    /**
     * Chooses profile [id] with [mode] ("APP_WIDE", "HTTP_HTTPS", "HTTP_ONLY"). May show Android's
     * VPN permission prompt for the whole-app mode.
     */
    public static void select(Context context, String id, String mode) throws Exception {
        Context app = context.getApplicationContext();
        AndroidVpnSettings settings = new AndroidVpnSettings(app, VpnPlaybackProtection.activeUserProfile());
        try (ProfileEnvelope.Opened ignored = new AndroidProfileStore(app).open(id)) {
            settings.selectProfile(id);
        }
        settings.saveMode(ProtectionMode.valueOf(mode));
        VpnConnectionService.settingsChanged(app, true);
    }

    /** Turns VPN protection off, keeping the profile. */
    public static void turnOff(Context context) throws Exception {
        Context app = context.getApplicationContext();
        AndroidVpnSettings settings = new AndroidVpnSettings(app, VpnPlaybackProtection.activeUserProfile());
        settings.saveMode(ProtectionMode.OFF);
        VpnConnectionService.settingsChanged(app, false);
    }

    /** Whether [id] is the chosen profile and protection is on. */
    public static boolean isActive(Context context, String id) {
        try {
            VpnPreferences value = new AndroidVpnSettings(context.getApplicationContext(), VpnPlaybackProtection.activeUserProfile()).read();
            return value.getMode() != ProtectionMode.OFF && id.equals(value.getSelectedProfileId());
        } catch (Exception e) {
            return false;
        }
    }

    /** The protection mode's name ("OFF", "APP_WIDE", ...). */
    public static String mode(Context context) {
        try {
            return new AndroidVpnSettings(context.getApplicationContext(), VpnPlaybackProtection.activeUserProfile()).read().getMode().name();
        } catch (Exception e) {
            return ProtectionMode.OFF.name();
        }
    }

    /** Removes profile [id], clearing it first wherever it is chosen. */
    public static void remove(Context context, String id) throws Exception {
        Context app = context.getApplicationContext();
        AndroidProfileStore store = new AndroidProfileStore(app);
        new AndroidVpnSettings(app, VpnPlaybackProtection.activeUserProfile()).forgetVpn(id);
        VpnConnectionService.settingsChanged(app);
        try { store.delete(id); } catch (java.io.IOException alreadyGone) { /* nothing to remove */ }
    }
}
