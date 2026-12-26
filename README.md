# Progress Guide

A guide window inside the game that shows what to do next, picked for your account. It works for ironmen, hardcores and mains.

Open it with **Ctrl+G** (Command+G also works on a Mac), or with the button at the top of its sidebar panel. The key can be changed in the plugin's settings.

## What It Does

- **Your Route:** answer three questions about your goal and how you like to play, and get your next ten steps. The steps change with your levels, quests and bank. Tired of one way to train? Roll a random one or choose from a list.
- **Questing:** every quest with its fights, requirements, items and rewards. Follow one and the current step updates as you play, also in a small box while the window is closed.
- **Get Ready for This:** pick a quest, boss, Slayer task or skill. A button in the bank then shows only the items for it, and a check box lists what is still missing.
- **Sidebar panel:** the book icon opens a panel with whatever you picked: the current step, what to take, the requirements and how it is done. Buttons for the settings and for reporting a bug are at the top.
- **How to Get It:** point at an item you don't have to see the fastest way for your account to get it. Click it for what that takes, other ways and the materials.
- **Gear:** loadouts made from the best gear you own. Make your own too, name them, swap the gear and use them for any activity.
- **Bosses:** levels, gear and inventory for every boss, and the steps toward a first kill.
- **Diaries:** follow one like a quest. The box shows the next task with its steps, and you only pack for the tasks that are left.
- **Skilling:** cooking, fletching, smithing and the like are suggested once an ironman's bank holds about an hour of it. Until then the guide shows how far you are and what to gather.
- **Getting There:** jobs that send you around the map say how to reach each place and pack what that takes. Switch your teleports on or off and set where your house is.
- **Slayer, Skilling, Combat Achievements and Drops:** what is done, what you can do now and what is still missing.
- **Clue Scrolls:** where to get each kind at your levels, how many you have done and which rewards are worth having.
- **Collection Log:** your total, every page and what is closest to done. Open your log and press its search button once so that the guide knows your items.
- **Bank Cleanup:** a second button in the bank that shows items you can probably throw out. You decide what goes.
- **Death warnings:** hardcores see when a death would cost them their status.

## What It Doesn't Do

It never clicks, types or sends anything to the game, and it doesn't react to what happens in a fight. It gives no prayer advice. It makes no web requests. The only links open a wiki page or this plugin's issues on GitHub in your browser when you click them. Your bank, collection log and choices are saved in your own RuneLite profile.

## Good to Know

- Open your bank once so that the guide knows what you own.
- Some quest steps can't be told apart from outside the game. The guide then shows the other steps you may be on under "If You Already Did That".
- Something wrong or missing? Open an issue and say which page or quest it is about.

## Building

`./gradlew run` starts RuneLite with the plugin, and `./gradlew test` runs the tests.

## Credits

The quest steps, requirements and items come from [Quest Helper](https://github.com/Zoinkwiz/quest-helper) by Zoinkwiz and contributors, under the BSD 2-Clause license in `LICENSE-quest-helper`. How to get each item is adapted from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki), under the CC BY-NC-SA 3.0 license in `LICENSE-osrs-wiki`, by way of the tables of the [Field Guide](https://github.com/aknaus1/field-guide) plugin. The rest was written with help from Claude, with facts checked on the [Old School RuneScape Wiki](https://oldschool.runescape.wiki).
