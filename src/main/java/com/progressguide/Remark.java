package com.progressguide;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.Value;

/**
 * Remarks in a pack list, like "Some food" or "Combat gear", and which of the player's own items they stand for.
 */
class Remark
{
	static final String MELEE = "melee";
	static final String RANGED = "ranged";
	static final String MAGIC = "magic";

	/** Best first */
	private static final List<String> FOOD = List.of("anglerfish", "dark crab", "manta ray", "tuna potato", "sea turtle", "shark", "mushroom potato",
		"curry", "ugthanki kebab", "cooked karambwan", "monkfish", "egg potato", "potato with cheese", "swordfish", "chilli potato", "bass", "lobster",
		"stew", "potato with butter", "jug of wine", "tuna", "salmon", "cake", "chocolate cake", "pike", "cod", "trout", "peach", "mackerel", "meat pie",
		"plain pizza", "meat pizza", "anchovy pizza", "pineapple pizza", "redberry pie", "apple pie", "bread", "herring", "sardine", "cooked meat", "cooked chicken",
		"banana", "shrimps", "anchovies");
	private static final Map<String, Integer> PICKAXES = tiers("pickaxe", "crystal", 71, "infernal", 61, "dragon", 61, "rune", 41, "adamant", 31, "mithril", 21, "black", 11, "steel", 6, "iron", 1, "bronze", 1);
	private static final Map<String, Integer> AXES = tiers("axe", "crystal", 71, "infernal", 61, "dragon", 61, "rune", 41, "adamant", 31, "mithril", 21, "black", 11, "steel", 6, "iron", 1, "bronze", 1);
	private static final Map<String, Integer> HARPOONS = tiers("harpoon", "crystal", 71, "infernal", 75, "dragon", 61, "barb-tail", 35);

	/** Only advice, whatever items it names */
	private static final Pattern ADVICE = Pattern.compile("^(nothing|leave|bank everything|anything|no |prayer is|on the boat|access to|the rest is|you can get|or |ice gloves|cooking gauntlets|free spaces|\\d+ free spaces|as many free)");
	/** From here on it says what the gear is for, and that can name the enemy's style */
	private static final Pattern PURPOSE = Pattern.compile("\\(| to (defeat|fight|kill|skip)\\b| for |, who|\\bdefeat\\b");
	private static final Pattern GEAR = Pattern.compile("\\b(combat|melee|mage|magic|ranged?|decent)\\b.*\\b(gear|equipment|armour|set)\\b|^armour\\b|\\bweapons?,? (and |\\+ )?armour|best (ranged weapon|staff)");
	private static final Pattern STYLE = Pattern.compile("\\b(melee|ranged?|magic|mage|staff)\\b");
	/** What is left of a remark that says no more than to bring gear */
	private static final Pattern FILLER = Pattern.compile("combat|gear|equipment|armour|weapons?|melee|ranged?|magic|mage|preferably|is best|decent|the|best|set|you can wear|your|staff|plenty of|ammunition|and|or|[ ,/+().]");
	private static final Pattern FOOD_WORD = Pattern.compile("\\bfood\\b");

	/** What to look for in the bank, by a word in the remark */
	private static final Map<Pattern, Pattern> ITEMS = new LinkedHashMap<>();

