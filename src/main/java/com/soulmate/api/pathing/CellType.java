package com.soulmate.api.pathing;

/**
 * High-level terrain classification for a single voxel in the 3D A* navigation engine.
 */
public enum CellType {
	/** Freely passable (air, tall grass, flowers, torches, open doors/gates). */
	AIR,
	/** Full solid block (walkable on top; may be breakable depending on {@link TerrainView#breakCostAt}). */
	SOLID,
	/** Water (swimmable, higher movement cost than dry land). */
	WATER,
	/** Hazardous block (lava, fire, campfire, cactus, berry bush, magma, void) — never step into. */
	HAZARD,
	/** Fence or wall (1.5-block tall collision; cannot step up over). */
	FENCE,
	/** Closed wooden/hand-openable door (open, walk through, close behind). */
	WOODEN_DOOR,
	/** Closed fence gate (open, walk through, close behind). */
	FENCE_GATE,
	/** Closed redstone-only door (e.g. iron door); passable only if a nearby button or lever exists. */
	IRON_DOOR,
	/** Climbable ladder or vine. */
	CLIMBABLE;

	public boolean isFreelyPassable() {
		return this == AIR || this == CLIMBABLE;
	}

	public boolean isSolidFloor() {
		return this == SOLID;
	}

	public boolean isDoorOrGate() {
		return this == WOODEN_DOOR || this == FENCE_GATE || this == IRON_DOOR;
	}
}
