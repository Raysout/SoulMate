package com.soulmate.core;

import com.soulmate.SoulMateMod;
import com.soulmate.api.ui.CompanionUiDataProvider;
import com.soulmate.core.component.CompanionInventoryContainer;
import com.soulmate.network.CompanionUiSnapshot;
import com.soulmate.network.RequestMenuOpenC2SPayload;
import com.soulmate.network.SoulMateNetworking;
import com.soulmate.network.ToggleGiftC2SPayload;
import com.soulmate.network.WaypointGotoC2SPayload;
import com.soulmate.registry.CompanionDataSectionRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Stage6UiAndEquipmentTest {

	@Test
	void equipmentContainerExposesAllSixGearSlotsPlusTwentySixBagSlots() {
		assertEquals(6, CompanionInventoryContainer.EQUIP_SLOTS);
		assertEquals(32, CompanionInventoryContainer.CONTAINER_SIZE);
		assertEquals(6, CompanionInventoryContainer.EQUIPMENT_ORDER.length);
	}

	@Test
	void companionDataSectionRegistrySupportsPluggableUiProvidersAndRejectsDuplicates() {
		CompanionDataSectionRegistry registry = new CompanionDataSectionRegistry();
		var id = SoulMateMod.id("custom_addon_panel");
		registry.register(new CompanionUiDataProvider(id, view -> "score=42"));
		assertEquals(1, registry.size());
		assertTrue(registry.get(id).isPresent());
		assertThrows(IllegalArgumentException.class,
				() -> registry.register(new CompanionUiDataProvider(id, view -> "dup")));
	}

	@Test
	void stage6NetworkPayloadsUseProtocolVersionSixAndShortItemFormatterWorks() {
		assertTrue(SoulMateNetworking.PROTOCOL_VERSION >= 6);
		assertEquals(SoulMateNetworking.PROTOCOL_VERSION,
				new RequestMenuOpenC2SPayload(SoulMateNetworking.PROTOCOL_VERSION).protocolVersion());
		assertEquals("home", new WaypointGotoC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, "home").waypointName());
		assertEquals(4, new ToggleGiftC2SPayload(SoulMateNetworking.PROTOCOL_VERSION, 4).slotIndex());
		assertEquals("cooked beef", CompanionUiSnapshot.shortItemName("minecraft:cooked_beef"));
		assertEquals("", CompanionUiSnapshot.shortItemName(""));
	}
}
