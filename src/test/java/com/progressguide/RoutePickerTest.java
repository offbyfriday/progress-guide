package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.GuideData.Topic;
import com.progressguide.Setup.Attention;
import com.progressguide.Setup.Care;
import com.progressguide.StepLibrary.Goal;
import com.progressguide.StepLibrary.Method;
import com.progressguide.StepLibrary.Step;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import org.junit.Before;
import org.junit.Test;

public class RoutePickerTest
{
	private StepLibrary library;

	@Before
	public void setUp() throws Exception
	{
		library = StepLibrary.load(new Gson());
		library.step("");
	}

	private Route pick(PlayerState state, String goal, Care care)
	{
		return new RoutePicker(library).pick(state, Players.setup(goal, care, Attention.SOME));
	}

	private Route pick(PlayerState state, String goal)
	{
		return pick(state, goal, Care.SAFE);
	}

	private Step step(Topic topic)
	{
		return library.step(topic.id);
	}

	/** Does the first step again and again, the way a player would, and returns everything done on the way */
	private Set<String> play(PlayerState state, String goal, Care care)
	{
		Set<String> steps = new HashSet<>();
		RoutePicker picker = new RoutePicker(library);
		Setup setup = Players.setup(goal, care, Attention.SOME);
		for (int i = 0; i < 1500; i++)
		{
			Route route = picker.pick(state, setup);
			if (route.steps.isEmpty())
			{
				return steps;
			}
			Topic next = route.steps.get(0);
			steps.add(next.id);
			if (next.id.startsWith("train:"))
			{
				String[] rule = next.doneWhen.get(0).split(":");
				if (rule[0].equals("level"))
				{
					assertTrue(next.title, state.level(rule[1]) < Integer.parseInt(rule[2]));
					Players.level(state, rule[1], Integer.parseInt(rule[2]));
				}
				else
				{
					for (String skill : List.of("Attack", "Strength", "Defence", "Hitpoints"))
					{
						Players.level(state, skill, Math.min(99, state.level(skill) + 1));
					}
				}
				continue;
			}
			next.rules.forEach(rule -> assertTrue(next.title + " needs " + rule, rule.startsWith("ask:") || rule.startsWith("coins:")
				|| rule.startsWith("kudos:") || Requirement.check(rule, state).isMet() || rule.endsWith(":boost")));
			finish(step(next), state);
		}
		throw new AssertionError("The route never ends, now at " + picker.pick(state, setup).steps.get(0).title);
	}

	private void finish(Step step, PlayerState state)
	{
		if (step.quest != null)
		{
			state.quests.put(step.quest, QuestState.FINISHED);
			state.questPoints += step.qp;
		}
		for (String rule : step.doneWhen)
		{
			String[] part = rule.split(":", 2);
			switch (part[0])
			{
				case "diary":
					state.diaries.add(part[1]);
					break;
				case "begun":
					state.quests.putIfAbsent(part[1], QuestState.IN_PROGRESS);
					state.quests.merge(part[1], QuestState.IN_PROGRESS, (old, now) -> old == QuestState.FINISHED ? old : now);
					break;
				case "kudos":
					state.kudos = Math.max(state.kudos, Integer.parseInt(part[1]));
					break;
				case "ca":
					state.combatPoints = Math.max(state.combatPoints, Integer.parseInt(part[1]));
					break;
				case "varbit":
					state.varbits.put(Integer.parseInt(part[1].split(":")[0]), Integer.parseInt(part[1].split(":")[1]));
					break;
				case "got":
				case "any":
					state.bank = new java.util.HashMap<>(state.bank);
					state.bank.put(part[1].split("[/:]")[0].toLowerCase(java.util.Locale.ROOT), 1);
					break;
				default:
			}
		}
		assertTrue(step.title + " " + step.doneWhen, RoutePicker.isDone(step, state));
	}

