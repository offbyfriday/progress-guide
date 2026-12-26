package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.Loadout.Entry;
import com.progressguide.Page.Block;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.QuestState;
import org.junit.Before;
import org.junit.Test;

public class OwnLoadoutsTest
{
	private GuideData data;
	private StepLibrary library;
	private PlayerState state;
	private Planner planner;

	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		library = StepLibrary.load(new Gson());
		planner = new Planner(data);
		state = Players.fresh(Account.HARDCORE);
		state.setup = Players.setup("gloves", Setup.Care.SAFE, Setup.Attention.SOME);
		Players.levels(state, 70);
		state.quests.replaceAll((quest, progress) -> QuestState.FINISHED);
		Map<String, Integer> bank = new HashMap<>();
		data.gear.defaults.values().forEach(names -> names.forEach(name -> bank.put(name.toLowerCase(), 1)));
		List.of("rune 2h sword", "ring of recoil", "santa hat", "hammer", "swordfish", "rune arrow").forEach(name -> bank.put(name, 100));
		state.bank = bank;
		state.gear = new GearPicker(data.gear, state, PlayStyle.SAFER, true, Map.of());
		state.route = new RoutePicker(library).pick(state, state.setup);
	}

	private Loadout plan(String pick)
	{
		planner.choose(pick);
		return planner.current(state);
	}

	private static List<String> texts(Loadout loadout)
	{
		return loadout.entries.stream().map(Entry::getText).collect(Collectors.toList());
	}

	private OwnLoadout create(String from)
	{
		return state.own.create(from, null, data, OwnPages.TAKEN, state);
	}

	private Page page(OwnLoadout own)
	{
		return new OwnPages(data, new GuideContent(data, library)).build(state).stream().filter(page -> page.title.equals(own.name)).findFirst().orElseThrow();
	}

	@Test
	public void startsFromTheUsualGearOfAStyle()
	{
		OwnLoadout melee = create("melee");
		assertEquals("Dragon scimitar", melee.gear.get("weapon").name);
		assertEquals("Adamant kiteshield", melee.gear.get("shield").name);
		assertTrue(create("skilling").gear.containsKey("head"));
		assertTrue(create("empty").gear.isEmpty());
		assertEquals(List.of("My Loadout", "My Loadout 2", "My Loadout 3"), state.own.list.stream().map(own -> own.name).collect(Collectors.toList()));
	}

	@Test
	public void swapsEverySlotForWhatThePlayerHas()
	{
		OwnLoadout own = create("melee");
		state.own.edit("wear", own.id + "/ring/Ring of recoil", data);
		state.own.edit("wear", own.id + "/head/Santa hat", data);
		assertEquals("Santa hat", own.gear.get("head").name);
		assertTrue(own.gear.get("ring").id > 0);
		// Both hands are full then
		state.own.edit("wear", own.id + "/weapon/Rune 2h sword", data);
		assertFalse(own.gear.containsKey("shield"));
		state.own.edit("wear", own.id + "/shield/Adamant kiteshield", data);
		assertFalse(own.gear.containsKey("weapon"));
		state.own.edit("wear", own.id + "/head/", data);
		assertFalse(own.gear.containsKey("head"));

		Block head = page(own).blocks.stream().filter(block -> "No Head".equals(block.getText())).findFirst().orElseThrow();
		assertTrue(head.getDetails().stream().anyMatch(block -> block.getText().equals("Santa hat")));
		assertTrue(head.getDetails().stream().anyMatch(block -> block.getText().equals("Berserker helm")));
		assertTrue(head.getDetails().stream().noneMatch(block -> block.getText().equals("Rune platebody") || block.getText().equals("Dragon med helm")));
	}

	@Test
	public void countsWhatIsCarried()
	{
		OwnLoadout own = create("empty");
		own.take("Swordfish", 373, 10);
		own.take("Swordfish", 373, 4);
		assertEquals(14, own.count("Swordfish"));
		assertTrue(own.setCount("Swordfish", "1,200"));
		assertEquals("Swordfish x1,200", own.items.get(0).text());
		assertFalse(own.setCount("Swordfish", "lots"));
		assertFalse(own.setCount("Swordfish", "99999999999"));
		assertTrue(own.setCount("Swordfish", "0"));
		assertTrue(own.items.isEmpty());
	}

	@Test
	public void namesStayApart()
	{
		OwnLoadout own = create("empty");
		OwnLoadout other = create("empty");
		assertEquals("Blast Furnace", state.own.rename(own, " Blast\n Furnace<col> ", OwnPages.TAKEN).name.replace("col", "").trim());
		assertEquals("Melee 2", state.own.rename(own, "Melee", OwnPages.TAKEN).name);
		assertEquals("melee 2 2", state.own.rename(other, "melee 2", OwnPages.TAKEN).name);
		assertEquals("melee 2 2", state.own.rename(other, "melee 2 2", OwnPages.TAKEN).name);
		assertNull(state.own.rename(own, " <> ", OwnPages.TAKEN));
		assertEquals("Melee 2", own.name);
	}

	@Test
	public void takesTheGuidesPlaceForOneActivity()
	{
		String pick = "topic:Skilling/Motherlode Mine";
		OwnLoadout own = state.own.copy(planner.guide(pick, state), data, OwnPages.TAKEN, state);
		assertEquals("Motherlode Mine", own.name);
		assertTrue(own.count("Hammer") == 1);
		state.own.edit("drop", own.id + "/Hammer", data);
		state.own.edit("wear", own.id + "/head/Santa hat", data);

		Loadout plan = plan(pick);
		assertEquals("Motherlode Mine", plan.title);
		assertEquals(own, plan.own);
		assertTrue(texts(plan).contains("Santa hat"));
		assertFalse(texts(plan).contains("Hammer, to fix the water wheel"));
		assertFalse(texts(plan).contains("Graceful hood"));
		assertTrue(plan.contains("Santa hat"));
		assertNull(plan("topic:Skilling/Bird House Run").own);

		state.own.edit("use", "0/Motherlode Mine", data);
		assertNull(plan(pick).own);
		state.own.edit("use", own.id + "/Motherlode Mine", data);
		assertNotNull(plan(pick).own);
		state.own.edit("delete", String.valueOf(own.id), data);
		assertNull(plan(pick).own);
	}

	@Test
	public void questItemsAlwaysStay()
	{
		state.quests.put("Cook's Assistant", QuestState.NOT_STARTED);
		state.questStep = new QuestStepInfo("Cook's Assistant", null, List.of("Go."), List.of(), List.of(), List.of());
		state.questItems = List.of(Entry.item("Egg", List.of("Egg"), 1));
		OwnLoadout own = create("melee");
		state.own.edit("use", own.id + "/Cook's Assistant", data);
		Loadout plan = plan(Planner.QUEST);
		assertEquals(own, plan.own);
		assertTrue(texts(plan).contains("Egg"));
		assertTrue(texts(plan).contains("Dragon scimitar"));
	}

	@Test
	public void warnsWhenProtectionIsLeftOut()
	{
		state.slayerTask = "Blue Dragons";
		state.slayerLeft = 40;
		OwnLoadout own = create("melee");
		state.own.edit("use", own.id + "/Blue Dragons", data);
		assertTrue(plan(Planner.SLAYER).warning, plan(Planner.SLAYER).warning.contains("Anti-dragon shield"));
		state.own.edit("wear", own.id + "/shield/Anti-dragon shield", data);
		assertNull(plan(Planner.SLAYER).warning);
	}

	@Test
	public void canBeGottenReadyForByItself()
	{
		OwnLoadout own = create("ranged");
		own.take("Swordfish", 373, 5);
		String pick = Planner.OWN + own.id;
		assertEquals("My Loadout", plan(pick).title);
		assertTrue(texts(plan(pick)).contains("Swordfish x5"));
		// Seven pieces would fill the small box at the bank
		assertEquals(List.of("Swordfish x5", "Gear - My Loadout"), Loadout.summary(plan(pick).entries));
		state.own.edit("delete", String.valueOf(own.id), data);
		assertNull(planner.current(state));
	}

	@Test
	public void survivesBeingSaved()
	{
		OwnLoadout own = create("magic");
		own.take("Swordfish", 373, 5);
		own.uses.add("Barrows");
		Gson gson = new Gson();
		OwnLoadouts loaded = gson.fromJson(gson.toJson(state.own), OwnLoadouts.class);
		assertEquals(own.id, loaded.usedFor("Barrows").id);
		assertEquals(own.gear.keySet(), loaded.usedFor("Barrows").gear.keySet());
		assertEquals(5, loaded.usedFor("Barrows").count("Swordfish"));
		assertEquals("My Loadout 2", loaded.create("empty", null, data, Set.of(), state).name);
		assertTrue(gson.fromJson("{}", OwnLoadouts.class).list.isEmpty());
	}
}
