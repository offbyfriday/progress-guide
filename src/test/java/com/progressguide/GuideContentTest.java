package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.Page.Cell;
import com.progressguide.Page.Mark;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.client.ui.overlay.components.PanelComponent;
import org.junit.Before;
import org.junit.Test;

public class GuideContentTest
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
		state.setup = Players.setup("gloves", Setup.Care.SAFE, Setup.Attention.SOME);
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

	private Page page(String tab, String title)
	{
		return build(1000).get(tab).stream()
			.filter(p -> p.title.equals(title)).findFirst().orElseThrow();
	}

	@Test
	public void everyPageBuilds()
	{
		Map<String, List<Page>> tabs = build(0);
		assertEquals(10, tabs.size());
		tabs.forEach((name, pages) -> assertFalse(name, pages.isEmpty()));
	}

	/** Someone who set everything aside has to be able to find it again */
	@Test
	public void theRouteShowsWhatWasSetAside()
	{
		assertTrue(build(0).get("Route").stream().noneMatch(p -> p.title.equals(SetupPages.SET_ASIDE)));
		String first = state.route.steps.get(0).id;
		state.setup.choose("skip=" + first);
		assertTrue(page("Route", SetupPages.SET_ASIDE).blocks.stream().anyMatch(b -> ("setup:skip=" + first).equals(b.getAction())));
		library.steps.forEach(step -> state.setup.skipped.add(step.id));
		route();
		assertTrue(build(0).get("Route").stream().anyMatch(p -> p.title.equals(SetupPages.SET_ASIDE)));
	}

	/** A new character that has answered nothing and never opened the bank */
	@Test
	public void noTabIsEmptyBeforeTheQuestions()
	{
		state.setup = new Setup();
		state.bankKnown = false;
		build(0).forEach((name, pages) -> assertFalse(name, pages.isEmpty()));
	}

	@Test
	public void questAndSkillNamesExistInTheGame()
	{
		Set<String> quests = Arrays.stream(Quest.values()).map(Quest::getName).collect(Collectors.toSet());
		for (String name : StateReader.questNames(data))
		{
			assertTrue(name, quests.contains(name));
		}
		Set<String> skills = Arrays.stream(Skill.values()).map(Skill::getName).collect(Collectors.toSet());
		data.tabs.stream().flatMap(tab -> tab.topics.stream()).flatMap(topic -> topic.rules.stream())
			.filter(rule -> rule.startsWith("skill:"))
			.forEach(rule -> assertTrue(rule, skills.contains(rule.split(":")[1])));
	}

	@Test
	public void requirementsFollowThePlayer()
	{
		assertFalse(Requirement.check("skill:Slayer:58", state).isMet());
		state.levels.put("Slayer", 58);
		assertTrue(Requirement.check("skill:Slayer:58", state).isMet());

		state.levels.put("Attack", 65);
		state.levels.put("Strength", 64);
		assertFalse(Requirement.check("sum:Attack+Strength:130", state).isMet());
		state.levels.put("Strength", 65);
		assertTrue(Requirement.check("sum:Attack+Strength:130", state).isMet());

		state.quests.put("Underground Pass", QuestState.IN_PROGRESS);
		assertFalse(Requirement.check("quest:Underground Pass", state).isMet());
		assertTrue(Requirement.check("started:Underground Pass", state).isMet());
	}

	@Test
	public void finishedStepsDropOffAndTheNextOneMovesUp()
	{
		List<Page> before = build(0).get("Route");
		assertEquals(10, before.size());
		assertEquals("Cook's Assistant", before.get(0).title);
		assertEquals(Mark.NEXT, before.get(0).mark);
		Players.finish(state, library, "Cook's Assistant");
		List<Page> after = build(0).get("Route");
		assertEquals(10, after.size());
		assertEquals(before.get(1).title, after.get(0).title);
		assertEquals(Mark.NEXT, after.get(0).mark);
	}

	@Test
	public void ownedGearDropsOff()
	{
		assertEquals("Fighter Torso", page("Gear", "Fighter Torso").title);
		state.carried = Map.of("fighter torso", 1);
		assertTrue(build(0).get("Gear").stream().noneMatch(p -> p.title.equals("Fighter Torso")));
	}

	@Test
	public void slayerPagesFollowThePlayer()
	{
		state.combatLevel = 73;
		state.quests.put("Lost City", QuestState.FINISHED);
		state.slayerTask = "Bloodveld";
		state.slayerLeft = 70;
		state.slayerSize = 112;
		state.slayerPoints = 138;
		state.slayerStreak = 8;
		List<Page.Block> blocks = page("Slayer", "Right Now").blocks;
		assertEquals(42, blocks.get(1).getHave());
		assertTrue(blocks.stream().anyMatch(block -> "Chaeldar".equals(block.getText())));
		assertTrue(blocks.stream().anyMatch(block -> "Task 10 pays 50 points".equals(block.getText())));
		state.combatLevel = 75;
		assertTrue(page("Slayer", "Right Now").blocks.stream().anyMatch(block -> "Konar".equals(block.getText())));
		assertEquals(0, GuideContent.slayerPay(10, 4));
		assertEquals(250, GuideContent.slayerPay(10, 100));
	}

	@Test
	public void onlyCompletedThingsAreGreen()
	{
		state.levels.put("Slayer", 60);
		state.quests.put("Priest in Peril", QuestState.FINISHED);
		List<Page.Block> blocks = page("Slayer", "Aberrant Spectres").blocks;
		assertTrue(blocks.stream().anyMatch(b -> b.isStrike() && b.getText().equals("60 Slayer") && b.getColor() == Palette.MUTED));
		assertTrue(blocks.stream().anyMatch(b -> b.isStrike() && b.getText().equals("Priest in Peril") && b.getColor() == Palette.GREEN));
	}

	@Test
	public void usedJewelleryStillCounts()
	{
		state.bank = Map.of("ring of dueling(5)", 1, "prayer potion(3)", 1);
		assertEquals(1, state.count("Ring of dueling(8)"));
		assertEquals(0, state.count("Prayer potion(4)"));
	}

	@Test
	public void birdHouseTimes()
	{
		assertEquals(4000, StateReader.birdHouseReady("3:1000"));
		assertEquals(0, StateReader.birdHouseReady("2:1000"));
		assertEquals(0, StateReader.birdHouseReady("nonsense"));
	}

	@Test
	public void everyIconCanBeDrawn()
	{
		Set<Integer> asked = new HashSet<>();
		Icons icons = new Icons(id ->
		{
			asked.add(id);
			return new BufferedImage(36, 32, BufferedImage.TYPE_INT_ARGB);
		});
		Graphics2D g = new BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB).createGraphics();
		data.tabs.forEach(tab -> icons.draw(g, tab.icon, 0, 0, 18, 18));
		build(0).values().forEach(pages -> pages.forEach(page ->
		{
			assertNotNull(page.title, page.icon);
			icons.draw(g, page.icon, 0, 0, 18, 18);
			// The window draws ticks, choices and the sort arrow itself
			page.blocks.stream().map(Page.Block::getIcon).filter(icon -> icon != null && !icon.startsWith("tick:") && !icon.startsWith("pick:") && !icon.equals("sort"))
				.forEach(icon -> icons.draw(g, icon, 0, 0, 18, 18));
		}));
		assertTrue(asked.size() > 50);
	}

	@Test
	public void skillAndQuestPicturesExist()
	{
		List<String> names = Arrays.stream(Skill.values()).map(skill -> "skill:" + skill.getName()).collect(Collectors.toList());
		names.add("skill:Overall");
		names.add("quest");
		for (String name : names)
		{
			BufferedImage canvas = new BufferedImage(18, 18, BufferedImage.TYPE_INT_ARGB);
			new Icons(id -> null).draw(canvas.createGraphics(), name, 0, 0, 18, 18);
			assertTrue(name, Arrays.stream(canvas.getRGB(0, 0, 18, 18, null, 0, 18)).anyMatch(pixel -> pixel != 0));
		}
	}

	private static QuestStepInfo step(String quest)
	{
		return new QuestStepInfo(quest, "Part 1 of 2: Start", List.of("Talk to someone."), List.of("Or to someone else."),
			List.of(new QuestStepInfo.Need("Rope", QuestStepInfo.Held.NO)), List.of("Dig a hole."));
	}

	private static boolean says(Page page, String text)
	{
		return page.blocks.stream().anyMatch(block -> block.getText().equals(text));
	}

	@Test
	public void theFollowedQuestShowsItsLiveStep()
	{
		state.questStep = step("Druidic Ritual");
		state.guides = state.quests.keySet();
		Map<String, List<Page>> tabs = build(0);
		assertTrue(says(tabs.get("Overview").get(0), "Talk to someone."));
		Page open = tabs.get("Route").stream().filter(page -> page.mark == Mark.NEXT).findFirst().get();
		assertEquals("Druidic Ritual", open.title);
		assertTrue(says(open, "Talk to someone.") && says(open, "Or to someone else.") && says(open, "Rope") && says(open, "Dig a hole."));
	}

	@Test
	public void recipePartsAreFollowed()
	{
		Players.finish(state, library, "Cook's Assistant");
		state.quests.put("Recipe for Disaster - Another Cook's Quest", QuestState.IN_PROGRESS);
		Players.level(state, "Cooking", 10);
		state.questStep = step("Recipe for Disaster - Another Cook's Quest");
		Page open = build(0).get("Route").stream().filter(page -> page.mark == Mark.NEXT).findFirst().get();
		assertEquals("Recipe for Disaster: Start", open.title);
	}

	@Test
	public void aQuestOutsideTheRouteGetsItsOwnPage()
	{
		state.questStep = step("Sheep Shearer");
		List<Page> route = build(0).get("Route");
		assertEquals("Sheep Shearer", route.get(0).title);
		assertEquals(Mark.NEXT, route.get(0).mark);
		assertEquals(1, route.stream().filter(page -> page.mark == Mark.NEXT).count());
	}

	@Test
	public void onlyQuestsWithAGuideCanBeFollowed()
	{
		assertTrue(build(0).get("Route").get(0).blocks.stream().noneMatch(block -> block.getAction() != null && block.getAction().startsWith("follow:")));
		state.guides = state.quests.keySet();
		List<String> quests = build(0).get("Route").get(0).blocks.stream()
			.map(Page.Block::getAction).filter(quest -> quest != null).collect(Collectors.toList());
		assertEquals(List.of("follow:Cook's Assistant"), quests.stream().filter(quest -> quest.startsWith("follow:")).collect(Collectors.toList()));
	}

	@Test
	public void questBoxShowsTheStepAndOnlyWhatIsMissing()
	{
		PanelComponent box = new PanelComponent();
		QuestBoxOverlay.fill(box, new QuestStepInfo("Wanted!", null, List.of("Talk to Sir Tiffy."), List.of(),
			List.of(new QuestStepInfo.Need("Rope", QuestStepInfo.Held.YES), new QuestStepInfo.Need("Spade", QuestStepInfo.Held.NO)),
			List.of("Go to Canifis.", "Go to Rimmington.")), 1);
		// Quest, step, two headings, the spade and the first step coming up
		assertEquals(6, box.getChildren().size());
		assertTrue(box.render(new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB).createGraphics()).height > 0);
	}

	private Cell diary(String name)
	{
		return page("Diaries", "All Diaries").blocks.stream().filter(b -> b.getGrid() != null).findFirst().orElseThrow()
			.getGrid().getCells().stream().filter(cell -> ("open:" + name).equals(cell.getAction())).findFirst().orElseThrow();
	}

	@Test
	public void everyDiaryHasABarAndAGuideBehindIt()
	{
		List<Page> pages = build(0).get("Diaries");
		assertEquals(49, pages.size());
		assertEquals(4, pages.stream().filter(p -> p.listed).count());
		List<Cell> bars = pages.get(0).blocks.stream().filter(b -> b.getGrid() != null).findFirst().orElseThrow()
			.getGrid().getCells().stream().filter(cell -> cell.getNeed() > 0).collect(Collectors.toList());
		assertEquals(48, bars.size());
		assertEquals(492, bars.stream().mapToInt(Cell::getNeed).sum());
		for (Cell bar : bars)
		{
			Page guide = page("Diaries", bar.getAction().substring("open:".length()));
			assertEquals("All Diaries", guide.back);
			assertTrue(guide.aside.blocks.stream().anyMatch(b -> "Reward".equals(b.getText())));
		}
	}

	@Test
	public void diaryTasksFollowTheGame()
	{
		GuideData.Level level = data.diaries.stream().filter(r -> r.name.equals("Varrock")).findFirst().orElseThrow().levels.get(0);
		GuideData.DiaryTask task = level.tasks.stream().findFirst().orElseThrow();
		int before = diary("Varrock Easy").getHave();
		state.diaryTasks.add(task.check);
		assertEquals(before + 1, diary("Varrock Easy").getHave());
		assertTrue(page("Diaries", "Varrock Easy").blocks.stream()
			.anyMatch(b -> task.text.equals(b.getText()) && b.isStrike() && b.getColor() == Palette.GREEN));

		// A finished diary leaves the closest list and another one takes its place
		level.tasks.forEach(t -> state.diaryTasks.add(t.check));
		List<Page> listed = build(0).get("Diaries").stream().filter(p -> p.listed).collect(Collectors.toList());
		assertEquals(4, listed.size());
		assertTrue(listed.stream().noneMatch(p -> p.title.equals("Varrock Easy")));
		assertEquals(492, data.diaries.stream().flatMap(r -> r.levels.stream()).flatMap(l -> l.tasks.stream()).map(t -> t.check).distinct().count());
	}

	@Test
	public void diaryOverviewKeepsTheHighestLevel()
	{
		for (Page page : build(0).get("Diaries"))
		{
			if (page.aside != null)
			{
				List<String> levels = page.aside.blocks.stream().map(Page.Block::getIcon)
					.filter(icon -> icon != null && icon.startsWith("skill:")).collect(Collectors.toList());
				assertEquals(page.title, new HashSet<>(levels).size(), levels.stream().filter(icon -> !icon.equals("skill:Attack")).count()
					+ (levels.contains("skill:Attack") ? 1 : 0));
			}
		}
	}

	@Test
	public void unlocksCanBeTickedAndBossKillsShow()
	{
		assertTrue(page("Overview", "Your Unlocks").blocks.stream()
			.anyMatch(b -> "Gem bag".equals(b.getText()) && "tick:off".equals(b.getIcon()) && "unlock:mlm-gembag".equals(b.getAction())));
		state.places.add("mlm-gembag");
		assertTrue(page("Overview", "Your Unlocks").blocks.stream().anyMatch(b -> "Gem bag".equals(b.getText()) && b.isStrike()));

		state.bossKills.put("Obor", 7);
		List<Cell> bosses = page("Bosses", "All Bosses").blocks.stream().filter(b -> b.getGrid() != null).findFirst().orElseThrow().getGrid().getCells();
		assertEquals(data.bosses.size(), bosses.size());
		assertTrue(bosses.stream().anyMatch(c -> c.getTip().equals(List.of("Obor")) && c.getText().equals("7")));
		assertTrue(bosses.stream().anyMatch(c -> c.getTip().equals(List.of("Bryophyta")) && c.getText().equals("--")));
		assertEquals(Set.of("the gauntlet", "gauntlet"), StateReader.killCountNames("The Gauntlet"));
	}

	@Test
	public void skillsSortByGapLevelAndGain()
	{
		Arrays.stream(Skill.values()).forEach(skill -> state.levels.put(skill.getName(), 50));
		state.levels.put("Mining", 80);
		state.gained.put("Fishing", 2);
		assertEquals(ProgressPages.SKILLS.size(), new HashSet<>(ProgressPages.SKILLS).size());
		assertEquals(Skill.values().length, ProgressPages.SKILLS.size());
		state.skillSort = "level";
		assertTrue(page("Overview", "Skill Goals").blocks.get(1).getText().startsWith("Mining"));
		state.skillSort = "gained";
		assertTrue(page("Overview", "Skill Goals").blocks.get(1).getText().startsWith("Fishing (+2"));
		state.skillSort = "gap";
		assertTrue(page("Overview", "Skill Goals").blocks.get(1).getGoal() > 50);
	}

	@Test
	public void everyPageDrawsAndItsButtonsWork()
	{
		Map<String, List<Page>> tabs = build(0);
		List<String> asked = new ArrayList<>();
		GuideWindow window = new GuideWindow(new Icons(id -> null), Map.of(), asked::add);
		window.setTabs(tabs);
		window.setPosition(new Point(0, 0));
		window.setVisible(true);
		Graphics2D g = new BufferedImage(GuideWindow.WIDTH, GuideWindow.HEIGHT, BufferedImage.TYPE_INT_RGB).createGraphics();
		tabs.forEach((tab, pages) -> pages.forEach(page ->
		{
			window.open(tab, page.title);
			window.move(new Point(300, 200));
			window.draw(g);
		}));

		// A diary's bar opens its guide, and Back returns to the table
		window.open("Diaries", "All Diaries");
		window.draw(g);
		window.press(new Point(340, 170));
		window.release();
		window.draw(g);
		assertTrue(window.openTitle(), window.openTitle().endsWith("Easy"));
		window.press(new Point(60, 80));
		window.release();
		assertEquals("All Diaries", window.openTitle());
		assertTrue(asked.stream().allMatch(action -> action.startsWith(GuideWindow.LOOK)));
	}

	@Test
	public void timersDailiesAndTrainingShow()
	{
		state.levels.put("Fishing", 65);
		state.xp.put("Fishing", 460_465);
		state.xpHour.put("Fishing", 30_000);
		state.patches = List.of(new Timer("Herb Patches", null, 0), new Timer("Tree Patches", null, 1000 + 3600));
		state.dailies.put("Sand from Bert in Yanille", true);
		List<String> now = page("Overview", "Right Now").blocks.stream().map(Page.Block::getText).collect(Collectors.toList());
		assertTrue(now.containsAll(List.of("Training Now", "Fishing to 66", "Herb Patches", "Sand from Bert in Yanille")));
		assertFalse(now.contains("Tree Patches"));
		assertTrue(page("Overview", "Timers").blocks.stream().anyMatch(b -> "Tree Patches, 1 h".equals(b.getText())));
	}

	@Test
	public void everyLoadoutPageCanBecomeThePlan()
	{
		Planner planner = new Planner(data);
		Players.levels(state, 60);
		route();
		planner.choose("topic:Skilling/Motherlode Mine");
		state.plan = planner.current(state);
		Map<String, List<Page>> tabs = build(0);
		assertTrue(tabs.get("Skilling").stream().anyMatch(p -> p.blocks.stream().anyMatch(b -> b.getAction() != null && b.getAction().startsWith("plan:topic:Skilling/"))));
		Page ready = page("Overview", "Get Ready");
		assertEquals(state.plan.title, ready.blocks.get(0).getText());
		assertTrue(ready.blocks.stream().anyMatch(b -> "Not in Your Bank".equals(b.getText())));
	}

	private static boolean canGetReady(Page page)
	{
		return page.blocks.stream().anyMatch(block -> "Get Ready for This".equals(block.getText()));
	}

	@Test
	public void everythingToDoCanBeGottenReadyFor()
	{
		for (Account account : Account.values())
		{
			for (int level : new int[]{1, 30, 60, 85})
			{
				state = Players.fresh(account);
				state.setup = Players.setup("cape", Setup.Care.BALANCED, Setup.Attention.MIX);
				Players.levels(state, level);
				Map<String, List<Page>> tabs = build(0);
				Planner planner = new Planner(data);
				for (String tab : List.of("Route", "Skilling", "Gear", "Slayer", "Drops"))
				{
					List<GuideData.Topic> topics = GuideContent.topics(data, tab, state);
					assertFalse(tab, topics.isEmpty() && level < 85);
					topics.stream().filter(topic -> !GuideContent.isDone(topic, state)).forEach(topic ->
					{
						if (tabs.get(tab).stream().anyMatch(page -> page.title.equals(topic.title)))
						{
							assertTrue(tab + "/" + topic.title, tabs.get(tab).stream().anyMatch(page -> page.title.equals(topic.title) && canGetReady(page)));
						}
						// A switch that is on has to lead somewhere, also after a method is no longer the best one
						planner.choose(Planner.key(tab, topic));
						assertNotNull(tab + "/" + topic.title, planner.current(state));
					});
				}
				// What a quest takes doesn't depend on the player
				for (String quest : account == Account.HARDCORE && level == 1 ? state.quests.keySet() : Set.<String>of())
				{
					state.openQuest = quest;
					Page page = build(0).get(QuestPages.TAB).stream().filter(p -> p.title.equals(quest)).findFirst().orElseThrow();
					assertTrue(quest, canGetReady(page) || List.of("Recipe for Disaster", "Learning the Ropes", "The Frozen Door").contains(quest));
				}
			}
		}
	}

	@Test
	public void everyTierOpensAllOfItsAchievements()
	{
		state.combatTasks.addAll(List.of(0, 32));
		Map<String, List<Page>> tabs = build(0);
		List<Page> pages = tabs.get("Combat");
		int shown = 0;
		for (GuideData.Tier tier : data.tiers)
		{
			String title = tier.name + " Achievements";
			assertTrue(pages.get(0).blocks.stream().anyMatch(b -> ("open:" + title).equals(b.getAction())));
			Page page = pages.stream().filter(p -> p.title.equals(title)).findFirst().get();
			assertFalse(page.listed);
			assertEquals("Reward Tiers", page.back);
			List<String> texts = page.blocks.stream().map(Page.Block::getText).collect(Collectors.toList());
			List<GuideData.CombatTask> mine = data.combatTasks.stream().filter(task -> task.tier.equals(tier.name)).collect(Collectors.toList());
			assertTrue(title, mine.stream().allMatch(task -> texts.contains(task.name)));
			shown += mine.size();
		}
		assertEquals(655, shown);
		assertEquals(655, data.combatTasks.stream().map(task -> task.id).distinct().count());
		Set<String> real = java.util.Arrays.stream(net.runelite.api.Quest.values()).map(net.runelite.api.Quest::getName).collect(Collectors.toSet());
		data.monsterList.forEach(monster -> monster.rules.stream().filter(rule -> rule.startsWith("quest:"))
			.forEach(rule -> assertTrue(rule, real.contains(rule.substring(6)))));

		// Clicking the Easy bar turns the page, and Back returns to the tiers
		GuideWindow window = new GuideWindow(new Icons(id -> null), Map.of(), action -> { });
		window.setTabs(tabs);
		window.setVisible(true);
		window.setPosition(new Point(0, 0));
		window.open("Combat", "Reward Tiers");
		Graphics2D g = new BufferedImage(600, 414, BufferedImage.TYPE_INT_ARGB).createGraphics();
		window.draw(g);
		window.press(new Point(400, 125));
		window.release();
		assertEquals("Easy Achievements", window.openTitle());
		window.draw(g);
		window.press(new Point(60, 80));
		window.release();
		assertEquals("Reward Tiers", window.openTitle());
	}

	@Test
	public void switchingThePlanOffReturnsToItsPage()
	{
		GuideWindow window = new GuideWindow(new Icons(id -> null), Map.of(), action -> { });
		Players.levels(state, 60);
		window.setTabs(build(0));
		window.open("Skilling", "Motherlode Mine");
		window.openPlan();
		assertEquals("Get Ready", window.openTitle());
		window.leavePlan();
		assertEquals("Motherlode Mine", window.openTitle());

		// Switched on by a shortcut on the plan's own page, there is nowhere to return to
		window.open("Overview", "Get Ready");
		window.openPlan();
		window.leavePlan();
		assertEquals("Get Ready", window.openTitle());

		// Switched off on its own page, that page stays
		window.open("Skilling", "Motherlode Mine");
		window.openPlan();
		window.open("Skilling", "Mahogany Homes");
		window.leavePlan();
		assertEquals("Mahogany Homes", window.openTitle());
	}

	@Test
	public void everyBossOpensItsGuide()
	{
		List<Page> pages = build(0).get(BossPages.TAB);
		Page all = pages.stream().filter(p -> p.title.equals(BossPages.ALL)).findFirst().orElseThrow();
		List<Page.Cell> cells = all.blocks.stream().filter(b -> b.getGrid() != null).findFirst().orElseThrow().getGrid().getCells();
		List<String> without = new java.util.ArrayList<>();
		for (int i = 0; i < cells.size(); i++)
		{
			GuideData.Boss boss = data.bosses.get(i);
			if (cells.get(i).getAction() == null)
			{
				without.add(boss.name);
				continue;
			}
			Page guide = pages.stream().filter(p -> p.title.equals(BossPages.title(boss))).findFirst().orElseThrow();
			GuideData.BossGuide written = data.bossGuide(boss.name);
			assertTrue(boss.name, written.style != null && written.danger != null);
			assertFalse(guide.listed);
			assertEquals(BossPages.ALL, guide.back);
			guide.aside.blocks.forEach(b -> assertNotNull(b));
		}
		assertEquals(List.of(), without);
	}

	/** Checked on the wiki's list of safe deaths. A wrong one here costs a hardcore their status. */
	@Test
	public void onlyKnownSafeBossesAreCalledSafe()
	{
		List<String> safe = data.bossGuides.stream().filter(g -> g.safe).flatMap(g -> g.bosses.stream()).sorted().collect(Collectors.toList());
		// Tempoross has no attack that can kill, the rest are on the wiki's list of safe deaths for a hardcore
		assertEquals(List.of("Chambers of Xeric", "Chambers of Xeric: Challenge Mode", "Tempoross", "TzKal-Zuk", "TzTok-Jad"), safe);
	}

	@Test
	public void onlyKnownSafeFightsAreCalledSafe()
	{
		assertEquals(List.of("Chambers of Xeric", "Chambers of Xeric: Challenge Mode", "Fight Caves", "Galvek", "Glough", "Inferno", "Tempoross"),
			data.monsterList.stream().filter(GuideData.Monster::isSafe).map(monster -> monster.name).sorted().collect(Collectors.toList()));
		// The general guide calls nothing else safe
		assertTrue(data.tabs.stream().flatMap(tab -> tab.topics.stream()).noneMatch(topic -> topic.safe));
	}

	/** The fletching knife does what a knife does from the bag, so nobody needs both */
	@Test
	public void oneKnifeIsEnough() throws Exception
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		for (String title : List.of("Longbows and Shortbows", "Barbarian Fishing", "Wintertodt"))
		{
			StepLibrary.Method method = library.methods.stream().filter(m -> m.title.equals(title)).findFirst().orElseThrow();
			String token = method.bring.stream().filter(t -> t.contains("nife")).findFirst().orElseThrow();
			state.bank = Map.of();
			assertEquals("Knife", PackItem.check(token, state).getText());
			assertEquals(PackItem.Status.MISSING, PackItem.check(token, state).getStatus());
			state.bank = Map.of("knife", 1);
			assertEquals("Knife", PackItem.check(token, state).getText());
			state.bank = Map.of("knife", 1, "fletching knife", 1);
			assertEquals("Fletching knife", PackItem.check(token, state).getText());
			assertEquals(PackItem.Status.OWNED, PackItem.check(token, state).getStatus());
		}
	}

	@Test
	public void combatPrayersAreLeftOut()
	{
		data.bossGuides.forEach(guide -> assertFalse(String.join(" ", guide.notes), String.join(" ", guide.notes).matches("(?i).*(protect from|pray |piety).*")));
		assertNull(data.bossGuide("Nobody"));
	}
}
