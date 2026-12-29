package com.giga.nexas.transfer.bfe2bsdx;

import java.io.IOException;
import java.util.List;

/** 各批同时追加机体、配装、预算及素材。原版 ID 与各模式的敌机配置保持不动。 */
public enum BfeBatch {
    TRIO("trio", 122, 152, 42, "BFE3_", List.of(
            new Player(BfeRoster.GENHA, "Genha"),
            new Player(BfeRoster.YAGISAWA, "Yagisawa"),
            new Player(BfeRoster.BACHELOR, "Bachelor"))),
    SECOND("second", 125, 156, 45, "BFE4_", List.of(
            new Player(BfeRoster.QUWON, "Quwon"),
            new Player(BfeRoster.AYANE, "Ayane"),
            new Player(BfeRoster.TUKINA, "Tukina"))),
    EIGHT("leviathan", 128, 159, 48, "BFE5_", List.of(
            new Player(BfeRoster.LEVIATHAN, "Leviathan"),
            new Player(BfeRoster.LEVIATHAN2, "Leviathan2"))),
    // 50 belongs to TOORU2. Use a separate bank of PS2 projectiles and effects.
    NEKO("neko", 130, 161, 51, "BFE6_", List.of(
            new Player(BfeRoster.SHINDOU, "Shindou"),
            new Player(BfeRoster.KIYOKA, "Kiyoka"),
            new Player(BfeRoster.HIYORI, "Hiyori"),
            new Player(BfeRoster.FAU, "Fau")));

    public record Player(int id, String name) {}

    private final String source, soundPrefix;
    private final int wazBase, spriteBase, voiceBase;
    private final List<Player> players;

    BfeBatch(String source, int wazBase, int spriteBase, int voiceBase, String soundPrefix, List<Player> players) {
        this.source = source;
        this.wazBase = wazBase;
        this.spriteBase = spriteBase;
        this.voiceBase = voiceBase;
        this.soundPrefix = soundPrefix;
        this.players = List.copyOf(players);
    }

    public String source() { return source; }
    public String soundPrefix() { return soundPrefix; }
    public int wazBase() { return wazBase; }
    public int spriteBase() { return spriteBase; }
    public int voiceBase() { return voiceBase; }
    public List<Player> players() { return players; }

    public int ordinalOf(String name) {
        for (int i = 0; i < players.size(); i++) if (players.get(i).name.equals(name)) return i;
        return -1;
    }

    public static BfeBatch forActor(String name) throws IOException {
        for (BfeBatch batch : values()) if (batch.ordinalOf(name) >= 0) return batch;
        throw new IOException("Unknown BFE player " + name);
    }

    // Trio 追加图组 155，NEKO 独立追加图组 165。其它批次沿用 155。
    public int finalSpriteCount() { return spriteBase + players.size() + (this == TRIO || this == NEKO ? 1 : 0); }
    public int finalVoiceCount() { return voiceBase + players.size(); }
}