	@Test
	public void everythingInTheLibraryIsReal()
	{
		Set<String> quests = Arrays.stream(Quest.values()).map(Quest::getName).collect(Collectors.toSet());
		Set<String> skills = Arrays.stream(Skill.values()).map(Skill::getName).collect(Collectors.toSet());
		Set<String> ids = library.steps.stream().map(step -> step.id).collect(Collectors.toSet());
		assertEquals(library.steps.size(), ids.size());
		Set<String> covered = library.steps.stream().map(step -> step.quest).collect(Collectors.toSet());
		// The first is Tutorial Island, and the library has the parts of the second.
		// The third is a boss door that no goal needs
		quests.stream().filter(quest -> !List.of("Learning the Ropes", "Recipe for Disaster", "The Frozen Door").contains(quest)).forEach(quest -> assertTrue(quest, covered.contains(quest)));
		Stream.concat(library.steps.stream().flatMap(step -> Stream.of(step.rules, step.doneWhen, step.buyRules == null ? List.<String>of() : step.buyRules)),
			library.methods.stream().map(method -> method.rules)).flatMap(List::stream).forEach(rule ->
		{
			String[] part = (rule.startsWith("iron:") ? rule.substring(5) : rule).split(":", 2);
			switch (part[0])
			{
				case "quest":
				case "begun":
				case "part":
				case "started":
					assertTrue(rule, quests.contains(part[1]));
					break;
				case "skill":
				case "level":
					assertTrue(rule, skills.contains(part[1].split(":")[0]));
					break;
				case "step":
					assertTrue(rule, ids.contains(part[1]));
					break;
				case "diary":
					assertTrue(rule, ids.contains(rule));
					break;
				default:
			}
		});
		for (Goal goal : library.goals)
		{
			goal.steps.forEach(id -> assertTrue(goal.id + " " + id, ids.contains(id)));
			goal.skills.keySet().forEach(skill -> assertTrue(skill, skills.contains(skill)));
		}
		library.methods.forEach(method -> method.skills.forEach(skill -> assertTrue(method.title, skills.contains(skill))));
	}

	@Test
	public void everyGoalCanBeFinishedByEveryKindOfAccount()
	{
		library.goals.parallelStream().forEach(goal ->
		{
			for (Account account : Account.values())
			{
				PlayerState state = Players.fresh(account);
				Set<String> played = play(state, goal.id, Care.SAFE);
				Route end = pick(state, goal.id);
				assertEquals(goal.id + " " + account + " left " + end.left, end.total, end.done);
				end.skillGoals.forEach(want -> assertTrue(goal.id + " " + account + " " + want.skill, state.level(want.skill) >= want.level));
				assertTrue(goal.id, played.size() > 5);
			}
		});
	}

	@Test
	public void freePlayersOnlyGetWhatTheyCanDo()
	{
		for (Goal goal : library.goals)
		{
			if (goal.free)
			{
				PlayerState state = Players.fresh(Account.IRONMAN);
				state.member = false;
				for (String id : play(state, goal.id, Care.SAFE))
				{
					assertTrue(id, id.startsWith("train:") || library.step(id).free);
				}
			}
		}
		PlayerState state = Players.fresh(Account.HARDCORE);
		state.member = false;
		Set<String> free = library.methods.stream().filter(method -> method.free).map(method -> method.title).collect(Collectors.toSet());
		pick(state, "start").training.forEach(topic -> assertTrue(topic.title, free.contains(topic.title)));
	}

