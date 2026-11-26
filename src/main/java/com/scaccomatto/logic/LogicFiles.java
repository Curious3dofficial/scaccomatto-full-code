package com.scaccomatto.logic;

import java.io.File;
import java.util.function.Supplier;

/**
 * Where the app keeps its files (the opening book copy, the repertoire...), for the code in
 * this package. The logic here never decides that itself: the desktop app points it at
 * AppData's folder when it starts, the Android app at its own private folder.
 */
public final class LogicFiles {
    private LogicFiles() { }

    private static volatile Supplier<File> folder;

    /** Called once at start-up by whichever app is running. */
    public static void useFolder(Supplier<File> where) {
        folder = where;
    }

    /** The app's folder. Throws if the app never said where it is. */
    public static File dir() {
        Supplier<File> f = folder;
        if (f == null) throw new IllegalStateException("LogicFiles.useFolder(...) was never called");
        return f.get();
    }
}
