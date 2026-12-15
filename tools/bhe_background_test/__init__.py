"""Process-local, muted BSDX replay testing without desktop input."""

BFE_VOICE_GROUPS = {10: 41, 77: 42, 76: 43, 65: 44, 56: 45, 33: 46, 39: 47, 53: 48, 35: 49}
# BHE initializer equipment, BatVoice group and zero-based direct voice number.
INITIALIZER_VOICES = {
    104: (18, 31, 15), 105: (14, 32, 15), 106: (16, 33, 18),
    107: (17, 34, 29), 108: (20, 35, 4), 109: (19, 36, 37),
    110: (19, 37, 46), 111: (16, 38, 29), 112: (16, 39, 37),
}
MENU_ACTORS = tuple(sorted(BFE_VOICE_GROUPS)) + tuple(range(103, 114))
HELL_ACTORS = tuple(sorted(BFE_VOICE_GROUPS)) + (113,)

# Tooru.mek has two hidden levels (63/64) before the selectable missile (65).
# Entries are the sets of normal weapons, FC weapons and the initializer ID.
EQUIPMENT_SLOTS = {
    10: (frozenset(range(63)) | {65}, frozenset(range(66, 87)), 87),
    103: (frozenset(range(17)), frozenset(range(17, 21)), 21),
}

# These actors have FC entries interleaved with normal attacks, followed by
# one initializer. Use the actual equipment indexes, not WAZ skill IDs.
for _actor, _count, _fc in ((77, 24, {17, 18, 19, 20, 21, 23}),
                            (76, 32, {19, 22, 23, 31}), (65, 29, {17, 25}),
                            (56, 14, {5, 13}), (33, 24, {9, 22, 23}),
                            (39, 40, {8, 22, 23, 37, 38, 39}),
                            (53, 16, {12, 13}), (35, 18, {12, 13, 14})):
    EQUIPMENT_SLOTS[_actor] = (frozenset(range(_count)) - _fc, frozenset(_fc), _count)

INITIALIZER_ARMS = {actor: entry[2] for actor, entry in EQUIPMENT_SLOTS.items()}
INITIALIZER_ARMS.update({actor: entry[0] for actor, entry in INITIALIZER_VOICES.items()})
