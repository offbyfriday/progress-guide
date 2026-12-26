package com.progressguide;

import com.progressguide.GuideData.GearItem;
import com.progressguide.Loadout.Entry;
import com.progressguide.Loadout.Want;
import com.progressguide.OwnLoadout.Piece;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * All the loadouts a player made, saved with their character.
 */
class OwnLoadouts
{
	private static final int LONGEST_NAME = 30;

	final List<OwnLoadout> list = new ArrayList<>();
	private int lastId;

	OwnLoadout find(String id)
	{
		return list.stream().filter(loadout -> String.valueOf(loadout.id).equals(id)).findFirst().orElse(null);
	}

	/** The one picked for an activity, or null for the guide's own */
	OwnLoadout usedFor(String title)
	{
		return list.stream().filter(loadout -> loadout.uses.contains(title)).findFirst().orElse(null);
	}

	private OwnLoadout add(OwnLoadout loadout, String name, Set<String> taken)
	{
		loadout.id = ++lastId;
		loadout.name = unique(loadout, name, taken);
		list.add(loadout);
		return loadout;
	}

	/** Pages open by their name, so no two can have the same one */
	private String unique(OwnLoadout self, String wanted, Set<String> taken)
	{
		String name = wanted.replaceAll("[<>\\p{Cntrl}]", "").trim();
		name = name.length() > LONGEST_NAME ? name.substring(0, LONGEST_NAME).trim() : name;
		String free = name;
		for (int i = 2; isTaken(self, free, taken); i++)
		{
			free = name + " " + i;
		}
		return free;
	}

	private boolean isTaken(OwnLoadout self, String name, Set<String> taken)
	{
		return taken.stream().anyMatch(name::equalsIgnoreCase) || list.stream().anyMatch(other -> other != self && other.name.equalsIgnoreCase(name));
	}

	/** Null when there is no name in it */
	OwnLoadout rename(OwnLoadout loadout, String name, Set<String> taken)
	{
		String free = unique(loadout, name, taken);
		if (free.isEmpty() || !list.contains(loadout))
		{
			return null;
		}
		loadout.name = free;
		return loadout;
	}

	/** Starts from what is worn now, from the usual gear of a style, or from nothing */
	OwnLoadout create(String from, OwnLoadout now, GuideData data, Set<String> taken, PlayerState state)
	{
		OwnLoadout loadout = now == null ? new OwnLoadout() : now;
		if (now == null && !from.equals("empty") && state.gear != null)
		{
			state.gear.usual(from).forEach(item -> loadout.gear.putIfAbsent(item.slot, new Piece(item.name, item.id, 1)));
		}
		return add(loadout, "My Loadout", taken);
	}

	/** Starts from what the guide takes for an activity, and is used for it from then on */
	OwnLoadout copy(Loadout guide, GuideData data, Set<String> taken, PlayerState state)
	{
		if (guide == null)
		{
			return null;
		}
		OwnLoadout loadout = new OwnLoadout();
		for (Entry entry : guide.entries)
		{
			// What a quest asks for stays on its list anyway
			if (entry.getOptions().isEmpty() || guide.strict && !entry.isWorn())
			{
				continue;
			}
			for (Want want : entry.getOptions().stream().filter(option -> option.stream().allMatch(w -> w.in(state.owned()))).findFirst().orElse(entry.getOptions().get(0)))
			{
				String name = PackItem.pick(want.getNames(), state);
				String slot = data.slot(name);
				if (entry.isWorn() && OwnLoadout.SLOTS.containsKey(slot) && !loadout.gear.containsKey(slot))
				{
					loadout.gear.put(slot, new Piece(name, data.itemId(name), want.getAmount()));
				}
				else
				{
					loadout.take(name, data.itemId(name), want.getAmount());
				}
			}
		}
		use(guide.title, loadout);
		return add(loadout, guide.title, taken);
	}

	private void use(String title, OwnLoadout loadout)
	{
		list.forEach(other -> other.uses.remove(title));
		if (loadout != null)
		{
			loadout.uses.add(title);
		}
	}

	/** Changes that need no typing. What is about: a loadout's number, a slash, and what to do with it. */
	void edit(String verb, String about, GuideData data)
	{
		String[] part = about.split("/", 3);
		OwnLoadout loadout = find(part[0]);
		if (verb.equals("use"))
		{
			use(about.substring(about.indexOf('/') + 1), loadout);
		}
		else if (loadout != null && verb.equals("wear"))
		{
			loadout.wear(part[1], part[2].isEmpty() ? null : new Piece(part[2], data.itemId(part[2]), 1), data);
		}
		else if (loadout != null && verb.equals("drop"))
		{
			loadout.setCount(about.substring(about.indexOf('/') + 1), "0");
		}
		else if (verb.equals("delete"))
		{
			list.remove(loadout);
		}
	}

	/** Puts the player's own loadout in place of the guide's. Quest items stay, and so do the guide's remarks. */
	Loadout apply(Loadout guide, GuideData data, PlayerState state)
	{
		OwnLoadout own = guide == null ? null : usedFor(guide.title);
		if (own == null)
		{
			return guide;
		}
		Loadout loadout = new Loadout(guide.title, guide.icon);
		loadout.danger = guide.danger;
		loadout.safe = guide.safe;
		loadout.strict = guide.strict;
		loadout.pick = guide.pick;
		loadout.offer = guide.offer;
		loadout.own = own;
		if (guide.strict)
		{
			loadout.parts = guide.parts;
			loadout.part = guide.part;
		}
		guide.entries.stream().filter(entry -> !entry.isWorn() && (guide.strict || entry.getOptions().isEmpty())).forEach(loadout.entries::add);
		loadout.addMissing(own.entries(), state);
		loadout.warning = leftOut(guide, own, data);
		return loadout;
	}

	/** Pieces the guide wears for a reason, like an anti-dragon shield. A boss guide only lists what is strongest. */
	private static String leftOut(Loadout guide, OwnLoadout own, GuideData data)
	{
		if (guide.pick != null && guide.pick.startsWith(Planner.BOSS))
		{
			return null;
		}
		List<String> names = guide.entries.stream().filter(entry -> entry.isWorn() && entry.group() == null && !entry.getOptions().isEmpty())
			.filter(entry -> entry.names().stream().noneMatch(own::has))
			.map(entry -> entry.names().get(0)).filter(name -> isProtection(data.gear.find(name))).distinct().collect(Collectors.toList());
		return names.isEmpty() ? null : "Your loadout leaves out " + String.join(" and ", names) + ". The guide wears " + (names.size() > 1 ? "them" : "it") + " here for a reason.";
	}

	private static boolean isProtection(GearItem item)
	{
		return item != null && !item.slot.equals("weapon");
	}
}
