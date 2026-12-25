package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.GuideData.Topic;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.api.QuestState;
import org.junit.Before;
import org.junit.Test;

public class GearPickerTest
{
	private GuideData data;
	private StepLibrary library;
	private PlayerState state;
	private final Map<String, String> choices = new HashMap<>();

	/** A player who has what the lists ask for, with middling levels */
	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		library = StepLibrary.load(new Gson());
		state = new PlayerState();
		state.bankKnown = true;
		state.bank = new HashMap<>();
		data.tabs.forEach(tab -> tab.topics.forEach(topic -> ownAll(topic.wear, topic.bring)));
		data.diaries.forEach(region -> region.levels.forEach(level -> level.tasks.forEach(task -> ownAll(task.wear, task.bring))));
		library.methods.forEach(method -> ownAll(method.wear, method.bring));
		// A little better than the gloves in the combat lists
		state.bank.remove("goldsmith gauntlets");
		Map.of("Attack", 61, "Strength", 59, "Defence", 52, "Ranged", 62, "Magic", 62, "Prayer", 45, "Mining", 74, "Slayer", 57,
			"Thieving", 71, "Agility", 55).forEach(state.levels::put);
		state.levels.put("Woodcutting", 71);
		state.levels.put("Fishing", 65);
		for (String quest : List.of("The Fremennik Trials", "Dragon Slayer I", "Monkey Madness I", "Animal Magnetism", "Recruitment Drive"))
		{
			state.quests.put(quest, QuestState.FINISHED);
		}
		refresh(PlayStyle.SAFER);
	}

	/** The first thing each line of a list asks for */
	private void ownAll(List<String> wear, List<String> bring)
	{
		Stream.concat(wear.stream(), bring.stream()).filter(PackItem::isItem)
			.forEach(token -> state.bank.putIfAbsent(PackItem.itemName(token).toLowerCase(Locale.ROOT), 10_000));
	}

	private void own(String item, int amount)
	{
		state.bank.merge(item.toLowerCase(Locale.ROOT), amount, Integer::sum);
	}

	private void refresh(PlayStyle style)
	{
		PlayerState next = new PlayerState();
		next.bankKnown = state.bankKnown;
		next.bank = state.bank;
		next.levels.putAll(state.levels);
		next.quests.putAll(state.quests);
		state = next;
		state.gear = new GearPicker(data.gear, state, style, true, choices);
	}

	private Topic topic(String tab, String title)
	{
		if (tab.equals("Skilling"))
		{
			StepLibrary.Method method = library.methods.stream().filter(m -> m.title.equals(title)).findFirst().orElseThrow();
			Topic topic = new Topic();
			topic.title = title;
			topic.subtitle = method.skills.get(0);
			topic.wear = method.wear;
			topic.bring = method.bring;
			return topic;
		}
		return data.tabs.stream().filter(t -> t.name.equals(tab)).flatMap(t -> t.topics.stream()).filter(t -> t.title.equals(title)).findFirst().orElseThrow();
	}

	private List<String> wear(String tab, String title)
	{
		return Loadout.gear(topic(tab, title), tab.equals("Slayer"), state).stream().map(GearPicker.Pick::getToken).collect(Collectors.toList());
	}

	private List<String> with(String tab, String title, String... items)
	{
		for (String item : items)
		{
			own(item, 1);
		}
		refresh(PlayStyle.SAFER);
		return wear(tab, title);
	}

	@Test
	public void startsFromTheHandWrittenLists()
	{
		data.tabs.forEach(tab -> tab.topics.forEach(topic -> assertEquals(tab.name + "/" + topic.title, topic.wear, wear(tab.name, topic.title))));
		data.diaries.forEach(region -> region.levels.forEach(level -> level.tasks.forEach(task ->
			assertEquals(task.wear, Loadout.gear(task, state).stream().map(GearPicker.Pick::getToken).collect(Collectors.toList())))));
	}

	@Test
	public void everyGearUpgradeReplacesTheOldPiece()
	{
		state.levels.putAll(Map.of("Attack", 75, "Strength", 75, "Defence", 60, "Prayer", 70));
		state.quests.put("The Slug Menace", QuestState.FINISHED);
		state.quests.put("The Fremennik Isles", QuestState.FINISHED);
		Map<String, Integer> before = new HashMap<>(state.bank);
		for (String item : List.of("Fighter torso", "Dragon defender", "Blood Moon chestplate", "Blood Moon tassets", "Blood Moon helm", "Rune gloves",
			"Barrows gloves", "Helm of Neitiznot", "Fire cape", "Zombie axe", "Dragon boots", "Abyssal whip"))
		{
			state.bank = new HashMap<>(before);
			assertTrue(item, with("Slayer", "Fire Giants", item).contains(item));
		}
		state.bank = new HashMap<>(before);
		// Prayer gear is for where he prays
		assertTrue(with("Slayer", "Fire Giants", "Proselyte hauberk", "Proselyte cuisse").containsAll(List.of("Proselyte hauberk", "Proselyte cuisse")));
		assertTrue(with("Slayer", "Fire Giants", "Fighter torso").contains("Fighter torso"));
	}

	@Test
	public void waitsForTheLevelsAndTheQuest()
	{
		assertFalse(with("Slayer", "Fire Giants", "Dragon defender", "Zombie axe", "Helm of Neitiznot").contains("Dragon defender"));
		assertTrue(wear("Slayer", "Fire Giants").containsAll(List.of("Berserker helm", "Adamant kiteshield", "Dragon scimitar")));
		state.levels.put("Defence", 60);
		assertTrue(with("Slayer", "Fire Giants").containsAll(List.of("Berserker helm", "Dragon defender", "Dragon scimitar")));
		state.quests.put("The Fremennik Isles", QuestState.FINISHED);
		assertTrue(with("Slayer", "Fire Giants").contains("Helm of Neitiznot"));
	}

	@Test
	public void keepsWhatIsThereForAReason()
	{
		state.levels.putAll(Map.of("Attack", 75, "Defence", 75));
		List<String> basilisks = with("Slayer", "Basilisks", "Dragon defender", "Abyssal whip", "Berserker ring", "Fire cape");
		assertTrue(basilisks.contains("Mirror shield"));
		assertTrue(basilisks.contains("Fire cape"));
		assertTrue(basilisks.stream().anyMatch(token -> token.startsWith("Ring of life")));
		assertTrue(wear("Slayer", "Turoths").contains("Leaf-bladed sword"));
		assertTrue(with("Slayer", "Blue Dragons", "Rune kiteshield", "Dragon kiteshield").contains("Anti-dragon shield"));
		assertTrue(wear("Slayer", "Blue Dragons").contains("Ava's accumulator"));
	}

	@Test
	public void aSlayerHelmetIsForTasksAndCoversTheMasks()
	{
		assertTrue(with("Slayer", "Fire Giants", "Slayer helmet").contains("Slayer helmet"));
		assertTrue(wear("Slayer", "Dust Devils").contains("Slayer helmet"));
		assertFalse(wear("Slayer", "Dust Devils").contains("Facemask"));
		assertTrue(wear("Slayer", "Aberrant Spectres").contains("Slayer helmet"));
		assertTrue(wear("Drops", "Zombie Axe").contains("Berserker helm"));
	}

	@Test
	public void skillingTakesOutfitsAndBetterTools()
	{
		List<String> mining = with("Skilling", "Motherlode Mine", "Prospector helmet", "Prospector legs", "Graceful legs", "Graceful top", "Dragon pickaxe");
		assertTrue(mining.containsAll(List.of("Prospector helmet", "Prospector legs", "Graceful top")));
		assertFalse(mining.contains("Graceful hood") || mining.contains("Graceful legs"));
		assertTrue(wear("Skilling", "Canifis Rooftop").containsAll(List.of("Graceful hood", "Graceful top", "Graceful legs")));
	}

	@Test
	public void aChoiceStaysUntilItIsUndone()
	{
		choices.put("melee/feet", "Rogue boots");
		refresh(PlayStyle.SAFER);
		assertTrue(wear("Slayer", "Fire Giants").contains("Rogue boots"));
		assertTrue(wear("Slayer", "Blue Dragons").contains("Climbing boots"));
		// Something the player no longer has can't be worn
		state.bank.remove("rogue boots");
		refresh(PlayStyle.SAFER);
		assertTrue(wear("Slayer", "Fire Giants").contains("Climbing boots"));
	}

	@Test
	public void showsTheListsAsWrittenUntilTheBankIsSeen()
	{
		state.bankKnown = false;
		state.bank = new HashMap<>();
		refresh(PlayStyle.SAFER);
		assertEquals(topic("Slayer", "Fire Giants").wear, wear("Slayer", "Fire Giants"));
	}

	private List<String> summary(String tab, String title)
	{
		Loadout loadout = Loadout.of(topic(tab, title), tab.equals("Slayer"), null, null, state);
		return Loadout.summary(loadout.at(Loadout.Place.BANKED, state));
	}

	@Test
	public void theSmallBoxNamesTheSetAndWhatIsSpecial()
	{
		List<String> turoths = summary("Slayer", "Turoths");
		assertTrue(turoths.toString(), turoths.containsAll(List.of("Combat Gear - Melee", "Leaf-bladed sword")));
		assertFalse(turoths.contains("Rune platebody") || turoths.contains("Holy blessing"));
		assertTrue(summary("Slayer", "Blue Dragons").containsAll(List.of("Combat Gear - Ranged", "Anti-dragon shield", "400 bone bolts")));
		assertTrue(summary("Skilling", "Motherlode Mine").containsAll(List.of("Skilling Gear", "Hammer, to fix the water wheel")));

		// The last pieces are named, so nothing is left behind without knowing what
		state.carried = new HashMap<>(state.bank);
		state.carried.remove("ring of life");
		state.carried.remove("climbing boots");
		assertEquals(List.of("Climbing boots", "Ring of life, in case things go wrong"), summary("Slayer", "Fire Giants"));
	}

	@Test
	public void theSmallBoxStaysSmall()
	{
		data.tabs.forEach(tab -> tab.topics.stream().filter(Loadout::has).forEach(topic ->
		{
			int lines = summary(tab.name, topic.title).size();
			assertTrue(tab.name + "/" + topic.title + " " + lines + " " + summary(tab.name, topic.title), lines <= 17);
		}));
	}

	@Test
	public void aNewPlayerIsNotToldToWearWhatTheyDoNotHave()
	{
		state = new PlayerState();
		state.bankKnown = true;
		state.bank = new HashMap<>(Map.of("bronze dagger", 1));
		refresh(PlayStyle.SAFER);
		List<String> tasks = wear("Slayer", "Fire Giants");
		assertFalse(tasks.contains("Dragon scimitar") || tasks.contains("Berserker helm") || tasks.contains("Holy blessing"));
		assertTrue(wear("Skilling", "Motherlode Mine").isEmpty());
	}
}
