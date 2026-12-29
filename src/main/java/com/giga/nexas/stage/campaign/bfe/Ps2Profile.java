package com.giga.nexas.stage.campaign.bfe;

import com.giga.nexas.dto.bfe.BfeCpu;

import java.util.List;

/**
 * PS2 CPU 中可在 DX 表达的决策参数。保留源武装号，不把同一名称或同一行号
 * 当成两个游戏共有的标识。投影只包含行为参数，工坊无需带上光盘或敌机文件。
 */
public record Ps2Profile(int sourceId, String code, int actorId, String sourceSha256,
                         List<Move> moves, List<Attack> attacks, List<Counter> counters) {
    public Ps2Profile {
        moves = List.copyOf(moves);
        attacks = List.copyOf(attacks);
        counters = List.copyOf(counters);
        if (moves.isEmpty() || attacks.isEmpty() || code.isBlank() || !sourceSha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid BFE CPU profile for " + sourceId);
        }
    }

    public record Move(int type, int angle, int time, int attackRate, int near, int far,
                       int chance, int bonus, int level) {}

    public record Attack(List<Integer> skills, int near, int far, int low, int high,
                         int chance, int bonus, int level) {
        public Attack {
            skills = List.copyOf(skills);
            if (skills.isEmpty() || near > far || low > high) throw new IllegalArgumentException("Invalid BFE attack");
        }
    }

    public record Counter(int type, int skill, int chance, int bonus, int level) {}

    /** Use the project's .CPU decoder to independently check the compact on-disc snapshot. */
    public static Ps2Profile fromCpu(int source, String code, int actor, String digest, BfeCpu cpu) {
        var moves = cpu.getMoves().stream().map(m -> {
            var c = m.condition();
            return new Move(m.type(), m.parameters()[2], m.time(), m.attackProbability(),
                    c.minRange(), c.maxRange(), c.probability(), c.cpuProbability(), c.requiredLevel());
        }).toList();
        var attacks = cpu.getCombos().stream().map(chain -> {
            var actions = chain.getAttacks();
            var c = actions.get(0).getCondition();
            return new Attack(actions.stream().map(a -> (int) a.getSkill()).toList(),
                    c.minRange(), c.maxRange(), c.minHeight(), c.maxHeight(),
                    c.probability(), c.cpuProbability(), c.requiredLevel());
        }).toList();
        var counters = cpu.getCounters().stream().map(c -> new Counter(c.type(), c.action(),
                c.probability(), c.levelProbability(), c.requiredLevel())).toList();
        return new Ps2Profile(source, code, actor, digest, moves, attacks, counters);
    }
}
