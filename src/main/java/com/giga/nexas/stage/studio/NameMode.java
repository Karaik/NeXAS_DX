package com.giga.nexas.stage.studio;

import com.giga.nexas.stage.compiler.HellStage;
import com.giga.nexas.stage.compiler.StageMaps;

/** Per-window display choice. It never writes names into the project or the game. */
enum NameMode {
    EN, JP;

    String map(int id) {
        var entry = StageMaps.find(id);
        if (entry == null) return "Map " + id;
        return this == JP ? entry.japanese() : entry.english();
    }

    String unit(GameLibrary game, int id) {
        return PilotCatalog.label(game, id, this);
    }

    String title(HellStage row) {
        return this == JP ? row.title() : StageLabels.title(row);
    }

    String briefing(HellStage row) {
        return this == JP ? row.description() : StageLabels.briefing(row);
    }
}
