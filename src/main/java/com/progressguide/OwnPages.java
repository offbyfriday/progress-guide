package com.progressguide;

import com.progressguide.OwnLoadout.Piece;
import com.progressguide.Page.Block;
import com.progressguide.Page.Mark;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * The pages of the loadouts a player made, and the place to make one.
 */
@RequiredArgsConstructor
class OwnPages
{
	static final String GROUP = "Your Loadouts";
	private static final String NEW = "New Loadout";
	static final Set<String> TAKEN = Set.of("Melee", "Ranged", "Magic", NEW);

	private final GuideData data;
	private final GuideContent content;

	/** Opens the page of a loadout */
	static String open(String name)
	{
		return GuideWindow.TURN + "Gear/" + name;
	}

	List<Page> build(PlayerState state)
	{
		List<Page> pages = new ArrayList<>();
		state.own.list.forEach(own -> pages.add(page(own, state)));
		Page start = new Page(NEW, GROUP, Mark.NONE, data.itemIcon("Looting bag")).heading("Start From");
		start(start, "What You Wear and Carry Now", Icons.BLANK, "now");
		if (state.gear != null && state.gear.isAutomatic())
		{
			start(start, "Your Melee Gear", "skill:Attack", "melee");
			start(start, "Your Ranged Gear", "skill:Ranged", "ranged");
			start(start, "Your Magic Gear", "skill:Magic", "magic");
			start(start, "Your Skilling Gear", data.itemIcon("Graceful hood"), "skilling");
		}
		start(start, "Nothing", Icons.BLANK, "empty");
		start.heading("For One Activity").text("Open its page and click \"Use My Own Loadout\".", Palette.TEXT);
		pages.add(start);
		return pages;
	}

	private static void start(Page page, String text, String icon, String from)
	{
		page.text(text, Palette.ORANGE).icon(icon).action("loadout:new=" + from);
	}

	private Page page(OwnLoadout own, PlayerState state)
	{
		Page page = new Page(own.name, GROUP, Mark.NONE, own.icon(data));
		content.getReady(page, Planner.OWN + own.id, own.name, state);
		page.text("Rename", Palette.ORANGE).icon(Icons.BLANK).action("loadout:rename=" + own.id);

		page.heading("Gear, Click to Swap");
		for (String slot : OwnLoadout.SLOTS.keySet())
		{
			Piece piece = own.gear.get(slot);
			if (piece == null)
			{
				page.text("No " + (slot.equals("hands") ? "Gloves" : slot.equals("feet") ? "Boots" : slot.substring(0, 1).toUpperCase(Locale.ROOT) + slot.substring(1)), Palette.MUTED).icon(Icons.BLANK);
			}
			else
			{
				piece(page, piece, state);
			}
			page.details(options(own, slot, piece, state));
		}

		page.heading("Inventory");
		for (Piece item : own.items)
		{
			piece(page, item, state);
			String about = own.id + "/" + item.name;
			page.details(new Page("", null, Mark.NONE, null)
				.text("Change the Amount", Palette.ORANGE).icon(Icons.BLANK).action("loadout:count=" + about)
				.text("Take It Out", Palette.ORANGE).icon(Icons.BLANK).action("loadout:drop=" + about).blocks);
		}
		page.text("Add an Item", Palette.ORANGE).icon(Icons.BLANK).action("loadout:add=" + own.id);

		page.heading("Used For");
		if (own.uses.isEmpty())
		{
			page.text("Open an activity and click \"Use My Own Loadout\" to pick this one there.", Palette.MUTED);
		}
		own.uses.forEach(title -> page.text(title, Palette.TEXT).icon(Icons.BLANK).details(new Page("", null, Mark.NONE, null)
			.text("Go Back to the Guide's Gear", Palette.ORANGE).icon(Icons.BLANK).action("loadout:use=0/" + title).blocks));
		page.text("Delete This Loadout", Palette.ORANGE).icon(Icons.BLANK).details(new Page("", null, Mark.NONE, null)
			.text("Yes, Delete It", Palette.RED).icon(Icons.BLANK).action("loadout:delete=" + own.id).blocks);
		return page;
	}

	private void piece(Page page, Piece piece, PlayerState state)
	{
		boolean missing = state.bankKnown && PlayerState.countIn(state.owned(), piece.name) < piece.amount;
		page.text(piece.text(), missing ? Palette.RED : Palette.TEXT).icon(piece.icon(data))
			.howTo(missing ? data.howToGet(List.of(piece.name), piece.amount, state) : null);
	}

	private List<Block> options(OwnLoadout own, String slot, Piece now, PlayerState state)
	{
		Page options = new Page("", null, Mark.NONE, null);
		String action = "loadout:wear=" + own.id + "/" + slot + "/";
		if (now != null)
		{
			options.text("Leave This Empty", Palette.ORANGE).icon(Icons.BLANK).action(action);
		}
		Map<String, String> names = new LinkedHashMap<>();
		if (state.gear != null)
		{
			state.gear.wearable(slot, own.gear.values().stream().map(worn -> worn.name).collect(Collectors.toList())).forEach(item -> names.put(item.name, "item:" + item.id));
		}
		data.wearables.getOrDefault(slot, Map.of()).forEach((name, id) ->
		{
			if (state.owned().containsKey(name.toLowerCase(Locale.ROOT)))
			{
				names.putIfAbsent(name, "item:" + id);
			}
		});
		names.forEach((name, icon) -> options.text(name, now != null && name.equals(now.name) ? Palette.YELLOW : Palette.TEXT).icon(icon).action(action + name));
		if (names.isEmpty())
		{
			options.text(state.bankKnown ? "You have nothing else for this slot." : "Open your bank once to see what you have.", Palette.MUTED);
		}
		return options.blocks;
	}

	/** The line on an activity that swaps the guide's gear for a loadout of the player's own */
	void choose(Page page, String key, String title, PlayerState state)
	{
		OwnLoadout used = state.own.usedFor(title);
		Page choices = new Page("", null, Mark.NONE, null);
		if (used != null)
		{
			choices.text("Change It", Palette.ORANGE).icon(Icons.BLANK).action(open(used.name));
		}
		for (OwnLoadout own : state.own.list)
		{
			choices.text(own.name, own == used ? Palette.YELLOW : Palette.TEXT).icon(own == used ? "pick:on" : "pick:off").action("loadout:use=" + own.id + "/" + title);
		}
		if (used == null)
		{
			choices.text("Make One From the Guide's", Palette.ORANGE).icon(Icons.BLANK).action("loadout:from=" + key);
		}
		else
		{
			choices.text("The Guide's Own", Palette.TEXT).icon("pick:off").action("loadout:use=0/" + title);
		}
		page.text(used == null ? "Use My Own Loadout" : "Your Loadout: " + used.name, used == null ? Palette.ORANGE : Palette.YELLOW).icon(Icons.BLANK).details(choices.blocks);
	}
}
