package com.progressguide;

import java.util.List;
import lombok.Value;

/**
 * One line of a pack list. Written as "Bank name*amount=label", or with a prefix:
 * # heading, + worn or carried, - not owned when written, ? found on the way, ~ plain note.
 */
@Value
class PackItem
{
	enum Status
	{
		HEADING, OWNED, MISSING, FOUND, NOTE
	}

	String text;
	Status status;
	/** Name to look the picture up by */
	String name;

	static PackItem check(String token, PlayerState state)
	{
		String rest = token.substring(1);
		switch (token.charAt(0))
		{
			case '#':
				return new PackItem(rest, Status.HEADING, null);
			case '?':
				return new PackItem(rest, Status.FOUND, rest);
			case '~':
				return new PackItem(rest, Status.NOTE, null);
			case '+':
			case '-':
				return new PackItem(rest, state.count(plain(rest)) > 0 ? Status.OWNED : Status.MISSING, rest);
			default:
				List<String> names = names(token);
				return new PackItem(label(token, state), names.stream().anyMatch(name -> state.count(name) >= amount(token)) ? Status.OWNED : Status.MISSING, pick(names, state));
		}
	}

	/** The item without the remark behind it, as in Nose peg, from a Slayer master */
	static String plain(String text)
	{
		return text.split(", ")[0];
	}

	/** The one of these that the player has. Without any it is the best, except that a plain knife is the easy one to get. */
	static String pick(List<String> names, PlayerState state)
	{
		return names.stream().filter(name -> state.count(name) > 0).findFirst().orElse(names.contains("Knife") ? "Knife" : names.get(0));
	}

	/** What to call an item. One of several without a name for them all goes by the one the player has. */
	static String label(String token, PlayerState state)
	{
		return token.contains("=") ? label(token) : label(token.replace(itemName(token), pick(names(token), state)));
	}

	private static String label(String token)
	{
		int amount = amount(token);
		int equals = token.indexOf('=');
		if (equals < 0)
		{
			return itemName(token) + (amount > 1 ? " x" + amount : "");
		}
		String label = token.substring(equals + 1);
		return amount > 1 ? String.format("%,d %s", amount, label) : label;
	}

	static boolean isItem(String token)
	{
		return "#+-?~".indexOf(token.charAt(0)) < 0;
	}

	/** Any one of these will do */
	static List<String> names(String token)
	{
		return List.of(itemName(token).split("/"));
	}

	static String itemName(String token)
	{
		return token.split("=")[0].split("\\*")[0];
	}

	static int amount(String token)
	{
		String[] part = token.split("=")[0].split("\\*");
		return part.length > 1 ? Integer.parseInt(part[1]) : 1;
	}
}
