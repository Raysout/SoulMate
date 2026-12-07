package com.soulmate.core.mechanics;

import com.soulmate.SoulMateMod;
import com.soulmate.api.CompanionView;
import com.soulmate.api.mind.CompanionMechanic;
import com.soulmate.config.SoulMateConfig;
import net.minecraft.resources.Identifier;

/**
 * Stateless mechanic that periodically checks the companion's backpack and automatically equips
 * stronger armor pieces into HEAD/CHEST/LEGS/FEET slots, placing any replaced gear safely back into the bag.
 */
public final class AutoArmorMechanic implements CompanionMechanic {
	public static final Identifier ID = SoulMateMod.id("auto_armor");

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int intervalTicks() {
		return 20;
	}

	@Override
	public void tick(CompanionView view, long gameTime) {
		if (!SoulMateConfig.current().autoArmorEnabled()) {
			return;
		}
		view.bag().equipBestArmor();
	}
}
