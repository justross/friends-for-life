//? if <1.21.10 {
package net.arcana.friendsforlife.compat;

import net.arcana.friendsforlife.Init;
import net.arcana.friendsforlife.accessors.StatefulPetDecorator;
import net.arcana.friendsforlife.pets.PetKind;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

/**
 * Mobs that a small add-on mod makes tamable without them being TamableAnimals. The add-ons are found by the methods
 * they add to the mob's class, so none of them is needed to build or run. Without its add-on the mob isn't a pet, and
 * if an add-on changes, only its own mob stops being one.
 */
public final class AddonPetKind implements PetKind {
    public static List<PetKind> all() {
        return List.of(
                // Clutter with Tameable Mossbloom, WilderNature with Tameable Minisheep
                new AddonPetKind("clutter:mossbloom", null, "setOwnerUUID", null),
                new AddonPetKind("wildernature:minisheep", null, "setOwnerUUID", null),
                // Ribbits with Tameable Ribbits
                new AddonPetKind("ribbits:ribbit", "tameableribbits$getOwnerUUID", "tameableribbits$setOwnerUUID",
                        "tameableribbits$setSitting"));
    }

    private final String typeId;
    /** Null if the add-on makes the mob an OwnableEntity */
    @Nullable
    private final String getOwner;
    private final String setOwner;
    @Nullable
    private final String setSitting;

    /** The add-on's methods, looked up on the first mob of the type */
    private boolean resolved;
    private Method getter, setter, sitter;

    private AddonPetKind(String typeId, @Nullable String getOwner, String setOwner, @Nullable String setSitting) {
        this.typeId = typeId;
        this.getOwner = getOwner;
        this.setOwner = setOwner;
        this.setSitting = setSitting;
    }

    @Override
    public boolean matches(Entity entity) {
        if (!(entity instanceof StatefulPetDecorator) || !EntityType.getKey(entity.getType()).toString().equals(typeId)) return false;
        resolve(entity);
        return setter != null;
    }

    private synchronized void resolve(Entity entity) {
        if (resolved) return;
        resolved = true;
        if (getOwner == null && !(entity instanceof OwnableEntity)) return; // the add-on isn't installed
        try {
            if (getOwner != null) getter = find(entity.getClass(), getOwner);
            if (setSitting != null) sitter = find(entity.getClass(), setSitting, boolean.class);
            setter = find(entity.getClass(), setOwner, UUID.class);
        } catch (NoSuchMethodException | RuntimeException e) {
            Init.LOGGER.info("{} can't be collared: {} (its taming add-on is missing or has changed)", typeId, e.toString());
        }
    }

    private static Method find(Class<?> type, String name, Class<?>... parameters) throws NoSuchMethodException {
        for (Class<?> c = type; c != null && c != Entity.class; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                if (method.getName().equals(name) && java.util.Arrays.equals(method.getParameterTypes(), parameters)) {
                    method.setAccessible(true);
                    return method;
                }
            }
        }
        throw new NoSuchMethodException(name);
    }

    @Nullable
    private Object call(Method method, Entity entity, Object... arguments) {
        try {
            return method.invoke(entity, arguments);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("Calling " + method.getName() + " on " + typeId + " failed", e);
        }
    }

    @Override
    public boolean isOwnedBy(Player player, Entity entity) {
        Object owner = getter != null ? call(getter, entity) : ((OwnableEntity) entity).getOwnerUUID();
        return player.getUUID().equals(owner);
    }

    /** Not every add-on tells the client */
    @Override
    public boolean mayBeOwnedBy(Player player, Entity entity) {
        return true;
    }

    @Override
    public void setOwner(Entity entity, @Nullable ServerPlayer owner) {
        call(setter, entity, owner != null ? owner.getUUID() : null);
        onSummoned(entity); // not left sitting where the new owner can't tell it to stand
    }

    @Override
    public void onSummoned(Entity entity) {
        if (sitter != null) call(sitter, entity, false);
    }

    /** Sitting is the only thing that keeps it from going back to its owner */
    @Override
    public void onSentHome(Entity entity) {
        if (sitter != null) call(sitter, entity, true);
    }
}
//?}
