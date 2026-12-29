package com.giga.nexas.stage.studio.script;

import com.giga.nexas.UiTheme;
import com.giga.nexas.stage.game.GameLibrary;
import com.giga.nexas.stage.model.HellStage;
import com.giga.nexas.stage.studio.names.NameMode;

import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;

/** Services shared by the inline SFW editor and the independent script window.
 * A draft can only replace the current stage through the workspace's undo history. */
public interface ScriptWorkspace {
    HellStage stage();
    NameMode names();
    GameLibrary library();
    UiTheme theme();
    Window scriptOwner();
    File openScript(FileChooser chooser, Window owner);
    File saveScript(FileChooser chooser, Window owner);
    void editing(boolean pending);
    void applyScript(HellStage result);
}
