package com.progressguide;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.progressguide.QuestStepInfo.Held;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.gameval.InventoryID;
import org.junit.Before;
import org.junit.Test;

/** Follows quests in a made-up game */
public class QuestTrackerTest
{
	private static final int SCENE = 3200;

	private final Map<Integer, Integer> varps = new HashMap<>();
	private final Map<Integer, Integer> varbits = new HashMap<>();
	private final Map<Integer, Integer> inventory = new HashMap<>();
	private QuestLibrary quests;
	private QuestTracker tracker;

	@Before
	public void setUp() throws Exception
	{
		quests = QuestLibrary.load(new Gson());
		IndexedObjectSet<?> nobody = fake(IndexedObjectSet.class, Map.of("iterator", List.of().iterator()));
		WorldView world = fake(WorldView.class, Map.of("npcs", nobody, "isTopLevel", true, "getBaseX", SCENE, "getBaseY", SCENE));
		Player player = fake(Player.class, Map.of("getLocalLocation", new LocalPoint(6400, 6400, 0)));
		ItemContainer items = (ItemContainer) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ItemContainer.class}, (proxy, method, args) ->
			method.getName().equals("count") && args != null ? inventory.getOrDefault((Integer) args[0], 0) : 0);
		Client client = (Client) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Client.class}, (proxy, method, args) ->
		{
			switch (method.getName())
			{
				case "getVarpValue":
					return varps.getOrDefault((Integer) args[0], 0);
				case "getVarbitValue":
					return varbits.getOrDefault((Integer) args[0], 0);
				case "getItemContainer":
					return args[0].equals(InventoryID.INV) ? items : null;
				case "getLocalPlayer":
					return player;
				case "getTopLevelWorldView":
				case "getWorldView":
				case "findWorldViewFromWorldPoint":
					return world;
				default:
					return empty(method.getReturnType());
			}
		});
		tracker = new QuestTracker(client, quests);
	}

	private static Object empty(Class<?> type)
	{
		return type == boolean.class ? (Object) false : type == int.class ? (Object) 0 : null;
	}

	@SuppressWarnings("unchecked")
	private static <T> T fake(Class<T> type, Map<String, Object> answers)
	{
		return (T) Proxy.newProxyInstance(QuestTrackerTest.class.getClassLoader(), new Class<?>[]{type},
			(proxy, method, args) -> answers.getOrDefault(method.getName(), empty(method.getReturnType())));
	}

	private void at(String quest, int stage)
	{
		QuestLibrary.Data data = quests.find(quest);
		(data.varbit >= 0 ? varbits : varps).put(Math.max(data.varbit, data.varp), stage);
	}

	/** Whatever the game says, every stage of every quest leads to something to do */
	@Test
	public void everyStageHasAStep()
	{
		for (String quest : quests.names())
		{
			for (String stage : quests.find(quest).stages.keySet())
			{
				at(quest, stage.equals("any") ? 0 : Integer.parseInt(stage));
				QuestStepInfo step = tracker.read(quest);
				assertNotNull(quest + " " + stage, step);
				assertEquals(quest, step.getQuest());
			}
		}
	}

	@Test
	public void theStepFollowsTheQuest()
	{
		at("Wanted!", 0);
		assertEquals(List.of("Talk to Sir Tiffy Cashien in Falador Park."), tracker.read("Wanted!").getSteps());
		assertEquals("Part 1 of 5: Getting started", tracker.read("Wanted!").getPart());
		assertFalse(tracker.read("Wanted!").getNext().isEmpty());
		String first = tracker.read("Wanted!").getSteps().get(0);
		at("Wanted!", 4);
		assertFalse(tracker.read("Wanted!").getSteps().contains(first));
	}

	@Test
	public void whatIsCarriedCounts()
	{
		QuestStepInfo before = tracker.read("Cook's Assistant");
		assertTrue(before.getNeeds().toString(), before.getNeeds().stream().allMatch(need -> need.getHeld() == Held.NO));
		quests.find("Cook's Assistant").checks.stream().filter(check -> check.kind.equals("item") || check.kind.equals("carried"))
			.forEach(check -> inventory.put(check.values[0], 5));
		QuestStepInfo after = tracker.read("Cook's Assistant");
		assertTrue(after.toString(), after.getNeeds().stream().allMatch(need -> need.getHeld() == Held.YES));
	}

	@Test
	public void anUnknownStageSaysSo()
	{
		at("Cook's Assistant", 77);
		assertEquals(1, tracker.read("Cook's Assistant").getSteps().size());
		assertNull(tracker.read("Not a Quest"));
		assertNull(tracker.read(null));
	}
}
