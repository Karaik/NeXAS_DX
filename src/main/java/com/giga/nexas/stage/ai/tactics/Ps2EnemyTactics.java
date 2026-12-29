package com.giga.nexas.stage.ai.tactics;

import com.giga.nexas.dto.bsdx.mek.Mek;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEvent;
import com.giga.nexas.dto.bsdx.mek.mekcpu.CCpuEventAttack;
import com.giga.nexas.stage.ai.bfe.Ps2Opponents;
import com.giga.nexas.stage.ai.bfe.Ps2Profile;

import java.util.List;

/** Translate the PS2 enemy decision records into native DX CPU events. */
public final class Ps2EnemyTactics {
    private static final int ANY = -999;
    private static final int SOURCE_LEVEL = 3;
    private static final int CONTACT = 0x03;
    private static final int PROJECTILE = 0x0c;
    private static final int HIT = 0xc0;

    private final Ps2Opponents.Opponent opponent;
    private final HellCpuEvents cpu;

    public Ps2EnemyTactics(int actorId, Mek mek) {
        opponent = Ps2Opponents.forActor(actorId);
        cpu = new HellCpuEvents(mek);
    }

    public List<CCpuEvent> translate() {
        var profile = opponent.profile();
        for (var move : profile.moves()) motion(move);
        for (var attack : profile.attacks()) attack(attack);
        for (var counter : profile.counters()) counter(counter);
        return cpu.nativeRates();
    }

    private static int rate(int chance, int bonus, int level) {
        return Math.min(10_000, Math.max(0, chance + (SOURCE_LEVEL - level) * bonus));
    }

    private void motion(Ps2Profile.Move m) {
        if (m.level() > SOURCE_LEVEL) return;
        // The three PS2 modes map to DX's stationary, dash and boost modes.
        // Do not turn the Leviathans' four wait patterns into chase dashes.
        int action = switch (m.type()) {
            case 0 -> 1;
            case 1 -> 2;
            case 2 -> 3;
            default -> throw new IllegalArgumentException("Unknown BFE move type " + m.type());
        };
        var event = cpu.move(action, m.angle(), m.near(), distance(m.far()),
                rate(m.chance(), m.bonus(), m.level()), m.time());
        // Explicit movement-only windows retain zero. Avoid multiplying a
        // per-frame DX attack check by a PS2 idle weight of up to 999%.
        event.setAttackProbabilityCorrection(Math.min(m.attackRate(), 100));
    }

    private void attack(Ps2Profile.Attack rule) {
        if (rule.level() > SOURCE_LEVEL) return;
        int chance = rate(rule.chance(), rule.bonus(), rule.level());
        var first = weapon(rule.skills().get(0), rule.near(), distance(rule.far()), chance);
        HellCpuEvents.height(first, rule.low() <= -999 ? ANY : rule.low(),
                rule.high() >= 999 ? ANY : rule.high());

        // DX evaluates follow-ups on hit. Repeated shuriken remain follow-ups,
        // never extra neutral openers just because they occur later in a chain.
        for (int i = 1; i < rule.skills().size(); i++) {
            var next = weapon(rule.skills().get(i), 0, distance(rule.far()), chance);
            next.setInt26(HIT);
            next.setInt1(6);
            HellCpuEvents.height(next, ANY, ANY);
        }
    }

    private void counter(Ps2Profile.Counter rule) {
        if (rule.level() > SOURCE_LEVEL) return;
        int mask = switch (rule.type()) {
            case 1 -> CONTACT;
            case 2 -> PROJECTILE;
            default -> throw new IllegalArgumentException("Unknown BFE counter type " + rule.type());
        };
        var response = weapon(rule.skill(), 0, mask == CONTACT ? 180 : ANY, 0);
        HellCpuEvents.height(response, ANY, ANY);
        HellCpuEvents.react(response, mask, rate(rule.chance(), rule.bonus(), rule.level()));
    }

    private CCpuEventAttack weapon(int sourceSkill, int min, int max, int chance) {
        var binding = opponent.weapons().get(sourceSkill);
        return cpu.boundAttack(binding.slot(), binding.name(), min, max, chance);
    }

    private static int distance(int value) {
        return value >= 9999 ? ANY : value;
    }
}
