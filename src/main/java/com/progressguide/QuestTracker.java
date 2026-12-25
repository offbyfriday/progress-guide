package com.progressguide;

import com.progressguide.QuestLibrary.Branch;
import com.progressguide.QuestLibrary.Check;
import com.progressguide.QuestLibrary.Data;
import com.progressguide.QuestLibrary.Step;
import com.progressguide.QuestStepInfo.Held;
import com.progressguide.QuestStepInfo.Need;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.ItemContainer;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InventoryID;

/**
 * Works out which step of a quest the player is on, from how far the game says they are, what they carry and where they
 * stand. It only reads. Everything here must run on the client thread.
 */
class QuestTracker
{
	private static final String ANY_STAGE = "any";
	private static final int NEXT_STEPS = 3;
	private static final int OTHER_STEPS = 2;
	private static final int INVENTORY_SIZE = 28;
	private static final int NO_STEP = Integer.MIN_VALUE;

	private final Client client;
	private final QuestLibrary library;
	/** Checks that only have to be met once, for the quest they belong to */
	private final Set<Integer> passed = new HashSet<>();
	private String passedFor;

	@Inject
	QuestTracker(Client client, QuestLibrary library)
	{
		this.client = client;
		this.library = library;
	}

	/** What to do now for a quest that isn't finished. Null when there is no guide for it. */
	QuestStepInfo read(String quest)
	{
		Data data = quest == null ? null : library.find(quest);
		if (data == null)
		{
			return null;
		}
		if (!quest.equals(passedFor))
		{
			passed.clear();
			passedFor = quest;
		}
		int stage = data.varbit >= 0 ? client.getVarbitValue(data.varbit) : data.varp >= 0 ? client.getVarpValue(data.varp) : -1;
		Integer start = data.stages.getOrDefault(String.valueOf(stage), data.stages.get(ANY_STAGE));
		if (start == null)
		{
			return new QuestStepInfo(quest, null, List.of("Check your quest journal for this part."), List.of(), List.of(), List.of());
		}
		Reading reading = new Reading(data);
		List<Integer> others = new ArrayList<>();
		int found = reading.follow(start, others);
		return found == NO_STEP ? null : describe(quest, data, reading, data.steps.get(-1 - found), others);
	}

	private static QuestStepInfo describe(String quest, Data data, Reading reading, Step step, List<Integer> others)
	{
		List<String> now = texts(data, step);
		List<String> maybe = others.stream().map(other -> texts(data, data.steps.get(-1 - other)))
			.filter(lines -> !lines.isEmpty()).map(lines -> lines.get(lines.size() - 1))
			.filter(line -> !now.contains(line)).distinct().limit(OTHER_STEPS).collect(Collectors.toList());
		List<Need> needs = step.needs.stream().map(data.stepNeeds::get)
			.map(need -> new Need(need.text, held(need.met < 0 ? null : reading.isMet(need.met)))).collect(Collectors.toList());
		String part = null;
		List<String> next = new ArrayList<>();
		if (step.part >= 0)
		{
			part = "Part " + (step.part + 1) + " of " + data.parts.size() + ": " + data.parts.get(step.part).name;
			for (int i = step.part; i < data.parts.size(); i++)
			{
				List<String> steps = data.parts.get(i).steps;
				next.addAll(steps.subList(i == step.part ? step.step + 1 : 0, steps.size()));
			}
			next.removeIf(now::contains);
		}
		return new QuestStepInfo(quest, part, now, maybe, needs, next.stream().distinct().limit(NEXT_STEPS).collect(Collectors.toList()));
	}

	private static List<String> texts(Data data, Step step)
	{
		return step.text.stream().map(data.texts::get).collect(Collectors.toList());
	}

	private static Held held(Boolean met)
	{
		return met == null ? Held.UNKNOWN : met ? Held.YES : Held.NO;
	}

	/** One look at the player. A check that this plugin can't read is null, for unknown. */
	private class Reading
	{
		private final Data data;
		private final Boolean[] results;
		private final boolean[] known;
		private final ItemContainer carried = client.getItemContainer(InventoryID.INV);
		private final ItemContainer worn = client.getItemContainer(InventoryID.WORN);
		private final WorldPoint place = place();

		private Reading(Data data)
		{
			this.data = data;
			results = new Boolean[data.checks.size()];
			known = new boolean[data.checks.size()];
		}

		/**
		 * The step a list of branches leads to. What can't be read counts as not done yet, and the steps that would come
		 * up if it were done are added to the others.
		 */
		private int follow(int node, List<Integer> others)
		{
			if (node < 0)
			{
				return node;
			}
			int found = NO_STEP;
			for (Branch branch : data.branches.get(node))
			{
				boolean sure = branch.when < 0 || isMet(branch.when) != null;
				boolean met = branch.when < 0 || isLikely(branch.when);
				if (found == NO_STEP && met)
				{
					found = follow(branch.then, others);
				}
				else if (met || !sure)
				{
					others.add(follow(branch.then, new ArrayList<>()));
				}
				if (met && sure)
				{
					break;
				}
			}
			others.removeIf(other -> other == NO_STEP);
			return found;
		}

