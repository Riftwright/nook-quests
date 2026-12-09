"""A small book to look at the mod with, and an example of how a pack writes one: a data pack (chapters, quests, an
advancement made for a quest) and a resource pack (the texts, English and Japanese) under build/demo/.

Its second chapter points at Nookworks' own advancements, so that chapter shows only where Nookworks is installed;
its third is nookTechnology's, and shows only with that. Quests are written from the tables here; none has a pos, so
the mod lays them out.

Run from the repo root:  python tools/demo/gen_demo_pack.py [OUT_DIR]
then copy OUT_DIR/datapack/nook_quests_demo into a world's datapacks folder (or Global Packs' required_data) and
OUT_DIR/resourcepack/nook_quests_demo into resourcepacks (or Global Packs' required_resources).
"""
import json
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NS = "demo"
DATA_FORMAT = 129      # Minecraft 26.4 (26.3: 121 and 97)
RESOURCE_FORMAT = 104


def mod(modid):
    return {"neoforge:conditions": [{"type": "neoforge:mod_loaded", "modid": modid}]}


def adv(advancement, **more):
    return {"type": "advancement", "advancement": advancement, **more}


def item(what, count=1):
    return {"type": "item", "item": what, **({"count": count} if count > 1 else {})}


def give(what, count=1):
    return {"type": "item", "id": what, "count": count}


def xp(points):
    return {"type": "xp", "points": points}


# a quest of another chapter shown on a map as well: the farm starts from the crafting table of "Getting started"
LINKS = {"farm_table": {"chapter": f"{NS}:farm", "quest": f"{NS}:start/table"}}

# name: (order, English, Japanese): headings in the chapter list
GROUPS = {
    "basics": (1, "Basics", "基本"),
    "mods": (2, "Mods", "Mod"),
}

# chapter: its group
IN_GROUP = {"start": "basics", "farm": "basics", "trail": "basics", "nookworks": "mods", "nooktech": "mods"}

# name: (icon, order, conditions, English, Japanese)
CHAPTERS = {
    "start": ("minecraft:oak_sapling", 1, {}, ("Getting started", "The first days: wood, stone, iron."),
              ("はじめに", "最初の数日。木、石、鉄。")),
    "farm": ("minecraft:wheat", 2, {}, ("The farm", "A hub, branches, and a fair at the end."),
             ("畑", "ハブから枝分かれして、最後に収穫祭。")),
    # the rules a pack turns on (config/nookquests-local.toml): every one of them is used here
    "trail": ("minecraft:spyglass", 3, {}, ("The trail", "A camp, a fork in the road, a night on the clock, and what lies further."),
              ("山道", "野営地、分かれ道、時間との勝負、そしてその先に見つかるもの。")),
    "nookworks": ("nookworks:sifter", 2, mod("nookworks"), ("Nookworks", "Small things, then machines."),
                  ("Nookworks", "こまごましたものから、機械へ。")),
    "nooktech": ("minecraft:iron_block", 3, mod("nooktech"), ("nookTechnology", "Heavy industry."), ("nookTechnology", "重工業。")),
}