	static
	{
		items("\\brunes?\\b(?! or pure)", ".* rune");
		items("\\bcoins?\\b|\\b10k gp", "coins");
		items("\\bbones\\b", ".*bones");
		items("raw fish", "raw .*");
		items("\\blogs?\\b", "(.* )?logs");
		items("\\bplanks?\\b", "(.* )?plank");
		items("\\bbars\\b", ".* bar");
		items("uncut gems", "uncut .*|chisel");
		items("leather", ".*leather|needle|thread|costume needle");
		items("battlestaves", "battlestaff|.* orb");
		items("unfinished potions", ".*\\(unf\\)");
		items("clean herbs", "guam leaf|marrentill|tarromin|harralander|ranarr weed|toadflax|irit leaf|avantoe|kwuarm|huasca|snapdragon|cadantine|lantadyme|dwarf weed|torstol");
		items("herb paste|\\bpaste\\b", ".* paste");
		items("\\bseeds?\\b", ".* seeds?");
		items("sapling", ".* sapling");
		items("compost", ".*compost");
		items("essence", "(rune|pure|daeyalt) essence");
		items("your pouches", "(small|medium|large|giant|colossal) pouch");
		items("talisman or tiara", ".* (talisman|tiara)");
		items("\\bnails\\b", ".* nails");
		items("fishing gear", "(small|big) fishing net|(oily |fly )?fishing rod|fishing bait|feather|.*harpoon|lobster pot|karambwan vessel|barbarian rod|fish barrel|.*sandworms");
		items("bird houses", ".*bird house|bird house");
		items("traps|deadfalls", "box trap|(magic )?(insect|butterfly) net|butterfly jar|noose wand|teasing stick|bird snare|knife");
		items("teleport", "(varrock|lumbridge|falador|camelot|ardougne|watchtower|kourend) teleport|teleport to house|games necklace.*|ring of dueling.*|amulet of (eternal )?glory.*|skills necklace.*|combat bracelet.*|ring of wealth.*|necklace of passage.*|royal seed pod|ectophial|chronicle");
		items("digsite pendant", "digsite pendant.*");
		items("\\b(any|metal|for bow|broad|headless)\\b.*arrow|arrows? .*bow|arrows\\b", "(?!broken).* arrows?|arrow shaft|broad arrowheads");
		items("broad bolts", "unfinished broad bolts|feather");
		items("warm clothing", "(pyromancer|clue hunter|(anti)?santa|bunny|larupia|graahk|kyatt|polar camo|wood camo|jungle camo|desert camo|lumberjack hat|chicken|yak-hide) ?.*|(black |inverted )?santa hat|(warm|grey|red|yellow|teal|purple|fremennik) gloves|gloves of silence|bobble (hat|scarf)|woolly (hat|scarf)|(tri-)?jester (hat|scarf)|gnome scarf|earmuffs|slayer helmet.*|wolf cloak|(fire|infernal|obsidian|rainbow) cape|firemaking (cape|hood).*|staff of fire|(fire|lava|steam|smoke) battlestaff|mystic (fire|lava|steam|smoke) staff|mole slippers");
		items("blackjack", ".*blackjack.*");
		items("dodgy necklace", "dodgy necklace");
		items("lunar staff", "dramen staff|lunar staff");
		items("greegree", ".*greegree|m'speak amulet");
		items("defender", ".* defender");
		items("black mask", "black mask.*|slayer helmet.*");
		items("magic bonus of -65", ".* (platebody|platelegs|full helm|kiteshield)");
		items("strength\\b.*potion|combat gear, food,? and potions", "(super )?(strength|combat)( potion)?\\(\\d\\)");
		items("attack\\b.*potion|combat gear, food,? and potions", "(super )?attack( potion)?\\(\\d\\)");
		items("prayer (potion|restore)|prayer potions|restore potions|super restore", "prayer potion\\(\\d\\)|super restore\\(\\d\\)|restore potion\\(\\d\\)");
		items("ranging potion", "ranging potion\\(\\d\\)|bastion potion\\(\\d\\)");
		items("energy", "(super )?energy( potion)?\\(\\d\\)|stamina potion\\(\\d\\)");
		items("saradomin brew", "saradomin brew\\(\\d\\)");
		items("antipoison", "(super)?antipoison\\(\\d\\)|antidote\\+*\\(\\d\\)|anti-venom\\+?\\(\\d\\)");
		items("climbing boots", "climbing boots.*");
		items("anti-dragon shield|antifire shield", "anti-dragon shield|dragonfire shield|dragonfire ward");
		items("\\bmachete\\b", ".*machete");
		items("hammer", "hammer|imcando hammer");
		items("\\bknife\\b", "knife");
		items("any (hunter )?crossbow", ".*crossbow");
		items("any bow|bow \\(not", ".*(shortbow|longbow|bow)( \\(i\\))?");
		items("unstrung bows", ".*(shortbow|longbow) \\(u\\)");
		items("your yew bows", "yew (longbow|shortbow)|nature rune");
		items("cat\\b|kitten", ".*(cat|kitten)");
	}

