package com.soulmate.ai.pathing;

import com.soulmate.ai.bt.leaf.FollowOwnerNode;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.pathing.CellType;
import com.soulmate.api.pathing.MoveStep;
import com.soulmate.api.pathing.MovementRule;
import com.soulmate.api.pathing.PathCapabilities;
import com.soulmate.api.pathing.PathResult;
import com.soulmate.core.brain.GazeController;
import com.soulmate.core.pathing.CompanionSwimController;
import com.soulmate.core.pathing.TravelStepHandler;
import com.soulmate.registry.MovementRuleRegistry;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AStarPathfinderTest {
	@Test
	void flatWalkAndDiagonalShortestPath() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(10, 10);
		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(0, 1, 0), AStarPathfinder.Goal.exact(5, 1, 5), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertEquals(5, res.steps().size(), "Diagonal across open 5x5 should take 5 steps");
		assertTrue(res.steps().stream().allMatch(s -> s.kind() == MoveStep.Kind.DIAGONAL));
		assertPathNeverTouchesHazard(terrain, res);
	}

	@Test
	void walksAroundWallWithSideOpening() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 7);
		// 2-block-tall wall at x=4 from z=0..4, leaving z=5..6 open
		terrain.fillBox(4, 1, 0, 4, 2, 4, CellType.SOLID);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(7, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.z() >= 5), "Must detour through z>=5 opening");
		assertTrue(res.steps().stream().noneMatch(s -> s.x() == 4 && s.z() <= 4));
	}

	@Test
	void escapesUShapedTrapAroundWall() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(10, 9);
		String[] wall = {
				"..........",
				"..........",
				"..#####...",
				"......#...",
				"......#...",
				"......#...",
				"..#####...",
				"..........",
				".........."
		};
		terrain.applyAsciiLayer(1, wall).applyAsciiLayer(2, wall);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(4, 1, 4), AStarPathfinder.Goal.exact(8, 1, 4), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound(), "Must escape U-shaped pocket by walking left then around");
		assertTrue(res.steps().stream().anyMatch(s -> s.x() <= 1));
	}

	@Test
	void forbidsDiagonalCornerClippingBetweenDiagonalWalls() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(5, 5);
		// Diagonal pinch: walls at (2, z=1) and (1, z=2) block direct diagonal (1,1)->(2,2)
		terrain.fillBox(2, 1, 1, 2, 2, 1, CellType.SOLID);
		terrain.fillBox(1, 1, 2, 1, 2, 2, CellType.SOLID);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(2, 1, 2), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().size() > 1, "Must NOT clip diagonally between two touching wall corners");
	}

	@Test
	void climbsSteppedHillUpMultipleLevels() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(8, 3);
		terrain.fillBox(2, 1, 0, 7, 1, 2, CellType.SOLID);
		terrain.fillBox(4, 2, 0, 7, 2, 2, CellType.SOLID);
		terrain.fillBox(6, 3, 0, 7, 3, 2, CellType.SOLID);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(0, 1, 1), AStarPathfinder.Goal.exact(7, 4, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		long stepUps = res.steps().stream().filter(s -> s.kind() == MoveStep.Kind.STEP_UP).count();
		assertEquals(3, stepUps, "Must climb 3 ledges using STEP_UP");
	}

	@Test
	void avoidsTwoBlockSheerWallAndFindsStairDetour() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(8, 6);
		// Platform at y=2 (feet y=3) across x=4..7
		terrain.fillBox(4, 1, 0, 7, 2, 5, CellType.SOLID);
		// Only a 1-block stair step at (3, y=1, z=4) leads up
		terrain.set(3, 1, 4, CellType.SOLID);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(6, 3, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.x() == 3 && s.y() == 2 && s.z() == 4),
				"Must detour to the stair step instead of jumping a 2-block sheer wall");
	}

	@Test
	void dropsDownSafelyUpToThreeBlocks() {
		TestGridTerrain terrain = new TestGridTerrain(-1, 8, -2, 8, -1, 4);
		terrain.fillBox(0, 4, 0, 3, 4, 2, CellType.SOLID); // High ledge (feet y=5)
		terrain.fillBox(4, 1, 0, 7, 1, 2, CellType.SOLID); // Lower floor (feet y=2 -> 3-block safe drop)

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 5, 1), AStarPathfinder.Goal.exact(6, 2, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.DROP_DOWN && s.y() == 2));
	}

	@Test
	void forbidsUnsafeFourBlockCliffDropAndTakesSafeDetour() {
		TestGridTerrain terrain = new TestGridTerrain(-1, 9, -2, 10, -1, 7);
		terrain.fillBox(0, 5, 0, 3, 5, 5, CellType.SOLID); // High cliff (feet y=6)
		terrain.fillBox(4, 1, 0, 8, 1, 5, CellType.SOLID); // Floor 4 blocks lower (feet y=2 -> unsafe!)
		// Safe intermediate terrace at z=4 (y=3 -> feet y=4: 2-block drop then 2-block drop!)
		terrain.set(4, 3, 4, CellType.SOLID);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 6, 1), AStarPathfinder.Goal.exact(7, 2, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.x() == 4 && s.y() == 4 && s.z() == 4),
				"Must use intermediate safe ledge rather than taking fall damage off 4-block cliff");
	}

	@Test
	void jumpsAcrossOneBlockGapWithClearHeadroom() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(8, 3);
		// Carve 1-block gap at x=3 across entire z
		terrain.fillBox(3, 0, 0, 3, 0, 2, CellType.AIR);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(6, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.JUMP_GAP && s.x() == 4));
	}

	@Test
	void forbidsJumpGapUnderLowCeilingAndTakesDetour() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(8, 5);
		terrain.fillBox(3, 0, 0, 3, 0, 4, CellType.AIR); // 1-block gap across z=0..4
		// Low ceiling at y=3 (2 blocks above feet) blocks jumping at z=0..2, leaving z=3..4 open sky
		terrain.fillBox(2, 3, 0, 4, 3, 2, CellType.SOLID);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(6, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.JUMP_GAP && s.z() >= 3),
				"Must NOT jump under low ceiling; must move to open-sky section");
	}

	@Test
	void jumpsAcrossTwoBlockTreetopGapAndForbidsThreeBlockChasmWithoutBlocks() {
		TestGridTerrain twoBlockGap = TestGridTerrain.flatFloor(9, 3);
		twoBlockGap.fillBox(3, 0, 0, 4, 0, 2, CellType.AIR); // 2-block treetop/ravine gap

		PathResult jumped = AStarPathfinder.findPath(
				twoBlockGap, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(7, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(jumped.isFound(), "Must parkour-jump across a safe 2-block gap");
		assertTrue(jumped.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.JUMP_GAP && s.x() == 5));

		TestGridTerrain threeBlockChasm = TestGridTerrain.flatFloor(10, 3);
		threeBlockChasm.fillBox(3, 0, 0, 5, 0, 2, CellType.AIR); // 3-block wide chasm -> unreachable without blocks
		PathResult blocked = AStarPathfinder.findPath(
				threeBlockChasm, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(8, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertEquals(PathResult.Status.UNREACHABLE, blocked.status());
	}

	@Test
	void forbidsSqueezingThroughOneBlockLowTunnel() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(7, 3);
		// Block at y=2 (head height) across x=3 leaves only 1-block gap at y=1
		terrain.fillBox(3, 2, 0, 3, 2, 2, CellType.SOLID);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(5, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertEquals(PathResult.Status.UNREACHABLE, res.status(), "2-block tall companion cannot squeeze through 1-block slot");
	}

	@Test
	void prefersDryBridgeOverWaterAndSwimsWhenNoBridgeExists() {
		TestGridTerrain withBridge = TestGridTerrain.flatFloor(9, 6);
		withBridge.fillBox(4, 0, 0, 4, 1, 5, CellType.WATER);
		withBridge.set(4, 0, 3, CellType.SOLID);
		withBridge.set(4, 1, 3, CellType.AIR); // Dry bridge at z=3

		PathResult bridged = AStarPathfinder.findPath(
				withBridge, new BlockPos3i(1, 1, 2), AStarPathfinder.Goal.exact(7, 1, 2), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(bridged.isFound());
		assertTrue(bridged.steps().stream().anyMatch(s -> s.x() == 4 && s.z() == 3),
				"Must prefer nearby dry bridge over swimming");

		TestGridTerrain riverOnly = TestGridTerrain.flatFloor(9, 3);
		riverOnly.fillBox(3, 0, 0, 5, 1, 2, CellType.WATER); // 3-block wide river, no bridge
		PathResult swam = AStarPathfinder.findPath(
				riverOnly, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(7, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(swam.isFound());
		assertTrue(swam.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.SWIM));
	}

	@Test
	void avoidsLavaAndCactusHazardsCompletely() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 6);
		// Lava river across z=0..3, safe dry crossing at z=4..5
		terrain.fillBox(4, 0, 0, 4, 0, 3, CellType.HAZARD);
		terrain.fillBox(4, 1, 0, 4, 1, 3, CellType.HAZARD);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(7, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertPathNeverTouchesHazard(terrain, res);
		assertTrue(res.steps().stream().anyMatch(s -> s.z() >= 4));
	}

	@Test
	void respectsFenceHeightAndUsesFenceGate() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 5);
		terrain.fillBox(4, 1, 0, 4, 1, 4, CellType.FENCE);
		terrain.set(4, 1, 3, CellType.FENCE_GATE); // Closed fence gate at z=3

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(7, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.OPEN_GATE
				&& s.interactPos().equals(new BlockPos3i(4, 1, 3))),
				"Must go through fence gate (and NOT climb over fence)");
	}

	@Test
	void opensWoodenDoorToPassThrough() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(8, 5);
		terrain.fillBox(4, 1, 0, 4, 2, 4, CellType.SOLID);
		terrain.set(4, 1, 2, CellType.WOODEN_DOOR);
		terrain.set(4, 2, 2, CellType.WOODEN_DOOR);

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 2), AStarPathfinder.Goal.exact(6, 1, 2), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound());
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.OPEN_DOOR
				&& s.interactPos().equals(new BlockPos3i(4, 1, 2))));
	}

	@Test
	void opensIronDoorWithButtonOrLeverAndRejectsLockedIronDoor() {
		TestGridTerrain locked = TestGridTerrain.flatFloor(8, 5);
		locked.fillBox(4, 1, 0, 4, 2, 4, CellType.SOLID);
		locked.set(4, 1, 2, CellType.IRON_DOOR);
		locked.set(4, 2, 2, CellType.IRON_DOOR);

		PathResult lockedRes = AStarPathfinder.findPath(
				locked, new BlockPos3i(1, 1, 2), AStarPathfinder.Goal.exact(6, 1, 2), PathCapabilities.NON_DESTRUCTIVE);
		assertEquals(PathResult.Status.UNREACHABLE, lockedRes.status(),
				"Iron door without button/lever must be unreachable");

		BlockPos3i buttonPos = new BlockPos3i(3, 2, 1);
		locked.setIronDoorWithActivator(4, 1, 2, buttonPos);
		PathResult unlockedRes = AStarPathfinder.findPath(
				locked, new BlockPos3i(1, 1, 2), AStarPathfinder.Goal.exact(6, 1, 2), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(unlockedRes.isFound(), "Iron door with adjacent button/lever must be traversable");
		assertTrue(unlockedRes.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.ACTIVATE_DOOR
				&& buttonPos.equals(s.interactPos())
				&& new BlockPos3i(4, 1, 2).equals(s.secondaryPos())));
	}

	@Test
	void bridgesOverTwoBlockLavaPitWhenCarryingPlaceableBlocks() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(8, 3);
		terrain.fillBox(3, 0, 0, 4, 0, 2, CellType.HAZARD); // 2-block wide lava pit at y=0

		PathResult noBlocks = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(6, 1, 1),
				PathCapabilities.NON_DESTRUCTIVE.withPlaceBlocks(0));
		assertEquals(PathResult.Status.UNREACHABLE, noBlocks.status());

		PathResult withBlocks = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(6, 1, 1),
				PathCapabilities.NON_DESTRUCTIVE.withPlaceBlocks(4));
		assertTrue(withBlocks.isFound(), "Must bridge 2-block lava pit using PLACE_BRIDGE when carrying blocks");
		long bridgeSteps = withBlocks.steps().stream().filter(s -> s.kind() == MoveStep.Kind.PLACE_BRIDGE).count();
		assertEquals(2, bridgeSteps);
	}

	@Test
	void pillarsUpTwoBlockWallWhenCarryingBlocksAndRespectsBlockCount() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(7, 3);
		terrain.fillBox(4, 1, 0, 6, 2, 2, CellType.SOLID); // 2-block sheer wall (feet y=3)

		PathResult onlyOneBlock = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(5, 3, 1),
				PathCapabilities.NON_DESTRUCTIVE.withPlaceBlocks(1));
		assertTrue(onlyOneBlock.isFound(), "1 pillar block + 1 STEP_UP climbs a 2-block wall");
		assertEquals(1, onlyOneBlock.steps().stream().filter(s -> s.kind() == MoveStep.Kind.PILLAR_UP).count());

		// 3-block sheer wall needs 2 pillar blocks (+ 1 STEP_UP): 1 block must be insufficient, 2 blocks succeeds!
		terrain.fillBox(4, 3, 0, 6, 3, 2, CellType.SOLID); // feet y=4
		PathResult insufficient = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(5, 4, 1),
				PathCapabilities.NON_DESTRUCTIVE.withPlaceBlocks(1));
		assertEquals(PathResult.Status.UNREACHABLE, insufficient.status());

		PathResult enough = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(5, 4, 1),
				PathCapabilities.NON_DESTRUCTIVE.withPlaceBlocks(2));
		assertTrue(enough.isFound());
		assertEquals(2, enough.steps().stream().filter(s -> s.kind() == MoveStep.Kind.PILLAR_UP).count());
	}

	@Test
	void breaksThroughBreakableTerrainWhenBlockedAndPrefersWalkAroundWhenAvailable() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(8, 5);
		// Breakable dirt wall across entire z=0..4 at x=4
		for (int z = 0; z <= 4; z++) {
			terrain.setBreakable(4, 1, z, 1.5);
			terrain.setBreakable(4, 2, z, 1.5);
		}

		PathResult dug = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 2), AStarPathfinder.Goal.exact(6, 1, 2), PathCapabilities.FULL_DEFAULT);
		assertTrue(dug.isFound());
		assertTrue(dug.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.BREAK_WALK));

		// Now open a 2-block free doorway at z=4 -> A* must walk around instead of breaking!
		terrain.set(4, 1, 4, CellType.AIR).set(4, 2, 4, CellType.AIR);
		PathResult walkedAround = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 2), AStarPathfinder.Goal.exact(6, 1, 2), PathCapabilities.FULL_DEFAULT);
		assertTrue(walkedAround.isFound());
		assertFalse(walkedAround.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.BREAK_WALK),
				"Must prefer cheap walk-around over breaking blocks");
	}

	@Test
	void detectsUnreachableSealedCaveAndRooftopQuickly() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 9);
		// Sealed stone box enclosing (2..5, y=1..3, z=2..5) with solid roof at y=4
		terrain.fillBox(2, 1, 2, 5, 4, 5, CellType.SOLID);
		terrain.fillBox(3, 1, 3, 4, 2, 4, CellType.AIR); // Hollow cave inside

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(3, 1, 3), AStarPathfinder.Goal.exact(3, 5, 3), PathCapabilities.NON_DESTRUCTIVE);
		assertEquals(PathResult.Status.UNREACHABLE, res.status());
		assertTrue(res.expandedNodes() < 40, "Sealed cave must terminate immediately, expanded=" + res.expandedNodes());
	}

	@Test
	void budgetedMultiTickJobMatchesOneShotAndHandlesEyeReachGoal() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(12, 8);
		terrain.fillBox(5, 1, 0, 5, 2, 5, CellType.SOLID); // Wall forcing detour around z=6
		// Overhead tree log at (9, y=5, z=2) — reachable from eyeY (y+1.62) when standing near (9, 1, 2)
		AStarPathfinder.Goal treeLogGoal = AStarPathfinder.Goal.blockReach(9, 5, 2, 4.6, false, true);

		PathResult oneShot = AStarPathfinder.findPath(
				terrain, new BlockPos3i(1, 1, 2), treeLogGoal, PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(oneShot.isFound());

		AStarPathfinder.BudgetedJob job = new AStarPathfinder.BudgetedJob(
				terrain, new BlockPos3i(1, 1, 2), treeLogGoal, PathCapabilities.NON_DESTRUCTIVE);
		PathResult stepped = null;
		int ticks = 0;
		while (!job.isFinished() && ticks < 40) {
			stepped = job.step(16); // Strict tiny budget per tick
			ticks++;
		}
		assertTrue(stepped != null && stepped.isFound());
		assertTrue(ticks > 1, "Should have spanned multiple budgeted ticks");
		assertEquals(oneShot.steps().size(), stepped.steps().size());
	}

	@Test
	void escapesTwoBlockDeepPitByDiggingStairWhenNoBlocksInBag() {
		// Exact reproduction of digging a 2-block-deep dirt hole and having 0 placeable blocks left
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 9);
		// Solid ground from y=0..2 (surface feet at y=3), with a 1x1x2 pit carved at (4, 1..2, 4)
		for (int x = 0; x < 9; x++) {
			for (int z = 0; z < 9; z++) {
				terrain.setBreakable(x, 1, z, 1.5);
				terrain.setBreakable(x, 2, z, 1.5);
			}
		}
		terrain.set(4, 1, 4, CellType.AIR);
		terrain.set(4, 2, 4, CellType.AIR);

		PathCapabilities noPlaceBlocks = PathCapabilities.FULL_DEFAULT.withPlaceBlocks(0);
		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(4, 1, 4), AStarPathfinder.Goal.near(7, 3, 4, 1.5), noPlaceBlocks);
		assertTrue(res.isFound(), "Must dig a stair out of a 2-block-deep pit when carrying 0 blocks");
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.BREAK_WALK && s.y() == 2),
				"Must emit a step-up BREAK_WALK to y=2 to form a stair");
		assertTrue(res.steps().stream().anyMatch(s -> s.y() == 3),
				"Must reach the surface at y=3");
	}

	@Test
	void escapesPitWithOverhangCeilingBlockAboveHead() {
		// 1-block-deep stone pit at (3, 1, 3) with unbreakable walls and a single breakable dirt overhang directly above head at (3, 3, 3)
		TestGridTerrain terrain = TestGridTerrain.flatFloor(7, 7);
		terrain.fillBox(0, 1, 0, 6, 1, 6, CellType.SOLID);
		terrain.set(3, 1, 3, CellType.AIR);
		terrain.setBreakable(3, 3, 3, 1.5); // Overhang blocking normal STEP_UP

		PathCapabilities noPlaceBlocks = PathCapabilities.FULL_DEFAULT.withPlaceBlocks(0);
		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(3, 1, 3), AStarPathfinder.Goal.exact(5, 2, 3), noPlaceBlocks);
		assertTrue(res.isFound(), "Must break the overhead block at (3,3,3) and step out of the pit");
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.BREAK_WALK
				&& new BlockPos3i(3, 3, 3).equals(s.interactPos())),
				"First break target must clear the overhang directly above head");
	}

	@Test
	void pillarsUpThroughTreeLeavesToReachHighLog() {
		// 7-block-tall tree trunk at (4, 1..7, 4) with a canopy of soft leaves (breakCost=0.5) at y=4..6
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 9);
		for (int y = 1; y <= 7; y++) {
			terrain.set(4, y, 4, CellType.SOLID);
		}
		// Thick leaf canopy at y=3..5 directly above the companion standing beside the trunk at (3, 1, 4)
		for (int x = 2; x <= 6; x++) {
			for (int z = 2; z <= 6; z++) {
				if (x == 4 && z == 4) {
					continue;
				}
				terrain.setBreakable(x, 3, z, 0.5);
				terrain.setBreakable(x, 4, z, 0.5);
				terrain.setBreakable(x, 5, z, 0.5);
			}
		}

		PathCapabilities caps = PathCapabilities.FULL_DEFAULT.withPlaceBlocks(3);
		AStarPathfinder.Goal topLogGoal = AStarPathfinder.Goal.blockReach(4, 7, 4, 4.8, false, true);
		PathResult res = AStarPathfinder.findPath(terrain, new BlockPos3i(3, 1, 4), topLogGoal, caps);

		assertTrue(res.isFound(), "Companion with 3 scaffold blocks must pillar up through canopy leaves to reach y=7 log");
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.PILLAR_UP),
				"Must emit PILLAR_UP to gain height for the high log");
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.PILLAR_UP && s.secondaryPos() != null),
				"Must record overhead canopy leaf break target in secondaryPos during PILLAR_UP");
	}

	@Test
	void descendsFiveBlockPillarByBreakingBlocksBeneathWithoutFallDamage() {
		// 5-block tall breakable dirt column at (4, 1..5, 4); companion starts on top at (4, 6, 4)
		// Dropping 5 blocks straight down exceeds maxDropHeight=3 (fall damage), so A* must DESCEND_BREAK!
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 9);
		for (int y = 1; y <= 5; y++) {
			terrain.setBreakable(4, y, 4, 1.8);
		}

		PathCapabilities caps = PathCapabilities.FULL_DEFAULT.withPlaceBlocks(0);
		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(4, 6, 4), AStarPathfinder.Goal.exact(7, 1, 4), caps);

		assertTrue(res.isFound(), "Must find safe vertical descent from 5-block pillar");
		long descendCount = res.steps().stream().filter(s -> s.kind() == MoveStep.Kind.DESCEND_BREAK).count();
		assertTrue(descendCount >= 2, "Must break at least 2 blocks beneath feet so remaining drop <= 3, got " + descendCount);
		// Verify no single step drops more than maxDropHeight (3)
		int prevY = 6;
		for (MoveStep step : res.steps()) {
			assertTrue(prevY - step.y() <= caps.maxDropHeight(),
					"Step dropped " + (prevY - step.y()) + " blocks (fall damage!): " + step);
			prevY = step.y();
		}
	}

	@Test
	void forbidsDescendBreakIntoLavaOrBottomlessChasm() {
		// Companion on a 1-block breakable dirt slab at (4, 6, 4) over a lava pool at y=1 (5-block drop into lava)
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 9);
		terrain.setBreakable(4, 5, 4, 1.5);
		terrain.set(4, 1, 4, CellType.HAZARD);

		PathCapabilities caps = PathCapabilities.FULL_DEFAULT.withPlaceBlocks(0);
		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(4, 6, 4), AStarPathfinder.Goal.exact(7, 1, 4), caps);

		assertEquals(PathResult.Status.UNREACHABLE, res.status(),
				"Must NEVER emit DESCEND_BREAK over lava or a >maxDropHeight chasm");
	}

	@Test
	void prefersDismantlingOwnScaffoldOverNaturalTerrain() {
		// 4-block pillar of companion's own scaffold (discounted breakCost = 0.35) at (4, 1..4, 4), feet at y=5
		TestGridTerrain terrain = TestGridTerrain.flatFloor(9, 9);
		for (int y = 1; y <= 4; y++) {
			terrain.setBreakable(4, y, 4, PathCosts.SCAFFOLD_BREAK_COST);
		}

		PathCapabilities caps = PathCapabilities.FULL_DEFAULT.withPlaceBlocks(0);
		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(4, 5, 4), AStarPathfinder.Goal.exact(7, 1, 4), caps);

		assertTrue(res.isFound());
		long descendCount = res.steps().stream().filter(s -> s.kind() == MoveStep.Kind.DESCEND_BREAK).count();
		assertEquals(4, descendCount,
				"Own scaffold discount should cause companion to cleanly dismantle all 4 scaffold blocks down to ground");
	}

	@Test
	void movementRuleRegistryOrdersCustomRulesAndGeneratesTransitions() {
		MovementRuleRegistry registry = new MovementRuleRegistry();
		registry.register(new MovementRule() {
			@Override public Identifier id() { return Identifier.fromNamespaceAndPath("test", "late"); }
			@Override public int priority() { return 50; }
			@Override public void generate(MovementContext ctx, NeighborConsumer out) {
				out.accept(MoveStep.simple(ctx.x() + 2, ctx.y(), ctx.z(), MoveStep.Kind.JUMP_GAP), 1.0);
			}
		});
		registry.register(new MovementRule() {
			@Override public Identifier id() { return Identifier.fromNamespaceAndPath("test", "early"); }
			@Override public int priority() { return 5; }
			@Override public void generate(MovementContext ctx, NeighborConsumer out) {
				out.accept(MoveStep.simple(ctx.x() + 1, ctx.y(), ctx.z(), MoveStep.Kind.WALK), 0.5);
			}
		});
		assertEquals(2, registry.size());
		assertEquals(Identifier.fromNamespaceAndPath("test", "early"), registry.orderedRules().get(0).id());

		TestGridTerrain terrain = TestGridTerrain.flatFloor(5, 5);
		java.util.List<MoveStep> emitted = new java.util.ArrayList<>();
		TerrainAnalyzer.forEachNeighbor(
				terrain, PathCapabilities.NON_DESTRUCTIVE, 1, 1, 1, 1, false, 0,
				registry.orderedArray(), (step, cost) -> emitted.add(step));
		assertEquals(2, emitted.size());
		assertEquals(MoveStep.Kind.WALK, emitted.get(0).kind());
		assertEquals(MoveStep.Kind.JUMP_GAP, emitted.get(1).kind());
	}

	@Test
	void swimsThrough3dDeepWaterRisesToSurfaceAndExitsOntoShore() {
		// Deep 3-block water basin at x=2..6, y=1..3, z=1..5; companion starts underwater on riverbed at (2, 1, 3),
		// solid shore banks at x=0..1 and x=7..8 (floor at y=3, standing air at y=4).
		TestGridTerrain terrain = new TestGridTerrain(0, 10, 0, 8, 0, 7);
		for (int x = 0; x < 10; x++) {
			for (int z = 0; z < 7; z++) {
				terrain.set(x, 0, z, CellType.SOLID);
				if (x <= 1 || x >= 7) {
					for (int y = 1; y <= 3; y++) {
						terrain.set(x, y, z, CellType.SOLID);
					}
				} else {
					for (int y = 1; y <= 3; y++) {
						terrain.set(x, y, z, CellType.WATER);
					}
				}
			}
		}

		PathResult res = AStarPathfinder.findPath(
				terrain, new BlockPos3i(2, 1, 3), AStarPathfinder.Goal.exact(8, 4, 3), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound(), "Must swim up from riverbed, across deep lake, and exit onto shore");
		assertTrue(res.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.SWIM && s.y() > 1),
				"Must emit vertical upward SWIM transitions from riverbed");
		assertEquals(new BlockPos3i(8, 4, 3), new BlockPos3i(
				res.steps().get(res.steps().size() - 1).x(),
				res.steps().get(res.steps().size() - 1).y(),
				res.steps().get(res.steps().size() - 1).z()));
	}

	@Test
	void oxygenHysteresisResurfacesAtLowAirAndWaitsUntilRefilled() {
		assertFalse(CompanionSwimController.nextResurfacingState(false, true, 240, 300));
		assertTrue(CompanionSwimController.nextResurfacingState(false, true, 90, 300));
		assertTrue(CompanionSwimController.nextResurfacingState(true, true, 180, 300));
		assertFalse(CompanionSwimController.nextResurfacingState(true, true, 285, 300));
		assertFalse(CompanionSwimController.nextResurfacingState(true, false, 60, 300));
	}

	@Test
	void gazeAlignmentRejectsBlocksBehindBackAndAcceptsFacingOrUnderfootBlocks() {
		// Companion at (0, eye=1.62, 0) facing South (yaw = 0 -> +Z direction, pitch = 0)
		// Block directly ahead (+Z): aligned!
		assertTrue(GazeController.isAimedWithinTolerance(0.0, 1.62, 0.0, 0.0f, 0.0f, 0.0f, 0.0, 1.5, 2.0));
		// Block directly behind (-Z): rejected so companion MUST turn around before breaking/placing/using!
		assertFalse(GazeController.isAimedWithinTolerance(0.0, 1.62, 0.0, 0.0f, 0.0f, 0.0f, 0.0, 1.5, -2.0));
		// Head turned toward +X (yaw = -90), but body still twisted at +Z (0 -> 90 deg body lag): rejected until shoulders turn!
		assertFalse(GazeController.isAimedWithinTolerance(0.0, 1.62, 0.0, -90.0f, 0.0f, 0.0f, 2.0, 1.5, 0.0));
		// Both head and body turned toward +X (-90): accepted!
		assertTrue(GazeController.isAimedWithinTolerance(0.0, 1.62, 0.0, -90.0f, -80.0f, 0.0f, 2.0, 1.5, 0.0));
		// Block directly underfoot: accepted when looking down (+80 pitch), rejected when staring straight ahead (0 pitch)
		assertFalse(GazeController.isAimedWithinTolerance(0.0, 1.62, 0.0, 0.0f, 0.0f, 0.0f, 0.0, -0.5, 0.0));
		assertTrue(GazeController.isAimedWithinTolerance(0.0, 1.62, 0.0, 0.0f, 0.0f, 75.0f, 0.0, -0.5, 0.0));
	}

	@Test
	void indexedHeapDecreaseKeyAndTimeSlicedStepRespectBudget() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(20, 20);
		terrain.fillBox(10, 1, 0, 10, 2, 16, CellType.SOLID); // Wall forcing detour around z=17

		AStarPathfinder.BudgetedJob job = new AStarPathfinder.BudgetedJob(
				terrain, new BlockPos3i(1, 1, 1), AStarPathfinder.Goal.exact(18, 1, 1), PathCapabilities.NON_DESTRUCTIVE);
		PathResult partial = job.step(10, 5_000_000L);
		assertEquals(PathResult.Status.IN_PROGRESS, partial.status(), "10-node budget should pause cleanly mid-search");

		PathResult done = job.step(2000, 50_000_000L);
		assertTrue(done.isFound(), "Resumed indexed-heap job must finish cleanly around wall");
		assertTrue(done.steps().stream().anyMatch(s -> s.z() >= 17), "Must route cleanly around wall");
	}

	@Test
	void paceMatchedSpeedKeepsUpWithSprintingOwnerYetStaysCalmWhenWalking() {
		double closeWalk = FollowOwnerNode.computePaceMatchedSpeed(3.2, false);
		double midWalk = FollowOwnerNode.computePaceMatchedSpeed(8.0, false);
		double sprintCatchup = FollowOwnerNode.computePaceMatchedSpeed(7.5, true);
		double farSprint = FollowOwnerNode.computePaceMatchedSpeed(14.0, true);

		assertTrue(closeWalk <= 0.96, "Walking close to owner should stay calm: " + closeWalk);
		assertTrue(midWalk > closeWalk && midWalk <= 1.16, "Walking at mid range stays brisk but non-sprint: " + midWalk);
		assertTrue(sprintCatchup >= 1.24, "Sprinting owner should trigger catch-up speed: " + sprintCatchup);
		assertTrue(farSprint >= 1.28 && farSprint <= 1.30, "Far sprinting catch-up caps cleanly: " + farSprint);
	}

	@Test
	void flatStringPullingCutsOpenCornersYetRespectsObstacleWalls() {
		TestGridTerrain open = TestGridTerrain.flatFloor(8, 8);
		List<MoveStep> lPath = List.of(
				MoveStep.simple(1, 1, 1, MoveStep.Kind.WALK),
				MoveStep.simple(2, 1, 1, MoveStep.Kind.WALK),
				MoveStep.simple(3, 1, 1, MoveStep.Kind.WALK),
				MoveStep.simple(3, 1, 2, MoveStep.Kind.WALK),
				MoveStep.simple(3, 1, 3, MoveStep.Kind.WALK));
		java.util.function.BiPredicate<Integer, Integer> walkable = (bx, bz) ->
				open.cellAt(bx, 1, bz) == CellType.AIR
						&& open.cellAt(bx, 2, bz) == CellType.AIR
						&& open.cellAt(bx, 0, bz) == CellType.SOLID;
		int pulled = TravelStepHandler.findFlatStringPullIndex(lPath, 0, 0.5, 0.5, 1, walkable);
		assertTrue(pulled >= 3, "Open flat ground should string-pull diagonally past corner, got index " + pulled);

		// Place a solid pillar right on the diagonal chord at (2, 1..2, 2) -> must NOT cut through it!
		open.set(2, 1, 2, CellType.SOLID);
		open.set(2, 2, 2, CellType.SOLID);
		int blocked = TravelStepHandler.findFlatStringPullIndex(lPath, 0, 0.5, 0.5, 1, walkable);
		assertTrue(blocked <= 2, "Obstacle on chord must prevent cutting through solid wall, got index " + blocked);
	}

	@Test
	void failureHeatmapAndThreatZonesRerouteAStarAroundProblemCells() {
		TestGridTerrain terrain = TestGridTerrain.flatFloor(12, 9);
		DynamicPathPenalties heatmap = new DynamicPathPenalties();
		// Record a stall failure directly on the middle direct path (5, 1, 4)
		heatmap.recordFailure(5, 1, 4, 40.0, 200L, 100L);
		// Also overlay a swelling creeper threat zone at (6, 1, 4)
		List<DynamicPathPenalties.ThreatZone> threats = List.of(
				new DynamicPathPenalties.ThreatZone(6.5, 1.5, 4.5, 3.5, 45.0));
		com.soulmate.api.pathing.TerrainView weightedTerrain = new com.soulmate.api.pathing.TerrainView() {
			@Override public CellType cellAt(int x, int y, int z) { return terrain.cellAt(x, y, z); }
			@Override public boolean isLoaded(int x, int y, int z) { return terrain.isLoaded(x, y, z); }
			@Override public double breakCostAt(int x, int y, int z) { return terrain.breakCostAt(x, y, z); }
			@Override public java.util.Optional<BlockPos3i> findDoorActivator(int dx, int dy, int dz) {
				return terrain.findDoorActivator(dx, dy, dz);
			}
			@Override public double extraPenaltyAt(int x, int y, int z) {
				return heatmap.penaltyAt(x, y, z, 120L) + DynamicPathPenalties.sumThreatPenalties(threats, x, y, z);
			}
		};

		PathResult res = AStarPathfinder.findPath(
				weightedTerrain, new BlockPos3i(1, 1, 4), AStarPathfinder.Goal.exact(10, 1, 4), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(res.isFound(), "Must still find a safe route around failure & threat cells");
		assertFalse(res.steps().stream().anyMatch(s -> s.x() == 5 && s.z() == 4),
				"Must avoid the stalled failure heatmap cell (5, 1, 4)");
		assertFalse(res.steps().stream().anyMatch(s -> s.x() == 6 && s.z() == 4),
				"Must route around the swelling creeper center (6, 1, 4)");
		// After TTL expires (tick 350 > 100 + 200), penalty clears cleanly
		assertEquals(0.0, heatmap.penaltyAt(5, 1, 4, 350L), 1e-6);
	}

	@Test
	void bestPartialPathMakesForwardProgressWhenBudgetExhaustedYetReturnsUnreachableInSealedRoom() {
		// 1. Long open corridor (99 blocks > 64 node budget) -> PARTIAL path making clear forward progress!
		TestGridTerrain longFloor = TestGridTerrain.flatFloor(105, 5);
		PathCapabilities tightBudget = PathCapabilities.NON_DESTRUCTIVE.withBudget(64, 64);
		PathResult partial = AStarPathfinder.findPath(
				longFloor, new BlockPos3i(1, 1, 2), AStarPathfinder.Goal.exact(100, 1, 2), tightBudget);
		assertEquals(PathResult.Status.PARTIAL, partial.status(), "Long corridor with open frontier should emit PARTIAL");
		assertTrue(partial.hasUsablePath() && partial.steps().get(partial.steps().size() - 1).x() >= 20,
				"Partial path must advance meaningfully toward distant goal");

		// 2. Sealed bedrock room -> openHeap empties -> MUST stay strictly UNREACHABLE (never false PARTIAL)
		TestGridTerrain sealed = TestGridTerrain.flatFloor(12, 12);
		sealed.fillBox(4, 1, 0, 4, 3, 11, CellType.SOLID);
		PathResult unreachable = AStarPathfinder.findPath(
				sealed, new BlockPos3i(1, 1, 5), AStarPathfinder.Goal.exact(10, 1, 5), PathCapabilities.NON_DESTRUCTIVE);
		assertEquals(PathResult.Status.UNREACHABLE, unreachable.status(),
				"Exhausted closed component must strictly return UNREACHABLE");

		// 3. Close unreachable target on floating roof over open ground -> MUST return UNREACHABLE (not PARTIAL stall!)
		TestGridTerrain openWithRoof = TestGridTerrain.flatFloor(30, 30);
		openWithRoof.fillBox(14, 6, 14, 16, 6, 16, CellType.SOLID);
		PathResult roofUnreachable = AStarPathfinder.findPath(
				openWithRoof, new BlockPos3i(10, 1, 15), AStarPathfinder.Goal.near(15, 7, 15, 2.5), tightBudget);
		assertEquals(PathResult.Status.UNREACHABLE, roofUnreachable.status(),
				"Close unreachable roof target over open ground must return UNREACHABLE, never false PARTIAL");
	}

	@Test
	void cliffPlungeIntoDeepWaterAllowedButShallowOneBlockPuddleRejected() {
		// 7-block-high cliff at x=0..2, y=8 (floor at y=7), water pool at x=3..6, y=1..2 (2 blocks deep, floor y=0)
		TestGridTerrain deepPool = TestGridTerrain.flatFloor(8, 5);
		deepPool.fillBox(0, 1, 0, 2, 7, 4, CellType.SOLID);
		deepPool.fillBox(3, 1, 0, 6, 2, 4, CellType.WATER);

		PathResult plunge = AStarPathfinder.findPath(
				deepPool, new BlockPos3i(2, 8, 2), AStarPathfinder.Goal.near(5, 2, 2, 1.0), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(plunge.isFound(), "Must safely plunge 6 blocks into 2-deep water pool");
		assertTrue(plunge.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.DROP_DOWN && s.y() == 2),
				"Must emit a DROP_DOWN plunge step into water surface y=2");

		// Now make water only 1 block deep (y=1 water, y=0 solid) -> 7-block plunge must be REJECTED!
		TestGridTerrain shallowPuddle = TestGridTerrain.flatFloor(8, 5);
		shallowPuddle.fillBox(0, 1, 0, 2, 7, 4, CellType.SOLID);
		shallowPuddle.fillBox(3, 1, 0, 6, 1, 4, CellType.WATER);
		PathResult unsafe = AStarPathfinder.findPath(
				shallowPuddle, new BlockPos3i(2, 8, 2), AStarPathfinder.Goal.near(5, 1, 2, 1.0), PathCapabilities.NON_DESTRUCTIVE);
		assertFalse(unsafe.isFound(), "Must NOT plunge 7 blocks into a 1-deep shallow puddle");

		// Exiting water onto a 1-block dry shore bank MUST emit MoveStep.Kind.SWIM (not dry-land STEP_UP)
		TestGridTerrain river = TestGridTerrain.flatFloor(8, 5);
		river.fillBox(1, 1, 0, 4, 2, 4, CellType.WATER);
		river.fillBox(5, 1, 0, 7, 2, 4, CellType.SOLID);
		PathResult shoreExit = AStarPathfinder.findPath(
				river, new BlockPos3i(3, 2, 2), AStarPathfinder.Goal.exact(6, 3, 2), PathCapabilities.NON_DESTRUCTIVE);
		assertTrue(shoreExit.isFound(), "Must find shore-exit path out of river");
		assertTrue(shoreExit.steps().stream().anyMatch(s -> s.kind() == MoveStep.Kind.SWIM && s.x() == 5 && s.y() == 3),
				"Shore exit from water onto dry bank must use MoveStep.Kind.SWIM, not STEP_UP");
	}

	private static void assertPathNeverTouchesHazard(TestGridTerrain terrain, PathResult res) {
		for (MoveStep step : res.steps()) {
			assertFalse(terrain.cellAt(step.x(), step.y(), step.z()) == CellType.HAZARD,
					"Path stepped into HAZARD at " + step.pos());
			if (step.kind() != MoveStep.Kind.PLACE_BRIDGE) {
				assertFalse(terrain.cellAt(step.x(), step.y() - 1, step.z()) == CellType.HAZARD,
						"Path stood on HAZARD without bridging at " + step.pos());
			}
		}
	}
}
