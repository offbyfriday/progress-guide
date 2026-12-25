# Progress Guide

A guide window inside the game that shows what to do next, picked for your account. It works for ironmen, hardcores and mains.

Open it with **Ctrl+G** (Command+G also works on a Mac) or with the book icon in the RuneLite sidebar. The key can be changed in the plugin's settings.

## What It Does

- **Your Route:** answer three questions about your goal and how you like to play, and get your next ten steps. The steps change with your levels, quests and bank.
- **Questing:** every quest with its fights, requirements, items and rewards. Follow one and the current step updates as you play, also in a small box while the window is closed.
- **Get Ready for This:** pick a quest, boss, Slayer task or skill. A button in the bank then shows only the items for it, and a check box lists what is still missing.
- **Gear:** loadouts made from the best gear you own.
- **Bosses:** levels, gear and inventory for every boss, and the steps toward a first kill.
- **Slayer, Skilling, Diaries, Combat Achievements and Drops:** what is done, what you can do now and what is still missing.
- **Bank Cleanup:** a second button in the bank that shows items you can probably throw out. You decide what goes.
- **Death warnings:** hardcores see when a death would cost them their status.

## What It Doesn't Do

It never clicks, types or sends anything to the game, and it doesn't react to what happens in a fight. It gives no prayer advice. It makes no web requests. The only link opens a wiki page in your browser when you click it. Your bank and choices are saved in your own RuneLite profile.

## Good to Know

- Open your bank once so that the guide knows what you own.
- Some quest steps can't be told apart from outside the game. The guide then shows the other steps you may be on under "If You Already Did That".
- Something wrong or missing? Open an issue and say which page or quest it is about.

## Building

`./gradlew run` starts RuneLite with the plugin, and `./gradlew test` runs the tests.

## Credits

The quest steps, requirements and items come from [Quest Helper](https://github.com/Zoinkwiz/quest-helper) by Zoinkwiz and contributors, under the BSD 2-Clause license in `LICENSE-quest-helper`. The rest was written with help from Claude, with facts checked on the [Old School RuneScape Wiki](https://oldschool.runescape.wiki).
