"""The quests the GameTests try: data/nookquests_test/, written from the tables here. Deterministic.

They are in the mod's dev runs only (build.gradle leaves the folder out of the jar): the mod ships no quests.
Texts are plain strings here, so the tests need no language file.

Run from the repo root:  python tools/gen_test_quests.py
"""
import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "src/main/resources/data/nookquests_test"
NS = "nookquests_test"
NEVER = {"neoforge:conditions": [{"type": "neoforge:never"}]}


def item(i, count=1):
    return {"type": "item", "item": i} if count == 1 else {"type": "item", "item": i, "count": count}


def adv(a, **more):
    return {"type": "advancement", "advancement": a, **more}


def give(i, count=1):
    return {"type": "item", "id": i, "count": count}


CHAPTERS = {
    "first": {"icon": "minecraft:oak_log", "order": 1, "title": "First steps", "description": "Wood, stone, and what comes of them."},
    "second": {"icon": {"id": "minecraft:diamond"}, "order": 2, "title": "Further on"},
    # read after "first" by its id, shown before it by its order
    "aaa_last": {"order": 9, "title": "Last by order"},
    "gated": {**NEVER, "title": "Never loaded"},
    "empty": {"title": "No quests in it"},
    "tree": {"order": 5, "title": "Laid out"},
    "shape": {"order": 6, "title": "The tree's shape"},
    "play": {"order": 10, "title": "What was really done"},
    # in groups: listed after every chapter of no group, the groups by their order
    "grouped_b": {"order": 1, "group": f"{NS}:later", "title": "In the later group"},
    "grouped_a": {"order": 2, "group": f"{NS}:sooner", "title": "In the sooner group"},
    "grouped_none": {"order": 20, "group": f"{NS}:no_such_group", "title": "In a group of no data pack"},
    # an icon of no mod: the chapter is kept, with a book for its icon
    "odd_icon": {"order": 7, "icon": f"{NS}:no_such_item", "title": "An icon of no mod"},
    # an icon of more than the item stacks to: the game's own reader takes it, and makes no stack of it
    "odd_count": {"order": 8, "icon": {"id": "minecraft:ender_pearl", "count": 64}, "title": "An icon of more than a stack"},
}