	/** One line the player can pack for */
	@Value
	static class Supply
	{
		String text;
		/** What the player has for it, best first */
		List<String> names;
	}

	private Remark()
	{
	}

	private static void items(String words, String names)
	{
		ITEMS.put(Pattern.compile(words), Pattern.compile(names));
	}

	private static Map<String, Integer> tiers(String tool, Object... tiers)
	{
		Map<String, Integer> levels = new LinkedHashMap<>();
		for (int i = 0; i < tiers.length; i += 2)
		{
			levels.put(tiers[i] + " " + tool, (Integer) tiers[i + 1]);
		}
		return levels;
	}

	/** The combat style of the gear a remark asks for, or null when it isn't about gear */
	static String style(String remark)
	{
		String what = PURPOSE.split(remark.toLowerCase(Locale.ROOT))[0];
		if (ADVICE.matcher(what).find() || !GEAR.matcher(what).find())
		{
			return null;
		}
		Matcher style = STYLE.matcher(what);
		return !style.find() || style.group().equals("melee") ? MELEE : style.group().startsWith("rang") ? RANGED : MAGIC;
	}

	/** Whether it is about the weapon alone, next to armour that is listed by itself */
	static boolean isWeapon(String remark)
	{
		return remark.startsWith("Your best ranged weapon") || remark.equals("Your best staff");
	}

	/** Whether nothing else is lost when gear takes the place of a remark. Food in it gets a line of its own. */
	static boolean saysOnlyGear(String remark)
	{
		String rest = FOOD_WORD.matcher(remark.toLowerCase(Locale.ROOT)).replaceAll("");
		return style(remark) != null && FILLER.matcher(rest).replaceAll("").isEmpty();
	}

	static boolean asksForFood(String remark)
	{
		String text = remark.toLowerCase(Locale.ROOT);
		return FOOD_WORD.matcher(text).find() && !ADVICE.matcher(text).find();
	}

	/** Food or a tool that can be ticked off, or null. Without anything for it the remark stays a remark. */
	static Supply supply(String remark, PlayerState state)
	{
		String text = remark.toLowerCase(Locale.ROOT);
		if (!state.bankKnown || ADVICE.matcher(text).find())
		{
			return null;
		}
		List<String> names = Collections.emptyList();
		if (text.matches("(some |plenty of |decent )?food( \\+ potions| \\(if low level\\))?|\\d+ food|food x\\d+"))
		{
			names = FOOD.stream().filter(food -> state.count(food) > 0).collect(Collectors.toList());
		}
		else if (text.matches("(any|a|your best) pickaxe"))
		{
			names = best(PICKAXES, "Mining", state);
		}
		else if (text.matches("(any|an|your best) axe"))
		{
			names = best(AXES, "Woodcutting", state);
		}
		else if (text.equals("your best harpoon"))
		{
			names = best(HARPOONS, "Fishing", state);
		}
		else if (text.matches("(a )?light ?source"))
		{
			names = owned(Pattern.compile("(lit )?(candle|black candle|torch|candle lantern|oil lamp|oil lantern|bullseye lantern|sapphire lantern|emerald lantern|mining helmet)|kandarin headgear [1-4]|firemaking cape.*|bruma torch"), state);
		}
		else if (text.matches("prayer potions|\\d+ prayer potions|prayer restore"))
		{
			names = owned(Pattern.compile("(prayer potion|super restore)\\(\\d\\)"), state);
		}
		return names.isEmpty() ? null : new Supply(remark, titled(names));
	}

