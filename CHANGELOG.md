# Changelog

## 1.4.1 for Minecraft 26.4

For Minecraft 26.4 and 26.4.1 on NeoForge 26.4.0.16-beta or later (`nookquests-1.4.1.jar`). The same as 1.4.1 for
26.3, and a Release from this version on (NeoForge's own 26.4 is still a beta). 1.4.0 and 1.4.1 work together, one on the server and
the other on a client. Quest files, saves and settings are read as before.
- Fixed: the search box of the book never showed its hint of what it looks through ("Name, task or reward"). It shows
  until something is typed. The same in the editor: the search over a list, and the name of a new quest.
- The editor's search over the advancements no quest uses says that it looks through their names and IDs.

## 1.4.0 for Minecraft 26.4 (beta)

For Minecraft 26.4 on NeoForge 26.4.0.16-beta or later (`nookquests-1.4.0.jar`). A beta because NeoForge's 26.4 is. The
same as 1.4.0 for 26.3. Needs the same version on the server and on the clients: the network's version is raised, and a
1.3.1 client shows no book on a 1.4.0 server. Quest files, saves and settings are read as before.
- Quests done one after another are told on one notice that grows, not on one each; a quest whose reward was claimed in
  the book already is not announced again when the book is closed.
- The book opens with the chapter last read in sight in the chapter list; going to a quest from the search, or from a
  link to its own chapter, brings the map to it.
- A quest's page no longer says what its button, its boxes or its "First:" line say already ("In progress", "Done - a
  reward is waiting"...), and the hint on moving the map shows only where the chapter does not fit.
- The editor asks "Changes not saved" only when something changed (looking at the Rewards tab was enough); Save is lit
  while there is something to save; a Shift-click on Shape, Size and the like steps back; the buttons keep clear of the
  line of errors in a small window. The map says why a change was not made.
- A settings screen of the mod's own, the same as Nookworks': the settings in four groups (while playing, in the book, the
  quest rules, making a book), a search, what each does under the list. NeoForge's list is a button away.
- Japanese: no spaces around names put into a line; the words of the settings are those of Nookworks' screen.
- The editor asks for a new quest's name and its file's before it makes it; one Undo takes it back whole.
- The editor's form makes and changes 14 kinds of task, not three: get, hand in or craft an item, mine a block, defeat a
  mob, earn an advancement, use or look at a block or a mob, go to a biome, a structure or a dimension, tick a box. Each
  task's line is shown as the book writes it.
- Fixed: a new quest made in the editor was put on top of the quest in the middle of the map and hid it, or hid under it.
  It takes the nearest free place.
- Fixed: a join begun with Shift and left took the next quest joined anywhere; opening a quest ends it.
- Fixed: a new quest made in the editor could, seldom, take the place of one made before.
- Fixed: joining two quests in a ring took both out of the book; the editor now refuses it.
- Fixed: moving or editing a quest whose reward is enchanted (an enchanted book) lost that reward. In a chapter laid out
  by the mod, moving one quest did this to the whole chapter. Such rewards come back with this version.
- Fixed: leaving a team reopened the quests a teammate's advancement had done.
- Fixed: a road taken that a later version of a pack takes out of the book kept the other roads of its branch closed.
- Fixed: `/nookquests complete` on a repeating quest with no reward kept it from ever opening again.
- Fixed: a quest reset for a team could pay its reward twice to players who then changed teams.
- Fixed: an edit or notes file with a mistake made by hand was written over by the next change in the game: it is kept
  beside the new one as `.broken`. Both are now written whole or not at all. A teammate who quits shows as away at once.
- WRITING_QUESTS.md begins with a first chapter in three files, and says how to put a book in a modpack with no other mod.

## 1.3.1 for Minecraft 26.4 (beta)

For Minecraft 26.4 on NeoForge 26.4.0.16-beta or later (`nookquests-1.3.1-mc26.4.jar`). A beta because NeoForge's
26.4 is. The same as 1.3.1 for 26.3. Only the book's screen changed: the network is as in 1.3.0, and quest files,
saves and settings are read as before.
- No tooltips over the book's map or its chapter list any more: a strip of its own over the map says what the pointer
  is on - a quest (its name, its state, what it still waits for, its description), else a chapter of the list (its
  whole name and description), else the chapter open. Item names on a page keep their tooltips.

## 1.3.0 for Minecraft 26.4 (beta)

For Minecraft 26.4 on NeoForge 26.4.0.16-beta or later (`nookquests-1.3.0-mc26.4.jar`). A beta because NeoForge's 26.4
is. The same as 1.3.0 for 26.3. Needs the same version on the server and on the clients: the network's version is
raised, and a 1.2.0.1 client shows no book on a 1.3.0 server.
- A quest with no tasks and a reward is done once its page is opened in the book, no longer as soon as it opens: a
  pack's opening pages are read before their rewards are taken. One with no rewards is still done as it opens (it
  joins quests). A quest of this kind done and claimed in an older version stays so.
