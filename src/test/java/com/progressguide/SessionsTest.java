package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.GuideData.Topic;
import com.progressguide.StepLibrary.Session;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.Before;
import org.junit.Test;

/** Whether the guide waits with cooking, fletching and the like until there is enough for a good session */
public class SessionsTest
{
	private static final String COOK = "Cook at the Rogues' Den";

	private StepLibrary library;
	private Sessions sessions;
	private PlayerState state;

	@Before
	public void setUp() throws Exception
	{
		library = StepLibrary.load(new Gson());
		sessions = new Sessions(library);
		state = Players.fresh(Account.HARDCORE);
		Players.levels(state, 65);
		state.bankKnown = true;
		state.bank = new HashMap<>(Map.of("raw lobster", 40, "raw swordfish", 45, "raw tuna", 372, "raw herring", 205, "raw sardine", 272, "raw shark", 20));
	}

	private List<Topic> training(Setup.Attention attention)
	{
		return new RoutePicker(library).pick(state, Players.setup("cape", Setup.Care.SAFE, attention)).training;
	}

	private String page(String tab, String title) throws Exception
	{
		state.setup = Players.setup("cape", Setup.Care.SAFE, Setup.Attention.BARELY);
		state.route = new RoutePicker(library).pick(state, state.setup);
		Page page = new GuideContent(DATA, library).build(state, 0).get(tab).stream().filter(p -> p.title.equals(title)).findFirst().orElseThrow();
		return page.group + "|" + page.blocks.stream().map(block -> block.getText() + "~" + block.getAction()).collect(Collectors.joining("|"));
	}

	private static final GuideData DATA = load();

	private static GuideData load()
	{
		try
		{
			return GuideData.load(new Gson());
		}
		catch (java.io.IOException e)
		{
			throw new AssertionError(e);
		}
	}

	@Test
	public void everyNameFitsAMethodAndEveryItemHasALevel()
	{
		List<String> titles = library.methods.stream().map(method -> method.title).collect(Collectors.toList());
		for (Session session : library.sessions)
		{
			assertTrue(session.name, session.hour > 0 && !session.items.isEmpty() && session.save != null && session.doing != null);
			assertTrue(session.name, ProgressPages.SKILLS.contains(session.skill));
			assertTrue(session.name, session.ways.stream().anyMatch(way -> titles.contains(way) || way.contains("Your")));
			session.items.forEach(item -> assertTrue(item.name, item.level > 0));
		}
	}

	@Test
	public void lowFishDoesNotCount()
	{
		Session fish = sessions.of(COOK, state);
		assertEquals("sharks need 80 Cooking, tuna is small fry", 85, Sessions.have(fish, state));
		assertFalse(Sessions.isReady(fish, state));
		// Someone who just started cooks what there is
		Players.levels(state, 32);
		assertEquals(372, Sessions.have(fish, state));
		Players.levels(state, 99);
		assertEquals("lobsters never get too small", 105, Sessions.have(fish, state));
	}

	@Test
	public void waitsUntilThereIsAnHour() throws Exception
	{
		String page = page("Skilling", COOK);
		assertTrue(page, page.startsWith(Sessions.WAITING) && page.contains("About 3 minutes of cooking.") && page.contains("Fish more first"));
		state.bank.put("raw lobster", 1400);
		page = page("Skilling", COOK);
		assertTrue(page, page.startsWith("Barely Looking") && page.contains("About 1 hour of cooking.") && !page.contains("Fish more first"));
	}

	@Test
	public void sendsYouFishingInTheMeantime() throws Exception
	{
		assertTrue(training(Setup.Attention.SOME).stream().anyMatch(topic -> topic.title.equals("Lobsters")));
		assertTrue(page("Skilling", COOK), page("Skilling", COOK).contains("Lobsters~turn:Skilling/Lobsters"));
		assertTrue(page("Skilling", "Lobsters").contains("Saving Up for Later"));
		state.bank.put("raw lobster", 1500);
		assertFalse(training(Setup.Attention.SOME).stream().anyMatch(topic -> topic.title.equals("Lobsters")));
	}

	@Test
	public void onlyForAccountsThatCannotBuy()
	{
		state.account = Account.MAIN;
		assertNull(sessions.of(COOK, state));
		state.account = Account.IRONMAN;
		assertFalse(sessions.of(COOK, state) == null);
		state.bankKnown = false;
		assertNull("nobody knows what is in the bank", sessions.of(COOK, state));
	}

	@Test
	public void saysTheTimeInWords()
	{
		Session fish = sessions.of(COOK, state);
		assertEquals("Not enough to start cooking yet.", Sessions.time(5, fish));
		assertEquals("About 1 minute of cooking.", Sessions.time(30, fish));
		assertEquals("About 55 minutes of cooking.", Sessions.time(1399, fish));
		assertEquals("About 1 hour and 10 minutes of cooking.", Sessions.time(1650, fish));
		assertEquals("About 8 hours of cooking.", Sessions.time(11500, fish));
	}
}
