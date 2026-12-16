package com.soulmate.api.dialogue.nlu;

/**
 * 34 semantic intent families recognized by SoulMate's compositional NLU engine (Stage 15).
 */
public enum NluIntentFamily {
	// Group A: Orders & Requests with Target (6)
	MINE_BLOCKS("mine_blocks", true),
	CHOP_WOOD("chop_wood", true),
	FIND_FOOD("find_food", true),
	ASK_FOR_ITEM("ask_for_item", true),
	ASK_TO_GATHER("ask_to_gather", true),
	WAYPOINT_GOTO("waypoint_goto", true),

	// Group B: Targetless Commands & Stances (7)
	UNLOAD_TO_BASE("unload_to_base", true),
	ASK_FOR_HELP("ask_for_help", true),
	CANCEL("cancel", true),
	STANCE_FOLLOW("stance_follow", true),
	STANCE_STAY("stance_stay", true),
	STANCE_ASSIST("stance_assist", true),
	HOME_GOTO("home_goto", true),

	// Group C: 12 Social & Tactile Interactions (12)
	INTERACT_HUG("interact_hug", true),
	INTERACT_HIGH_FIVE("interact_high_five", true),
	INTERACT_GIVE_GIFT("interact_give_gift", true),
	INTERACT_DANCE("interact_dance", true),
	INTERACT_SIT_CAMPFIRE("interact_sit_campfire", true),
	INTERACT_SHARE_MEAL("interact_share_meal", true),
	INTERACT_CHEER_UP("interact_cheer_up", true),
	INTERACT_APOLOGIZE("interact_apologize", true),
	INTERACT_PET_HEAD("interact_pet_head", true),
	INTERACT_PINCH_CHEEK("interact_pinch_cheek", true),
	INTERACT_PAT_SHOULDER("interact_pat_shoulder", true),
	INTERACT_RUFFLE_HAIR("interact_ruffle_hair", true),

	// Group D: 9 Conversational & Introspective Topics (9)
	GREETING("greeting", false),
	FAREWELL("farewell", false),
	STATUS_VITALS("status_vitals", false),
	EMOTION_WHY("emotion_why", false),
	MEMORY_RECALL("memory_recall", false),
	SKILLS_PROGRESS("skills_progress", false),
	PRAISE("praise", false),
	TEASE_SCOLD("tease_scold", false),
	THANKS("thanks", false),

	UNKNOWN("unknown", false);

	private final String key;
	private final boolean actionable;

	NluIntentFamily(String key, boolean actionable) {
		this.key = key;
		this.actionable = actionable;
	}

	public String key() {
		return key;
	}

	public boolean isActionable() {
		return actionable;
	}

	public boolean isInteraction() {
		return key.startsWith("interact_");
	}
}
