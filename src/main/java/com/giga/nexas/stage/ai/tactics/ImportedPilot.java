package com.giga.nexas.stage.ai.tactics;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.transfer.bfe2bsdx.BfeRoster;

import java.util.List;
import java.util.function.Consumer;

/**
 * 追加机体的文件标识、专用 CPU 编号和战术入口。表号为零的客串角色
 * 由 MirrorAi 独立追加强化表，普通生存始终保留自己的 DEFAULT。
 */
public enum ImportedPilot {
    TOORU(BfeRoster.TOORU, 2, ForceTactics::tooru),
    AKAO(103, 1, GuestTactics::akao),
    TSUKUYOMI(104, 2, BheTactics::tsukuyomi),
    YURI(105, 2, BheTactics::yuri),
    FREJA(106, 1, BheTactics::freja),
    NAGI(107, 2, BheTactics::nagi),
    MISAKI(108, 3, BheTactics::misaki),
    NAOTO(109, 2, BheTactics::naoto),
    KATOU(110, 2, BheTactics::katou),
    WILHELM(111, 2, BheTactics::wilhelm),
    MOTOKI(112, 2, BheTactics::motoki),
    SOU(113, 3, BheTactics::sou),
    GENHA(BfeRoster.GENHA, 2, ForceTactics::genha),
    YAGISAWA(BfeRoster.YAGISAWA, 2, ForceTactics::yagisawa),
    BACHELOR(BfeRoster.BACHELOR, 2, ForceTactics::bachelor),
    QUWON(BfeRoster.QUWON, 2, ForceTactics::quwon),
    AYANE(BfeRoster.AYANE, 2, ForceTactics::ayane),
    TUKINA(BfeRoster.TUKINA, 2, ForceTactics::tukina),
    LEVIATHAN(BfeRoster.LEVIATHAN, 2, ForceTactics::leviathan),
    LEVIATHAN2(BfeRoster.LEVIATHAN2, 2, ForceTactics::leviathan2),
    SHINDOU(BfeRoster.SHINDOU, 0, GuestTactics::shindou),
    KIYOKA(BfeRoster.KIYOKA, 0, GuestTactics::kiyoka),
    HIYORI(BfeRoster.HIYORI, 0, GuestTactics::hiyori),
    FAU(BfeRoster.FAU, 0, GuestTactics::fau);

    private final int id;
    private final int profileIndex;
    private final Consumer<HellCpuEvents> configure;

    ImportedPilot(int id, int profileIndex, Consumer<HellCpuEvents> configure) {
        this.id = id;
        this.profileIndex = profileIndex;
        this.configure = configure;
    }

    public int id() { return id; }
    public int profileIndex() { return profileIndex; }

    public boolean usesImportedDefault() {
        return this == TOORU || this == GENHA || this == LEVIATHAN || this == LEVIATHAN2;
    }

    public List<CCpuEvent> events(Mek mek, boolean campaign) {
        var cpu = new HellCpuEvents(mek);
        configure.accept(cpu);
        return cpu.events(campaign);
    }

    public List<CCpuEvent> elite(Mek mek) {
        return HellCpuEvents.elite(events(mek, true));
    }
}
