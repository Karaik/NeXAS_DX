package com.giga.nexas.stage.model;

import java.nio.charset.Charset;

/** Constants from the original menu and per-player save layout. No compiler or UI dependencies. */
public final class StageFormat {
    public static final Charset CHARSET = Charset.forName("windows-31j");
    public static final int ORIGINAL_COUNT = 100;
    public static final int HISTORY_COUNT = 256;
    public static final int APPENDED_CAPACITY = HISTORY_COUNT - ORIGINAL_COUNT;
    public static final int PLAYER_OFFSET_Y = 400;
    public static final int TIMED = 99;
    public static final int SUMMARY_SIZE = 8;

    private StageFormat() {}
}
