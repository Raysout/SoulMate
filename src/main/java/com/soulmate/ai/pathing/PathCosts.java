package com.soulmate.ai.pathing;

/**
 * Transparent, centralized movement cost table for the 3D A* pathfinder.
 * Costs are ordered so the companion naturally prefers:
 * walking &gt; stepping up / safe drops &gt; doors/gates &gt; jumping gaps &gt; swimming &gt; bridging/breaking/pillaring.
 */
public final class PathCosts {
	public static final double WALK = 1.0;
	public static final double DIAGONAL = 1.41421356;
	public static final double STEP_UP = 1.65;
	public static final double DROP_BASE = 1.20;
	public static final double DROP_PER_BLOCK = 0.35;
	public static final double CLIMB = 1.50;
	public static final double OPEN_DOOR = 1.80;
	public static final double OPEN_GATE = 2.00;
	public static final double JUMP_GAP = 2.40;
	public static final double JUMP_GAP_WIDE = 3.40;
	public static final double ACTIVATE_DOOR = 2.60;
	public static final double SWIM = 2.60;
	public static final double PLACE_BRIDGE = 7.50;
	public static final double BREAK_WALK_BASE = 8.00;
	public static final double PILLAR_UP = 9.00;
	public static final double DESCEND_BREAK_BASE = 6.50;
	public static final double SCAFFOLD_BREAK_COST = 0.35;
	public static final double HAZARD_ADJACENT_PENALTY = 0.80;

	private PathCosts() {
	}
}
