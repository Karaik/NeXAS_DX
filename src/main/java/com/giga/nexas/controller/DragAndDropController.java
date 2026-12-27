package com.giga.nexas.controller;

import javafx.scene.input.TransferMode;
import lombok.RequiredArgsConstructor;

import java.io.File;
import java.util.List;

/** A drop changes the single workspace only when the picker accepts it. */
@RequiredArgsConstructor
public class DragAndDropController {

    private final MainViewController view;
    private final FilePickerController pickerController;

    public void setup() {
        view.getRoot().setOnDragOver(event -> {
            var board = event.getDragboard();
            if (board.hasFiles() && supports(board.getFiles())) event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        });
        view.getRoot().setOnDragDropped(event -> {
            var board = event.getDragboard();
            event.setDropCompleted(board.hasFiles() && acceptDrop(board.getFiles()));
            event.consume();
        });
    }

    private boolean supports(List<File> files) {
        return !view.getWorkspaceState().getLocked().get() && files.size() == 1 && files.get(0).isDirectory();
    }

    protected boolean acceptDrop(List<File> files) {
        return supports(files) && pickerController.tryLoadDirectory(files.get(0).toPath());
    }
}
