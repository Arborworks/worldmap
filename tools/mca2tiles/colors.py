"""Block colour table (sRGB 0-255) and block classification for the mesher.

Kinds: 0 = air / non-solid decoration (skipped), 1 = opaque, 2 = water (translucent).
Ores, spawners, chests and other "interesting" blocks are deliberately drawn as plain stone or
their carrier block: tiles must never act as an x-ray (docs/FORMAT.md, Privacy).
"""
AIR = {'air', 'cave_air', 'void_air'}

# Exact block names (without the minecraft: prefix).
EXACT = {
    'grass_block': (93, 155, 58), 'dirt': (134, 96, 67), 'coarse_dirt': (119, 85, 59), 'podzol': (91, 63, 24),
    'mycelium': (111, 99, 105), 'dirt_path': (148, 122, 65), 'farmland': (110, 75, 40), 'rooted_dirt': (144, 103, 76),
    'stone': (125, 125, 125), 'cobblestone': (122, 122, 122), 'mossy_cobblestone': (100, 124, 100),
    'granite': (151, 103, 86), 'diorite': (188, 188, 188), 'andesite': (136, 136, 136),
    'deepslate': (80, 80, 84), 'tuff': (108, 109, 102), 'calcite': (223, 224, 220), 'bedrock': (64, 64, 64),
    'gravel': (131, 127, 126), 'sand': (219, 207, 163), 'red_sand': (190, 102, 33), 'sandstone': (216, 203, 155),
    'red_sandstone': (186, 99, 29), 'clay': (160, 166, 179), 'snow_block': (249, 254, 254), 'snow': (249, 254, 254),
    'powder_snow': (248, 253, 253), 'ice': (145, 183, 253), 'packed_ice': (141, 180, 250), 'blue_ice': (116, 167, 253),
    'netherrack': (97, 38, 38), 'soul_sand': (81, 62, 50), 'basalt': (73, 72, 78), 'blackstone': (42, 36, 41),
    'end_stone': (219, 222, 158), 'obsidian': (15, 11, 25), 'crying_obsidian': (32, 10, 60),
    'magma_block': (142, 63, 31), 'glowstone': (171, 131, 84), 'sea_lantern': (172, 199, 190),
    'glass': (175, 213, 219), 'bricks': (150, 97, 83), 'stone_bricks': (122, 121, 122), 'smooth_stone': (158, 158, 158),
    'bookshelf': (162, 130, 78), 'tnt': (219, 68, 54), 'redstone_block': (176, 26, 14), 'iron_block': (220, 220, 220),
    'gold_block': (249, 236, 78), 'diamond_block': (98, 237, 228), 'emerald_block': (42, 203, 87),
    'lapis_block': (31, 67, 140), 'coal_block': (16, 16, 16), 'copper_block': (192, 107, 79),
    'hay_block': (166, 139, 12), 'pumpkin': (198, 118, 24), 'melon': (141, 145, 36), 'cactus': (85, 127, 43),
    'moss_block': (89, 109, 45), 'bamboo_block': (193, 173, 80), 'crafting_table': (130, 90, 50),
    'furnace': (110, 110, 110), 'piston': (154, 132, 86), 'sticky_piston': (154, 132, 86), 'crafter': (138, 138, 144),
    'chest': (160, 106, 32), 'barrel': (128, 90, 42), 'observer': (100, 100, 100), 'dispenser': (110, 110, 110),
    'dropper': (110, 110, 110), 'hopper': (70, 70, 70), 'lava': (240, 120, 24), 'water': (48, 80, 208),
    'bubble_column': (48, 80, 208), 'kelp': (60, 120, 50),
}
# (suffix or substring) rules, first match wins.
RULES = [
    ('_ore', (125, 125, 125)), ('ancient_debris', (97, 38, 38)), ('spawner', (30, 30, 40)),
    ('_log', (102, 81, 50)), ('_wood', (102, 81, 50)), ('_stem', (102, 81, 50)), ('_hyphae', (80, 60, 70)),
    ('stripped_', (172, 140, 86)),
    ('_planks', (162, 130, 78)), ('_leaves', (58, 120, 40)), ('azalea_leaves', (80, 130, 50)),
    ('_wool', (225, 225, 225)), ('_concrete_powder', (190, 190, 190)), ('_concrete', (190, 190, 190)),
    ('_terracotta', (152, 94, 67)), ('_stained_glass', (170, 200, 210)), ('_glass', (175, 213, 219)),
    ('_slab', None), ('_stairs', None), ('_fence', (162, 130, 78)), ('_wall', (122, 122, 122)),
    ('deepslate', (80, 80, 84)), ('copper', (192, 107, 79)), ('nylium', (120, 40, 50)), ('_shroomlight', (240, 170, 90)),
    ('mud', (60, 56, 60)), ('prismarine', (99, 171, 158)), ('purpur', (169, 125, 169)), ('quartz', (235, 229, 222)),
    ('brick', (150, 97, 83)), ('sandstone', (216, 203, 155)), ('andesite', (136, 136, 136)),
    ('diorite', (188, 188, 188)), ('granite', (151, 103, 86)), ('stone', (125, 125, 125)),
]
WOOL_DYES = {'white': (233, 236, 236), 'orange': (240, 118, 19), 'magenta': (189, 68, 179), 'light_blue': (58, 175, 217),
             'yellow': (248, 197, 39), 'lime': (112, 185, 25), 'pink': (237, 141, 172), 'gray': (62, 68, 71),
             'light_gray': (142, 142, 134), 'cyan': (21, 137, 145), 'purple': (121, 42, 172), 'blue': (53, 57, 157),
             'brown': (114, 71, 40), 'green': (84, 109, 27), 'red': (160, 39, 34), 'black': (20, 21, 25)}