	@Test
	public void aHardcoreNeverHasToDoAWildernessDiary()
	{
		for (Account account : List.of(Account.HARDCORE, Account.HARDCORE_GROUP))
		{
			for (String id : play(Players.fresh(account), "diary", Care.FAST))
			{
				assertFalse(id, id.startsWith("diary:Wilderness"));
			}
		}
		assertTrue(play(Players.fresh(Account.IRONMAN), "diary", Care.FAST).contains("diary:Wilderness:Elite"));
		// Planning as another account doesn't make a hardcore any safer
		PlayerState state = Players.fresh(Account.HARDCORE);
		Setup setup = Players.setup("diary", Care.FAST, Attention.SOME);
		setup.as = Account.MAIN;
		assertEquals(pick(state, "diary", Care.FAST).total > 0, new RoutePicker(library).pick(state, setup).total > 0);
		state.quests.put("Lost City", QuestState.IN_PROGRESS);
		Topic fight = new RoutePicker(library).pick(state, setup).steps.stream().filter(topic -> step(topic) != null && step(topic).enemyLevel > 0).findFirst().orElseThrow();
		assertEquals(Account.HARDCORE.deathCost(), fight.danger);
	}

	@Test
	public void carefulPlayersFightLater()
	{
		// The first time the tree spirit comes up, a careful hardcore is stronger than a main in a hurry
		assertTrue(combatFor(Account.HARDCORE, Care.SAFE) > combatFor(Account.MAIN, Care.FAST));
	}

	private int combatFor(Account account, Care care)
	{
		PlayerState state = Players.fresh(account);
		RoutePicker picker = new RoutePicker(library);
		Setup setup = Players.setup("cape", care, Attention.SOME);
		for (int i = 0; i < 1500; i++)
		{
			Topic next = picker.pick(state, setup).steps.get(0);
			if (next.title.equals("Lost City"))
			{
				return net.runelite.api.Experience.getCombatLevel(state.level("Attack"), state.level("Strength"), state.level("Defence"),
					state.level("Hitpoints"), state.level("Magic"), state.level("Ranged"), state.level("Prayer"));
			}
			if (next.id.startsWith("train:"))
			{
				String[] rule = next.doneWhen.get(0).split(":");
				for (String skill : rule[0].equals("level") ? List.of(rule[1]) : List.of("Attack", "Strength", "Defence", "Hitpoints"))
				{
					Players.level(state, skill, rule[0].equals("level") ? Integer.parseInt(rule[2]) : Math.min(99, state.level(skill) + 1));
				}
			}
			else
			{
				finish(step(next), state);
			}
		}
		throw new AssertionError();
	}

	@Test
	public void onlyMainsAreToldToBuy()
	{
		Topic main = gear(Account.MAIN, "Abyssal Whip");
		Topic iron = gear(Account.IRONMAN, "Abyssal Whip");
		assertTrue(main.body.stream().anyMatch(line -> line.contains("Grand Exchange")));
		assertTrue(iron.body.stream().noneMatch(line -> line.contains("Grand Exchange")));
		assertTrue(iron.rules.contains("skill:Slayer:85"));
		assertFalse(main.rules.contains("skill:Slayer:85"));
		assertNull(main.danger);
	}

	private Topic gear(Account account, String title)
	{
		return pick(Players.fresh(account), "boss").gear.stream().filter(topic -> topic.title.equals(title)).findFirst().orElseThrow();
	}

	@Test
	public void safeDeathsDependOnTheKindOfHardcore()
	{
		assertTrue(gear(Account.HARDCORE, "Fire Cape").safe);
		assertFalse(gear(Account.HARDCORE_GROUP, "Fire Cape").safe);
		assertEquals(Account.HARDCORE_GROUP.deathCost(), gear(Account.HARDCORE_GROUP, "Fire Cape").danger);
		assertNull(gear(Account.IRONMAN, "Fire Cape").danger);
		SetupPages pages = new SetupPages(library);
		PlayerState group = Players.fresh(Account.HARDCORE_GROUP);
		assertNotNull(pages.deaths(group));
		assertNull(pages.deaths(Players.fresh(Account.GROUP)));
	}

