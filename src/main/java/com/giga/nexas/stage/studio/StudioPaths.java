package com.giga.nexas.stage.studio;

import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;

/** Boundary to the system file panels. End-to-end tests supply paths without changing OS folder history. */
class StudioPaths {
    File open(FileChooser chooser, Window owner) { return chooser.showOpenDialog(owner); }
    File save(FileChooser chooser, Window owner) { return chooser.showSaveDialog(owner); }
    File folder(DirectoryChooser chooser, Window owner) { return chooser.showDialog(owner); }
}
