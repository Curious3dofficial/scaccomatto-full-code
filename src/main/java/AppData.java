import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.prefs.Preferences;

/**
 * Where the app keeps its files, and the Storage & Data jobs that work on them.
 *
 * <p>Everything the app saves as files (the Game Library, the last analysis, the
 * repertoire, player pictures, imported games, music, logs, engine updates) lives in one
 * folder: {@code ~/.scaccomatto} unless it's been moved in Settings > Storage & Data. The
 * folder's own location is kept in the app's settings (not inside the folder), so it can
 * be found before anything else is read.
 *
 * <p>Also here: moving that folder, saving / loading the settings to a file, and clearing
 * everything the app has kept on this computer.
 */
final class AppData {
    // the shared game logic (com.scaccomatto.logic) keeps its files in this same folder
    static { com.scaccomatto.logic.LogicFiles.useFolder(AppData::dir); }
    private AppData() { }

    private static final String KEY = "dataFolder";
    private static File dir;

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    private static File homeDir() {
        return new File(System.getProperty("user.home"), ".scaccomatto");
    }

    /**
     * The usual folder: ~/.scaccomatto -- or, on Windows (unless that's already in use),
     * Scaccomatto in the user's AppData\Local, the place Windows expects apps to keep files.
     */
    static File defaultDir() {
        File home = homeDir();
        if (home.isDirectory() || !windows()) return home;
        String local = System.getenv("LOCALAPPDATA");
        return local != null && !local.isBlank() ? new File(local, "Scaccomatto") : home;
    }

    /** Why the usual folder wasn't used this run (shown in app.log), or null. */
    static volatile String fallbackNote;

    /**
     * The folder the app keeps its files in (read once; a move takes effect after a restart).
     * If a folder can't be made or written to (an antivirus or "protected folders" setting can
     * stop that), the next place that works is used, so music, logs and saved games still work.
     */
    static synchronized File dir() {
        if (dir == null) {
            String p = "";
            try { p = AppSettings.root().get(KEY, ""); } catch (Exception ignored) { }
            List<File> tries = new ArrayList<>();
            if (!p.isBlank()) tries.add(new File(p));     // the folder picked in Storage & Data
            tries.add(defaultDir());
            tries.add(homeDir());
            for (String env : new String[] {"LOCALAPPDATA", "APPDATA"}) {
                String v = System.getenv(env);
                if (v != null && !v.isBlank()) tries.add(new File(v, "Scaccomatto"));
            }
            tries.add(new File(System.getProperty("java.io.tmpdir"),
                    "scaccomatto-" + System.getProperty("user.name", "player")));
            File first = tries.get(0);
            for (File f : tries) {
                if (usable(f)) { dir = f; break; }
            }
            if (dir == null) dir = defaultDir();           // nothing works: as before
            if (!dir.equals(first)) fallbackNote = "couldn't use " + first + ", using " + dir;
            finishOldMove(dir);
        }
        return dir;
    }