# name: quest (chapter filled in from the folder)
QUESTS = {
    "first/log": {"title": "A log", "description": "Punch a tree.",
                  "tasks": [item("#minecraft:logs")], "rewards": [give("minecraft:oak_planks", 4), {"type": "xp", "points": 5}]},
    "first/planks": {"title": "Planks", "requires": ["first/log"], "tasks": [item("minecraft:oak_planks", 8)],
                     "rewards": [give("minecraft:stick", 2)]},
    # a displayed advancement of the game's own
    "first/stone_age": {"title": "Stone Age", "requires": ["first/planks"], "tasks": [adv("minecraft:story/mine_stone")],
                        "rewards": [{"type": "xp", "levels": 1}]},
    # an advancement made for the quest, with no display
    "first/hidden": {"title": "Dirt", "tasks": [adv(f"{NS}:quest/has_dirt", text="Hold some dirt")], "rewards": [give("minecraft:torch", 3)]},
    # counted from a statistic; nothing to claim
    "first/zombies": {"title": "Three down", "tasks": [{"type": "stat", "stat": "minecraft:killed",
                                                         "of": ["minecraft:zombie", "minecraft:husk"], "count": 3}]},
    "first/read_me": {"title": "Read me", "requires": ["first/log"], "tasks": [{"type": "check"}],
                      "rewards": [{"type": "loot", "table": f"{NS}:quest/gift"}]},
    # its advancement is in no data pack: left out, and what required it requires what it required
    "first/gone": {"title": "Gone", "requires": ["first/log"], "tasks": [adv(f"{NS}:quest/never_loaded")]},
    "first/after_gone": {"title": "After the gap", "requires": ["first/gone"], "tasks": [{"type": "check", "id": "seen"}]},
    # a file its condition keeps out passes on what it required too (as a part of a mod switched off does)
    "first/conditioned": {**NEVER, "title": "Conditioned away", "requires": ["first/read_me"], "tasks": [{"type": "check"}]},
    "first/after_conditioned": {"title": "After a file not read", "requires": ["first/conditioned", "first/log"], "tasks": [{"type": "check"}]},
    "first/ring_a": {"title": "Ring A", "requires": ["first/ring_b"], "tasks": [{"type": "check"}]},
    "first/ring_b": {"title": "Ring B", "requires": ["first/ring_a", "first/hidden"], "tasks": [{"type": "check"}]},
    # behind the ring, not in it: kept, requiring what the ring's quests required outside the ring
    "first/after_ring": {"title": "Behind the ring", "requires": ["first/ring_a", "first/log"], "tasks": [{"type": "check"}]},
    "first/self": {"title": "Requires itself", "requires": ["first/self"], "tasks": [{"type": "check"}]},
    "first/same_names": {"title": "Two tasks, one name", "tasks": [{"type": "check", "id": "a"}, {"type": "check", "id": "a"}]},
    "first/name_and_place": {"title": "A name that is another's place", "tasks": [{"type": "check", "id": "1"}, {"type": "check"}]},
    "first/far_pos": {"title": "A place sixty million across", "pos": [60000000, 0], "tasks": [{"type": "check"}]},
    # an advancement with no display that was not made for a quest (as the game's recipe advancements are): a reset leaves it
    "first/flag": {"title": "Another mod's flag", "tasks": [adv(f"{NS}:flag/other", text="Whatever sets the flag")]},
    "first/many_tasks": {"title": "Three hundred boxes", "tasks": [{"type": "check"} for _ in range(300)]},
    "odd_icon/inside": {"title": "Its own icon of no mod too", "icon": f"{NS}:no_such_item", "tasks": [{"type": "check"}]},
    # a reward that cannot be read is left out; the quest and its other reward stay
    "first/bad_reward": {"title": "One good reward", "tasks": [{"type": "check"}],
                         "rewards": [give(f"{NS}:no_such_item"), {"type": "xp", "points": 1}, {"type": "from_a_later_version"}]},
    # more of an item than it stacks to: given in stacks
    "first/pearls": {"title": "More than a stack", "tasks": [{"type": "check"}],
                     "rewards": [give("minecraft:ender_pearl", 40), give("minecraft:wooden_sword", 2)]},
    # rewards that read well and cannot be given here (parts that do not go together, a loot table of no data pack)
    "first/odd_reward": {"title": "Rewards nobody can give", "tasks": [{"type": "check"}],
                         "rewards": [{"type": "item", "id": "minecraft:stick", "components": {"minecraft:max_damage": 10}},
                                     {"type": "loot", "table": f"{NS}:quest/no_such_table"}, {"type": "xp", "points": 2}]},
    "odd_count/inside": {"title": "Two swords on its plate", "icon": {"id": "minecraft:diamond_sword", "count": 2}, "tasks": [{"type": "check"}]},
    "odd_count/parts": {"title": "Parts that do not go together", "icon": {"id": "minecraft:stick", "components": {"minecraft:max_damage": 10}},
                        "tasks": [{"type": "check"}]},
    # a field of a later version: read past
    "first/unknown_field": {"title": "From the future", "tasks": [{"type": "check"}], "a_field_of_a_later_version": {"x": 1}},
    "first/no_tasks": {"title": "Nothing to do", "requires": ["first/log"]},
    # nothing to do but read it, and a reward: done once its page is opened
    "first/read_page": {"title": "Read this first", "description": "A page to read.", "requires": ["first/log"],
                        "rewards": [give("minecraft:bread", 2)]},
    # fields misspelled: read past by the game's readers (the count is 1, the reward nothing), named in the log by ours
    "first/misspelled": {"title": "Misspelled", "tasks": [{"type": "item", "item": "minecraft:feather", "cout": 8}],
                       "rewards": [{"type": "xp", "pionts": 5}]},
    "first/two_tasks": {"title": "Two things", "tasks": [item("minecraft:apple", 3), {"type": "check"}], "rewards": [give("minecraft:bread")]},
    "first/unknown_item": {"title": "An item of no mod", "tasks": [item(f"{NS}:no_such_item")]},
    # a tag no item has: nobody could ever hold one
    "first/empty_tag": {"title": "A tag of no items", "tasks": [item(f"#{NS}:no_such_tag")]},
    "first/unknown_stat": {"title": "A statistic of no mod", "tasks": [{"type": "stat", "stat": "minecraft:killed", "of": f"{NS}:no_such_mob"}]},
    "first/unknown_type": {"title": "A task of a later version", "tasks": [{"type": "from_a_later_version"}]},
    "second/far": {"title": "Far", "requires": ["first/planks"], "pos": [2, 1], "tasks": [item("minecraft:diamond")],
                   "icon": "minecraft:diamond_pickaxe"},
    "second/placed": {"title": "Placed", "pos": [0, 0.5], "tasks": [{"type": "check"}]},
    "second/laid_out": {"title": "Laid out", "tasks": [{"type": "check"}]},
    "gated/inside": {"title": "In a chapter never loaded", "tasks": [{"type": "check"}]},
    "aaa_last/only": {"title": "The only one", "tasks": [{"type": "check"}]},
    # a chapter the mod lays out: the root with quests behind it first, then the lone one; a quest beside what it
    # requires, whatever its name (aa is behind the lower of the two, zz behind the upper)
    "tree/root": {"title": "Root", "tasks": [{"type": "check"}]},
    "tree/alone": {"title": "Alone", "tasks": [{"type": "check"}]},
    "tree/p1": {"title": "Upper", "requires": ["tree/root"], "tasks": [{"type": "check"}]},
    "tree/p2": {"title": "Lower", "requires": ["tree/root"], "tasks": [{"type": "check"}]},
    "tree/zz": {"title": "Behind the upper", "requires": ["tree/p1"], "tasks": [{"type": "check"}]},
    "tree/aa": {"title": "Behind the lower", "requires": ["tree/p2"], "tasks": [{"type": "check"}]},
    # the tree's shape: some of the requirements, optional and hidden quests, shapes and sizes
    # the tasks that see what a player does; each behind a box, so what is done before it opens can be tried
    "play/gate": {"title": "The gate", "tasks": [{"type": "check"}]},
    "play/jumps": {"title": "Jumps from now", "requires": ["play/gate"],
                   "tasks": [{"type": "stat", "stat": "minecraft:custom", "of": "minecraft:jump", "count": 3, "since_open": True}]},
    "play/apples": {"title": "Apples from now", "requires": ["play/gate"], "tasks": [{**item("minecraft:apple", 2), "since_open": True}]},
    "play/early_advancement": {"title": "An advancement from now", "tasks": [adv("minecraft:story/mine_stone", since_open=True)]},
    "play/use_in_nether": {"title": "Use a furnace in the nether", "requires": ["play/gate"],
                           "tasks": [{"type": "use", "block": "minecraft:furnace", "dimension": "minecraft:the_nether"}]},
    "play/use_in_overworld": {"title": "Use a furnace in the overworld", "requires": ["play/gate"],
                              "tasks": [{"type": "use", "block": "minecraft:furnace", "dimension": "minecraft:overworld"}]},
    "play/use_furnace": {"title": "Use a furnace", "requires": ["play/gate"], "tasks": [{"type": "use", "block": "minecraft:furnace", "count": 2}]},
    "play/use_lit": {"title": "Use a lit furnace", "requires": ["play/gate"],
                     "tasks": [{"type": "use", "block": "minecraft:furnace", "state": {"lit": "true"}}]},
    "play/use_with": {"title": "Use a furnace with coal", "requires": ["play/gate"],
                      "tasks": [{"type": "use", "block": "#minecraft:mineable/pickaxe", "item": "minecraft:coal"}]},
    "play/look": {"title": "Look at a furnace", "requires": ["play/gate"], "tasks": [{"type": "look", "block": "minecraft:furnace", "ticks": 3}]},
    "play/overworld": {"title": "The overworld", "tasks": [{"type": "location", "dimension": "minecraft:overworld"}]},
    "play/nether": {"title": "The nether", "tasks": [{"type": "location", "dimension": "minecraft:the_nether"}]},
    "play/no_such_place": {"title": "A biome of no mod", "tasks": [{"type": "location", "biome": f"{NS}:nowhere"}]},
    "play/daily": {"title": "Again in an hour", "repeat": {"after": "1h"}, "tasks": [{"type": "check"}],
                   "rewards": [{"type": "xp", "points": 1}]},
    "play/pick": {"title": "One of two", "tasks": [{"type": "check"}], "rewards": [{"type": "xp", "points": 1}],
                  "choose_one": [give("minecraft:apple"), give("minecraft:bread")]},
    "play/repeat_advancement": {"title": "An advancement again", "repeat": True,
                                "tasks": [adv("minecraft:story/root")]},
    "play/to_edit": {"title": "A quest the editor changes", "tasks": [item("minecraft:stick", 3)], "rewards": [{"type": "xp", "points": 1}]},
    "play/to_remove": {"title": "A quest the editor takes out", "tasks": [{"type": "check"}]},
    "play/command": {"title": "A command for a reward", "tasks": [{"type": "check"}],
                     "rewards": [{"type": "command", "command": "/tag @s add nookquests_rewarded", "icon": "minecraft:name_tag"}]},
    "play/bad_command": {"title": "A command no one can read", "tasks": [{"type": "check"}],
                         "rewards": [{"type": "command", "command": "no_such_command at all"}, {"type": "xp", "points": 1}]},
    "play/later_place": {"title": "A dimension made later", "tasks": [{"type": "location", "dimension": f"{NS}:later"}]},
    "play/use_later": {"title": "A furnace in a dimension made later",
                       "tasks": [{"type": "use", "block": "minecraft:furnace", "dimension": f"{NS}:later"}]},
    "play/bad_state": {"title": "A state the block has not", "tasks": [{"type": "use", "block": "minecraft:furnace", "state": {"wet": "true"}}]},
    "play/both": {"title": "A block and an entity", "tasks": [{"type": "look", "block": "minecraft:furnace", "entity": "minecraft:pig"}]},
    "play/kit": {"title": "A kit for the road", "tasks": [{"type": "items", "items": [{"item": "minecraft:apple", "count": 2},
                                                                                       {"item": "minecraft:bread"}]}]},
    "play/swift": {"title": "A potion of swiftness", "tasks": [{"type": "item", "item": "minecraft:potion",
                                                                "components": {"minecraft:potion_contents": {"potion": "minecraft:swiftness"}}}]},
    "play/odd_components": {"title": "Components of no mod", "tasks": [{"type": "item", "item": "minecraft:potion",
                                                                        "components": {f"{NS}:no_such_component": 1}}]},
    "shape/after_log": {"title": "After a log of another chapter", "requires": ["first/log"], "tasks": [{"type": "check"}]},
    "play/wheat": {"title": "Wheat handed in", "requires": ["play/gate"], "tasks": [{"type": "submit", "item": "minecraft:wheat", "count": 8}]},
    "grouped_b/one": {"title": "One", "tasks": [{"type": "check"}]},
    "grouped_a/one": {"title": "One", "tasks": [{"type": "check"}]},
    "grouped_none/one": {"title": "One", "tasks": [{"type": "check"}]},
    "shape/hub": {"title": "The hub", "shape": "hexagon", "size": 2, "tasks": [{"type": "check"}]},
    "shape/a": {"title": "Branch A", "requires": ["shape/hub"], "tasks": [{"type": "check"}]},
    "shape/b": {"title": "Branch B", "requires": ["shape/hub"], "shape": "round", "tasks": [{"type": "check"}]},
    "shape/c": {"title": "Branch C", "requires": ["shape/hub"], "optional": True, "tasks": [{"type": "check"}]},
    "shape/two_of": {"title": "Two of three", "requires": ["shape/a", "shape/b", "shape/c"], "requires_count": 2, "shape": "gear",
                     "tasks": [{"type": "check"}]},
    # a requirement no data pack has is taken as done, as it always was: with "any one", open at once
    "shape/any_of": {"title": "Any one", "requires": ["shape/a", "shape/no_such_quest"], "requires_count": 1, "tasks": [{"type": "check"}]},
    "shape/too_many": {"title": "More wanted than named", "requires": ["shape/a"], "requires_count": 3, "tasks": [{"type": "check"}]},
    "shape/secret": {"title": "A secret", "requires": ["shape/a"], "hidden": True, "shape": "diamond", "tasks": [{"type": "check"}]},
    "shape/after_secret": {"title": "After the secret", "requires": ["shape/secret"], "tasks": [{"type": "check"}]},
    # the rules a pack turns on (all on in the tests)
    "play/timed": {"title": "Two boxes in a minute", "time_limit": "1m", "tasks": [{"type": "check"}, {"type": "check", "id": "second"}],
                   "rewards": [{"type": "xp", "points": 1}]},
    "play/timed_days": {"title": "Within a day of the game", "time_limit": {"game_days": 1}, "tasks": [{"type": "check"}]},
    "play/timed_advancement": {"title": "An advancement against the clock", "time_limit": "1m", "tasks": [adv("minecraft:story/root")]},
    "play/fork_left": {"title": "The left road", "branch": f"{NS}:fork", "tasks": [{"type": "check"}]},
    "play/fork_right": {"title": "The right road", "branch": f"{NS}:fork", "tasks": [{"type": "check"}]},
    "play/after_right": {"title": "Beyond the right road", "requires": ["play/fork_right"], "tasks": [{"type": "check"}]},
    "play/after_either": {"title": "Beyond either road", "requires": ["play/fork_left", "play/fork_right"], "requires_count": 1,
                          "tasks": [{"type": "check"}]},
    "play/lone_branch": {"title": "A road alone", "branch": f"{NS}:alone", "tasks": [{"type": "check"}]},
    "play/found_here": {"title": "Found in the overworld", "appears_at": {"dimension": "minecraft:overworld"}, "tasks": [{"type": "check"}]},
    "play/found_there": {"title": "Found in the nether", "appears_at": {"dimension": "minecraft:the_nether"}, "tasks": [{"type": "check"}]},
    "play/base": {"title": "A furnace and a chest at hand", "tasks": [{"type": "nearby", "radius": 3,
                                                                       "blocks": [{"block": "minecraft:furnace"}, {"block": "#c:chests", "count": 1}]}]},
    "play/far_look": {"title": "A furnace far off, through a spyglass", "requires": ["play/gate"],
                      "tasks": [{"type": "look", "block": "minecraft:furnace", "distance": 64, "spyglass": True}]},
    "play/far_look_bare": {"title": "A furnace too far for an eye", "tasks": [{"type": "look", "block": "minecraft:furnace", "distance": 64}]},
    # the review of 2026-12-03: a repeating quest required; a fork in a team; a statistic counted into a team; at once in a team
    "play/before_again": {"title": "Done again and again", "repeat": {"after": "1h"}, "tasks": [{"type": "check"}],
                          "rewards": [{"type": "xp", "points": 1}]},
    "play/again_for_nothing": {"title": "Done again, for nothing", "repeat": {"after": "1h"}, "tasks": [{"type": "check"}]},
    "play/after_again": {"title": "After the one done again", "requires": ["play/before_again"], "tasks": [{"type": "check"}],
                         "rewards": [{"type": "xp", "points": 1}]},
    "play/beyond_again": {"title": "Beyond that", "requires": ["play/after_again"], "tasks": [{"type": "check"}]},
    "play/team_left": {"title": "A team's left road", "branch": f"{NS}:team_fork", "tasks": [{"type": "check"}],
                       "rewards": [{"type": "xp", "points": 1}]},
    "play/team_right": {"title": "A team's right road", "branch": f"{NS}:team_fork", "tasks": [{"type": "check"}],
                        "rewards": [{"type": "xp", "points": 1}]},
    "play/after_team_left": {"title": "Beyond the team's left road", "requires": ["play/team_left"], "tasks": [{"type": "check"}]},
    "play/team_jumps": {"title": "Five jumps from now", "tasks": [{"type": "stat", "stat": "minecraft:custom", "of": "minecraft:jump", "count": 5,
                                                              "since_open": True}]},
    "play/at_once": {"title": "Again at once", "repeat": True, "tasks": [{"type": "check"}], "rewards": [{"type": "xp", "points": 1}]},
    # a page to read again each round
    "play/read_again": {"title": "Read again", "repeat": True, "rewards": [{"type": "xp", "points": 1}]},
}

