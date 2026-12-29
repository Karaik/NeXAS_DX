package com.giga.nexas.stage.studio.names;

import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.model.StageMaps;

/** Per-window display choice. It never writes names into the project or the game. */
public enum NameMode {
    EN, JP;

    public String map(int id) {
        var entry = StageMaps.find(id);
        if (entry == null) return "Map " + id;
        return this == JP ? entry.japanese() : entry.english();
    }

    public String unit(GameLibrary game, int id) {
        return PilotCatalog.label(game, id, this);
    }

    public String title(HellStage row) {
        return this == JP ? row.title() : StageLabels.title(row);
    }

    public String briefing(HellStage row) {
        return this == JP ? row.description() : StageLabels.briefing(row);
    }
}
