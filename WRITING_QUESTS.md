# Writing quests for Nook Quests

For whoever writes a quest book: a pack maker, a mod author. The mod carries no quests. A book is a handful of small JSON
files, one for each chapter and one for each quest; there is no code to write. The first two sections are enough for a
first chapter; the rest is to look things up in.

## Your first chapter

Three files, whole, in a data pack (`mypack` is your own name for it: small letters, digits, `_`):

`pack.mcmeta` (on 26.3; 26.4's data format is 129)

```json
{ "pack": { "description": "My quests", "min_format": 121, "max_format": 121 } }
```

`data/mypack/nookquests/chapter/start.json`

```json
{ "icon": "minecraft:oak_log", "title": "First steps", "description": "Wood, stone, and what comes of them." }
```

`data/mypack/nookquests/quest/start/logs.json`

```json
{
  "chapter": "mypack:start",
  "title": "A few logs",
  "description": "Cut down a tree or two.",
  "tasks": [ { "type": "item", "item": "#minecraft:logs", "count": 16 } ],
  "rewards": [ { "type": "item", "id": "minecraft:bread", "count": 5 }, { "type": "xp", "points": 10 } ]
}
```

Put the pack in a world's `datapacks` folder, type `/reload`, and press J. The log says what was read: `Quest book: 1 quests
in 1 chapters (0 files left out)`, and a line for each thing it could not use.

A second quest, `quest/start/table.json`, that opens once the first is done:

```json
{
  "chapter": "mypack:start",
  "requires": ["mypack:start/logs"],
  "title": "A place to work",
  "tasks": [ { "type": "stat", "stat": "minecraft:crafted", "of": "minecraft:crafting_table" } ],
  "rewards": [ { "type": "xp", "points": 5 } ]
}
```

Its id is `mypack:start/table`: the pack's name and the file's path under `quest/`. **A quest's id is never changed once
players have it**: what they did and claimed is saved under it.

| To ask for... | use the task |
|---|---|
| items the player has (and keeps) | `item` |
| items the player gives up | `submit` (handed in with a click on the task's line in the book) |
| something crafted, mined, killed, used | `stat` |
| a machine built or used, a step of a mod | `advancement`, if the mod has one for it; else `look` or `use` |
| going somewhere | `location` |
| only reading | no `tasks` at all |
| anything the game cannot tell | `check`: the player ticks it |

`/nookquests complete <player> <quest>` sets a quest done and `/nookquests reset <player> [quest]` forgets it, for trying a
chapter out. The book can be made in the game as well: "Editing in the game", below.

## Putting the book in a modpack

A world's `datapacks` folder is that world's alone. For every world of a pack, one of these:

| How | Where in the pack | |
|---|---|---|
| A mod that gives packs to every world (Global Packs) | `overrides/global_packs/required_data/<pack>/`, and `required_resources/<pack>/` for a resource pack of texts | needs that mod; the files are an ordinary data pack. How the author's own pack does it |
| This mod's own folder | `overrides/nookquests/edits/<chapter or quest>/<namespace>/<path>.json` | needs nothing else: the same JSON, read from the game's folder (a server's own on a server). `neoforge:conditions` and advancement files do not work there, and a misspelled field is not named in the log |
| A mod's jar | `data/...` and `assets/...` in it, as in any mod | for a mod that brings its own chapter |

On a server the book comes from the server, to everyone.

## In more than one language

`"title": "A few logs"` is the same in every language. For a book in several, leave `title` and `description` out of the
files and give the texts in a resource pack (or the jar), `assets/mypack/lang/<language>.json`:

```json
{
  "quest_chapter.mypack.start.title": "First steps",
  "quest_chapter.mypack.start.desc": "Wood, stone, and what comes of them.",
  "quest.mypack.start.logs.title": "A few logs",
  "quest.mypack.start.logs.desc": "Cut down a tree or two.",
  "quest_group.mypack.basics.title": "The basics"
}
```

The key is the id with dots for its colon and slashes. A resource pack has a `pack.mcmeta` as well (26.3: resource format 97;
26.4: 104), and must be switched on by the player unless Global Packs or a jar brings it. In `nookquests/edits` the texts
go in the file instead, by language: `"texts": { "title": { "en_us": "A few logs", "ja_jp": "原木を集める" } }` (for a
chapter or a quest; a group's name is its `title`).

Titles short: they are cut at the chapter list's width. A description of one to three sentences: pointed at, the first two
lines of it show over the map, and a quest's page has it whole. Use each language's own in-game names for items and machines.

## Files

| What | Where |
|---|---|
| A group of chapters | `data/<namespace>/nookquests/group/<name>.json` |
| A chapter | `data/<namespace>/nookquests/chapter/<name>.json` |
| A quest | `data/<namespace>/nookquests/quest/<chapter>/<name>.json` (any path; this one keeps a chapter's together) |
| A link (a quest shown on another chapter's map too) | `data/<namespace>/nookquests/link/<name>.json` |
| An advancement made for a quest | `data/<namespace>/advancement/quest/<name>.json`, **with no `display`** |
| Texts | `assets/<namespace>/lang/<language>.json` |

Ids are the file's path: `data/nook_pack/nookquests/quest/nookworks/sifter.json` is quest `nook_pack:nookworks/sifter`.
(The `<chapter>` folder is only for order: what puts a quest in a chapter is its `chapter` field.)

"Left out" below always means: not in the book at all, as if the file were not there, with a line in the log that says why.
`python tools/demo/gen_demo_pack.py`, in the mod's repository, writes a small book that uses most of this page.

## A chapter

```json
{ "icon": "nookworks:sifter", "order": 10, "group": "nook_pack:nookworks" }
```

`icon`: an item id (or `{"id": ..., "components": ...}`); without one, or with one that cannot be read or made (an
item of a mod not installed, components that do not go together), a book. `order`: lower comes first.
Its texts: `quest_chapter.<namespace>.<name>.title` and `.desc` (or `"title"` / `"description"` in the file).
A chapter with no quests left in it is not shown.

`group`: the group it is listed under. The chapter list shows each group's name as a heading with its chapters under
it; chapters with no group come first, under no heading. A group is a file of its own:

```json
{ "order": 20 }
```

`order`: lower comes first (then by id). Its name: `quest_group.<namespace>.<name>.title` (or `"title"` in the file).
A group with no chapter shown is not shown; a chapter naming a group no data pack has is listed under no heading,
with a line in the log.

## A quest

```json
{
  "chapter": "nook_pack:nookworks",
  "requires": ["nook_pack:nookworks/hammer"],
  "tasks": [ { "type": "advancement", "advancement": "nookworks:sifter" } ],
  "rewards": [ { "type": "item", "id": "minecraft:gravel", "count": 16 }, { "type": "xp", "points": 15 } ]
}
```

| Field | |
|---|---|
| `chapter` | required; a chapter of any namespace |
| `requires` | quests to be done before this one opens (any chapter); drawn as lines within a chapter |
| `requires_count` | how many of `requires` must be done: 1 for any one of them, 2 for two of three... Without it, all (as with a number larger than the list). Once enough are done, the lines from the others are drawn quieter |
| `tasks` | what to do, all of them (below). Left out or empty, the quest is a page to read: with a reward, it is done when the player opens its page in the book; with none, by itself, the moment what it requires is done |
| `rewards` | what the player claims in the book; none: nothing to claim |
| `choose_one` | a list written as `rewards` is, of which the player picks one on the quest's page as they claim it. It may stand with `rewards` (those are given too) or alone. Such a quest is left out of "Claim all": its reward waits until a choice is made. Its page shows them under "Choose one" |
| `optional` | `true`: a side quest. Its frame is drawn darker, its page says "Optional", and it is left out of the counts ("12 / 30"). It opens and is done as any other, and may be required |
| `hidden` | `true`: not on the map, nor its lines, until it opens (what it requires is done); then as any other. For a small surprise only: a quest shown that requires a hidden one shows with no line to it until then (the log says so) |
| `icon` | without one (or with one that cannot be read or made): that of the first of its tasks that has one (a shown advancement's own icon, the item asked for), else a book |
| `title`, `description` | text components; without them the translations `quest.<namespace>.<path with dots>.title` and `.desc` (`quest.nook_pack.nookworks.sifter.title`). No `.desc`: no description |
| `pos` | `[across, down]` on the chapter's map, a whole number a place, halves and negatives too; only where quests stand to each other matters (the book shows a chapter from its own top left); without one the mod lays the quest out as a tree, left to right: each quest right of what it requires, the quests that require it beside and below it. Give every quest of a chapter a `pos`, or none |
| `shape` | `square` (the default), `round`, `diamond`, `hexagon`, `gear`. No shape means anything to the mod: say in the book's first chapter what the pack's shapes mean (a hexagon for a chapter's hub, say) |
| `size` | 1 (the default) to 3: how many places across its frame is. A big quest at `pos` stands centred there; laid out by the mod, it is given room |
| `neoforge:conditions` | as in any data file; not met, the file is not read |
| `repeat` | it can be done again: "Quests done again", below |
| `time_limit`, `branch`, `appears_at` | "The rules a pack turns on", below |

## Tasks

Tasks count whether the quest is open yet or not: what a player did early is done when the quest opens - unless
the task says `"since_open": true` (below), or is one of the kinds that watch a deed (`look`, `use`, `submit`),
which count only while the quest is open.

| `type` | Fields | Done when |
|---|---|---|
| `advancement` | `advancement` | the player has that advancement: any mod's, vanilla's, or one made for the quest. Prefer an advancement that already exists: one line, and its icon and title come with it |
| `item` | `item` (an id, or `#tag`), `count` (1), `components`, `predicates` (both optional, below) | so many are in the inventory at once, in any number of stacks; stays done after. Looked at every second, and at once when the player picks up or crafts an item |
| `items` | `items`: a list of `{ "item", "count", "components", "predicates" }` | all of them are carried at the same time (a kit for a journey); the book counts how many are carried in full now. Stays done after |
| `stat` | `stat` (a statistic type: `minecraft:killed`, `crafted`, `mined`, `used`, `picked_up`, `dropped`, `broken`, `killed_by`, `custom`), `of` (one id or a list, their figures added), `count` (1) | the statistic reaches the count: `crafted`, `mined`, `used`... of an item or block, `killed` of an entity type. Counted from the world's start, unless `since_open` (below) |
| `check` | | the player ticks it in the book (only once the quest is open) |
| `look` | `block` (an id or `#tag`) with `state` (`{"lit": "true"}`, optional), or `entity` (an entity type or `#tag`); `distance` (8, up to 32; up to 128 with `spyglass`), `ticks` (10); `spyglass` (`true`: only through a spyglass, a rule a pack turns on); `dimension`, `biome`, `structure` (optional, as `location`'s) | the player looks at it - the first block or creature on their line of sight, within `distance` - for `ticks` in a row (20 is a second). A machine built, seen whole: name its block in the state it is in when formed. With the spyglass rule off, `spyglass` is let go and `distance` is held to 32 |
| `use` | `block` with `state`, or `entity`; `item` (an id or `#tag` held in either hand, optional); `count` (1); `dimension`, `biome`, `structure` (optional, as `location`'s) | the player right-clicks it so many times (a click is counted once, whatever the block does with it), standing in that place if one is named |
| `location` | any of `dimension`, `biome` (an id or `#tag`), `structure` (an id or `#tag`: inside its pieces) | the player is in a place that is all of the ones named; looked at every second and on a change of dimension. Stays done after |
| `submit` | `item` (an id or `#tag`), `count` (1), `components`, `predicates` | the player hands them in: a press on the task's line in the book takes what they carry of it, up to what is still wanted, and it adds up over presses. Nothing is taken by itself |
| `nearby` | a rule a pack turns on: `blocks`, a list of `{ "block" (an id or `#tag`), "state" (optional), "count" (1) }`; `radius` (8, up to 16) | all of them stand within `radius` blocks of the player, every way, when the player presses the task's line in the book (a camp: a bed, a furnace, two chests). Not done, the page says what was found of each, under the line. Stays done after. With the rule off, its quest is left out |

`components` and `predicates` ask for an item's components as well, written as in the game's own item predicates
(an advancement's `"items"` condition): `components`, exactly these values; `predicates`, these tests. A potion of
swiftness: `"item": "minecraft:potion", "components": { "minecraft:potion_contents": { "potion": "minecraft:swiftness" } }`.
A mod's own component is named by its id (`"nookworks:..."`). They are read against the server's registries when the
book is worked out: a component no mod has, or a value of the wrong shape, leaves the quest out with the reader's
error in the log. Copy the shape from the mod's own data or source, never from memory.

`"since_open": true` on an `item`, `stat` or `location` task: what was done before the quest opened does not count.
A statistic counts up from its figure when the player is first seen with the quest open (that figure is saved); items
and places are looked at only while the quest is open. On an `advancement` task it is an error and the quest is left
out: the game keeps one record of an advancement and nothing of when it came.

Any task may have `"text"` (a plain `"string"`, or a text component such as `{"translate": "..."}`, shown in place of the line the mod writes: "Get Sifter", "Defeat
Zombie, Husk" - the count is shown beside it) and `"id"` (a name its kept value is saved under; without one, its
place in the list - so give tasks ids before reordering or inserting tasks in a released quest; two tasks of a
quest under one name, or an id that is another task's place, leave the quest out). To give ids to the tasks of a
quest already released, give each task that was there the place it had, counted from 0, as its id (`"id": "0"`,
`"id": "1"`...), and each new task a name of its own: what players did is still found under the old places.

An advancement made for a quest is a vanilla advancement file with criteria and no `display`: it shows in no
advancement tab, toast or chat line. Use it for what only a trigger can tell (a block placed, something eaten, a
villager traded with, one recipe of several; for plain crafting `stat` is shorter). Give its task a `text`: it has no title of its own.

```json
{ "criteria": { "crafted": { "trigger": "minecraft:recipe_crafted", "conditions": { "recipes": "minecraft:torch" } } } }
```

**A broken advancement file stops the whole world from loading** in 26.3 (advancements are a registry there:
`Registry loading errors ... Failed to parse <id>`), and 26.3 writes many conditions differently from 1.21 (here
`recipes`, not `recipe_id`). Copy a trigger's shape from the game's source or from an advancement that loads
(Nookworks' own, written by its `tools/gen_advancements.py`), never from memory, and load the pack once before
handing it on.

What advancements cannot do: count ("kill ten" is a `stat`), or see items already held (that is an `item`). A
one-off trigger does not count what happened before the quest's data pack was added.

## Rewards

| `type` | Fields |
|---|---|
| `item` | `id`, `count` (1 to 99), `components` - a stack as anywhere in data; more than the item stacks to (40 ender pearls, 2 swords) is given as several stacks |
| `xp` | `points`, `levels`, or both |
| `loot` | `table`: a loot table rolled as the reward is claimed (context `minecraft:advancement_reward`) |
| `command` | `command` (with or without `/`); `icon` (an item, as a quest's) and `text` (a text component), both optional: what the book shows (without them, a command block and "A surprise"; with an icon alone, its name). Run as the reward is claimed, as the player (`@s`, where they stand), at a game master's level as an advancement's reward function is, its output kept out of the chat |

A reward that cannot be read (an item of a mod not installed) or given (a loot table no data pack has, components
that do not go together, a command the server cannot read) is left out with a warning; the quest stays.
A command is read once, as the book is worked out: what it names may still be missing when it runs (a player, a
function), and then it does nothing, with no word to the player.

## A link

```json
{ "chapter": "nook_pack:main", "quest": "nook_pack:nookworks/sifter", "pos": [3, 0], "shape": "gear" }
```

Shows a quest of another chapter on this chapter's map as well: the quest itself, not a copy - its progress, its
reward and its page are the quest's own, and it is counted in its own chapter only. Lines are drawn on this map
between whatever stands on it: from a link to the quests here that require its quest, and into a link from the
quests here (or links) its quest requires. So a main road can be drawn as links to each chapter's milestones, with
quests of its own between them. `pos`, `shape` and `size` as a quest's (without `pos`, laid out with the chapter's
quests; without `shape` or `size`, the quest's own). The link carries a small arrow; its page names the quest's own
chapter, a click away. A link to a quest left out of the book, into a chapter that is not shown, or into the
quest's own chapter is left out, with a line in the log. A hidden quest's link shows when the quest does.

## Quests done again

`repeat` lets a quest be done again once its reward is claimed:

| `repeat` | opens again |
|---|---|
| `true` | at once |
| `{"after": "20m"}` | that long after the claim, in real time: `s`, `m`, `h`, `d`, up to ten years |
| `{"game_days": 1}` | so many of the game's days after it (24000 ticks of the world's clock, which stands still while no one plays) |

- Each round's tasks count from its opening, as `since_open` ones do; kept values (boxes, uses, things handed in) start
  again from 0. The page says when it opens again and how many times it was done.
- For a quest about items, `submit` takes them, so they are not counted twice; an `item` task in a quest that repeats at
  once is done again at once while the player still holds the items.
- An `advancement` task cannot be in it (an advancement is earned once): such a quest is left out.
- In a team, the first member's claim starts the wait and the next round opens for all at once: a member who has not
  claimed by then has missed that round's reward. A quest that repeats at once waits instead for every member who is in
  the game to claim it (the page says so); a member away misses it.

## The rules a pack turns on

Six things are off until the pack turns them on, in `config/nookquests-local.toml` (shipped in the pack's
`overrides/config/`; on a server, the server's own file): `timeLimits` (`time_limit`), `branches` (`branch`),
`appearsAt` (`appears_at`), `nearbyTasks` (the `nearby` task), `spyglass` (a `look` task's `spyglass`) and `notes`
("Notes on quests", below). A quest file may use one that is off: the field is let go as the book is worked out, with a line in the log
("is kept without time_limit (timeLimits) ..."), and the quest is as if it had none - but a `nearby` task, which
nothing stands in for: its quest is left out. A quest a player has done stays done when a rule is switched on, or a
field added to it, later: it does not wait to be started or picked again, nor hide till found, and a road walked
before is the road taken. Switched in the game's settings (Mods, Nook Quests) in a world played
alone, the book is worked out again at once.

```toml
timeLimits = true
branches = true
appearsAt = true
nearbyTasks = true
spyglass = true
notes = false
```

### `time_limit`

On a quest: `"5m"` (time played: `s`, `m`, `h`, `d`, counted on the world's clock, which stands still while no one
plays) or `{"game_days": 1}`. Open, the quest waits for the player to press **Start** on its page; its tasks count
only from then, as `since_open` ones do. Not done in time, it fails: what its tasks counted is forgotten, a "Time ran
out" notice is shown, and it can be started again (the page counts the failures). An `advancement` task cannot be in
it: such a quest is left out

### `branch`

On a quest: any id (`"nook_pack:mine_or_forest"`); the quests with the same `branch` are ways of which the player
takes one. Each, once open, waits for **Take this road** on its page; its tasks count only from then, as `since_open`
ones do (an `advancement` task already earned counts at once: the game keeps no record of when). Taking one closes the
others for good (drawn dark with a cross, out of the counts), and any quest that can then never open (what it needs is
closed) closes too. A quest after either road requires both with `requires_count: 1`. In a team the road taken is the
team's. `/nookquests reset` of the quest taken opens the fork again. With `time_limit` too, the one press takes the
road and starts the clock. A road's `item` task is done the moment the road is taken by a player who already carries
the items: ask for them handed in (`submit`), or counted from the taking (`since_open`), for a road that is to be
walked. A branch of one quest is named in the log

### `appears_at`

On a quest: a place, as a `location` task names one (`{"biome": "minecraft:desert"}`, `{"structure": "#minecraft:village"}`, `{"dimension": "..."}`, all at once). Not shown, nor done, until a player has been there (in a team, any member); then a "New quest found" notice is shown and it is in the book as any other (it still needs what it `requires`). Its tasks count before, as any quest's do before it opens: it may be done the moment it is found. Looked at every second

## What is left out, and how to see it

- A quest whose advancement is not loaded on the server is left out (the log has it, the player is told nothing): so a quest pointing at a
  Nookworks advancement disappears when that part of Nookworks is switched off (its advancements carry
  `nookworks:available`). Give `item` and `stat` quests about a part's things the same condition:
  `"neoforge:conditions": [{"type": "nookworks:available", "items": ["nookworks:sifter"], "any": true}]`.
- A quest that required one left out requires what that one required instead: the line goes on past the gap. So
  does a quest that required a file its `neoforge:conditions` kept out (a part of a mod switched off).
- A quest with an item, block, entity type or statistic that is not registered, a tag nothing has, a biome or
  structure the server has not, a block `state` the block has not, or in a chapter that is not there, is left out.
  A dimension the server has not is not: a mod may make one while the game is played. The quest is kept, with a line
  in the log (`... is kept: dimension ... is not on this server yet`), and its task counts once the dimension is
  there - so check that line for a misspelled dimension. Quests
  requiring each other in a ring are left out with an error - the ring's own quests only: what stood behind them
  requires what they required outside the ring. A quest that requires itself is kept, with a warning.
- After `/reload`, read the log: `Quest book: N quests in M chapters (K files left out)`, a line for each quest,
  reward or icon left out, a `Quest file ...: nothing reads the field "..."` for each field misspelled (the file loads with the default in
  its place: a `"cout": 8` is a count of one), and any `Couldn't parse data file` (a kind of task that does not
  exist, a `pos` out of reason, a condition written wrongly). In 26.3 a condition or loot function is named by `"type"`.
- `/nookquests complete <player> <quest>` sets a quest done, `/nookquests reset <player> [quest]` forgets it (claimed
  rewards too): for trying a chapter out. In a team a reset is the team's: the quest starts over for all, and every
  member may claim it again once it is done. A reset also takes back advancements made for quests - those with no
  `display` whose path begins `quest/`, which is why they are put there; any other advancement stays earned.
- A kind of task or reward another mod adds must be installed on the server and on every client: a client without it
  cannot read the book.

## Editing in the game

The editor is a switch, off until a pack turns it on: `editor = true` in `config/nookquests-local.toml` (or Mods, Nook Quests, in the game's settings). Ship the pack with it off, so that players do not edit their books; turn it on in your own copy to make the book. With it on, those who may use commands have **Edit** in the book's header: an operator on a server, or the player alone in a world with cheats on. In the edit mode a
click on a quest opens its editor (name and description in the language being played, icon, shape, size, optional,
hidden, repeat, how many requirements open it; its tasks and rewards; the whole quest as JSON for the rest); a drag
moves it; with **Join** lit (or Shift held) a click on one quest and then another makes the second require the first,
and again takes it back. **+ Quest** asks for the quest's name and its file's (the last part of its id, which cannot be
changed later), and puts it on a free place near the middle of the view; **Undo** takes back the last change (while the
server runs). **+ Task** makes the kinds that name one thing: `item`, `submit`, `stat` (`crafted`, `mined`, `killed`),
`advancement`, `use`, `look`, `location` and `check`. `items`, `nearby`, tags and the fields besides are the JSON tab's.

The editor never writes a data pack's files. Each thing edited gets a file of its own in the game's folder (the
server's folder on a server): `nookquests/edits/<quest|chapter|link|group>/<namespace>/<path>.json`, holding only the
fields changed - each a whole field as the quest file writes it - laid over the data pack's file as the book is worked
out. Every field it does not hold is still the file's: a pack's script can go on writing its files, and the edits stay
on top. `"removed": true` takes a thing out; an edit of a quest no file has is a new quest. Typed names and
descriptions are kept by language under `"texts"`:

```json
{ "rewards": [{ "type": "xp", "points": 30 }], "shape": "round", "texts": { "title": { "ja_jp": "ピクニックの日" } } }
```

A language with no text typed shows the English one, else another typed. **As its file has it** in the editor
deletes the edit. Moving a quest in a chapter the mod lays out sets every quest of that chapter where it stands (a
`pos` each), since one placed quest among laid-out ones would push them down. A change that would leave the quest
unreadable is not saved; the editor's player is told why. The edit files are read at a server's start and at each
`/reload`, so they can be changed by hand too.

To ship edits with a pack, copy the `nookquests/edits` folder into the pack so it lands in the game's folder (a
CurseForge pack's `overrides/`), or fold each edit into the quest files and delete it.

## Notes on quests

With `notes` on, those who may edit the book ("Editing in the game", above) have **Notes** on
every quest's page: a note says what they noticed as they played ("the reward is too small"). Each quest's notes are a
file of the game's folder (the server's on a server), `nookquests/notes/<namespace>/<path>.json`:

```json
{ "notes": [ { "text": "the reward is too small", "by": "Riftwright", "at": "2026-12-03", "done": false, "answer": "" } ] }
```

(the mod leaves `done` and `answer` out while they are false and empty). Whoever keeps the book reads them, mends the
quest, and sets `"done": true` with an `"answer"` (shown under the note
in the game); the files are read again at each `/reload`. A note is also marked done, or taken off, in the game. A
quest with notes wears a slip of paper on the map (dimmed once all are done), for those who see notes.

## What the players switch on for themselves

Each player's own settings (`config/nookquests-client.toml`, or Mods, Nook Quests in the game), all off at first:
`search` (a Search button: quests of every chapter by name, description, task or reward), `tracker` (Follow on a
page: up to three quests shown at the screen's top left while playing), `photos` (a picture of the moment a quest is
done, kept on that computer only, `nookquests/photos/<world>/`, shown on the quest's page with the day, the biome and
who was near), `itemTooltips` (an item's tooltip names the quests not done that want it), `teammates` (in a team,
each teammate's face on the quest they last moved on), `nearlyDone` (quests three quarters done, or with one task
left, glow on the map; the chapter list counts them), and for the editor `unusedAdvancements` (the advancements no
quest uses, a click making a quest of one) and `rewardTotals` (a chapter's rewards added up).

## The book's colors

A resource pack can repaint the book. The steel and the small signs are textures (`assets/nookquests/textures/gui/`);
every color drawn in code is set by name in `assets/nookquests/nookquests/theme.json`, `"#RRGGBB"` or `"#AARRGGBB"`:

```json
{ "brass": "#5E8FB0", "brass_lit": "#A8D0E8", "brass_dark": "#2E4E66", "title": "#A8D0E8" }
```

What no pack sets keeps the mod's own; a name the book has not, or a color it cannot read, is a warning in the
client's log. The names: `title`, `text`, `text_hover`, `dim`, `good`, `experience` (words); `edge`, `brass`,
`brass_dark`, `brass_lit`, `face_lit`, `face_dark`, `well`, `slot`, `slot_lit`, `steel_tint` (the frame and its
recesses); `button`, `button_hover`, `button_off`; for a quest's frame `locked_lit`, `locked_rim`, `locked_dark`
(not open), `brass*` (open), `ready_lit`, `ready_glow` (its reward waits), `green`, `green_dark`, `green_lit`
(done), `face_tint`, `face_tint_hover`, `chosen`, `hover_rim`, `shade`; on the map `line`, `line_passed`, `map_dot`,
`hint_back`; in the list and on a page `row_chosen`, `row_hover`, `hover_fill`, `scroll_track`, `page_fade`; for
the players' extras `near` (the glow of a quest nearly done), `hud_back` (behind the quests followed), `note` and
`note_done` (the slip of a quest with notes).