# name: (requires, tasks, rewards, icon or None, (English title, text), (Japanese title, text)[, more fields of the file])
QUESTS = {
    "start/welcome": ([], [{"type": "check"}], [give("minecraft:bread", 3)], "minecraft:writable_book",
                      ("Welcome", "This book follows what you do. A quest lights up when it is done; click it and claim what it gives."),
                      ("ようこそ", "この本は、あなたのしたことを見ています。達成したクエストは光ります。クリックして報酬を受け取りましょう。")),
    "start/wood": (["start/welcome"], [item("#minecraft:logs", 4)], [xp(5)], "minecraft:oak_log",
                   ("Four logs", "Any tree will do."), ("原木を 4 本", "どの木でも構いません。")),
    "start/table": (["start/wood"], [item("minecraft:crafting_table")], [give("minecraft:torch", 8)], None,
                    ("A place to work", "Four planks make a crafting table."), ("作業する場所", "板材 4 枚で作業台になります。")),
    "start/torches": (["start/table"], [adv(f"{NS}:quest/crafted_torch", text={"translate": f"quest.{NS}.start.torches.task"})],
                      [give("minecraft:coal", 4)], "minecraft:torch",
                      ("Light", "Craft torches yourself: the ones you were given do not count."),
                      ("あかり", "松明を自分でクラフトします。もらった松明は数に入りません。")),
    "start/stone": (["start/table"], [adv("minecraft:story/mine_stone")], [xp(10)], None,
                    ("Stone Age", "Mine stone with your new pickaxe."), ("石器時代", "新しいツルハシで石を掘ります。")),
    "start/iron": (["start/stone"], [adv("minecraft:story/smelt_iron")], [give("minecraft:iron_ingot", 2)], None,
                   ("Iron", "Smelt an iron ingot."), ("鉄", "鉄インゴットを精錬します。")),
    "start/night": (["start/welcome"], [{"type": "stat", "stat": "minecraft:killed", "of": ["minecraft:zombie", "minecraft:husk"], "count": 10}],
                    [{"type": "xp", "levels": 2}], "minecraft:iron_sword",
                    ("The night shift", "Ten of them."), ("夜の仕事", "10 体。")),
    "start/nether": (["start/iron"], [adv("minecraft:story/enter_the_nether")], [give("minecraft:golden_apple")], "minecraft:obsidian",
                     ("Further down", "Build a portal and step through."), ("もっと下へ", "ポータルを作って、くぐります。")),

    # a chapter of the tree's shapes: a hub, branches (one optional, one hidden), and an end that needs two of three
    "farm/hub": (["start/table"], [item("#minecraft:hoes")], [give("minecraft:wheat_seeds", 16)], None,
                 ("The farm", "Everything here starts from a hoe. Pick any branch."),
                 ("畑", "ここは、クワから始まります。どの枝から進めても構いません。"), {"shape": "hexagon", "size": 2}),
    "farm/wheat": (["farm/hub"], [{"type": "submit", "item": "minecraft:wheat", "count": 16}], [give("minecraft:bone_meal", 8)], None,
                   ("Sixteen sheaves", "Hand them in from this page."), ("小麦を 16 束", "このページから納めます。")),
    "farm/milk": (["farm/hub"], [{"type": "use", "entity": "minecraft:cow", "item": "minecraft:bucket"}], [xp(10)], "minecraft:milk_bucket",
                  ("Milk", "A bucket and a cow."), ("牛乳", "バケツを持って牛を右クリック。"), {"shape": "round"}),
    "farm/bread": (["farm/hub"], [{**item("minecraft:bread", 3), "since_open": True}], [give("minecraft:cake")], None,
                   ("Fresh bread", "Bake three loaves; what you had before does not count."),
                   ("焼きたてのパン", "パンを 3 つ。前から持っていた分は数えません。"), {"shape": "round"}),
    "farm/compost": (["farm/hub"], [{"type": "look", "block": "minecraft:composter", "ticks": 20}], [give("minecraft:bone_meal", 4)], None,
                     ("Look into the composter", "A side quest: nothing waits on it."),
                     ("コンポスターをのぞく", "おまけのクエストです。先には関わりません。"), {"optional": True}),
    "farm/sea": (["farm/milk"], [{"type": "location", "biome": "#minecraft:is_beach"}], [give("minecraft:cod", 3)], "minecraft:sand",
                 ("Sea breeze", "Found by those who wander."), ("潮風", "歩き回る人だけが見つけます。"), {"hidden": True, "shape": "diamond"}),
    "farm/picnic": (["farm/bread"], [{"type": "items", "items": [{"item": "minecraft:bread", "count": 2}, {"item": "minecraft:apple", "count": 2},
                                                               {"item": "minecraft:milk_bucket"}]}], [xp(20)], "minecraft:apple",
                    ("A picnic", "Carry it all at once."), ("ピクニック", "全部を同時に持ちます。")),
    "farm/delivery": (["farm/wheat"], [{"type": "submit", "item": "minecraft:wheat", "count": 32}], [give("minecraft:emerald", 2)],
                      "minecraft:hay_block",
                      ("The daily delivery", "The mill takes wheat every day."), ("毎日の納品", "粉ひき小屋は毎日小麦を引き取ります。"),
                      {"repeat": {"game_days": 1}}),
    "farm/market": (["farm/milk"], [{"type": "check"}], [xp(5)], "minecraft:emerald",
                    ("Market day", "Take one thing home from the market."), ("市の日", "市場から 1 つ持ち帰ります。"),
                    {"choose_one": [give("minecraft:cake"), give("minecraft:pumpkin_pie", 4), give("minecraft:golden_apple")]}),
    "farm/fair": (["farm/wheat", "farm/milk", "farm/bread"], [{"type": "stat", "stat": "minecraft:crafted", "of": "minecraft:bread",
                                                               "count": 10, "since_open": True}],
                  [give("minecraft:golden_carrot", 8), xp(50)], "minecraft:hay_block",
                  ("The harvest fair", "Any two of the three branches open it. Then bake ten loaves for the fair."),
                  ("収穫祭", "3 つの枝のうち 2 つで開きます。祭りのためにパンを 10 個焼きます。"),
                  {"requires_count": 2, "shape": "gear", "size": 1.5}),

    "trail/camp": ([], [{"type": "nearby", "radius": 8, "blocks": [{"block": "#minecraft:beds"}, {"block": "minecraft:furnace"},
                                                                {"block": "#c:chests", "count": 2}]}],
                   [give("minecraft:torch", 16)], "minecraft:campfire",
                   ("A camp", "A bed, a furnace and two chests within eight blocks. Stand at your camp and press the task."),
                   ("野営地", "まわり 8 ブロックに、ベッドとかまど、チェスト 2 つ。野営地に立ってタスクを押します。")),
    # the roads ask for things handed in (submit), not held: with an item task, what a player already carries would
    # finish the road the moment it is taken
    "trail/mine_road": (["trail/camp"], [{"type": "submit", "item": "minecraft:raw_iron", "count": 16}], [give("minecraft:iron_pickaxe")],
                        "minecraft:iron_pickaxe",
                        ("The mine road", "Underground for iron: hand in sixteen raw iron. Take this road and the forest road closes."),
                        ("鉱山の道", "地下で鉄を掘る道。鉄の原石を 16 個納めます。こちらを選ぶと、森の道は閉じます。"), {"branch": f"{NS}:trail_fork"}),
    "trail/forest_road": (["trail/camp"], [{"type": "submit", "item": "#minecraft:logs", "count": 64}], [give("minecraft:iron_axe")],
                          "minecraft:iron_axe",
                          ("The forest road", "Through the woods for timber: hand in sixty-four logs. Take this road and the mine road closes."),
                          ("森の道", "森で木を切る道。原木を 64 本納めます。こちらを選ぶと、鉱山の道は閉じます。"), {"branch": f"{NS}:trail_fork"}),
    "trail/deep_mine": (["trail/mine_road"], [item("minecraft:diamond")], [xp(30)], "minecraft:diamond",
                        ("Deeper", "Only those who took the mine road go on here."), ("もっと深く", "鉱山の道を選んだ人だけが進めます。")),
    "trail/night_watch": (["trail/camp"], [{"type": "stat", "stat": "minecraft:killed", "of": ["minecraft:zombie", "minecraft:husk"], "count": 3}],
                          [give("minecraft:golden_apple")], "minecraft:clock",
                          ("Night watch", "Start it at dusk: three zombies within five minutes."),
                          ("夜の見張り", "夕暮れに始めます。5 分のうちにゾンビを 3 体。"), {"time_limit": "5m"}),
    "trail/lookout": (["trail/camp"], [{"type": "look", "entity": "minecraft:cow", "distance": 64, "ticks": 20, "spyglass": True}],
                      [xp(10)], "minecraft:spyglass",
                      ("The lookout", "Find a cow far off through a spyglass."), ("見張り台", "望遠鏡で、遠くの牛を見つけます。")),
    "trail/desert_letter": ([], [{"type": "check"}], [give("minecraft:emerald", 3)], "minecraft:sand",
                            ("A letter from the desert", "Found only by those who reach a desert."),
                            ("砂漠からの手紙", "砂漠にたどり着いた人だけが見つけます。"), {"appears_at": {"biome": "minecraft:desert"}}),

    "nookworks/rope": ([], [adv("nookworks:rope")], [give("minecraft:string", 4)], None,
                       ("A rope", "Tie it between two posts, or let it hang and climb it."), ("ロープ", "2 本の柱の間に張ります。垂らせば登れます。")),
    "nookworks/hammer": ([], [adv("nookworks:hammer")], [xp(10)], None,
                         ("A hammer", "It mines three by three."), ("ハンマー", "3x3 をまとめて掘ります。")),
    "nookworks/sifter": (["nookworks/hammer"], [adv("nookworks:sifter")], [give("minecraft:gravel", 16), xp(15)], None,
                         ("Through the mesh", "Sifted soil and gravel give seeds, flint and scraps of ore."),
                         ("ふるいにかける", "土や砂利をふるうと、種や火打石、鉱石のかけらが出てきます。")),
    "nookworks/zinc": (["nookworks/sifter"], [adv("nookworks:zinc")], [give("minecraft:copper_ingot", 4)], None,
                       ("Zinc", "It comes out of sifted gravel."), ("亜鉛", "ふるった砂利から出てきます。")),
    "nookworks/chassis": (["nookworks/zinc"], [adv("nookworks:machine_chassis")], [give("minecraft:redstone", 8)], None,
                          ("A frame for machines", "Every machine is built on a Machine Chassis."),
                          ("機械の骨組み", "どの機械も、機械シャーシの上に組み立てます。")),
    "nookworks/generator": (["nookworks/chassis"], [adv("nookworks:generator")], [give("minecraft:coal", 16)], None,
                            ("Power", "A Generator burns fuel into energy."), ("電力", "発電機は燃料を燃やして電力にします。")),
    "nookworks/cable": (["nookworks/generator"], [adv("nookworks:energy_cable")], [xp(10)], None,
                        ("Wired", "Energy Cable carries power from machine to machine."), ("配線", "エネルギーケーブルで機械から機械へ電力を送ります。")),
    "nookworks/crusher": (["nookworks/chassis"], [adv("nookworks:crusher")], [give("minecraft:raw_iron", 8)], None,
                          ("Twice the ingots", "A Crusher grinds raw ore into more than a furnace gives."),
                          ("インゴットを 2 倍に", "粉砕機で原石を砕くと、かまどより多く取れます。")),
    "nookworks/compressor": (["nookworks/chassis"], [adv("nookworks:compressor")], [xp(15)], None,
                             ("Nine into one", "A Compressor packs nine of a thing into its block."),
                             ("9 個を 1 つに", "圧縮機は 9 個をブロックにまとめます。")),
    "nookworks/retort": (["nookworks/chassis"], [adv("nookworks:retort")], [give("minecraft:charcoal", 8)], None,
                         ("Sealed heat", "A Sealed Retort cooks what must not burn."), ("閉じ込めた熱", "密閉レトルトは、燃やしたくないものを加熱します。")),
    "nookworks/salt": (["nookworks/retort"], [adv("nookworks:salt")], [give("minecraft:cod", 4)], None,
                       ("Salt", "From sea water, by way of crude salt."), ("塩", "海水から粗塩を経て作ります。")),
    "nookworks/storage": ([], [adv("nookworks:storage")], [xp(10)], None,
                          ("Somewhere to put it all", "A Storage Barrel holds a great deal of one thing."),
                          ("置き場所", "収納樽は 1 種類のものを大量にしまえます。")),
}

