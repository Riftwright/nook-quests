# Nook Quests

A lightweight quest book for Minecraft Java (NeoForge 26.4; the `main` branch is 26.3), written in data packs.

- **Chapters, a map of quests, rewards to claim.** Open it with **J** or the button on your inventory.
- **A quest is done when its tasks are**: an advancement earned (any mod's, vanilla's, or one made for the quest),
  items held or handed in, a statistic reached, a place reached, a block looked at or used, a box ticked - and the
  quests it requires.
- **The mod carries no quests.** A modpack or another mod brings them as data files, their texts as language files.
- Each player has their own progress, or a team's. No mixins. Eight languages.

Made for the modpack [Riftwright's Nook](https://www.curseforge.com/minecraft/modpacks/riftwrights-nook); it needs
none of its other mods. Download it from [CurseForge](https://www.curseforge.com/minecraft/mc-mods/nook-quests).

## For players

Press **J** (Options > Controls > Miscellaneous to change it). Pick a chapter on the left; drag the map, zoom it with
the mouse wheel; click a quest to read it. A quest whose rim is lit and marked "!" is done: open it and press
**Claim**, or press **Claim all** at the top. A quest in shadow under a padlock opens when the quests it requires
are done (pointing at it names them; within a chapter, lines lead to it from them) - what you did early still counts.

**Team** in the book's top row makes a team: invite friends by name, and a quest done by one of you is done for all.
The gear at the end of the row opens the settings, where each player turns on extras: a search, quests followed at
the corner of the screen, a picture of the moment each quest was done, and more.

If the book says the world has no quests, nothing is wrong with the mod: it has none of its own. They come with a
modpack or a data pack made for it.

On a server the mod is needed on the server and in your game, in the same version.

## For pack makers

A chapter and a quest are one small JSON file each:

```json
{
  "chapter": "mypack:start",
  "requires": ["mypack:start/welcome"],
  "tasks": [ { "type": "item", "item": "#minecraft:logs", "count": 4 } ],
  "rewards": [ { "type": "xp", "points": 5 } ]
}
```

**[WRITING_QUESTS.md](WRITING_QUESTS.md)** is the whole of it on one page: where files go, every field, every kind of
task and reward, the rules a pack turns on, the editor, and how to read the log.
`python tools/demo/gen_demo_pack.py` writes a small working book, as a data pack and a resource pack.

- Point a task at an advancement that already exists and the quest takes its icon and its title's words:
  `{"type": "advancement", "advancement": "minecraft:story/smelt_iron"}`.
- Quests with no `pos` are laid out for you, as a tree.
- The in-game editor is off until `editor = true` in `config/nookquests-local.toml`; then operators (or a player
  alone in a world with cheats on) edit the book in the game. Edits are kept in `nookquests/edits/`, beside your files.
- A mod that serves data packs and resource packs to every world (Global Packs, for one) carries the book in a pack.
- `/nookquests complete <player> <quest>` and `/nookquests reset <player> [quest]` help in trying a chapter out.

## For mod authors

Kinds of task and reward are registered by name (`Tasks.register`, `Rewards.register`, while your mod is being
constructed); a kind must be on the server and on every client. A mod may also simply ship chapters and quests in its
own jar: they show wherever Nook Quests is installed.

## Building

`.\tools\gradle.ps1 build` (Java 25; `./tools/gradle.sh` elsewhere). `.\tools\gradle.ps1 runGameTestServer` runs the
in-game tests. The textures and the language files come from scripts: `python tools/textures/gen_gui.py`,
`python tools/gen_lang.py`, `python tools/make_logo.py`.

## Bug reports

[Issues](https://github.com/Riftwright/nook-quests/issues) here, or the comments on CurseForge. Pull requests are not
expected: it is a one-person project.

## License

MIT. Made with AI under the author's direction: the code and textures by Claude (Anthropic).
