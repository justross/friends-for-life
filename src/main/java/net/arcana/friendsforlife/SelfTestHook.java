 package net.arcana.friendsforlife;

import net.minecraft.server.MinecraftServer;

/**
 * Starts the smoke tests' gameplay checks (src/selftest/.../SelfTests). Those are only in the jar the smoke tests
 * build, and only run when the server is started with -Dfriendsforlife.selftest=true; otherwise this does nothing.
 */
public final class SelfTestHook {
    private SelfTestHook() {
    }

    public static void onServerStarted(MinecraftServer server) {
        if (!Boolean.getBoolean("friendsforlife.selftest")) return;
        try {
            Class.forName("net.arcana.friendsforlife.selftest.SelfTests")
                    .getMethod("run", MinecraftServer.class).invoke(null, server);
        } catch (ReflectiveOperationException e) {
            Init.LOGGER.error("FFL-SELFTEST FAIL setup: couldn't start the self tests", e);
        }
    }
}