    /** The folder exists (or can be made) and a file can really be written in it. */
    private static boolean usable(File f) {
        try {
            if (!f.isDirectory() && !f.mkdirs()) return false;
            File probe = File.createTempFile("write-check", ".tmp", f);
            boolean ok = probe.length() == 0;
            Files.deleteIfExists(probe.toPath());
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isDefault() {
        return dir().getAbsoluteFile().equals(defaultDir().getAbsoluteFile());
    }

    /** The folder for showing (on Linux and Mac the home folder written as ~; Windows in full). */
    static String shown() {
        return shown(dir());
    }

    static String shown(File f) {
        String p = f.getAbsolutePath();
        if (windows()) return p;                       // "~" means nothing to most Windows players
        String home = System.getProperty("user.home");
        return home != null && p.startsWith(home) ? "~" + p.substring(home.length()) : p;
    }

    // ── moving the folder ──────────────────────────────────────────────────

    /**
     * Where the files would go for a folder the player picked: straight in it if it's
     * empty, otherwise in a "Scaccomatto" folder inside it.
     */
    static File targetFor(File picked) {
        String[] in = picked.list();
        if (picked.isDirectory() && (in == null || in.length == 0)) return picked;
        return new File(picked, "Scaccomatto");
    }

    /**
     * Copies everything to {@code target}, checks the copy, makes it the folder from now
     * on (after a restart), and then removes the old one. Throws with a reason to show if
     * it can't (and then nothing has changed).
     */
    static void moveTo(File target) throws IOException {
        File from = dir().getAbsoluteFile();
        File to = target.getAbsoluteFile();
        if (to.equals(from)) throw new IOException("That's already where your files are.");
        if (to.toPath().startsWith(from.toPath())) throw new IOException("The new folder can't be inside the current one.");
        if (from.toPath().startsWith(to.toPath())) throw new IOException("The new folder can't hold the current one.");
        String[] there = to.list();
        if (to.exists() && there != null && there.length > 0 && leftoverOfOurs(to)) {
            // what's left of the folder the game moved out of (say, moving back to the usual one)
            clearLeftovers(to);
            there = to.list();
        }
        if (to.exists() && there != null && there.length > 0) {
            throw new IOException("That folder already has files in it. Pick an empty one.");
        }
        if (!to.isDirectory() && !to.mkdirs()) throw new IOException("Couldn't make a folder there.");
        if (!to.canWrite()) throw new IOException("Scaccomatto isn't allowed to save in that folder.");
        try {
            if (from.isDirectory()) copyTree(from.toPath(), to.toPath());
            if (from.isDirectory() && size(from.toPath()) != size(to.toPath())) {
                throw new IOException("The copy didn't come out the same. Nothing was moved.");
            }
        } catch (IOException e) {
            deleteTree(to.toPath(), true);        // leave no half copy behind
            throw e;
        }
        boolean def = to.equals(defaultDir().getAbsoluteFile());
        try {
            if (def) AppSettings.root().remove(KEY); else AppSettings.root().put(KEY, to.getAbsolutePath());
            AppSettings.root().flush();
        } catch (Exception e) {
            deleteTree(to.toPath(), true);
            throw new IOException("Couldn't save the new location.");
        }
        // the copy is safe and in use from the next start: the old folder can go. Files this
        // run still has open (on Windows: the log, the song playing) can't be removed yet, so
        // the next start finishes the job.
        deleteTree(from.toPath(), true);
        String[] left = from.list();
        if (from.exists() && left != null) {
            try {
                // exactly what's left, so nothing put there later is ever touched
                AppSettings.root().put(OLD_KEY, from.getAbsolutePath());
                AppSettings.root().put(OLD_ITEMS_KEY, String.join("\n", left));
                AppSettings.root().flush();
            } catch (Exception ignored) {
            }
        }
    }

    /** An old folder the files were moved out of that couldn't be emptied yet (see moveTo). */
    private static final String OLD_KEY = "oldDataFolder";
    /** The names of what was left in it, one per line: only these are ever removed. */
    private static final String OLD_ITEMS_KEY = "oldDataFolderItems";

    private static List<String> oldItems() {
        String s = "";
        try { s = AppSettings.root().get(OLD_ITEMS_KEY, ""); } catch (Exception ignored) { }
        List<String> out = new ArrayList<>();
        for (String n : s.split("\n")) if (!n.isBlank() && !n.contains("/") && !n.contains("\\") && !n.equals("..")) out.add(n);
        return out;
    }

    private static boolean isOldFolder(File f) {
        String old = "";
        try { old = AppSettings.root().get(OLD_KEY, ""); } catch (Exception ignored) { }
        return !old.isBlank() && new File(old).getAbsoluteFile().equals(f.getAbsoluteFile());
    }

    /** Removes only the remembered leftovers from {@code f}, then {@code f} too if that empties it. */
    private static void clearLeftovers(File f) {
        for (String n : oldItems()) deleteTree(new File(f, n).toPath(), true);
        String[] rest = f.list();
        if (rest != null && rest.length == 0) f.delete();
        if (!f.exists() || f.list() == null || oldItemsGone(f)) forgetOldFolder();
    }

    private static boolean oldItemsGone(File f) {
        for (String n : oldItems()) if (new File(f, n).exists()) return false;
        return true;
    }

    private static void forgetOldFolder() {
        try {
            AppSettings.root().remove(OLD_KEY);
            AppSettings.root().remove(OLD_ITEMS_KEY);
            AppSettings.root().flush();
        } catch (Exception ignored) {
        }
    }

    /**
     * True only for the folder the game moved its files out of, holding nothing but what it
     * left there itself. Any other folder -- even one with just a "music" or "logs" folder in
     * it -- is someone's own and is never cleared.
     */
    private static boolean leftoverOfOurs(File f) {
        if (!isOldFolder(f)) return false;
        List<String> ours = oldItems();
        String[] names = f.list();
        if (names == null) return false;
        for (String n : names) if (!ours.contains(n)) return false;
        return true;
    }

    /** At start-up: finishes removing an old folder left behind by a move (in the background). */
    private static void finishOldMove(File inUse) {
        String old = "";
        try { old = AppSettings.root().get(OLD_KEY, ""); } catch (Exception ignored) { }
        if (old.isBlank()) return;
        File f = new File(old).getAbsoluteFile();
        Thread t = new Thread(() -> {
            if (f.equals(inUse.getAbsoluteFile())) { forgetOldFolder(); return; }   // moved back: it's in use
            clearLeftovers(f);
        }, "old-folder-cleanup");
        t.setDaemon(true);
        t.start();
    }

    /** Back to the usual folder (~/.scaccomatto). */
    static void moveToDefault() throws IOException {
        moveTo(defaultDir());
    }

    private static void copyTree(Path from, Path to) throws IOException {
        Files.walkFileTree(from, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) throws IOException {
                Files.createDirectories(to.resolve(from.relativize(d)));
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                Files.copy(f, to.resolve(from.relativize(f)), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.COPY_ATTRIBUTES);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static long size(Path p) throws IOException {
        long[] n = {0};
        Files.walkFileTree(p, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                n[0] += a.size();
                return FileVisitResult.CONTINUE;
            }
        });
        return n[0];
    }

    /**
     * Removes a folder and everything in it ({@code self}: the folder itself too). A file
     * that can't go (in use) is just left; the rest still goes.
     */
    static void deleteTree(Path p, boolean self) {
        if (!Files.exists(p)) return;
        try {
            Files.walkFileTree(p, new SimpleFileVisitor<Path>() {
                @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    try { Files.delete(f); } catch (IOException ignored) { }
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path f, IOException e) {
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path d, IOException e) {
                    if (self || !d.equals(p)) {
                        try { Files.delete(d); } catch (IOException ignored) { }
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
        }
    }

    // ── settings to a file and back ────────────────────────────────────────
    //
    // Only real settings go in the file: how the board looks, sounds, gameplay and
    // analysis choices... Never the sign-in, the guest name, achievements, block lists or
    // anything about an account.

    private static final String FORMAT = "scaccomatto-settings";
    /** The settings kept directly in the app's main settings place (the in-game panel's ones). */
    private static final Set<String> ROOT_KEYS = new HashSet<>(Arrays.asList(
            "sound_enabled", "board_theme", "show_legal_moves", "show_coordinates", "auto_flip", "auto_queen",
            "premoves", "animation_speed", "eval_bar", "best_move_indicator", "opening_names",
            "low_time_alerts", "globalMuted"));
    /** The groups of settings that go along whole. */
    private static final String[] NODES = {"appSettings", "analysisSettings", "analysis/analysisSettings"};
    /** Never saved, even inside those groups. */
    private static boolean privateKey(String k) {
        String l = k.toLowerCase(java.util.Locale.ROOT);
        return l.equals("guestname") || l.contains("token") || l.contains("password") || l.contains("email")
                || l.contains("session") || l.startsWith("last");
    }

    /** Saves the settings to {@code f}. Returns how many were saved. */
    static int exportSettings(File f) throws IOException {
        Properties out = new Properties();
        Preferences root = AppSettings.root();
        try {
            for (String k : root.keys()) {
                if (ROOT_KEYS.contains(k)) out.setProperty("/" + k, root.get(k, ""));
            }
            for (String n : NODES) {
                if (!root.nodeExists(n)) continue;
                Preferences node = root.node(n);
                for (String k : node.keys()) {
                    if (!privateKey(k)) out.setProperty(n + "/" + k, node.get(k, ""));
                }
            }
        } catch (Exception e) {
            throw new IOException("Couldn't read your settings.");
        }
        int count = out.size();
        out.setProperty("format", FORMAT);
        out.setProperty("version", "1");
        try (OutputStream o = Files.newOutputStream(f.toPath())) {
            out.store(o, "Scaccomatto settings — load this file in Settings > Storage & Data");
        } catch (IOException e) {
            throw new IOException("Couldn't save the file there.");
        }
        return count;
    }

    /**
     * Loads settings saved with {@link #exportSettings}. Only known settings are taken;
     * anything else in the file is ignored. Returns how many were loaded.
     */
    static int importSettings(File f) throws IOException {
        Properties in = new Properties();
        try (InputStream i = Files.newInputStream(f.toPath())) {
            in.load(i);
        } catch (Exception e) {
            throw new IOException("Couldn't read that file.");
        }
        if (!FORMAT.equals(in.getProperty("format"))) {
            throw new IOException("That isn't a Scaccomatto settings file.");
        }
        Preferences root = AppSettings.root();
        int count = 0;
        for (String key : in.stringPropertyNames()) {
            int slash = key.lastIndexOf('/');
            if (slash < 0) continue;
            String node = key.substring(0, slash), k = key.substring(slash + 1), v = in.getProperty(key);
            if (node.isEmpty()) {
                if (!ROOT_KEYS.contains(k)) continue;
                root.put(k, v);
                count++;
            } else if (Arrays.asList(NODES).contains(node) && !privateKey(k)) {
                root.node(node).put(k, v);
                count++;
            }
        }
        try { root.flush(); } catch (Exception ignored) { }
        return count;
    }

    // ── clearing ───────────────────────────────────────────────────────────

    /**
     * Wipes what the app has kept on this computer: every file in its folder and every
     * setting (so it starts like it was just installed). {@code keepSignIn}: the saved
     * sign-in stays, so the account is still signed in after. The folder's location stays.
     */
    static void clearAll(boolean keepSignIn) {
        deleteTree(dir().toPath(), false);
        Preferences root = AppSettings.root();
        try {
            String folder = root.get(KEY, null);
            String token = keepSignIn ? root.get("rememberToken", null) : null;
            root.clear();
            for (String child : root.childrenNames()) {
                if (keepSignIn && child.equals("online")) continue;
                root.node(child).removeNode();
            }
            if (folder != null) root.put(KEY, folder);
            if (token != null) root.put("rememberToken", token);
            root.flush();
        } catch (Exception ignored) {
        }
    }

    // ── what's saved, for the Manage window ────────────────────────────────

    /** The games imported from PGN files (kept when Settings > Analysis > Save imported games is on), newest first. */
    static List<File> importedGames() {
        File[] fs = new File(dir(), "imports").listFiles(f -> f.isFile());
        List<File> out = new ArrayList<>();
        if (fs != null) out.addAll(Arrays.asList(fs));
        out.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    /** How much room the folder takes, written for people ("2.4 MB"). */
    static String usedSpace() {
        try {
            long n = dir().isDirectory() ? size(dir().toPath()) : 0;
            if (n < 1024) return n + " bytes";
            if (n < 1024 * 1024) return Math.round(n / 1024.0) + " KB";
            return String.format(java.util.Locale.ROOT, "%.1f MB", n / (1024.0 * 1024.0));
        } catch (IOException e) {
            return "";
        }
    }
}