		private Boolean isMet(int number)
		{
			if (!known[number])
			{
				Check check = data.checks.get(number);
				Boolean met = passed.contains(number) ? Boolean.TRUE : work(check);
				if (check.once && Boolean.TRUE.equals(met))
				{
					passed.add(number);
				}
				results[number] = met;
				known[number] = true;
			}
			return results[number];
		}

		/** The same, with everything unknown taken as not done */
		private boolean isLikely(int number)
		{
			Boolean met = isMet(number);
			Check check = data.checks.get(number);
			return met != null ? met : check.of.length > 0 && enough(check, (int) Arrays.stream(check.of).filter(this::isLikely).count());
		}

		private Boolean work(Check check)
		{
			switch (check.kind)
			{
				case "varbit":
					return matches(check, client.getVarbitValue(check.id));
				case "varp":
					return matches(check, client.getVarpValue(check.id));
				case "item":
					return count(carried, check) + count(worn, check) >= check.amount;
				case "carried":
					return count(carried, check) >= check.amount;
				case "worn":
					return count(worn, check) >= check.amount;
				case "free":
					return carried == null || INVENTORY_SIZE - carried.count() >= check.amount;
				case "zone":
					return place != null && isIn(place, check);
				case "not zone":
					return place != null && !isIn(place, check);
				case "npc":
					return isNear(check);
				case "skill":
					return client.getBoostedSkillLevel(Skill.valueOf(check.skill.toUpperCase(Locale.ROOT))) >= check.amount;
				case "instance":
					return client.getTopLevelWorldView().isInstance();
				case "all":
				case "any":
				case "none":
				case "not all":
				case "count":
					return together(check);
				default:
					return null;
			}
		}

		/** Several checks at once, which is unknown only when an unknown one makes the difference */
		private Boolean together(Check check)
		{
			int met = 0;
			int unknown = 0;
			for (int other : check.of)
			{
				Boolean result = isMet(other);
				unknown += result == null ? 1 : 0;
				met += Boolean.TRUE.equals(result) ? 1 : 0;
			}
			Boolean first = enough(check, met);
			for (int more = 1; more <= unknown; more++)
			{
				if (first != enough(check, met + more))
				{
					return null;
				}
			}
			return first;
		}

		private boolean enough(Check check, int met)
		{
			switch (check.kind)
			{
				case "all":
					return met == check.of.length;
				case "any":
					return met > 0;
				case "none":
					return met == 0;
				case "not all":
					return met < check.of.length;
				default:
					return compare(met, check.op, check.amount);
			}
		}

		private boolean matches(Check check, int value)
		{
			int shifted = value >> check.shift;
			int seen = check.bit ? shifted & 1 : shifted;
			return Arrays.stream(check.values).anyMatch(want -> compare(seen, check.op, want));
		}

		private int count(ItemContainer container, Check check)
		{
			return container == null ? 0 : Arrays.stream(check.values).map(container::count).sum();
		}

		private boolean isNear(Check check)
		{
			WorldView view = client.getTopLevelWorldView();
			if (view == null)
			{
				return false;
			}
			for (NPC npc : view.npcs())
			{
				if (npc != null && npc.getId() == check.id
					&& (check.zones.length == 0 || isIn(WorldPoint.fromLocalInstance(client, npc.getLocalLocation()), check)))
				{
					return true;
				}
			}
			return false;
		}
	}

	private static boolean isIn(WorldPoint point, Check check)
	{
		return Arrays.stream(check.zones).anyMatch(zone -> point.getX() >= zone[0] && point.getX() <= zone[1]
			&& point.getY() >= zone[2] && point.getY() <= zone[3] && point.getPlane() >= zone[4] && point.getPlane() <= zone[5]);
	}

	private static boolean compare(int value, String op, int want)
	{
		switch (op)
		{
			case "=":
				return value == want;
			case "!=":
				return value != want;
			case ">":
				return value > want;
			case ">=":
				return value >= want;
			case "<":
				return value < want;
			default:
				return value <= want;
		}
	}

	/** Where the player is on the normal map, also in an instance or on a boat */
	private WorldPoint place()
	{
		Player player = client.getLocalPlayer();
		LocalPoint local = player == null ? null : player.getLocalLocation();
		if (local == null)
		{
			return null;
		}
		WorldView view = client.getWorldView(local.getWorldView());
		if (view != null && !view.isTopLevel())
		{
			WorldView top = client.getTopLevelWorldView();
			WorldEntity boat = top == null ? null : top.worldEntities().byIndex(view.getId());
			local = boat == null ? null : boat.transformToMainWorld(local);
		}
		return local == null ? null : WorldPoint.fromLocalInstance(client, local);
	}
}
