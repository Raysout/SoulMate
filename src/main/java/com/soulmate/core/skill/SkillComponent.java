package com.soulmate.core.skill;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.soulmate.SoulMateMod;
import com.soulmate.api.mind.MemoryFact;
import com.soulmate.api.mind.MemoryFactQuery;
import com.soulmate.api.mind.MemoryModule;
import com.soulmate.api.mind.MemoryModuleType;
import com.soulmate.api.skill.SkillModifierQuery;
import com.soulmate.api.skill.SkillNodeDefinition;
import com.soulmate.registry.SkillEffectRegistry;
import com.soulmate.registry.SkillRegistry;
import com.soulmate.registry.SoulMateRegistriesImpl;
import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Persistent companion skill progression stored as a first-class {@link MemoryModule} ({@code soulmate:skills}).
 * Survives world saves, respawns, dimension changes, and dismiss/summon automatically via {@code MemoryStore}.
 */
public final class SkillComponent implements MemoryModule {
	public static final Identifier ID = SoulMateMod.id("skills");
	public static final int MAX_LEVEL = 30;

	public record Snapshot(
			int level,
			int xp,
			int availablePoints,
			List<Identifier> unlocked) {
		public static final Snapshot DEFAULT = new Snapshot(1, 0, 1, List.of());
	}

	public static final Codec<SkillComponent> CODEC = RecordCodecBuilder.<Snapshot>create(instance -> instance.group(
			Codec.INT.optionalFieldOf("level", 1).forGetter(Snapshot::level),
			Codec.INT.optionalFieldOf("xp", 0).forGetter(Snapshot::xp),
			Codec.INT.optionalFieldOf("points", 1).forGetter(Snapshot::availablePoints),
			Identifier.CODEC.listOf().optionalFieldOf("unlocked", List.of()).forGetter(Snapshot::unlocked)
	).apply(instance, Snapshot::new)).xmap(SkillComponent::fromSnapshot, SkillComponent::toSnapshot);

	public static final MemoryModuleType<SkillComponent> TYPE = MemoryModuleType
			.reactive(ID, SkillComponent::new, CODEC);

	private int level = 1;
	private int xp = 0;
	private int availablePoints = 1;
	private final Set<Identifier> unlockedSkills = new LinkedHashSet<>();
	private transient SkillModifierQuery cachedModifiers;
	private transient int cachedRegistryRevision = -1;
	private boolean dirty = false;

	public static int xpForNextLevel(int currentLevel) {
		int lvl = Math.max(1, currentLevel);
		return 100 + (lvl - 1) * 50;
	}

	public int level() {
		return level;
	}

	public int xp() {
		return xp;
	}

	public int xpForNextLevel() {
		return xpForNextLevel(level);
	}

	public int availablePoints() {
		return availablePoints;
	}

	public Set<Identifier> unlockedSkills() {
		return Collections.unmodifiableSet(unlockedSkills);
	}

	public boolean hasSkill(Identifier skillId) {
		return skillId != null && unlockedSkills.contains(skillId);
	}

	public boolean hasAllSkills(Set<Identifier> required) {
		if (required == null || required.isEmpty()) {
			return true;
		}
		return unlockedSkills.containsAll(required);
	}

	/**
	 * Awards XP and returns how many levels were gained (0 if none).
	 */
	public int addXp(int amount) {
		if (amount <= 0 || level >= MAX_LEVEL) {
			return 0;
		}
		int levelsGained = 0;
		xp += amount;
		while (level < MAX_LEVEL) {
			int needed = xpForNextLevel(level);
			if (xp < needed) {
				break;
			}
			xp -= needed;
			level++;
			availablePoints++;
			levelsGained++;
		}
		if (level >= MAX_LEVEL) {
			xp = 0;
		}
		dirty = true;
		return levelsGained;
	}

	public boolean canUnlock(SkillNodeDefinition node) {
		if (node == null || unlockedSkills.contains(node.id())) {
			return false;
		}
		if (availablePoints < node.cost()) {
			return false;
		}
		for (Identifier prereq : node.prerequisites()) {
			if (!unlockedSkills.contains(prereq)) {
				return false;
			}
		}
		return true;
	}

	public boolean unlock(SkillNodeDefinition node) {
		if (!canUnlock(node)) {
			return false;
		}
		availablePoints -= node.cost();
		unlockedSkills.add(node.id());
		cachedModifiers = null;
		dirty = true;
		return true;
	}

	public void invalidateModifierCache() {
		cachedModifiers = null;
	}

	public SkillModifierQuery modifiers() {
		return modifiers(SoulMateRegistriesImpl.instance().skillEffects(), SoulMateRegistriesImpl.instance().skills());
	}

	public SkillModifierQuery modifiers(SkillEffectRegistry effects, SkillRegistry skills) {
		int rev = skills != null ? skills.revision() : -1;
		if (cachedModifiers == null || cachedRegistryRevision != rev) {
			cachedModifiers = effects.computeModifiers(unlockedSkills, skills);
			cachedRegistryRevision = rev;
		}
		return cachedModifiers;
	}

	@Override
	public boolean consumeDirty() {
		boolean was = dirty;
		dirty = false;
		return was;
	}

	@Override
	public boolean isEmpty() {
		return level <= 1 && xp <= 0 && availablePoints == 1 && unlockedSkills.isEmpty();
	}

	@Override
	public List<MemoryFact> exportFacts(MemoryFactQuery query) {
		if (unlockedSkills.isEmpty() && level <= 1) {
			return List.of();
		}
		return List.of(new MemoryFact(
				ID,
				"skill_level",
				"Lv." + level + " (" + unlockedSkills.size() + " skills)",
				0.52f,
				query != null ? query.nowGameTime() : 0L));
	}

	@Override
	public String describeForDialogue() {
		if (unlockedSkills.isEmpty()) {
			return "level=" + level;
		}
		return "level=" + level + ",skills=" + unlockedSkills.size();
	}

	private Snapshot toSnapshot() {
		return new Snapshot(level, xp, availablePoints, List.copyOf(unlockedSkills));
	}

	private static SkillComponent fromSnapshot(Snapshot snap) {
		SkillComponent comp = new SkillComponent();
		if (snap != null) {
			comp.level = Math.max(1, Math.min(MAX_LEVEL, snap.level()));
			comp.xp = Math.max(0, snap.xp());
			comp.availablePoints = Math.max(0, snap.availablePoints());
			if (snap.unlocked() != null) {
				for (Identifier id : snap.unlocked()) {
					if (id != null) {
						comp.unlockedSkills.add(id);
					}
				}
			}
		}
		comp.dirty = false;
		return comp;
	}
}
