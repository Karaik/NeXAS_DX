"""Process-local, muted BSDX replay testing without desktop input."""

BFE_VOICE_GROUPS = {114 + index: 41 + index for index in range(9)}
# Group 50 remains the reserve Tooru bank, never a playable ID.
BFE_VOICE_GROUPS.update({123 + index: 51 + index for index in range(4)})
# BHE initializer equipment, BatVoice group and zero-based direct voice number.
INITIALIZER_VOICES = {
    104: (18, 31, 15), 105: (14, 32, 15), 106: (16, 33, 18),
    107: (17, 34, 29), 108: (20, 35, 4), 109: (19, 36, 37),
    110: (19, 37, 46), 111: (16, 38, 29), 112: (16, 39, 37),
}
MENU_ACTORS = (0,) + tuple(sorted(BFE_VOICE_GROUPS)) + tuple(range(103, 114))
HELL_ACTORS = tuple(sorted(BFE_VOICE_GROUPS)) + (113,)

# Tooru.mek has two hidden levels (63/64) before the selectable missile (65).
# Entries are the sets of normal weapons, FC weapons and the initializer ID.
EQUIPMENT_SLOTS = {
    114: (frozenset(range(63)) | {65}, frozenset(range(66, 87)), 87),
    103: (frozenset(range(17)), frozenset(range(17, 21)), 21),
    # The original Kou slot 152 is a hidden script action, never a menu entry.
    0: (frozenset(range(113)) | {153, 154}, frozenset(range(113, 151)), 151),
    # Sou: 138 ordinary, 36 FC, initializer, 36 FEI and two MOD actions.
    113: (frozenset(range(138)) | frozenset(range(175, 213)), frozenset(range(138, 174)), 174),
}

# These actors have FC entries interleaved with normal attacks, followed by
# one initializer. Use the actual equipment indexes, not WAZ skill IDs.
for _actor, _count, _fc in ((115, 24, {17, 18, 19, 20, 21, 23}),
                            (116, 32, {19, 22, 23, 31}), (117, 29, {17, 25}),
                            (118, 14, {5, 13}), (119, 24, {9, 22, 23}),
                            (120, 40, {8, 22, 23, 37, 38, 39}),
                            (121, 16, {12, 13}), (122, 18, {12, 13, 14})):
    EQUIPMENT_SLOTS[_actor] = (frozenset(range(_count)) - _fc, frozenset(_fc), _count)

for _actor in range(123, 127):
    EQUIPMENT_SLOTS[_actor] = (frozenset(range(64)), frozenset(range(64, 85)), 85)

INITIALIZER_ARMS = {actor: entry[2] for actor, entry in EQUIPMENT_SLOTS.items()}
INITIALIZER_ARMS.update({actor: entry[0] for actor, entry in INITIALIZER_VOICES.items()})