TREE_LOG = {'oak': (109, 85, 50), 'spruce': (58, 37, 16), 'birch': (216, 215, 210), 'jungle': (85, 67, 25),
            'acacia': (103, 96, 86), 'dark_oak': (60, 46, 26), 'mangrove': (84, 56, 53), 'cherry': (53, 35, 43)}
PLANKS = {'oak': (162, 130, 78), 'spruce': (114, 84, 48), 'birch': (192, 175, 121), 'jungle': (160, 115, 80),
          'acacia': (168, 90, 50), 'dark_oak': (66, 43, 20), 'mangrove': (117, 54, 48), 'cherry': (226, 178, 172),
          'bamboo': (193, 173, 80), 'crimson': (101, 48, 70), 'warped': (43, 104, 99)}
LEAVES = {'oak': (58, 120, 40), 'spruce': (45, 85, 50), 'birch': (100, 140, 60), 'jungle': (50, 130, 30),
          'acacia': (80, 130, 40), 'dark_oak': (40, 100, 30), 'mangrove': (70, 125, 45), 'cherry': (240, 170, 200),
          'azalea': (90, 130, 50), 'flowering_azalea': (150, 130, 90)}

# Decoration drawn as nothing (kind 0): too thin for a 1-block voxel mesh.
NONSOLID_SUBSTR = ('grass', 'fern', 'flower', 'tulip', 'orchid', 'allium', 'bluet', 'poppy', 'dandelion', 'cornflower',
                   'peony', 'rose', 'lilac', 'torch', 'fire', 'vine', 'rail', 'sapling', 'button', 'lever', 'sign',
                   'carpet', 'redstone_wire', 'repeater', 'comparator', 'pressure_plate', 'banner', 'door', 'ladder',
                   'bush', 'sprout', 'mushroom', 'roots', 'seagrass', 'coral_fan', 'pane', 'bars', 'cobweb', 'light',
                   'tripwire', 'lantern', 'candle', 'head', 'skull', 'bed', 'moss_carpet', 'pointed_dripstone', 'amethyst_cluster',
                   'azalea', 'crop', 'wheat', 'carrots', 'potatoes', 'beetroots', 'sweet_berry', 'kelp_plant', 'frogspawn')
KEEP_SOLID = {'grass_block', 'mushroom_block', 'red_mushroom_block', 'brown_mushroom_block', 'mushroom_stem',
              'hay_block', 'moss_block', 'glass', 'sea_lantern', 'door_frame'}


def base(name):
    return name.split(':', 1)[-1]


def classify(name):
    b = base(name)
    if b in AIR: return 0
    if b in ('water', 'bubble_column'): return 2
    if b in KEEP_SOLID or b in EXACT: return 1
    if '_leaves' in b or '_log' in b or '_planks' in b: return 1
    if b.endswith(('_slab', '_stairs', '_fence', '_wall', '_trapdoor', '_fence_gate')): return 1
    for s in NONSOLID_SUBSTR:
        if s in b: return 0
    return 1


def known(b):
    return b in EXACT or any(k in b for k, c in RULES if c is not None) or any(
        b.startswith(t + '_') for t in PLANKS) or any(b.startswith(d + '_') for d in WOOL_DYES)


def colour(name):
    b = base(name)
    if b in EXACT: return EXACT[b]
    for tree, c in TREE_LOG.items():
        if b in (tree + '_log', tree + '_wood', 'stripped_' + tree + '_log', 'stripped_' + tree + '_wood'):
            return tuple(int(v * 1.12) if b.startswith('stripped') else v for v in c)
    for tree, c in LEAVES.items():
        if b == tree + '_leaves': return c
    for tree, c in PLANKS.items():
        if b.startswith(tree + '_'): return c
    for dye, c in WOOL_DYES.items():
        if b.startswith(dye + '_'): return c
    for suf in ('_slab', '_stairs', '_fence', '_wall', '_fence_gate', '_trapdoor'):
        if b.endswith(suf):
            stem = b[:-len(suf)]
            for cand in (stem + '_planks', stem + 's', stem, stem + '_block'):
                if cand != b and known(cand): return colour(cand)
    for key, c in RULES:
        if key in b and c is not None: return c
    import hashlib
    h = hashlib.md5(b.encode()).digest()
    return (90 + h[0] % 120, 90 + h[1] % 120, 90 + h[2] % 120)
