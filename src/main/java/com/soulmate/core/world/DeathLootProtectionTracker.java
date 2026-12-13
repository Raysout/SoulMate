package com.soulmate.core.world;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tracks recently deceased players' drop zones and freshly spawned death {@link ItemEntity} UUIDs
 * so other players' companions never vacuum up another player's death loot.
 * (In vanilla MC, {@code Inventory.dropAll()} drops items with {@code includeThrowerName = false},
 * leaving {@code ItemEntity.getOwner() == null}.)
 */
public final class DeathLootProtectionTracker {
	public static final long DEFAULT_TTL_TICKS = 6000L;
	private static final double ZONE_RADIUS_SQ = 5.0 * 5.0;

	private record DeathZone(
			String dimensionId,
			double x,
			double y,
			double z,
			UUID victimUuid,
			long expiresAtGameTime) {
	}

	private record ProtectedDrop(UUID victimUuid, long expiresAtGameTime) {
	}

	private static final List<DeathZone> DEATH_ZONES = new CopyOnWriteArrayList<>();
	private static final Map<UUID, ProtectedDrop> PROTECTED_DROPS = new ConcurrentHashMap<>();

	private DeathLootProtectionTracker() {
	}

	public static void onPlayerDeath(ServerPlayer victim) {
		if (victim == null || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		String dimId = level.dimension().identifier().toString();
		UUID victimUuid = victim.getUUID();
		recordDeathZone(dimId, victim.getX(), victim.getY(), victim.getZ(), victimUuid, now, DEFAULT_TTL_TICKS);

		// Also tag freshly spawned ownerless ItemEntities at the death site in case water/explosions carry them away
		AABB box = victim.getBoundingBox().inflate(4.5);
		List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, box,
				item -> item.isAlive() && item.getAge() <= 2 && item.getOwner() == null);
		for (int i = 0; i < drops.size(); i++) {
			recordProtectedDrop(drops.get(i).getUUID(), victimUuid, now, DEFAULT_TTL_TICKS);
		}
	}

	public static void recordDeathZone(
			String dimensionId, double x, double y, double z, UUID victimUuid, long now, long ttlTicks) {
		if (dimensionId == null || victimUuid == null) {
			return;
		}
		pruneExpired(now);
		DEATH_ZONES.add(new DeathZone(dimensionId, x, y, z, victimUuid, now + Math.max(1L, ttlTicks)));
	}

	public static void recordProtectedDrop(UUID itemUuid, UUID victimUuid, long now, long ttlTicks) {
		if (itemUuid == null || victimUuid == null) {
			return;
		}
		PROTECTED_DROPS.put(itemUuid, new ProtectedDrop(victimUuid, now + Math.max(1L, ttlTicks)));
	}

	/**
	 * Returns {@code true} if the item belongs to another player's recent death and must NOT be picked up
	 * by a companion owned by {@code companionOwnerUuid}.
	 */
	public static boolean isProtectedFromCompanion(
			UUID companionOwnerUuid,
			UUID itemUuid,
			String dimensionId,
			double itemX,
			double itemY,
			double itemZ,
			long now) {
		if (itemUuid != null) {
			ProtectedDrop drop = PROTECTED_DROPS.get(itemUuid);
			if (drop != null) {
				if (now > drop.expiresAtGameTime()) {
					PROTECTED_DROPS.remove(itemUuid, drop);
				} else if (companionOwnerUuid == null || !companionOwnerUuid.equals(drop.victimUuid())) {
					return true;
				}
			}
		}
		if (dimensionId == null || DEATH_ZONES.isEmpty()) {
			return false;
		}
		boolean anyExpired = false;
		for (DeathZone zone : DEATH_ZONES) {
			if (now > zone.expiresAtGameTime()) {
				anyExpired = true;
				continue;
			}
			if (!dimensionId.equals(zone.dimensionId())) {
				continue;
			}
			if (companionOwnerUuid != null && companionOwnerUuid.equals(zone.victimUuid())) {
				continue;
			}
			double dx = itemX - zone.x();
			double dy = itemY - zone.y();
			double dz = itemZ - zone.z();
			if (dx * dx + dy * dy + dz * dz <= ZONE_RADIUS_SQ) {
				return true;
			}
		}
		if (anyExpired) {
			pruneExpired(now);
		}
		return false;
	}

	private static void pruneExpired(long now) {
		DEATH_ZONES.removeIf(zone -> now > zone.expiresAtGameTime());
		Iterator<Map.Entry<UUID, ProtectedDrop>> it = PROTECTED_DROPS.entrySet().iterator();
		while (it.hasNext()) {
			if (now > it.next().getValue().expiresAtGameTime()) {
				it.remove();
			}
		}
	}

	public static void clearAll() {
		DEATH_ZONES.clear();
		PROTECTED_DROPS.clear();
	}
}
