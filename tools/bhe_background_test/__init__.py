"""Process-local, muted BSDX replay testing without desktop input."""

BFE_VOICE_GROUPS = {10: 41, 77: 42, 76: 43, 65: 44}

# Tooru.mek has two hidden levels (63/64) before the selectable missile (65).
# Entries are the sets of normal weapons, FC weapons and the initializer ID.
EQUIPMENT_SLOTS = {
    10: (frozenset(range(63)) | {65}, frozenset(range(66, 87)), 87),
    103: (frozenset(range(17)), frozenset(range(17, 21)), 21),
}

# The trio's FC entries are interleaved with normal attacks, followed by
# one initializer. Use the actual equipment indexes, not WAZ skill IDs.
for _actor, _count, _fc in ((77, 24, {17, 18, 19, 20, 21, 23}),
                            (76, 32, {19, 22, 23, 31}), (65, 29, {17, 25})):
    EQUIPMENT_SLOTS[_actor] = (frozenset(range(_count)) - _fc, frozenset(_fc), _count)
