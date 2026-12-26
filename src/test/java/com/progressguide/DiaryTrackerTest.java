package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.GuideData.DiaryTask;
import com.progressguide.GuideData.Level;
import com.progressguide.GuideData.Topic;
import com.progressguide.Page.Block;
import com.progressguide.QuestStepInfo.Held;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;

/** Following a diary: which task comes now, what it takes and what happens as tasks get done */
public class DiaryTrackerTest
{
	private static final String VARROCK = "Varrock Easy";

	private GuideData data;
	private GuideContent content;
	private DiaryTracker tracker;
	private Planner planner;
	private PlayerState state;

	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		content = new GuideContent(data, StepLibrary.load(new Gson()));
		tracker = new DiaryTracker(data);
		planner = new Planner(data);
		state = Players.fresh(Account.HARDCORE);
		Players.levels(state, 60);
		state.kudos = 60;
		state.bank = Map.of("bones", 5, "coins", 1000);
		state.gear = new GearPicker(data.gear, state, PlayStyle.SAFER, true, new HashMap<>());
	}

	private Level level(String region, int tier)
	{
		return data.diaries.stream().filter(r -> r.name.equals(region)).findFirst().orElseThrow().levels.get(tier);
	}

	private DiaryTask task(String text)
	{
		return level("Varrock", 0).tasks.stream().filter(task -> task.text.startsWith(text)).findFirst().orElseThrow();
	}

	private void finish(DiaryTask task)
	{
		state.diaryTasks.add(task.check);
	}

	/** What the plugin does each time it reads the player */
	private QuestStepInfo read()
	{
		planner.observe(state);
		state.plan = planner.current(state);
		state.diaryStep = tracker.step(planner.pick(), state);
		return state.diaryStep;
	}

	private String packed()
	{
		return state.plan.entries.stream().map(entry -> entry.getText()).collect(Collectors.joining(", "));
	}

	@Test
	public void everyTaskHasStepsAndEveryDiaryAnEnd()
	{
		data.diaries.forEach(region -> region.levels.forEach(level ->
		{
			assertNotNull(region.name + level.tier, level.finish);
			level.tasks.forEach(task ->
			{
				assertFalse(task.text, task.steps.isEmpty());
				assertTrue(task.text, task.order >= 0);
			});
		}));
	}

	@Test
	public void leadsFromTaskToTask()
	{
		planner.choose(Planner.DIARY + VARROCK);
		QuestStepInfo first = read();
		assertEquals("Varrock Easy Diary", first.getQuest());
		assertEquals("0 of 14 tasks done", first.getPart());
		assertEquals("Browse Thessalia's store", first.getSteps().get(0));
		assertEquals(3, first.getNext().size());
		finish(task("Browse Thessalia"));
		QuestStepInfo second = read();
		assertEquals("Buy a newspaper from Benny in Varrock Square", second.getSteps().get(0));
		assertTrue(second.getSteps().get(1).contains("Benny"));
	}

	@Test
	public void leavesOutWhatFinishedTasksTook()
	{
		planner.choose(Planner.DIARY + VARROCK);
		read();
		assertTrue(packed(), packed().contains("Bones") && packed().contains("Soft clay") && packed().contains("150 coins"));
		finish(task("Give a stray dog"));
		finish(task("Spin a bowl"));
		finish(task("Make a normal plank"));
		read();
		assertFalse(packed(), packed().contains("Bones") || packed().contains("Soft clay") || packed().contains("Logs"));
		assertTrue(packed(), packed().contains("50 coins"));
	}

	@Test
	public void theRouteStepAlsoLeavesThemOut()
	{
		Topic step = new Topic();
		step.id = "diary:Varrock:Easy";
		step.title = "Varrock Easy Diary";
		step.bring = List.of("Bones*1=Bones", "Logs*1=Logs");
		state.route = new Route();
		state.route.steps = List.of(step);
		finish(task("Give a stray dog"));
		String bring = String.join(" ", GuideContent.topics(data, "Route", state).get(0).bring);
		assertFalse(bring, bring.contains("Bones"));
		assertTrue(bring, bring.contains("Logs"));
		planner.choose(Planner.key("Route", step));
		assertEquals("Varrock Easy Diary", read().getQuest());
	}

	@Test
	public void aTaskByItselfGoesOnWithTheRest()
	{
		int number = level("Varrock", 0).tasks.indexOf(task("Give a stray dog"));
		planner.choose(Planner.key(VARROCK, number));
		assertEquals("Give a stray dog a bone", read().getSteps().get(0));
		assertEquals("Give a stray dog a bone", state.plan.title);
		finish(task("Give a stray dog"));
		assertEquals("Browse Thessalia's store", read().getSteps().get(0));
		assertEquals(Planner.DIARY + VARROCK, planner.pick());
		assertNotNull(state.plan);
	}

	@Test
	public void saysWhatIsMissing()
	{
		Players.levels(state, 1);
		level("Varrock", 0).tasks.stream().filter(task -> task.rules.stream().noneMatch(rule -> rule.startsWith("skill:") || rule.startsWith("quest:"))).forEach(this::finish);
		planner.choose(Planner.DIARY + VARROCK);
		QuestStepInfo step = read();
		assertEquals("The tasks that are left need more levels or quests.", step.getSteps().get(0));
		assertTrue(step.getNeeds().stream().allMatch(need -> need.getHeld() == Held.NO));
		assertTrue(step.getNeeds().stream().anyMatch(need -> need.getText().contains("Agility")));
	}

	@Test
	public void endsWithTheReward()
	{
		planner.choose(Planner.DIARY + VARROCK);
		read();
		assertFalse(planner.isFinished());
		level("Varrock", 0).tasks.forEach(this::finish);
		assertTrue(read().getSteps().get(0).contains("Toby"));
		assertTrue(planner.isFinished());
		assertNull(state.plan);
		assertEquals("Varrock Easy Diary", content.side.build(state).title);
	}

	@Test
	public void dangerousTasksComeLastAndSaySo()
	{
		for (int tier = 0; tier < 4; tier++)
		{
			for (GuideData.Region region : data.diaries)
			{
				PlayerState able = Players.maxed(Account.HARDCORE, library());
				able.kudos = 300;
				Level level = region.levels.get(tier);
				QuestStepInfo step = tracker.step(Planner.DIARY + region.name + " " + level.tier, able);
				DiaryTask now = level.tasks.stream().filter(task -> task.text.equals(step.getSteps().get(0))).findFirst().orElse(null);
				if (now != null && now.note != null && now.note.startsWith("!"))
				{
					assertTrue(now.text, level.tasks.stream().allMatch(task -> task.note != null && task.note.startsWith("!")
						|| task.rules.stream().anyMatch(rule -> !Requirement.check(rule, able).isMet())));
					assertTrue(step.getSteps().contains(now.note.substring(1).trim()));
				}
			}
		}
	}

	private static StepLibrary library()
	{
		try
		{
			return StepLibrary.load(new Gson());
		}
		catch (java.io.IOException e)
		{
			throw new AssertionError(e);
		}
	}

	@Test
	public void thePagesHaveTheSwitch()
	{
		Page off = page();
		Block button = off.blocks.stream().filter(block -> "Follow This Diary".equals(block.getText())).findFirst().orElseThrow();
		assertEquals("plan:diary:Varrock Easy", button.getAction());
		planner.choose(Planner.DIARY + VARROCK);
		read();
		Page on = page();
		button = on.blocks.stream().filter(block -> "Follow This Diary".equals(block.getText())).findFirst().orElseThrow();
		assertEquals("plan:" + Planner.OFF, button.getAction());
		assertEquals(Palette.GREEN, button.getColor());
		assertTrue(on.blocks.stream().anyMatch(block -> "Do This Now".equals(block.getText())));
		assertTrue(content.side.build(state).blocks.stream().anyMatch(block -> "Do This Now".equals(block.getText())));
	}

	private Page page()
	{
		return content.build(state, 0).get(DiaryPages.TAB).stream().filter(page -> page.title.equals(VARROCK)).findFirst().orElseThrow();
	}
}
