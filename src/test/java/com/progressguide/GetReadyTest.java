package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.GuideData.Topic;
import com.progressguide.Loadout.Entry;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.api.QuestState;
import org.junit.Before;
import org.junit.Test;

/** Remarks like "Combat gear" and "Some food" have to end up as the player's own items, or the bank filter comes up empty. */
public class GetReadyTest
{
	private GuideData data;
	private StepLibrary library;
	private PlayerState state;

	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		library = StepLibrary.load(new Gson());
		state = Players.fresh(Account.HARDCORE);
		Players.levels(state, 60);
		for (String quest : List.of("Dragon Slayer I", "The Fremennik Trials", "Lost City", "Monkey Madness I"))
		{
			state.quests.put(quest, QuestState.FINISHED);
		}
		state.bank = new HashMap<>();
		own("Rune full helm", "Rune platebody", "Rune platelegs", "Dragon scimitar", "Amulet of glory(4)", "Rune kiteshield", "Climbing boots", "Leather gloves",
			"Yew shortbow", "Magic shortbow", "Dramen staff", "Fire battlestaff", "Green d'hide body", "Green d'hide chaps", "Wizard hat", "Blue wizard robe",
			"Lobster", "Swordfish", "Rune pickaxe", "Dragon pickaxe", "Rune axe", "Prayer potion(3)", "Strength potion(4)", "Coins", "Air rune", "Mind rune",
			"Big bones", "Candle lantern", "Rune arrow", "Iron arrow", "Varrock teleport", "Oak logs", "Bucket", "Rune pouch", "Uncut ruby");
		refresh();
	}

	private void own(String... items)
	{
		Stream.of(items).forEach(item -> state.bank.put(item.toLowerCase(), 200));
	}

	private void refresh()
	{
		state.gear = new GearPicker(data.gear, state, PlayStyle.SAFER, true, new HashMap<>());
	}

	private static Topic topic(String title, List<String> wear, List<String> bring)
	{
		Topic topic = new Topic();
		topic.title = title;
		topic.subtitle = "";
		topic.wear = wear;
		topic.bring = bring;
		return topic;
	}

	private Topic method(String title)
	{
		StepLibrary.Method method = library.methods.stream().filter(m -> m.title.equals(title)).findFirst().orElseThrow();
		return topic(title, method.wear, method.bring);
	}

	private Topic step(String title)
	{
		StepLibrary.Step step = library.steps.stream().filter(s -> s.title.equals(title)).findFirst().orElseThrow();
		return topic(title, step.wear, step.bring);
	}

	private Loadout pack(Topic topic)
	{
		return Loadout.of(topic, false, null, null, state);
	}

	private static List<String> worn(Loadout loadout)
	{
		return loadout.entries.stream().filter(Entry::isWorn).map(Entry::getText).collect(Collectors.toList());
	}

	@Test
	public void nightmareZoneShowsGearPotionsAndCoins()
	{
		Loadout loadout = pack(method("Nightmare Zone"));
		assertTrue(worn(loadout).toString(), worn(loadout).containsAll(List.of("Rune platebody", "Rune platelegs", "Dragon scimitar", "Amulet of glory(4)")));
		for (String item : List.of("Coins", "Strength potion(4)", "Prayer potion(3)", "Dragon scimitar"))
		{
			assertTrue(item, loadout.contains(item));
		}
		assertFalse(loadout.contains("Lobster"));
		assertFalse(loadout.contains("Bucket"));
	}

	@Test
	public void combatGearIsForTheStyleAsked()
	{
		assertTrue(worn(pack(topic("", List.of(), List.of("~Combat gear")))).contains("Dragon scimitar"));
		List<String> ranged = worn(pack(topic("", List.of(), List.of("~Magic or ranged combat gear"))));
		assertTrue(ranged.toString(), ranged.contains("Fire battlestaff"));
		ranged = worn(pack(topic("", List.of(), List.of("~Combat gear, preferably ranged or melee"))));
		assertTrue(ranged.toString(), ranged.containsAll(List.of("Magic shortbow", "Rune arrow", "Green d'hide body")));
		assertFalse(ranged.contains("Rune kiteshield"));
		// The style named is the enemy's
		assertTrue(worn(pack(topic("", List.of(), List.of("~Combat gear + food to defeat Ithoi (level 34), who uses magic")))).contains("Dragon scimitar"));
	}

	@Test
	public void ammunitionFitsTheWeapon()
	{
		assertEquals(List.of("Rune arrow", "Iron arrow"), Remark.ammunition("Magic shortbow", state));
		assertEquals(List.of("Iron arrow"), Remark.ammunition("Maple shortbow", state));
		assertEquals(List.of(), Remark.ammunition("Rune crossbow", state));
		assertNull(Remark.ammunition("Dark dagger", state));
		own("Broad bolts", "Runite bolts");
		assertEquals(List.of("Broad bolts"), Remark.ammunition("Rune crossbow", levelled(55)).subList(0, 1));
		assertEquals("Runite bolts", Remark.ammunition("Rune crossbow", levelled(61)).get(0));
	}

	private PlayerState levelled(int ranged)
	{
		PlayerState next = Players.fresh(Account.HARDCORE);
		next.bank = state.bank;
		Players.level(next, "Ranged", ranged);
		Players.level(next, "Slayer", 55);
		return next;
	}

	@Test
	public void toolsAreTheBestThePlayerCanUse()
	{
		Loadout loadout = pack(topic("", List.of(), List.of("~Any pickaxe", "~Your best axe", "~A light source")));
		assertTrue(loadout.contains("Rune axe"));
		assertTrue(loadout.contains("Candle lantern"));
		assertTrue(loadout.contains("Rune pickaxe"));
		assertFalse("Needs 61 Mining", loadout.contains("Dragon pickaxe"));
		assertEquals(3, loadout.at(Loadout.Place.BANKED, state).size());
	}

	@Test
	public void adviceIsNoShoppingList()
	{
		for (String advice : List.of("~Leave rune pouches in the bank", "~Nothing. Food, runes and ammo aren't allowed in", "~Bank everything you would mind losing.", "~27 free spaces",
			"~Leave weapons and armour in the bank. Entrana lets none in."))
		{
			assertTrue(advice, pack(topic("", List.of(), List.of(advice))).isEmpty());
		}
		assertTrue("Gear isn't allowed in", worn(pack(step("Recruitment Drive"))).isEmpty());
		assertTrue(worn(pack(step("Lost City"))).isEmpty());
	}

	@Test
	public void withoutTheBankARemarkStaysARemark()
	{
		state.bankKnown = false;
		refresh();
		Loadout loadout = pack(method("Nightmare Zone"));
		assertEquals(3, loadout.notes().size());
		assertTrue(loadout.isEmpty());
	}

	@Test
	public void aNewPlayerGetsNoMadeUpGear()
	{
		state.bank = new HashMap<>();
		state = levelled(1);
		state.bank.clear();
		refresh();
		assertTrue(worn(pack(topic("", List.of(), List.of("~Combat gear", "~Some food")))).isEmpty());
	}

	/** Whatever a page calls gear or food, the bank has something to show for it */
	@Test
	public void noPageLeavesTheBankEmpty()
	{
		Stream.concat(library.methods.stream().map(m -> topic(m.title, m.wear, m.bring)), library.steps.stream().map(s -> topic(s.title, s.wear, s.bring)))
			.filter(topic -> Stream.concat(topic.wear.stream(), topic.bring.stream()).anyMatch(token -> token.startsWith("~") && (Remark.asksForFood(token.substring(1)) || Remark.style(token.substring(1)) != null)))
			.forEach(topic -> assertFalse(topic.title, state.bank.keySet().stream().noneMatch(pack(topic)::contains)));
	}
}
