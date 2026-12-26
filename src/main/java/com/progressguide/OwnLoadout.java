package com.progressguide;

import com.progressguide.Loadout.Entry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

/**
 * A loadout the player put together: a piece for each slot, what to carry, and the activities it is for.
 */
class OwnLoadout
{
	/** Every slot, in the order they are shown, and its place among what is worn in the game */
	static final Map<String, Integer> SLOTS;

	static
	{
		Map<String, Integer> slots = new LinkedHashMap<>();
		slots.put("head", 0);
		slots.put("cape", 1);
		slots.put("neck", 2);
		slots.put("ammo", 13);
		slots.put("weapon", 3);
		slots.put("body", 4);
		slots.put("shield", 5);
		slots.put("legs", 7);
		slots.put("hands", 9);
		slots.put("feet", 10);
		slots.put("ring", 12);
		SLOTS = Collections.unmodifiableMap(slots);
	}

	@NoArgsConstructor
	@AllArgsConstructor
	static class Piece
	{
		String name = "";
		int id;
		int amount = 1;

		String icon(GuideData data)
		{
			return id > 0 ? "item:" + id : data.itemIcon(name);
		}

		String text()
		{
			return amount > 1 ? String.format("%s x%,d", name, amount) : name;
		}

		private Entry entry()
		{
			return Entry.item(text(), List.of(name), amount);
		}

		private Entry worn(String loadout)
		{
			return Entry.worn(text(), List.of(name), amount, "Gear - " + loadout);
		}
	}

	int id;
	String name = "";
	final Map<String, Piece> gear = new LinkedHashMap<>();
	final List<Piece> items = new ArrayList<>();
	/** Titles of the activities this is used for in place of the guide's gear */
	final Set<String> uses = new LinkedHashSet<>();

	String icon(GuideData data)
	{
		return Stream.concat(Stream.of("weapon", "head", "body").map(gear::get), Stream.concat(gear.values().stream(), items.stream()))
			.filter(piece -> piece != null).map(piece -> piece.icon(data)).findFirst().orElse(data.itemIcon("Looting bag"));
	}

	int count(String item)
	{
		return items.stream().filter(piece -> piece.name.equals(item)).mapToInt(piece -> piece.amount).sum();
	}

	/** Adds something to carry, or more of it */
	void take(String item, int id, int amount)
	{
		int before = count(item);
		if (before == 0)
		{
			items.add(new Piece(item, id, amount));
		}
		else
		{
			items.stream().filter(piece -> piece.name.equals(item)).forEach(piece -> piece.amount = (int) Math.min(Integer.MAX_VALUE, (long) before + amount));
		}
	}

	/** False when that isn't a number */
	boolean setCount(String item, String typed)
	{
		String digits = typed.replaceAll("[ ,.]", "");
		if (!digits.matches("\\d{1,9}"))
		{
			return false;
		}
		int amount = Integer.parseInt(digits);
		items.removeIf(piece -> amount == 0 && piece.name.equals(item));
		items.stream().filter(piece -> piece.name.equals(item)).forEach(piece -> piece.amount = amount);
		return true;
	}

	/** Null leaves the slot empty. A two-handed weapon and a shield don't go together. */
	void wear(String slot, Piece piece, GuideData data)
	{
		if (piece == null)
		{
			gear.remove(slot);
			return;
		}
		gear.put(slot, piece);
		if (slot.equals("weapon") && data.isTwoHanded(piece.name))
		{
			gear.remove("shield");
		}
		if (slot.equals("shield") && gear.containsKey("weapon") && data.isTwoHanded(gear.get("weapon").name))
		{
			gear.remove("weapon");
		}
	}

	boolean has(String item)
	{
		return Stream.concat(gear.values().stream(), items.stream()).anyMatch(piece -> piece.name.equalsIgnoreCase(item));
	}

	List<Entry> entries()
	{
		List<Entry> entries = new ArrayList<>();
		items.forEach(piece -> entries.add(piece.entry()));
		SLOTS.keySet().stream().filter(gear::containsKey).forEach(slot -> entries.add(gear.get(slot).worn(name)));
		return entries;
	}

	/** This loadout by itself, to get ready for */
	Loadout pack(PlayerState state)
	{
		Loadout loadout = new Loadout(name, null);
		loadout.own = this;
		loadout.entries.addAll(entries());
		return loadout;
	}
}
