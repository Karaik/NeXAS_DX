package com.giga.nexas.stage.ai;

import java.io.IOException;
import java.util.Set;
import java.util.TreeSet;
import java.util.Collections;

/** Extended opponents are opt-in: ordinary Survival and the first 100 Hell
 * scripts keep resolving all previous DEFAULT and special profile indices. */
public final class NightmareRoster {
    private static final Set<Integer> EXTRA;
    static {
        var ids = new TreeSet<>(NightmareAi.mekaIds());
        for (int id : MirrorAi.mekaIds()) {
            if (!ids.add(id) || HellPilotAi.supports(id))
                throw new IllegalStateException("Duplicate special AI for pilot " + id);
        }
        EXTRA = Collections.unmodifiableSet(ids);
    }

    private NightmareRoster() {}

    public static Set<Integer> extraIds() { return EXTRA; }
    public static String fileName(int id) {
        return NightmareAi.supports(id) ? NightmareAi.fileName(id) : MirrorAi.fileName(id);
    }
    public static int profile(int id) {
        if (NightmareAi.supports(id)) return NightmareAi.profileIndex(id);
        if (MirrorAi.supports(id)) return MirrorAi.profileIndex(id);
        return HellPilotAi.supports(id) ? HellPilotAi.profileIndex(id) : -1;
    }
    public static byte[] patch(int id, byte[] input) throws IOException {
        return NightmareAi.supports(id) ? NightmareAi.patch(id, input) : MirrorAi.patch(id, input);
    }
}
