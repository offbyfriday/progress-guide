package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.Loadout.Entry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.runelite.api.QuestState;
import org.junit.Before;
import org.junit.Test;

public class CleanupTest
{
	private GuideData data;
	private StepLibrary library;
	private PlayerState state;
	private Cleanup cleanup;

	@Before
	public void setUp() throws Exception
	{
		data = GuideData.load(new Gson());
		library = StepLibrary.load(new Gson());
		cleanup = new Cleanup(data, library);
		state = new PlayerState();
		state.bankKnown = true;
		state.bank = new HashMap<>();
		data.junk.forEach(junk -> state.bank.put(junk.item.toLowerCase(), junk.item.equals("Burnt lobster") ? 170 : 1));
		data.junk.stream().filter(junk -> junk.quest != null).forEach(junk -> state.quests.put(junk.quest, QuestState.FINISHED));
		state.gear = new GearPicker(data.gear, state, PlayStyle.SAFER, true, Map.of());
	}

	private List<String> lines()
	{
		return cleanup.page(state).blocks.stream().map(Page.Block::getText).collect(Collectors.toList());
	}

	@Test
	public void nothingTheGuideUsesIsJunk()
	{
		// Every item on the list has to pass the check against the guide's own lists, or it doesn't belong there
		state.cleanupPicks = data.junk.stream().filter(junk -> junk.ask).map(junk -> junk.item).collect(Collectors.toSet());
		assertEquals(data.junk.stream().map(junk -> junk.item.toLowerCase()).collect(Collectors.toSet()), cleanup.names(state));
	}

	@Test
	public void certainJunkGoesAndDoubtfulItemsWait()
	{
		Set<String> names = cleanup.names(state);
		assertTrue(names.contains("burnt lobster"));
		assertTrue(names.contains("rotten food"));
		assertFalse(names.contains("grail bell"));
		assertTrue(lines().contains("Burnt lobster x170"));
		assertTrue(lines().contains("Grail bell"));
	}

	@Test
	public void aClickMovesAnItem()
	{
		state.cleanupPicks = Set.of("Burnt lobster", "Grail bell");
		assertFalse(cleanup.names(state).contains("burnt lobster"));
		assertTrue(cleanup.names(state).contains("grail bell"));
		assertTrue(lines().contains("Keeping, Click to Undo"));
	}

	@Test
	public void questLeftoversStayUntilTheQuestIsFinished()
	{
		state.quests.put("The Grand Tree", QuestState.IN_PROGRESS);
		assertFalse(cleanup.names(state).contains("glough's key"));
		assertFalse(lines().contains("Glough's key"));
	}

	@Test
	public void whatIsNeededNowStays()
	{
		state.questItems = List.of(Entry.item("Burnt fish", List.of("Burnt fish"), 1));
		assertFalse(cleanup.names(state).contains("burnt fish"));
		state.plan = new Loadout("Trip", null);
		state.plan.entries.add(Entry.item("Steel boots", List.of("Steel boots"), 1));
		assertFalse(cleanup.names(state).contains("steel boots"));
	}
}