	/** The way the game writes them. The player's items are kept in small letters. */
	private static List<String> titled(List<String> names)
	{
		return names.stream().map(name -> name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1)).collect(Collectors.toList());
	}

	private static List<String> best(Map<String, Integer> tools, String skill, PlayerState state)
	{
		return tools.entrySet().stream().filter(tool -> state.level(skill) >= tool.getValue() && state.count(tool.getKey()) > 0)
			.map(Map.Entry::getKey).limit(1).collect(Collectors.toList());
	}

	/** Everything the player has that a remark could mean, for the bank to show */
	static List<String> shown(String remark, PlayerState state)
	{
		String text = remark.toLowerCase(Locale.ROOT);
		if (!state.bankKnown || ADVICE.matcher(text).find())
		{
			return Collections.emptyList();
		}
		List<String> names = new ArrayList<>();
		if (asksForFood(remark))
		{
			FOOD.stream().filter(food -> state.count(food) > 0).forEach(names::add);
		}
		ITEMS.forEach((words, items) ->
		{
			if (words.matcher(text).find())
			{
				names.addAll(owned(items, state));
			}
		});
		return names;
	}

	private static List<String> owned(Pattern items, PlayerState state)
	{
		return state.owned().entrySet().stream().filter(item -> item.getValue() > 0 && items.matcher(item.getKey().toLowerCase(Locale.ROOT)).matches())
			.map(Map.Entry::getKey).sorted(Comparator.reverseOrder()).collect(Collectors.toList());
	}

	/** Weakest first, with what each adds. Gem-tipped bolts count as the metal under them. */
	private static final List<String> METALS = Arrays.asList("bronze", "iron", "steel", "mithril", "adamant", "rune", "amethyst", "dragon");
	private static final Map<String, Integer> BOWS = Map.of("oak", 2, "willow", 3, "maple", 4, "yew", 5, "magic", 6);

	/** The strongest arrow or bolt a weapon takes, as a place in METALS, or -1 when this guide can't tell */
	private static int strongest(String weapon)
	{
		if (weapon.contains("crossbow"))
		{
			String metal = METALS.stream().filter(weapon::startsWith).findFirst().orElse(null);
			return weapon.startsWith("dragon hunter") || weapon.startsWith("armadyl") ? METALS.indexOf("rune")
				: weapon.startsWith("dorgeshuun") || weapon.startsWith("karil") || weapon.startsWith("hunter") ? -1 : metal == null ? 0 : METALS.indexOf(metal);
		}
		if (weapon.startsWith("twisted bow") || weapon.startsWith("dark bow"))
		{
			return METALS.indexOf("dragon");
		}
		return weapon.matches("(shortbow|longbow)") ? 1 : !weapon.matches(".*(shortbow|longbow)( \\(i\\))?") ? -1 : BOWS.getOrDefault(weapon.split(" ")[0], -1);
	}

	/** What a ranged weapon needs from the player's own ammunition, the best first. Null when it can't be told, empty when they have none. */
	static List<String> ammunition(String name, PlayerState state)
	{
		String weapon = name.toLowerCase(Locale.ROOT);
		int strongest = strongest(weapon);
		if (strongest < 0)
		{
			return null;
		}
		List<String> names = new ArrayList<>();
		for (int i = strongest; i >= 0; i--)
		{
			String metal = METALS.get(i);
			if (weapon.contains("crossbow"))
			{
				String bolts = metal.equals("rune") ? "runite" : metal;
				if (metal.equals("rune") && state.level("Ranged") >= 50 && state.level("Slayer") >= 55)
				{
					names.add("broad bolts");
				}
				names.add(names.size() > 0 && metal.equals("rune") && state.level("Ranged") >= 61 ? 0 : names.size(), bolts + " bolts");
			}
			else
			{
				names.add(metal + " arrow");
			}
		}
		return titled(names.stream().filter(ammo -> state.count(ammo) > 0).collect(Collectors.toList()));
	}
}