EXTRA_TEXT = {
    f"quest.{NS}.start.torches.task": ("Craft torches", "松明をクラフトする"),
}

ADVANCEMENTS = {
    # made for a quest: no display, so it shows nowhere but in the book
    "quest/crafted_torch": {"criteria": {"crafted": {"trigger": "minecraft:recipe_crafted",
                                                      "conditions": {"recipes": "minecraft:torch"}}}},
}


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((json.dumps(value, ensure_ascii=False, indent=2) + "\n").encode("utf-8"))


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "build/demo"
    data = out / "datapack/nook_quests_demo"
    resources = out / "resourcepack/nook_quests_demo"
    for folder in (data, resources):
        if folder.exists():
            shutil.rmtree(folder)
    write(data / "pack.mcmeta", {"pack": {"description": "Nook Quests: a book to look at the mod with",
                                          "min_format": DATA_FORMAT, "max_format": DATA_FORMAT}})
    write(resources / "pack.mcmeta", {"pack": {"description": "Nook Quests: the demo book's texts",
                                               "min_format": RESOURCE_FORMAT, "max_format": RESOURCE_FORMAT}})
    english, japanese = {}, {}
    for name, link in LINKS.items():
        write(data / f"data/{NS}/nookquests/link/{name}.json", link)
    for name, (order, en, ja) in GROUPS.items():
        write(data / f"data/{NS}/nookquests/group/{name}.json", {"order": order})
        english[f"quest_group.{NS}.{name}.title"] = en
        japanese[f"quest_group.{NS}.{name}.title"] = ja
    for name, (icon, order, conditions, en, ja) in CHAPTERS.items():
        group = {"group": f"{NS}:{IN_GROUP[name]}"} if name in IN_GROUP else {}
        write(data / f"data/{NS}/nookquests/chapter/{name}.json", {**conditions, "icon": icon, "order": order, **group})
        key = f"quest_chapter.{NS}.{name}"
        english[f"{key}.title"], english[f"{key}.desc"] = en
        japanese[f"{key}.title"], japanese[f"{key}.desc"] = ja
    for name, (requires, tasks, rewards, icon, en, ja, *more) in QUESTS.items():
        chapter = name.split("/")[0]
        quest = {**CHAPTERS[chapter][2], "chapter": f"{NS}:{chapter}"}
        if icon:
            quest["icon"] = icon
        if requires:
            quest["requires"] = [f"{NS}:{r}" for r in requires]
        quest["tasks"] = tasks
        quest["rewards"] = rewards
        for fields in more:
            quest.update(fields)
        write(data / f"data/{NS}/nookquests/quest/{name}.json", quest)
        key = f"quest.{NS}.{name.replace('/', '.')}"
        english[f"{key}.title"], english[f"{key}.desc"] = en
        japanese[f"{key}.title"], japanese[f"{key}.desc"] = ja
    for key, (en, ja) in EXTRA_TEXT.items():
        english[key], japanese[key] = en, ja
    for name, advancement in ADVANCEMENTS.items():
        write(data / f"data/{NS}/advancement/{name}.json", advancement)
    write(resources / f"assets/{NS}/lang/en_us.json", english)
    write(resources / f"assets/{NS}/lang/ja_jp.json", japanese)
    print(f"wrote the demo book: {len(GROUPS)} groups, {len(CHAPTERS)} chapters, {len(QUESTS)} quests, under {out}")


if __name__ == "__main__":
    main()
