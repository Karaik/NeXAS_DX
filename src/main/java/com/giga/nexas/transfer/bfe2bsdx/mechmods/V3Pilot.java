package com.giga.nexas.transfer.bfe2bsdx.mechmods;

import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

/** Each v3 actor must already own an ID and a complete set of menu entries. */
enum V3Pilot {
    TOORU("Tooru", "Tooru", BfeRoster.TOORU, 121, 136, 135, 41, 88),
    GENHA("Genha", "Genha", BfeRoster.GENHA, 122, 152, 133, 42, 25),
    REIKA("Leviathan", "Leviathan", BfeRoster.LEVIATHAN, 128, 159, 134, 48, 17),
    // The donor's Leviathan is 水坂憐 (LEVIATHAN2), not our 橘玲佳.
    RENN("Leviathan", "Leviathan2", BfeRoster.LEVIATHAN2, 129, 160, 134, 49, 19);

    final String source, file;
    final int id, action, body, effect, voice, weapons;

    V3Pilot(String source, String file, int id, int action, int body, int effect, int voice, int weapons) {
        this.source = source;
        this.file = file;
        this.id = id;
        this.action = action;
        this.body = body;
        this.effect = effect;
        this.voice = voice;
        this.weapons = weapons;
    }

    int sourceWeapons() {
        return this == REIKA ? RENN.weapons : weapons;
    }

    /** 从 v3 的武装位置还原到本项目旧存档的物理位置。 */
    int slot(int row) {
        if (row < 0 || row >= sourceWeapons()) throw new IllegalArgumentException(file + " weapon " + row);
        return switch (this) {
            case TOORU -> row;
            case GENHA -> row == 17 ? 22 : row >= 18 && row <= 22 ? row - 1 : row;
            // 玲佳原盘没有「糸」和「永遠の世界」。装备、动作、CPU 和素材预载一起略过。
            case REIKA -> switch (row) {
                case 4, 5, 6, 7, 8 -> row + 1;
                case 9, 15 -> -1;
                case 10 -> 14;
                case 11 -> 4;
                case 12, 13 -> row - 2;
                case 14 -> 15;
                case 16, 17 -> row - 4;
                case 18 -> 16;
                default -> row;
            };
            case RENN -> switch (row) {
                case 4, 5, 6, 7, 8 -> row + 1;
                case 9, 10 -> row + 6;
                case 11 -> 4;
                case 12, 13 -> row - 2;
                case 14 -> 17;
                case 15, 16, 17 -> row - 3;
                default -> row;
            };
        };
    }
}
