"""Process-local, muted BSDX replay testing without desktop input."""

# Tooru.mek has two hidden levels (63/64) before the selectable missile (65).
# Entries are the sets of normal weapons, FC weapons and the initializer ID.
EQUIPMENT_SLOTS = {
    10: (frozenset(range(63)) | {65}, frozenset(range(66, 87)), 87),
    103: (frozenset(range(17)), frozenset(range(17, 21)), 21),
}