- Toasts that come while the book is open (a quest done, a recipe unlocked) wait until it is closed and the world is in
  view again: they no longer lie over the book's buttons at the top right.
- After "Claim all", its button stays in its place, unlit, until the book is closed: the buttons beside it no longer
  slide under the mouse.
- On the map, the quest whose page is open shows no tooltip: the page says it, and the tooltip lay over the book.

## 1.2.0.1 for Minecraft 26.4 (beta)

For Minecraft 26.4 on NeoForge 26.4.0.16-beta or later (`nookquests-1.2.0.1-mc26.4.jar`). A beta because NeoForge's 26.4
is. Minecraft 26.3 has no 1.2.0.1: nothing changed there.
- Starts on NeoForge 26.4.0.6-beta and later. 1.2.0's 26.4 file stops the game on the client while mods load there (a dedicated server is not touched): NeoForge renamed
  the HUD's layers, which the book's tracker is drawn on.
- After a key is pressed in the book, its map, chapter list and page no longer light the quest under the hidden
  cursor or show its tooltip, as 26.4's own buttons do; moving the mouse brings it back.
- WRITING_QUESTS.md gives 26.4's pack formats (data 129, resource 104) beside 26.3's.
- Quest files, saves and settings are the same as 1.2.0's.

## 1.2.0 for Minecraft 26.4 (beta)

