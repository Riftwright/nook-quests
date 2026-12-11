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
    "nookworks": ("nookworks:sifter", 2, mod("nookworks"), ("Nookworks", "Home, oil, then the metal past netherite."),
                  ("Nookworks", "暮らし、油、そしてネザライトの先の金属へ。")),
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
    "farm/hub": (["start/table"], [item("#minecraft:hoes")], [give("minecraft:sunflower", 4)], None,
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

    "nookworks/seat": ([], [adv("nookworks:seat")], [xp(5)], None,
                       ("Take a seat", "Sit on a chair. Every wood has its own."), ("ひと休み", "椅子に座ります。どの木にも、その木の椅子があります。")),
    "nookworks/rope": ([], [adv("nookworks:rope")], [give("minecraft:string", 4)], None,
                       ("On the line", "Stretch a rope between two posts and hang something on it."),
                       ("吊るし飾り", "柱から柱へロープを張って、何かを吊るします。")),
    "nookworks/dried_fish": (["nookworks/rope"], [adv("nookworks:dried_fish")], [give("minecraft:cod", 4)], None,
                             ("Sun-dried", "A fish hung on the rope dries in the sun."), ("天日干し", "ロープに吊るした魚は、日に当たって干物になります。")),
    "nookworks/meal": ([], [adv("nookworks:meal")], [give("minecraft:egg", 4)], None,
                       ("Compliments to the chef", "Cook in an Iron Pot or a Frying Pan, then eat it."),
                       ("ごちそうさま", "鉄鍋やフライパンで料理して、食べます。")),
    "nookworks/rare_seed": ([], [adv("nookworks:rare_seed")], [give("minecraft:bone_meal", 8)], None,
                            ("A lucky find", "Sift dirt and, now and then, a Rare Seed turns up."),
                            ("掘り出し物", "土をふるうと、ときどき珍しい種が出てきます。")),
    "nookworks/dawnwood": (["nookworks/rare_seed"], [adv("nookworks:dawnwood")], [xp(15)], None,
                           ("A living fossil", "Plant the Rare Seed and grow a Dawnwood tree."),
                           ("生きた化石", "珍しい種を植えて、アケボノの木を育てます。")),
    "nookworks/oil_press": ([], [adv("nookworks:oil_press")], [give("minecraft:sunflower", 4)], None,
                            ("Cold pressed", "Turn an Oil Press by hand: sunflower seeds give vegetable oil."),
                            ("搾りたて", "搾油機を手で回します。ひまわりの種から植物油が搾れます。")),
    "nookworks/motor": (["nookworks/oil_press"], [adv("nookworks:motor")], [xp(15)], None,
                        ("Round and round", "A Motor and a belt turn a hand-cranked machine for you."),
                        ("回れ、歯車", "モーターとベルトで、手回しの機械を代わりに回します。")),
    "nookworks/generator": ([], [adv("nookworks:generator")], [give("minecraft:coal", 16)], None,
                            ("First spark", "Have a powered machine finish a job."), ("最初の火花", "電気で動く機械に、仕事をひとつ終えさせます。")),
    "nookworks/cinnabar": (["nookworks/generator"], [adv("nookworks:cinnabar")], [give("minecraft:torch", 16)], None,
                           ("Dragon's blood", "Cinnabar lies in sulfur caves; a Nook Dowsing Rod points the way."),
                           ("龍の血", "辰砂は硫黄の洞窟にあります。ヌークダウジングが場所を教えてくれます。")),
    "nookworks/mercury": (["nookworks/cinnabar"], [adv("nookworks:mercury")], [give("minecraft:bucket")], None,
                          ("Quicksilver", "Heat cinnabar in a Sealed Retort and fill a bucket with the mercury."),
                          ("流れる銀", "密閉レトルトで辰砂を熱して、出てきた水銀をバケツに汲みます。")),
    "nookworks/velarium_nugget": (["nookworks/mercury"], [adv("nookworks:velarium_nugget")], [xp(20)], None,
                                  ("One in a thousand", "Find a Velarium Nugget."), ("千にひとつ", "ヴェラリウム塊を見つけます。")),
    "nookworks/tempered": (["nookworks/velarium_nugget", "nookworks/oil_press"], [adv("nookworks:tempered")], [xp(20)], None,
                           ("Oil quench", "Quench a red-hot Velarium Ingot in a cauldron of vegetable oil."),
                           ("焼き入れ", "赤熱したヴェラリウムインゴットを、植物油を張った大釜で焼き入れします。")),
    "nookworks/velarium_gear": (["nookworks/tempered"], [adv("nookworks:velarium_gear")], [give("minecraft:golden_apple")], None,
                                ("Past netherite", "Wear a piece of Velarium armor."), ("ネザライトの先へ", "ヴェラリウムの防具を身に着けます。")),
    "nookworks/if_world": (["nookworks/mercury", "nookworks/dawnwood"], [adv("nookworks:if_world")], [xp(30)], None,
                           ("What if?", "Make an If Mirror of Dawnwood, throw Dice at it, and step through."),
                           ("もしもの世界", "アケボノの板材でイフの姿見を作り、サイコロを投げて、通り抜けます。")),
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