# a quest of another chapter shown on a map as well
LINKS = {
    "shape_log": {"chapter": f"{NS}:shape", "quest": f"{NS}:first/log", "shape": "gear"},
    "no_chapter": {"chapter": f"{NS}:no_such_chapter", "quest": f"{NS}:first/log"},
    "no_quest": {"chapter": f"{NS}:shape", "quest": f"{NS}:first/gone"},
    "own_chapter": {"chapter": f"{NS}:first", "quest": f"{NS}:first/log"},
}

GROUPS = {
    "sooner": {"order": 1, "title": "Sooner"},
    "later": {"order": 2, "title": "Later"},
    "unused": {"title": "No chapter in it"},
}

ADVANCEMENTS = {
    "quest/has_dirt": {"criteria": {"dirt": {"trigger": "minecraft:inventory_changed",
                                              "conditions": {"items": [{"items": "minecraft:dirt"}]}}}},
    "flag/other": {"criteria": {"sand": {"trigger": "minecraft:inventory_changed",
                                          "conditions": {"items": [{"items": "minecraft:sand"}]}}}},
}

LOOT = {
    "quest/gift": {"type": "minecraft:advancement_reward",
                   "pools": [{"rolls": 1, "bonus_rolls": 0.0, "entries": [{"type": "minecraft:item", "name": "minecraft:apple"}]}]},
}


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(value, indent=2) + "\n").encode("utf-8"))


def main():
    if OUT.exists():
        shutil.rmtree(OUT)
    for name, link in LINKS.items():
        write(OUT / "nookquests/link" / f"{name}.json", link)
    for name, group in GROUPS.items():
        write(OUT / "nookquests/group" / f"{name}.json", group)
    for name, chapter in CHAPTERS.items():
        write(OUT / "nookquests/chapter" / f"{name}.json", chapter)
    for name, quest in QUESTS.items():
        full = {"chapter": f"{NS}:{name.split('/')[0]}", **quest}
        if "requires" in full:
            full["requires"] = [f"{NS}:{r}" for r in full["requires"]]
        write(OUT / "nookquests/quest" / f"{name}.json", full)
    for name, advancement in ADVANCEMENTS.items():
        write(OUT / "advancement" / f"{name}.json", advancement)
    for name, table in LOOT.items():
        write(OUT / "loot_table" / f"{name}.json", table)
    print(f"wrote {len(GROUPS)} groups, {len(CHAPTERS)} chapters, {len(QUESTS)} quests, {len(ADVANCEMENTS)} advancements and {len(LOOT)} loot tables for the tests")


if __name__ == "__main__":
    main()