The same as 1.2.0, for Minecraft 26.4 on NeoForge 26.4.0.0-beta or later (`nookquests-1.2.0-mc26.4.jar`). A beta
because NeoForge's 26.4 is. Nothing changed for players or pack makers: quest files, saves and settings are the same
as 1.2.0's.
- The JEI link (R and U over an item on a quest's page) waits for JEI's 26.4 build: it could not be tried yet.

## 1.2.0

For Minecraft 26.3 on NeoForge 26.3.0.76 or later. Needs the same version on the server and on the clients: the
network format changed, and a 1.1.0 client shows no book on a 1.2.0 server. A 1.1.0 world loads as it was.

For pack makers
- An editor in the book, switched on by the pack (`editor` in `config/nookquests-local.toml`, off until then) and for those who may use commands (an operator; alone, a world with cheats on): make, move, join and remove quests on the map; edit a quest's name,
  description, look, tasks and rewards, or the whole of it as JSON. Edits are kept apart from the data pack's files
  (`nookquests/edits/` in the game's folder) and laid over them, so a pack's own files can go on changing.
- A `command` reward: a command run as the player claims it, shown with an icon and a text of your choice.
- The book's colors can be set by a resource pack (`assets/nookquests/nookquests/theme.json`), each by name.
- Repeatable quests: `"repeat"` opens a quest again once it is claimed, at once, after a time, or after days of the game.
- Rewards to choose from: `"choose_one"`, of which the player picks one on the quest's page.
- Rules a pack turns on in `config/nookquests-local.toml` (all off until then): time limits (`time_limit`: started from
  the book, failed when the time runs out), branches (`branch`: take one road and the others close for good),
  quests found by place (`appears_at`), a `nearby` task (blocks counted around the player: a camp, a base), a `look`
  task through a spyglass, and notes: those who may edit stick notes on quests as they play, kept as files for
  whoever keeps the book.
- Editor helpers (each a setting): the advancements no quest uses, a click making a quest of one; a chapter's
  rewards added up.

The book
- Teams: make one under Team in the book and invite friends by name. A quest done by any member is done for all, and
  each claims their own rewards. Leaving keeps what the team did.
- With JEI installed, its keys work over an item on a quest's page: R for its recipes, U for its uses.
- Each player's own extras, all off until switched on in the mod's settings: a search over every chapter; quests
  followed at the screen's top left; a picture of the moment each quest is done, kept on your computer and shown on
  its page; an item's tooltip naming the quests that want it; teammates' faces on the quests they are on; a glow on
  quests nearly done.
- The team panel says whom the team has invited.
- A tag of blocks or items that the player's language does not name is called by its first member ("Oak Log and the
  like"), not by an English name beneath another language.
- A gear button at the end of the book's top row opens the mod's settings (each player's extras).
- Teammates are told when one of them starts a quest's clock: it runs for the whole team.
- A quest that repeats at once waits, in a team, until every member in the game has claimed it.
- The header's buttons are all drawn in any language, cut short where they must be (the whole words over them); the
  page's small buttons go one under the other when they do not fit; the chapter list, the search and the notes have
  scroll bars; Esc steps back from a panel or a page before it closes the book, and Enter presses the page's button.
- The editor asks before it closes on changes not saved, and before it removes a quest; why an edit or an invite was
  refused shows on the screen, not only in the chat. Its buttons and the notes' are the book's steel and brass.
- A toast grows for words longer than the game's toasts hold.
- Without the pack's resource pack, chapters, groups and quests are named by their ids, not by translation keys.

## 1.1.0

For Minecraft 26.3 on NeoForge 26.3.0.76 or later. Needs the same version on the server and on the clients: the
network format changed, and a 1.0.0 client shows no book on a 1.1.0 server.

For pack makers
- A quest can open after some of what it requires: `requires_count` (1 for any one of them).
- Optional quests (left out of the counts), hidden quests (not shown until they open), five shapes and three sizes
  for a quest's frame, and groups of chapters under headings in the chapter list.
- Links: a quest shown on another chapter's map as well (the quest itself, its lines drawn there too), for a main
  road through the book's chapters.
- An `items` task: several things carried at the same time. Item tasks (and `submit`) can ask for components too
  (`components`, `predicates`, as the game's item predicates write them): a potion of one kind, a bound compass.
- Four new kinds of task: `look` (at a block, in a given state, or a creature), `use` (a right-click on one, with an
  item in hand and in a place if named), `location` (a dimension, a biome, a structure; `look` and `use` can be held to such a place too) and `submit` (items handed in from the quest's
  page). `since_open` on an item, statistic or location task counts only what is done after the quest opens.
  A dimension a mod makes only while the game is played can be named: the quest waits for it, with a line in the log.
- A quest that requires a quest file kept out by its `neoforge:conditions` now requires what that file required, as
  it does behind any quest left out. Before, it could open too early.
- An item task of a tag that no item has leaves its quest out, with a line in the log.
- Item tasks are checked as soon as you pick up or craft an item, not only once a second.
- The book is worked out as the server starts and after each `/reload`, so its lines in the log come then, with no
  player in the world (before, only when the first player joined).

The book
- A page longer than its room shows a scroll bar, and an arrow at its foot while there is more below.
- On the narrowest screens (320 GUI pixels wide) a quest's page covers the whole map instead of leaving a sliver of it.
  The header and the claim button cut their words short to fit.
- Experience rewards show their amount in green, so it is not read as a stack count.
- A quest done beside an advancement's toast now shows the book's toast too when the two have different titles, so a
  quest with a name of its own is not done unseen. With the same title, one toast is still enough.
- A box ticked just as the server reloads its quests is ignored, rather than ticking whatever task is in that place
  in the new book.
- Japanese and Chinese: a pair of dashes stays on one line.

## 1.0.0 (first release)

For Minecraft 26.3 on NeoForge 26.3.0.76 or later. Needs no other mod. The mod carries no quests: a modpack or
another mod brings them as data files (WRITING_QUESTS.md).

The book
- Opened with J (the key can be changed) or the button beside the recipe book's on your inventory; the button wears a
  mark while a reward waits.
- Chapters on the left; the chosen chapter's map beside them, a plate a quest and lines from each quest to those that
  require it. Drag the map, zoom it with the wheel.
- A click on a quest opens its page: what it says, what to do and how far that has got, what it gives, and the button
  that claims it. One button claims every reward waiting.
- A quest done is announced where advancements are - unless an advancement of the quest's own shows the game's notice
  at the same moment (a setting makes it always, or never).

Quests, for those who write them
- A quest is done when its tasks are, and the quests it requires. Four kinds of task: an advancement earned (any
  mod's, vanilla's, or one made for the quest with no display), items held (an item or a tag, counted over the whole
  inventory), a statistic reached (mobs killed, things crafted, chests opened...), a box ticked in the book.
- Three kinds of reward: items (with components; more than a stack is given as stacks), experience, a loot table
  rolled as it is claimed.
- Chapters and quests are files in a data pack, their texts in a resource pack; conditions (`neoforge:conditions`)
  work as in any data file. A quest whose advancement is not loaded is left out, and what required it requires what
  it required: a line of quests goes on past the gap.
- Quests with no place given are laid out as a tree, left to right.
- What the files hold that nothing reads - a field misspelled - is named in the log as they are read.
- Operators: `/nookquests reset <players> [quest]`, `/nookquests complete <players> <quest>`.

Servers
- Each player has their own progress and claims. Needed on the server and on the players' games; a player without it
  can still join a server that has it (and has no book).

English, 日本語, 简体中文, 繁體中文, 한국어, Español, Русский, Português (Brasil).
