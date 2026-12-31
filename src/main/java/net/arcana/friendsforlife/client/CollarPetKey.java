package net.arcana.friendsforlife.client;

import net.arcana.friendsforlife.EventHandler;
import net.arcana.friendsforlife.Net;
import net.arcana.friendsforlife.Tags;
import net.arcana.friendsforlife.packets.CollarPetRequestPacket;
import net.arcana.friendsforlife.pets.PetKind;
import net.arcana.friendsforlife.pets.PetKinds;
import net.arcana.friendsforlife.util.CompatComponent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Collar Pet key. Right-clicking a pet with a collar uses the vanilla crosshair, which picks whatever mob is in
 * front (a sheep next to the dog, another horse in the herd). This key looks along the player's line of sight for
 * their own pets only, skipping every other mob, and asks the server to collar the first one it finds, or to
 * take its collar off.
 */
public final class CollarPetKey {
    private static boolean wasDown;

    private CollarPetKey() {
    }

    /** Every client tick. A held key keeps clicking, which would put the collar on and off, so only a new press counts. */
    public static void tick(KeyMapping key) {
        boolean clicked = false;
        while (key.consumeClick()) clicked = true;
        if (clicked && !wasDown) onPressed();
        wasDown = key.isDown();
    }

    private static void onPressed() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) return;

        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getViewVector(1.0F);
        double range = EventHandler.COLLAR_KEY_RANGE;

        // Don't look through walls: stop at the first block in the way
        HitResult blockHit = player.pick(range, 1.0F, false);
        if (blockHit.getType() != HitResult.Type.MISS) {
            range = blockHit.getLocation().distanceTo(eye);
        }

        Vec3 end = eye.add(look.scale(range));
        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, searchBox,
                entity -> !entity.isSpectator() && entity.isPickable()
                        && isCandidate(player, entity),
                range * range);

        if (hit == null) {
            CompatComponent.showOverlay(player, Component.translatable("message.friendsforlife.no_pet_in_sight"));
            return;
        }
        Net.CHANNEL.clientHandle().send(new CollarPetRequestPacket(hit.getEntity().getId()));
    }

    /** {@link EventHandler#isCollarablePetOf}, as far as the client can tell. The server checks the owner again. */
    private static boolean isCandidate(Player player, Entity entity) {
        PetKind kind = PetKinds.of(entity);
        return kind != null && !Tags.isUncollarable(entity) && kind.mayBeOwnedBy(player, entity);
    }
}
