package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.Loadout.Entry;
import com.progressguide.Loadout.Place;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.QuestState;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.PanelComponent;
import org.junit.Before;
import org.junit.Test;

public class PlannerTest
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
		Players.levels(state, 60);
		route();
	}

	private void route()
	{
		state.route = new RoutePicker(library).pick(state, state.setup);
	}

	private Map<String, List<Page>> build(long now)
	{
		route();
		return new GuideContent(data, library).build(state, now);
	}

	private static QuestStepInfo step(String quest)
	{
		return new QuestStepInfo(quest, null, List.of("Go."), List.of(), List.of(), List.of());
	}

	private Loadout plan()
	{
		planner.observe(state);
		return planner.current(state);
	}

	private static List<String> texts(List<Entry> entries)
	{
		return entries.stream().map(Entry::getText).collect(Collectors.toList());
	}

	@Test
	public void aNewQuestOrTaskSwitchesItselfOn()
	{
		state.quests.put("Underground Pass", QuestState.FINISHED);
		assertNull(plan());
		assertEquals("Next on Your Route", planner.offers(state).get(0).offer);

		state.slayerTask = "Blue Dragons";
		state.slayerLeft = 40;
		assertEquals("Blue Dragons", plan().title);

		state.questStep = step("Cook's Assistant");
		state.questItems = List.of(Entry.item("Egg", List.of("Egg"), 1));
		assertEquals("Cook's Assistant", plan().title);
		assertTrue(texts(plan().entries).contains("Egg"));
		state.slayerTask = "Turoths";
		assertEquals("Turoths", plan().title);
	}

	@Test
	public void whatIsSwitchedOnByHandStaysUntilItIsOff()
	{
		state.slayerTask = "Greater Demons";
		state.slayerLeft = 40;
		assertEquals("Greater Demons", plan().title);
		planner.choose("topic:Skilling/Motherlode Mine");
		assertEquals("Motherlode Mine", plan().title);
		state.slayerTask = "Turoths";
		state.questStep = step("Wanted!");
		assertEquals("Motherlode Mine", plan().title);

		// Off means off, and nothing takes its place, also after logging in again
		planner.choose(Planner.OFF);
		assertNull(plan());
		assertTrue(planner.offers(state).stream().anyMatch(offer -> offer.title.equals("Motherlode Mine")));
		String saved = planner.save();
		planner = new Planner(data);
		planner.load(saved);
		QuestStepInfo step = state.questStep;
		state.questStep = null;
		state.slayerLeft = 0;
		assertNull(plan());
		state.questStep = step;
		state.slayerLeft = 40;
		assertNull(plan());

		// The same monster again is still a new task
		state.slayerLeft = 90;
		assertEquals("Turoths", plan().title);
	}

	@Test
	public void aSwitchSurvivesASlowLogin()
	{
		planner.choose(Planner.QUEST);
		state.questStep = step("Wanted!");
		assertEquals("Wanted!", plan().title);
		planner.load(planner.save());
		state.questStep = null;
		assertNull(plan());
		state.questStep = step("Wanted!");
		assertEquals("Wanted!", plan().title);
	}

	@Test
	public void anOldPickIsRemembered()
	{
		planner.load("topic:Skilling/Motherlode Mine");
		state.slayerTask = "Turoths";
		state.slayerLeft = 10;
		assertEquals("Motherlode Mine", plan().title);
		// Another way to train may be better by now, but this one was switched on by hand
		Players.level(state, "Mining", 99);
		route();
		assertEquals("Motherlode Mine", plan().title);
		planner.load("auto");
		assertEquals("Turoths", plan().title);
	}

	private List<Page> pages(String tab)
	{
		planner.observe(state);
		state.plan = planner.current(state);
		state.offers = planner.offers(state);
		return build(0).get(tab);
	}

	/** Every switch on every page: on sends it to the planner, and the same line then switches it off. */
	@Test
	public void everySwitchGoesOnAndOff()
	{
		state.slayerTask = "Greater Demons";
		state.slayerLeft = 40;
		state.questStep = step("Cook's Assistant");
		pages("Route");
		int switches = 0;
		for (String tab : List.of("Overview", "Route", "Slayer", "Skilling", "Gear", "Combat", "Drops"))
		{
			for (int i = 0; i < pages(tab).size(); i++)
			{
				planner.choose(Planner.OFF);
				Page page = pages(tab).get(i);
				List<String> off = actions(page);
				for (String action : off)
				{
					planner.choose(action.substring(5));
					assertNotNull(page.title + " " + action, planner.current(state));
					if (!tab.equals("Overview"))
					{
						assertEquals(page.title, List.of("plan:off"), actions(pages(tab).get(i)));
					}
					planner.choose(Planner.OFF);
					assertNull(plan());
					switches++;
				}
			}
		}
		assertTrue("" + switches, switches > 25);
		planner.choose(Planner.OFF);
		assertEquals(List.of("plan:slayer"), actions(pages("Slayer").get(0)));
		assertEquals(List.of("plan:quest"), actions(pages("Route").get(0)));
	}

	private static List<String> actions(Page page)
	{
		return page.blocks.stream().map(Page.Block::getAction).filter(action -> action != null && action.startsWith("plan:"))
			.collect(Collectors.toList());
	}

	@Test
	public void theBankButtonKnowsItsOwnName()
	{
		assertTrue(BankButton.sameName("<col=ff981f>Cook\u00A0Your\u00A0Lobsters</col>", "<col=ff981f>Cook Your Lobsters</col>"));
		assertFalse(BankButton.sameName("quest-helper", "Motherlode Mine"));
	}

	@Test
	public void aFollowedQuestTakesWhatQuestHelperAsksFor()
	{
		state.questStep = step("Death Plateau");
		state.questItems = List.of(Entry.item("Iron bar", List.of("Iron bar"), 1));
		// The guide has a list of its own, and the quest only adds what is not on it
		assertEquals(1, texts(plan().entries).stream().filter(text -> text.equals("Iron bar")).count());
		state.questItems = List.of(Entry.item("Egg", List.of("Egg"), 1));
		assertTrue(texts(plan().entries).contains("Egg"));
		assertFalse(plan().safe);
		assertNotNull(plan().danger);
		// Nothing is lost by a main who dies
		state.account = Account.MAIN;
		route();
		assertNull(plan().danger);
	}

	@Test
	public void itemsMoveFromMissingToBankedToCarried()
	{
		Loadout loadout = new Loadout("Test", null);
		loadout.entries.add(Entry.item("Rope", List.of("Rope"), 1));
		loadout.entries.add(Entry.item("Food", List.of("Swordfish"), 8));
		loadout.entries.add(new Entry("A gem and glass, or coins", List.of(
			List.of(new Loadout.Want(List.of("Enchanted gem"), 1), new Loadout.Want(List.of("Molten glass"), 1)),
			List.of(new Loadout.Want(List.of("Coins"), 10_000)))));
		assertEquals(3, loadout.at(Place.MISSING, state).size());

		PlayerState now = new PlayerState();
		now.bankKnown = true;
		now.bank = Map.of("rope", 1, "swordfish", 5, "enchanted gem", 1, "coins", 9_000);
		now.carried = Map.of("swordfish", 3);
		assertEquals(List.of("Rope", "Food"), texts(loadout.at(Place.BANKED, now)));
		assertEquals(1, loadout.at(Place.MISSING, now).size());

		PlayerState ready = new PlayerState();
		ready.bankKnown = true;
		ready.carried = Map.of("rope", 1, "swordfish", 8, "coins", 10_000);
		assertEquals(3, loadout.at(Place.CARRIED, ready).size());
	}

	@Test
	public void theBankFilterIgnoresDosesAndCharges()
	{
		Loadout loadout = new Loadout("Test", null);
		loadout.entries.add(Entry.item("Prayer potion", List.of("Prayer potion(4)"), 1));
		assertTrue(loadout.contains("Prayer potion(2)"));
		assertFalse(loadout.contains("Prayer cape"));
	}

	@Test
	public void everyActivityWithALoadoutCanBePlanned()
	{
		data.tabs.forEach(tab -> tab.topics.stream().filter(topic -> Loadout.has(topic) && !topic.done).forEach(topic ->
		{
			planner.choose(Planner.key(tab.name, topic));
			Loadout loadout = planner.current(state);
			assertEquals(topic.title, loadout.title);
			assertFalse(topic.title, loadout.entries.isEmpty());
		}));
		data.diaries.forEach(region -> region.levels.forEach(level ->
		{
			for (int i = 0; i < level.tasks.size(); i++)
			{
				planner.choose(Planner.key(region.name + " " + level.tier, i));
				assertEquals(level.tasks.get(i).text, planner.current(state).title);
			}
		}));
	}

	@Test
	public void theReadyCheckWarnsAndLists() throws Exception
	{
		Loadout loadout = new Loadout("Blue Dragons", null);
		loadout.danger = Account.HARDCORE.deathCost();
		loadout.entries.add(Entry.item("Anti-dragon shield", List.of("Anti-dragon shield"), 1));
		state.bank = new HashMap<>(Map.of("anti-dragon shield", 1));
		PanelComponent box = new PanelComponent();
		ReadyOverlay.fill(box, loadout, state);
		// Title, death warning, heading and the shield
		assertEquals(4, box.getChildren().size());
		assertTrue(box.getChildren().get(3) instanceof LineComponent);
		assertTrue(box.render(new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB).createGraphics()).height > 0);
	}

	@Test
	public void timeLeftReadsWell()
	{
		assertEquals("45 min", Timer.left(45 * 60));
		assertEquals("3 h 20 min", Timer.left(200 * 60));
		assertEquals("2 h", Timer.left(2 * 3600));
		assertEquals("3 days", Timer.left(72 * 3600));
	}

	@Test
	public void aClickOnASkillOpensItsTraining()
	{
		route();
		List<String> without = new ArrayList<>();
		for (String skill : ProgressPages.SKILLS)
		{
			String page = GuideData.training(skill, state);
			if (page == null)
			{
				without.add(skill);
				continue;
			}
			String[] part = page.substring(GuideWindow.TURN.length()).split("/");
			assertTrue(page, build(0).get(part[0]).stream().anyMatch(p -> p.title.equals(part[1])));
		}
		// These take a quest first, and this player has done none
		assertEquals(List.of("Herblore", "Prayer", "Hunter", "Sailing"), without);
	}

	@Test
	public void aTaskWithoutAPageGetsTheGeneralSet()
	{
		state.slayerTask = "Banshees";
		state.slayerLeft = 12;
		assertEquals(List.of("plan:off"), actions(pages("Slayer").get(0)));
		assertEquals("Banshees", planner.current(state).title);
		assertFalse(planner.current(state).entries.isEmpty());
	}

	@Test
	public void anyQuestCanBeThePlanBeforeItIsFollowed()
	{
		state.quests.put("Watchtower", net.runelite.api.QuestState.NOT_STARTED);
		state.openQuest = "Watchtower";
		planner.choose("later:Watchtower");
		assertEquals("Watchtower", planner.planned(state));
		assertFalse(planner.current(state).entries.isEmpty());
		state.planGuide = new QuestGuide("Watchtower", "Intermediate", List.of("Gorad (level 68)"), List.of(), List.of(),
			List.of(Loadout.Entry.item("Rope x2", List.of("Rope"), 2)), List.of(), List.of(), List.of(), List.of());
		Loadout plan = planner.current(state);
		assertTrue(plan.contains("Rope"));
		assertTrue(pages("Questing").stream().filter(p -> p.title.equals("Watchtower")).anyMatch(p -> actions(p).contains("plan:off")));
		state.questStep = step("Watchtower");
		assertEquals("quest", planner.current(state).pick);
		state.questStep = null;
		state.quests.put("Watchtower", net.runelite.api.QuestState.FINISHED);
		assertNull(planner.current(state));
	}

	@Test
	public void twoHandedWeaponsLeaveNoRoomForAShield()
	{
		state.bank = java.util.Map.of("dual macuahuitl", 1, "warped sceptre", 1, "magic shortbow (i)", 1, "rune arrow", 60);
		state.bankKnown = true;
		planner.choose("boss:The Hueycoatl");
		Loadout melee = planner.current(state);
		assertTrue(melee.contains("Dual macuahuitl"));
		assertFalse(melee.contains("Adamant kiteshield"));
		planner.choose("boss:Zulrah");
		planner.choosePart("Ranged");
		assertTrue(planner.current(state).contains("Rune arrow"));
		assertFalse(planner.current(state).contains("Bone bolts"));
	}

	@Test
	public void remarksAreNotPartOfAnItem()
	{
		state.bank = java.util.Map.of("nose peg", 1);
		state.bankKnown = true;
		assertEquals(PackItem.Status.OWNED, PackItem.check("-Nose peg, from a Slayer master", state).getStatus());
		assertEquals(PackItem.Status.MISSING, PackItem.check("-Rock hammer, from a Slayer master", state).getStatus());
	}

	@Test
	public void everyBossCanBeThePlan()
	{
		state.bank = java.util.Map.of("Dorgeshuun crossbow", 1, "Bone bolts", 900, "Rune arrow", 60, "Lobster", 70, "Archer helm", 1);
		state.bankKnown = true;
		for (GuideData.BossGuide guide : data.bossGuides)
		{
			for (String boss : guide.bosses)
			{
				planner.choose("boss:" + boss);
				assertNotNull(boss, planner.current(state));
				// Nothing can be taken into the Gauntlet
				assertTrue(boss, planner.current(state).entries.size() >= (boss.contains("Gauntlet") ? 1 : boss.equals("Tempoross") ? 3 : 4));
				Page page = pages("Bosses").stream().filter(p -> p.title.equals(boss + " Guide")).findFirst().orElseThrow();
				assertEquals(boss, List.of("plan:off"), actions(page));
			}
		}
		planner.choose("boss:Vorkath");
		Loadout vorkath = planner.current(state);
		assertEquals(List.of("Ranged", "Melee"), vorkath.parts);
		assertTrue(vorkath.contains("Lobster"));
		assertFalse("nothing the player doesn't have", vorkath.contains("Rune arrow"));
		assertTrue(texts(vorkath.entries).stream().anyMatch(text -> text.startsWith("Your best ranged gear")));
	}

	/** Only a hardcore on their own has safe deaths at bosses, and only a hardcore has something to lose */
	@Test
	public void bossesWarnByAccount()
	{
		state.bankKnown = true;
		for (Account account : Account.values())
		{
			state.account = account;
			for (GuideData.BossGuide guide : data.bossGuides)
			{
				if (guide.page != null)
				{
					// Its page has warnings of its own
					continue;
				}
				planner.choose("boss:" + guide.bosses.get(0));
				Loadout plan = planner.current(state);
				boolean wild = guide.danger.contains("Wilderness");
				assertEquals(account == Account.HARDCORE && guide.safe, plan.safe);
				assertEquals(guide.bosses.get(0) + account, account.isHardcore() || wild, plan.danger != null);
				assertFalse(!account.isHardcore() && plan.danger != null && plan.danger.toLowerCase().contains("safe"));
			}
		}
		GuideData.BossGuide jad = data.bossGuide("TzTok-Jad");
		assertEquals("A death here counts against your group", jad.danger(Account.HARDCORE_GROUP));
	}
}
