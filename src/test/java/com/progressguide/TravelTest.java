package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.GuideData.Topic;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.QuestState;
import org.junit.Before;
import org.junit.Test;

/** Whether an activity with several stops packs a way to each of them that the player can use and wants to */
public class TravelTest
{
	private static final String HOMES = "Mahogany Homes";
	private static final int RIMMINGTON = 1;
	private static final int HOSIDIUS = 8;

	private StepLibrary library;
	private GuideData data;
	private PlayerState state;

	@Before
	public void setUp() throws Exception
	{
		library = StepLibrary.load(new Gson());
		data = GuideData.load(new Gson());
		state = Players.fresh(Account.HARDCORE);
		state.setup = Players.setup("cape", Setup.Care.SAFE, Setup.Attention.SOME);
		state.bankKnown = true;
		state.bank = new HashMap<>();
	}

	private void experienced()
	{
		Players.levels(state, 60);
		state.house = RIMMINGTON;
		state.quests.put("Fairytale II - Cure a Queen", QuestState.IN_PROGRESS);
		state.diaries.add("Ardougne:Easy");
		List.of("Dramen staff", "Ardougne cloak 1", "Graceful hood", "Graceful cape", "Graceful gloves", "Explorer's ring 1", "Law rune", "Air rune", "Fire rune", "Water rune", "Earth rune",
			"Hammer", "Saw", "Teak plank", "Steel bar", "Dragon scimitar", "Fire battlestaff", "Rune axe").forEach(item -> state.bank.put(item.toLowerCase(), 200));
	}

	private Topic topic(String title)
	{
		return new RoutePicker(library).pick(state, state.setup).packed.stream().filter(topic -> topic.title.equals(title)).findFirst().orElseThrow();
	}

	private static String way(Topic topic, String to)
	{
		return topic.travel.stream().filter(way -> way.startsWith(to + ":")).findFirst().orElse("");
	}

	private static boolean packs(Topic topic, String item)
	{
		return topic.bring.stream().anyMatch(token -> token.startsWith(item)) || topic.wear.stream().anyMatch(token -> token.startsWith(item));
	}

	@Test
	public void everyWayPacksRealItems()
	{
		assertEquals(List.of(), library.travel.items().stream().flatMap(token -> PackItem.names(token).stream()).filter(name -> data.itemId(name) <= 0).distinct().collect(Collectors.toList()));
	}

	@Test
	public void everyActivityWithWaysExists()
	{
		Set<String> titles = library.methods.stream().map(method -> method.title).collect(Collectors.toSet());
		titles.addAll(data.topics("Skilling").stream().map(topic -> topic.title).collect(Collectors.toSet()));
		titles.addAll(List.of("Farm Run and Contract", "Yews in the Woodcutting Guild"));
		assertEquals(Set.of(), library.travel.ways.keySet().stream().filter(title -> !titles.contains(title)).collect(Collectors.toSet()));
	}

	@Test
	public void theFairyRingAndTheCloakTakeYouToHosidius()
	{
		experienced();
		Topic homes = topic(HOMES);
		assertEquals(4, homes.travel.size());
		assertTrue(way(homes, "Hosidius").contains("DJP"));
		assertTrue(way(homes, "Ardougne").contains("cloak"));
		assertTrue(packs(homes, "Dramen staff") && packs(homes, "Ardougne cloak 1") && packs(homes, "Law rune"));
		assertFalse("One cape at a time", packs(homes, "Graceful cape"));
	}

	@Test
	public void aHouseInHosidiusIsTheWayThere()
	{
		experienced();
		state.house = HOSIDIUS;
		assertTrue(way(topic(HOMES), "Hosidius").contains("Teleport to House"));
		assertFalse(packs(topic(HOMES), "Dramen staff"));
		assertTrue(packs(topic(HOMES), "Earth rune"));
		state.setup.choose("house=Rimmington");
		assertTrue(way(topic(HOMES), "Hosidius").contains("DJP"));
		state.setup.choose("house=");
		state.setup.choose("travel=house=false");
		assertTrue(way(topic(HOMES), "Hosidius").contains("DJP"));
		state.setup.choose("travel=house=");
		assertTrue(way(topic(HOMES), "Hosidius").contains("Teleport to House"));
	}

	@Test
	public void whatYouSwitchOffIsNotUsed()
	{
		experienced();
		RoutePicker picker = new RoutePicker(library);
		Topic homes = picker.pick(state, state.setup).packed.stream().filter(topic -> topic.title.equals(HOMES)).findFirst().orElseThrow();
		List<String> before = List.copyOf(homes.bring);
		state.setup.choose("travel=fairy=false");
		state.setup.choose("travel=cloak=false");
		picker.pick(state, state.setup);
		assertTrue(way(homes, "Hosidius").contains("Veos"));
		assertFalse(packs(homes, "Dramen staff") || packs(homes, "Ardougne cloak"));
		assertTrue(packs(homes, "Graceful cape"));
		state.setup.choose("travel=fairy=");
		state.setup.choose("travel=cloak=");
		picker.pick(state, state.setup);
		assertEquals(before, homes.bring);
	}

	@Test
	public void aNewAccountIsNotSentThroughAFairyRing()
	{
		Topic homes = topic(HOMES);
		assertEquals(1, homes.travel.size());
		assertTrue(way(homes, "Hosidius").contains("Veos"));
		assertFalse(packs(homes, "Dramen staff") || packs(homes, "Law rune"));
	}

	@Test
	public void theBankShowsTheStaffAndTheCloak()
	{
		experienced();
		state.gear = new GearPicker(data.gear, state, PlayStyle.SAFER, true, new HashMap<>());
		Loadout loadout = Loadout.of(topic(HOMES), false, null, null, state);
		for (String item : List.of("Dramen staff", "Ardougne cloak 1", "Law rune", "Air rune", "Water rune", "Hammer"))
		{
			assertTrue(item, loadout.contains(item));
			if (item.contains("staff") || item.contains("cloak"))
			{
				assertTrue(item, loadout.entries.stream().anyMatch(entry -> entry.isWorn() && entry.getText().contains(item.contains("staff") ? "staff" : "cloak")));
			}
		}
		assertFalse(loadout.contains("Dragon scimitar") || loadout.contains("Graceful cape"));
	}

	@Test
	public void everySwitchAndEveryHouseCanBeClicked()
	{
		experienced();
		Page page = new Page("", null, Page.Mark.NONE, null);
		library.travel.show(page, topic(HOMES), state);
		List<Page.Block> list = page.blocks.stream().filter(block -> block.getDetails() != null).findFirst().orElseThrow().getDetails();
		Map<String, String> actions = new HashMap<>();
		list.stream().filter(block -> block.getAction() != null).forEach(block -> actions.put(block.getText(), block.getAction()));
		assertEquals("setup:travel=fairy=false", actions.get("Fairy Rings"));
		assertEquals("setup:travel=xeric=true", actions.get("Xeric's Talisman"));
		assertEquals("setup:house=Hosidius", actions.get("Hosidius"));
		assertEquals("setup:house=", actions.get("Rimmington"));
		actions.values().forEach(action -> state.setup.choose(action.substring("setup:".length())));
	}
}
