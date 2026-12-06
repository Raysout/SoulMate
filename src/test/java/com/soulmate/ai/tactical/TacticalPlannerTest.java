package com.soulmate.ai.tactical;

import com.soulmate.api.CompanionView;
import com.soulmate.api.bt.BlockPos3i;
import com.soulmate.api.tactical.TacticalAdvisor;
import com.soulmate.api.tactical.TacticalContext;
import com.soulmate.api.tactical.TacticalPlan;
import com.soulmate.registry.TacticalAdvisorRegistry;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TacticalPlannerTest {

	@Test
	void gatherScaffoldAdvisorTriggersOnlyForHighUnreachableTargetWhenShortOnBlocks() {
		GatherScaffoldBlocksAdvisor advisor = new GatherScaffoldBlocksAdvisor();
		BlockPos3i sourceDirt = new BlockPos3i(12, 63, 10);
		CompanionView viewWithSource = stubView(10, 64, 10, Optional.of(sourceDirt));
		CompanionView viewNoSource = stubView(10, 64, 10, Optional.empty());

		// Target 6 blocks above feet (e.g., top of 7-block birch tree), 0 blocks in bag -> gather 3 blocks
		TacticalContext needBlocks = new TacticalContext(
				viewWithSource, new BlockPos3i(10, 70, 10), 0, false, 100L);
		Optional<TacticalPlan> plan = advisor.advise(needBlocks);
		assertTrue(plan.isPresent());
		assertEquals(TacticalPlan.Action.GATHER_SCAFFOLD, plan.get().action());
		assertEquals(sourceDirt, plan.get().focusPos());
		assertEquals(3, plan.get().desiredCount());

		// Already carrying enough blocks -> advisor stays silent
		TacticalContext enoughBlocks = new TacticalContext(
				viewWithSource, new BlockPos3i(10, 70, 10), 4, false, 100L);
		assertTrue(advisor.advise(enoughBlocks).isEmpty());

		// Target is low (dy = 2 < 4) -> advisor stays silent
		TacticalContext lowTarget = new TacticalContext(
				viewWithSource, new BlockPos3i(10, 66, 10), 0, false, 100L);
		assertTrue(advisor.advise(lowTarget).isEmpty());

		// No safe source block nearby -> advisor stays silent
		TacticalContext noSource = new TacticalContext(
				viewNoSource, new BlockPos3i(10, 70, 10), 0, false, 100L);
		assertTrue(advisor.advise(noSource).isEmpty());
	}

	@Test
	void registryEvaluatesAdvisorsInAscendingPriorityOrder() {
		TacticalAdvisorRegistry registry = new TacticalAdvisorRegistry();
		registry.register(new TacticalAdvisor() {
			@Override
			public Identifier id() {
				return Identifier.fromNamespaceAndPath("test", "later_advisor");
			}

			@Override
			public int priority() {
				return 200;
			}

			@Override
			public Optional<TacticalPlan> advise(TacticalContext context) {
				return Optional.of(TacticalPlan.safeDescend("later"));
			}
		});
		registry.register(new TacticalAdvisor() {
			@Override
			public Identifier id() {
				return Identifier.fromNamespaceAndPath("test", "urgent_advisor");
			}

			@Override
			public int priority() {
				return 10;
			}

			@Override
			public Optional<TacticalPlan> advise(TacticalContext context) {
				return Optional.of(TacticalPlan.gatherScaffold(new BlockPos3i(1, 2, 3), 2, "urgent"));
			}
		});

		TacticalContext ctx = new TacticalContext(
				stubView(0, 0, 0, Optional.empty()), new BlockPos3i(0, 6, 0), 0, false, 0L);
		Optional<TacticalPlan> winner = registry.advise(ctx);
		assertTrue(winner.isPresent());
		assertEquals("urgent", winner.get().reason());
		assertEquals(TacticalPlan.Action.GATHER_SCAFFOLD, winner.get().action());
	}

	private static CompanionView stubView(int bx, int by, int bz, Optional<BlockPos3i> scaffoldSource) {
		return (CompanionView) Proxy.newProxyInstance(
				CompanionView.class.getClassLoader(),
				new Class<?>[] {CompanionView.class},
				(proxy, method, args) -> switch (method.getName()) {
					case "blockX" -> bx;
					case "blockY" -> by;
					case "blockZ" -> bz;
					case "findSafeScaffoldSourceBlock" -> scaffoldSource;
					default -> throw new UnsupportedOperationException("Unexpected call: " + method.getName());
				});
	}
}
