package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.CollectionLog.Entry;
import com.progressguide.CollectionLog.Section;
import com.progressguide.GuideData.ClueTier;
import com.progressguide.GuideData.Topic;
import com.progressguide.Page.Block;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.StructComposition;
import org.junit.Before;
import org.junit.Test;

/** The clue scrolls and the collection log on the Drops tab */
public class DropsPagesTest
{
	private GuideData data;
	private GuideContent content;
	private PlayerState state;

	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		content = new GuideContent(data, StepLibrary.load(new Gson()));
		state = Players.fresh(Account.HARDCORE);
		state.gear = new GearPicker(data.gear, state, PlayStyle.SAFER, true, new HashMap<>());
	}

	private Page page(String title)
	{
		return content.build(state, 0).get("Drops").stream().filter(page -> page.title.equals(title)).findFirst().orElseThrow();
	}

	private static String text(Page page)
	{
		return page.blocks.stream().map(Block::getText).collect(Collectors.joining("\n"));
	}

	private static Block line(Page page, String start)
	{
		return page.blocks.stream().filter(block -> block.getText() != null && block.getText().startsWith(start)).findFirst().orElseThrow();
	}

	private ClueTier tier(String name)
	{
		return data.clues.stream().filter(tier -> tier.tier.equals(name)).findFirst().orElseThrow();
	}

	@Test
	public void everyRewardAndItemHasAPicture()
	{
		assertEquals(6, data.clues.size());
		for (ClueTier tier : data.clues)
		{
			tier.rewards.forEach(reward -> assertFalse(reward.name, data.itemIcon(reward.name).isEmpty()));
			tier.methods.forEach(method -> assertFalse(method.title, method.body.isEmpty() || method.rate == null || method.where == null));
			assertTrue(tier.methods.stream().allMatch(method -> method.like == null
				|| data.topics("Drops").stream().anyMatch(topic -> topic.title.equals(method.like))));
		}
	}

	@Test
	public void picksTheFirstWayThePlayerCanDo()
	{
		assertEquals("Falador Guards", CluePages.best(tier("Medium"), state).title);
		Players.levels(state, 70);
		assertEquals("Eclectic Implings", CluePages.best(tier("Medium"), state).title);
	}

	@Test
	public void hardcoresGetTheWaysWithoutDangerFirst()
	{
		Players.levels(state, 80);
		Players.level(state, "Hunter", 1);
		assertEquals("Falador Guards", CluePages.best(tier("Medium"), state).title);
		state.account = Account.MAIN;
		assertEquals("Scurrius", CluePages.best(tier("Medium"), state).title);
	}

	@Test
	public void warnsAboutTheWilderness()
	{
		for (String kind : List.of("Hard", "Elite", "Master"))
		{
			assertTrue(kind, page(kind + " Clues").blocks.stream().anyMatch(block -> block.getColor() == Palette.RED && block.getText().contains("Wilderness")));
		}
		assertTrue(text(page("Easy Clues")).contains("No step goes into the Wilderness"));
	}

	@Test
	public void saysWhatADeathCostsOnlyWhereThereIsDanger()
	{
		assertFalse(text(page("Easy Clues")).contains("hardcore status"));
		assertTrue(text(page("Hard Clues")).contains("hardcore status"));
	}

	@Test
	public void countsTowardTheNextScrollCase()
	{
		state.clues.put("Easy", 120);
		assertEquals("120 / 200", line(page("Easy Clues"), "Completed").getRight());
		state.clues.put("Easy", 499);
		assertTrue(text(page("Easy Clues")).contains("At 500 you get the Large spade."));
		state.clues.put("Easy", 900);
		assertEquals("900 / 900", line(page("Easy Clues"), "Completed").getRight());
	}

	@Test
	public void showsCluesAndCasketsLyingAround()
	{
		state.bank = Map.of("scroll box (easy)", 2, "clue scroll (easy)", 1, "reward casket (hard)", 1);
		assertTrue(text(page("Easy Clues")).contains("You have 3 clues to do"));
		assertTrue(text(page("Your Clues")).contains("You have a casket to open"));
	}

	@Test
	public void getsReadyForEveryKind()
	{
		Players.levels(state, 90);
		for (Topic topic : CluePages.topics(data, state))
		{
			Planner planner = new Planner(data);
			planner.choose(Planner.key("Drops", topic));
			assertEquals(topic.title, planner.current(state).title);
			state.plan = planner.current(state);
			assertFalse(topic.title, content.side.build(state).blocks.isEmpty());
			assertFalse(topic.title, content.ready(state).blocks.isEmpty());
		}
	}

	private static CollectionLog log()
	{
		Map<Integer, String> obor = Map.of(20756, "Hill giant club");
		Map<Integer, String> medium = new LinkedHashMap<>();
		medium.put(2577, "Ranger boots");
		medium.put(2579, "Wizard boots");
		return new CollectionLog(List.of(new Section("Bosses", List.of(new Entry("Obor", obor))),
			new Section("Clues", List.of(new Entry("Medium Treasure Trails", medium)))));
	}

	@Test
	public void worksBeforeTheLogIsKnown()
	{
		assertTrue(text(page(LogPages.ALL)).contains("Open your collection log once"));
		state.logSize = 1692;
		state.logCount = 212;
		assertTrue(text(page(LogPages.ALL)).contains("88 more for the Iron staff of collection"));
	}

	@Test
	public void asksForASearchWhileItemsAreMissing()
	{
		state.log = log();
		state.logSize = 3;
		state.logCount = 2;
		state.log.add(20756);
		assertTrue(text(page(LogPages.ALL)).contains("press its search button"));
		state.log.add("Ranger boots");
		assertFalse(text(page(LogPages.ALL)).contains("press its search button"));
		assertTrue(text(page(LogPages.ALL)).contains("Medium Treasure Trails 1/2"));
	}

	@Test
	public void strikesWhatThePlayerHas()
	{
		state.log = log();
		assertTrue(state.log.add(20756));
		assertFalse("not news", state.log.add(20756));
		assertFalse("not in the log", state.log.add(995));
		Block done = line(page("Boss Log"), "Obor");
		assertTrue(done.isStrike());
		assertEquals(Palette.GREEN, done.getColor());
		Block missing = line(page("Clue Log"), "Medium").getDetails().get(0);
		assertFalse(missing.isStrike());
		assertEquals("Ranger boots", missing.getText());
	}

	@Test
	public void namesTheNextRank()
	{
		state.logSize = 1739;
		state.logCount = 1200;
		assertTrue(text(page(LogPages.ALL)).contains("350 more for the Gilded staff"));
		state.logCount = 1739;
		assertTrue(text(page(LogPages.ALL)).contains("Every staff of collection is yours"));
	}

	@Test
	public void readsTheLogFromTheGame()
	{
		Map<Integer, int[]> enums = Map.of(2102, new int[]{1, 2}, 11, new int[]{5}, 12, new int[]{6}, 25, new int[]{100, 200}, 26, new int[]{300});
		Client client = fake(Client.class, call -> call.name.equals("getEnum") ? list(enums.getOrDefault(call.id, new int[0]), call.id) : struct(call.id));
		CollectionLog log = CollectionLog.read(client, id -> "Item " + id);
		assertEquals(List.of("Bosses", "Raids"), log.getSections().stream().map(Section::getName).collect(Collectors.toList()));
		Entry entry = log.getSections().get(0).getEntries().get(0);
		assertEquals("Page 5", entry.getName());
		assertEquals("The newer id takes the place of 200", List.of(100, 201), List.copyOf(entry.getItems().keySet()));
	}

	@Test
	public void doesWithoutALogTheGameHasNot()
	{
		assertNull(CollectionLog.read(fake(Client.class, call -> null), id -> ""));
	}

	private static class Call
	{
		private String name;
		private int id;
	}

	private static <T> T fake(Class<T> type, Function<Call, Object> answer)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, arguments) ->
		{
			Call call = new Call();
			call.name = method.getName();
			call.id = arguments == null ? 0 : (int) arguments[0];
			return answer.apply(call);
		}));
	}

	private static EnumComposition list(int[] values, int id)
	{
		return fake(EnumComposition.class, call -> call.name.equals("getIntVals") ? values : id == 3721 && call.id == 200 ? 201 : -1);
	}

	/** Tab 1 has its pages in list 11, and page 5 its items in list 25 */
	private static StructComposition struct(int id)
	{
		return fake(StructComposition.class, call -> call.name.equals("getStringValue") ? "Page " + id : call.id == 683 ? 10 + id : 20 + id);
	}
}