	@Test
	public void wildernessQuestsSaySo()
	{
		for (String quest : List.of("Devious Minds", "Curse of the Empty Lord", "Family Crest", "Enter the Abyss", "Mage Arena I", "Mage Arena II"))
		{
			Step step = library.step("quest:" + quest);
			assertNotNull(quest, step);
			assertTrue(quest, step.wilderness && step.watch != null);
		}
	}

	@Test
	public void notNowBringsUpSomethingElse()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		Setup setup = Players.setup("gloves", Care.SAFE, Attention.SOME);
		RoutePicker picker = new RoutePicker(library);
		String first = picker.pick(state, setup).steps.get(0).id;
		setup.choose("skip=" + first);
		assertTrue(picker.pick(state, setup).steps.stream().noneMatch(topic -> topic.id.equals(first)));
		setup.choose("skip=" + first);
		assertEquals(first, picker.pick(state, setup).steps.get(0).id);
	}

	@Test
	public void whatWasSetAsideCanComeBack()
	{
		Setup setup = Players.setup("max", Care.SAFE, Attention.SOME);
		SetupPages pages = new SetupPages(library);
		assertNull(pages.setAside(setup));
		setup.choose("skip=quest:Cook's Assistant");
		setup.choose("skip=train:Mining");
		List<String> lines = pages.setAside(setup).blocks.stream().map(Page.Block::getText).collect(Collectors.toList());
		assertTrue(lines.toString(), lines.containsAll(List.of("Cook's Assistant", "Train Mining", "Bring Back All")));
		setup.choose("restore=all");
		assertNull(pages.setAside(setup));
	}

	@Test
	public void trainingFollowsHowMuchThePlayerWantsToWatch()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		Players.levels(state, 70);
		Players.finish(state, library, "Bone Voyage", "Priest in Peril");
		RoutePicker picker = new RoutePicker(library);
		long calm = groups(picker.pick(state, Players.setup("max", Care.SAFE, Attention.BARELY)), "Barely Looking");
		long busy = groups(picker.pick(state, Players.setup("max", Care.SAFE, Attention.FOCUS)), "Barely Looking");
		assertTrue(calm + " " + busy, calm > busy);
	}

	private static long groups(Route route, String group)
	{
		return route.training.stream().filter(topic -> group.equals(topic.group)).count();
	}

	@Test
	public void aFinishedPlayerHasNothingLeft()
	{
		PlayerState state = Players.maxed(Account.IRONMAN, library);
		assertTrue(pick(state, "cape").steps.isEmpty());
		assertTrue(pick(state, "max").steps.isEmpty());
	}

	@Test
	public void everyLevelHasAWayToTrain()
	{
		for (String skill : ProgressPages.SKILLS)
		{
			for (int level = 4; level < 99; level++)
			{
				int now = level;
				assertTrue(skill + " " + level, library.methods.stream().anyMatch((Method method) -> method.skills.contains(skill) && method.low <= now && now < method.high && !method.main));
			}
		}
	}

	private static PlayerState fighter()
	{
		PlayerState state = Players.fresh(Account.HARDCORE);
		Players.levels(state, 62);
		for (String quest : List.of("The Corsair Curse", "Dragon Slayer I", "Lost City", "Holy Grail", "Fight Arena", "Waterfall Quest", "Children of the Sun"))
		{
			state.quests.put(quest, QuestState.FINISHED);
		}
		return state;
	}

	private static Topic trains(Route route, String skill)
	{
		return route.training.stream().filter(topic -> List.of(topic.subtitle.split(", ")).contains(skill)).findFirst().orElseThrow();
	}

	@Test
	public void trainsTheWayThePlayerChose()
	{
		PlayerState state = fighter();
		RoutePicker picker = new RoutePicker(library);
		Setup setup = Players.setup("cape", Care.SAFE, Attention.SOME);
		Topic usual = trains(picker.pick(state, setup), "Strength");
		assertEquals("Nightmare Zone", usual.title);
		assertTrue(usual.choices.ways.keySet().containsAll(List.of("Gemstone Crab", "Moss Giants", "Your Slayer Task", "Sand Crabs")));
		assertFalse("needs Bone Voyage", usual.choices.ways.containsKey("Ammonite Crabs"));

		setup.train(usual.choices.key, "Moss Giants");
		Topic chosen = trains(picker.pick(state, setup), "Strength");
		assertEquals("Moss Giants", chosen.title);
		assertEquals("Nightmare Zone", chosen.choices.usual);
		assertFalse("the death warning of the new place", chosen.safe);

		setup.train(chosen.choices.key, null);
		assertEquals("Nightmare Zone", trains(picker.pick(state, setup), "Strength").title);
	}

	@Test
	public void combatStepsOfTheRouteFollowTheChoice()
	{
		PlayerState state = Players.maxed(Account.HARDCORE, library);
		state.quests.put("Dragon Slayer II", QuestState.NOT_STARTED);
		List.of("Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Magic", "Prayer").forEach(skill -> Players.level(state, skill, 62));
		RoutePicker picker = new RoutePicker(library);
		Setup setup = Players.setup("cape", Care.SAFE, Attention.SOME);
		Topic step = picker.pick(state, setup).steps.stream().filter(topic -> topic.title.startsWith("Combat to ")).findFirst()
			.orElseThrow(() -> new AssertionError(picker.pick(state, setup).steps.stream().map(topic -> topic.title).collect(Collectors.toList())));
		setup.train(step.choices.key, "Gemstone Crab");
		Topic after = picker.pick(state, setup).steps.stream().filter(topic -> topic.title.equals(step.title)).findFirst().orElseThrow();
		assertEquals("Gemstone Crab", after.choices.now);
		assertTrue(after.body.toString(), after.body.stream().anyMatch(line -> line.startsWith("Gemstone Crab. ")));
	}

	@Test
	public void outgrownChoicesFallBackToTheGuide()
	{
		PlayerState state = fighter();
		Players.levels(state, 80);
		Setup setup = Players.setup("cape", Care.SAFE, Attention.SOME);
		setup.train("Strength", "Sand Crabs");
		assertEquals("Nightmare Zone", trains(new RoutePicker(library).pick(state, setup), "Strength").title);
	}

	@Test
	public void theGuideNeverPicksTheExtraWaysItself()
	{
		for (int level : new int[]{1, 20, 40, 60, 80})
		{
			for (Attention attention : Attention.values())
			{
				PlayerState state = Players.fresh(Account.HARDCORE);
				Players.levels(state, level);
				Set<String> shown = new RoutePicker(library).pick(state, Players.setup("cape", Care.FAST, attention)).training.stream().map(topic -> topic.title).collect(Collectors.toSet());
				assertTrue(shown.toString(), library.methods.stream().filter(method -> method.extra).noneMatch(method -> shown.contains(method.title)));
			}
		}
		assertTrue("titles are parts of a click", library.methods.stream().noneMatch(method -> method.title.contains("/")));
	}

	@Test
	public void afterTheGlovesComesTheSongOfTheElves()
	{
		assertEquals("elves", library.goal("gloves").then);
		library.goals.stream().filter(goal -> goal.then != null).forEach(goal -> assertNotNull(goal.id, library.goal(goal.then)));
		PlayerState state = fighter();
		Route route = new RoutePicker(library).pick(state, Players.setup("elves", Care.SAFE, Attention.SOME));
		assertTrue(route.skillGoals.stream().anyMatch(want -> want.skill.equals("Herblore") && want.level >= 70));
		assertTrue(route.total > 20);
		state.setup = Players.setup("gloves", Care.SAFE, Attention.SOME);
		Page page = new SetupPages(library).empty(state);
		assertTrue(page.blocks.stream().anyMatch(block -> "setup:goal=elves".equals(block.getAction()) && "Go On With Song of the Elves".equals(block.getText())));
	}
}
