package com.progressguide;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Keybind;

@ConfigGroup(ProgressGuideConfig.GROUP)
public interface ProgressGuideConfig extends Config
{
	String GROUP = "progressguide";

	@ConfigItem(
		keyName = "hotkey",
		name = "Open and close",
		description = "Opens and closes the guide"
	)
	default Keybind hotkey()
	{
		return new Keybind(KeyEvent.VK_G, InputEvent.CTRL_DOWN_MASK);
	}

	@ConfigItem(
		keyName = "questBox",
		name = "Quest and diary box while closed",
		description = "Shows the current step of the quest or diary you follow while the guide is closed"
	)
	default boolean questBox()
	{
		return true;
	}

	@ConfigItem(
		keyName = "readyCheck",
		name = "Ready check at the bank",
		description = "Shows what is still missing for what you are about to do"
	)
	default boolean readyCheck()
	{
		return true;
	}

	@ConfigItem(
		keyName = "bankButton",
		name = "Bank button",
		description = "Adds a button to the bank that shows only the items for what you are about to do. Reopen the bank after changing this."
	)
	default boolean bankButton()
	{
		return true;
	}

	@ConfigItem(
		keyName = "cleanupButton",
		name = "Bank cleanup button",
		description = "Adds a button to the bank that shows only the items you can throw out. Reopen the bank after changing this."
	)
	default boolean cleanupButton()
	{
		return true;
	}

	@ConfigItem(
		keyName = "bankOutline",
		name = "Outline items in the bank",
		description = "Outlines what you still need to take for what you are about to do"
	)
	default boolean bankOutline()
	{
		return true;
	}

	@ConfigItem(
		keyName = "bestGear",
		name = "Use the best gear you own",
		description = "Swaps gear in the loadouts for better pieces from your bank"
	)
	default boolean bestGear()
	{
		return true;
	}

	@ConfigItem(
		keyName = "playStyle",
		name = "Play style",
		description = "Safer counts defence fully when picking gear. More damage counts it less."
	)
	default PlayStyle playStyle()
	{
		return PlayStyle.SAFER;
	}
}
