import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Your online opponent's card: click their name or picture during or after a game.
 * Picture (with a green dot while they're connected), name, rating, when they joined,
 * and after the game your record against them. The ••• button opens Mute chat, Block
 * and Report.
 */
final class PlayerCard {
    private PlayerCard() { }

    /** What the game screen knows about the opponent. */
    static final class Info {
        String playerId;          // account or guest id online; null on the local network
        String accountId;         // null for a guest
        String name;
        Double rating;
        Supplier<BufferedImage> picture;
        BooleanSupplier connected;
        BooleanSupplier gameOver;
        NetworkManager net;
        String gameCode;
        String variant;
        Supplier<List<String>> moves;
        Supplier<List<ChatLog.Entry>> chat;
        Runnable leaveGame;       // back to the menus (Challenge after the game)
        /** Focus mode: shown as "Anonymous", rating "???" (Block and Report still work). */
        boolean anonymous;
    }

    private static final Color CARD = UiTheme.c(255, 253, 248);
    private static final Color EDGE = UiTheme.c(224, 210, 180);
    private static final Color INK = UiTheme.c(28, 22, 14);
    private static final Color MUTED = UiTheme.c(130, 117, 98);
    private static final Color GREEN = UiTheme.c(104, 160, 58);
    private static final Color RED = UiTheme.c(196, 64, 54);
    private static final Color GOLD = UiTheme.c(205, 150, 54);
    private static final Color BTN = UiTheme.c(240, 235, 225);
    private static final Color BTN_HOVER = UiTheme.c(229, 222, 208);

    private static Window open;

    /** Shows the card just below {@code anchor} (the name or picture that was clicked). */
    static void show(Component anchor, Info info) {
        if (open != null) open.dispose();
        Window owner = SwingUtilities.getWindowAncestor(anchor);
        // drawn inside the game window, under the name that was clicked
        BigPopup.InDialog w = new BigPopup.InDialog(owner, "", Dialog.ModalityType.MODELESS);
        w.setUndecorated(true);
        w.floating = true;
        open = w;

        final boolean[] hidden = {false};
        boolean anon = info.anonymous;
        String shownName = anon ? "Anonymous" : info.name == null ? "Opponent" : info.name;
        java.util.function.Supplier<BufferedImage> picture = () ->
                anon || hidden[0] || info.picture == null ? null : info.picture.get();
        BufferedImage first = picture.get();
        AcctKit.Cover cover = new AcctKit.Cover("", anon ? AcctKit.mix(AcctKit.MUTED, Color.WHITE, 0.2f)
                : AcctKit.bannerColor(first, shownName), AcctKit.s(84));
        cover.addRight(AcctKit.Ico.X, "Close", w::dispose);
        AcctKit.Pic pic = new AcctKit.Pic(null, anon ? "?" : shownName, AcctKit.s(78), AcctKit.s(5)).live(picture)
                .liveDot(() -> info.connected != null && info.connected.getAsBoolean() ? AcctKit.ONLINE : null);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        body.setBorder(new EmptyBorder(AcctKit.s(10), AcctKit.s(22), AcctKit.s(22), AcctKit.s(22)));

        // --- who: name (title tag, flag), how they're playing, rating
        JPanel idRow = AcctKit.clear(new BorderLayout(AcctKit.s(12), 0));
        // (the name starts just right of the picture, clear of it and its online dot)
        idRow.setBorder(new EmptyBorder(0, pic.getPreferredSize().width + AcctKit.s(12), 0, 0));
        Box who = Box.createVerticalBox();
        JPanel nameLine = AcctKit.clear(new FlowLayout(FlowLayout.LEFT, 0, 0));
        TitleTagLabel tag = new TitleTagLabel(AcctKit.s(18), AcctKit.s(6));
        if (info.accountId != null && !anon) tag.setRating(info.rating);
        nameLine.add(tag);
        JLabel name = new JLabel(NameRules.plain(shownName));
        name.setFont(AcctKit.display(24));
        name.setForeground(AcctKit.INK);
        nameLine.add(name);
        JLabel line = new JLabel(anon ? "Focus mode is on"
                : info.accountId == null ? (info.playerId == null ? "Playing on your network" : "Guest \u00B7 not signed in")
                : "Signed in");
        line.setFont(AcctKit.ui(14, 400));
        line.setForeground(AcctKit.MUTED);
        nameLine.setAlignmentX(Component.LEFT_ALIGNMENT);
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        who.add(nameLine);
        who.add(Box.createVerticalStrut(AcctKit.s(2)));
        who.add(line);
        JPanel whoWrap = AcctKit.clear(new GridBagLayout());
        GridBagConstraints wc = new GridBagConstraints();
        wc.anchor = GridBagConstraints.WEST;
        wc.weightx = 1;
        whoWrap.add(who, wc);
        idRow.add(whoWrap, BorderLayout.CENTER);
        AcctKit.EloBadge elo = new AcctKit.EloBadge(anon ? "???" : info.rating == null ? "\u2013"
                : String.valueOf(AccountApiClient.displayRating(info.rating)), false);
        JPanel eloWrap = AcctKit.clear(new GridBagLayout());
        eloWrap.add(elo);
        idRow.add(eloWrap, BorderLayout.EAST);
        body.add(AcctKit.row(idRow, AcctKit.s(58)));
        body.add(AcctKit.gapV(12));

        Runnable refit = () -> {
            w.pack();
            try { w.setShape(new RoundRectangle2D.Float(0, 0, w.getWidth(), w.getHeight(), AcctKit.s(44), AcctKit.s(44))); }
            catch (Exception ignored) { }
        };

        // --- their record (accounts that let it be seen), your record against them, dates
        JPanel statsSlot = AcctKit.clear(new BorderLayout());
        statsSlot.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel record = new JLabel(" ");
        record.setFont(AcctKit.ui(13, 500));
        record.setForeground(AcctKit.MUTED);
        JLabel since = new JLabel(" ");
        since.setFont(AcctKit.ui(13, 400));
        since.setForeground(AcctKit.MUTED);
        JLabel friendsSince = new JLabel(" ");
        friendsSince.setFont(AcctKit.ui(13, 400));
        friendsSince.setForeground(AcctKit.MUTED);
        JPanel dates = AcctKit.clear(new BorderLayout());
        dates.add(since, BorderLayout.WEST);
        dates.add(friendsSince, BorderLayout.EAST);
        if (anon) {
            body.add(new AcctKit.Callout(AcctKit.Callout.Kind.INFO, AcctKit.Ico.INFO,
                    "Names and ratings are hidden during your game. You can still block or report.", 300));
            body.add(AcctKit.gapV(14));
        } else {
            body.add(statsSlot);
            record.setVisible(false);
            dates.setVisible(false);
            body.add(AcctKit.row(record));
            body.add(AcctKit.row(dates));
            body.add(AcctKit.gapV(4));
        }

        // after the game: your record against them
        Runnable showRecord = () -> {
            if (!hidden[0] && !anon && info.gameOver != null && info.gameOver.getAsBoolean() && info.playerId != null) {
                int[] r = Moderation.record(info.playerId);
                String t = "<html><span style='color:" + hex(AcctKit.GREEN_TEXT) + "'><b>" + r[0] + "</b> won</span> \u00B7 "
                        + "<b>" + r[1] + "</b> drawn \u00B7 <span style='color:" + hex(AcctKit.RED_TEXT) + "'><b>" + r[2]
                        + "</b> lost</span> &nbsp;against you</html>";
                if (!t.equals(record.getText())) {
                    record.setText(t);
                    if (!record.isVisible()) {
                        record.setVisible(true);
                        record.setBorder(new EmptyBorder(0, AcctKit.s(2), AcctKit.s(6), 0));
                        AcctKit.row(record);
                        SwingUtilities.invokeLater(() -> { w.pack(); });
                    }
                }
            }
        };
        showRecord.run();

        // their stats, join date and country (accounts), fetched in the background
        if (info.accountId != null && !anon) {
            new SwingWorker<Object[], Void>() {
                @Override protected Object[] doInBackground() {
                    try {
                        java.util.Map<String, Object> p = FirebaseLink.asMap(FirebaseLink.get("players/" + info.accountId));
                        return new Object[] {p, CountryFlags.of(info.accountId), Friends.canSeeProfile(info.accountId)};
                    } catch (Exception e) { return null; }
                }
                @Override protected void done() {
                    Object[] r;
                    try { r = get(); } catch (Exception e) { return; }
                    if (r == null) return;
                    @SuppressWarnings("unchecked") java.util.Map<String, Object> p = (java.util.Map<String, Object>) r[0];
                    if (r[1] != null) {
                        nameLine.add(Box.createHorizontalStrut(AcctKit.s(8)));
                        nameLine.add(AcctKit.flag((String) r[1]));
                        refit.run();
                    }
                    boolean visible = Boolean.TRUE.equals(r[2]);
                    long created = FirebaseLink.num(p.get("created"), 0);
                    if (visible && created > 0) {
                        since.setText("Member since " + AcctKit.monthYear(created));
                        dates.setVisible(true);
                        dates.setBorder(new EmptyBorder(0, AcctKit.s(2), AcctKit.s(10), AcctKit.s(2)));
                        AcctKit.row(dates);             // its height again, now that it has words (not cut off)
                    }
                    if (visible && p.containsKey("w")) {
                        long wins = FirebaseLink.num(p.get("w"), 0), losses = FirebaseLink.num(p.get("l"), 0),
                                draws = FirebaseLink.num(p.get("d"), 0);
                        AcctKit.StatStrip strip = new AcctKit.StatStrip(
                                new String[] {String.valueOf(wins + losses + draws), String.valueOf(wins),
                                        String.valueOf(losses), String.valueOf(draws)},
                                new String[] {"Games", "Wins", "Losses", "Draws"},
                                new Color[] {AcctKit.INK, AcctKit.GREEN_TEXT, AcctKit.RED_TEXT, AcctKit.MUTED});
                        strip.setPreferredSize(new Dimension(AcctKit.s(300), AcctKit.s(70)));
                        statsSlot.add(strip, BorderLayout.CENTER);
                        statsSlot.setBorder(new EmptyBorder(0, 0, AcctKit.s(10), 0));
                    }
                    if (!visible) {              // their profile is for friends only / private
                        hidden[0] = true;
                        record.setText(" ");
                        pic.repaint();
                    } else {
                        BufferedImage pi = picture.get();
                        if (pi != null) cover.setBase(AcctKit.bannerColor(pi, shownName));
                    }
                    statsSlot.setMaximumSize(new Dimension(Integer.MAX_VALUE, statsSlot.getPreferredSize().height));
                    refit.run();
                }
            }.execute();
        }

        // --- buttons: Challenge and Add Friend for two signed-in players, and ⋯ (or Block / Report)
        boolean accounts = info.accountId != null && FirebaseLink.signedInToAccount() && !anon;
        JPanel buttons = AcctKit.clear(new BorderLayout(AcctKit.s(10), 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (anon) {
            AcctKit.KButton block = new AcctKit.KButton("Block", AcctKit.Look.SECONDARY, AcctKit.Ico.BAN, false);
            AcctKit.KButton report = new AcctKit.KButton("Report", AcctKit.Look.DANGER_SOFT, AcctKit.Ico.FLAG, false);
            boolean online = info.playerId != null && !Moderation.isMe(info.playerId);
            block.setEnabled(online && !Moderation.isBlocked(info.playerId));
            report.setEnabled(online);
            block.addActionListener(e -> {
                if (confirm(w, "Block this player?",
                        "You won't see their chat, and Join Game won't match you with them again. "
                                + "You can unblock them in Settings > Privacy.", "Block")) {
                    Moderation.setBlocked(info.playerId, info.name, true);
                    block.setEnabled(false);
                }
            });
            report.addActionListener(e -> {
                Window game = w.getOwner();
                w.dispose();
                ReportDialog.open(game, info);
            });
            buttons.add(AcctKit.pair(block, report), BorderLayout.CENTER);
        } else if (accounts) {
            JPanel two = AcctKit.clear(new GridLayout(1, 2, AcctKit.s(10), 0));
            AcctKit.KButton challenge = new AcctKit.KButton("Challenge", AcctKit.Look.PRIMARY, AcctKit.Ico.SWORDS, false);
            AcctKit.KButton friend = new AcctKit.KButton("Add friend", AcctKit.Look.SECONDARY, AcctKit.Ico.USER_PLUS, false);
            friend.setEnabled(false);
            challenge.setEnabled(false);
            challenge.setToolTipText("Friends can challenge each other once the game is over");
            two.add(challenge);
            two.add(friend);
            buttons.add(two, BorderLayout.CENTER);
            // friendship, and since when, looked up in the background
            new SwingWorker<boolean[], Void>() {
                @Override protected boolean[] doInBackground() {
                    boolean f = Friends.isFriend(info.accountId);
                    return new boolean[]{f, !f && Friends.requestSentTo(info.accountId)};
                }
                @Override protected void done() {
                    boolean[] r;
                    try { r = get(); } catch (Exception ex) { return; }
                    if (r[0]) {
                        friend.setText("Friends");
                        friend.icon = AcctKit.Ico.CHECK;
                        long t = Friends.friendsSince(info.accountId);
                        if (t > 0) {
                            friendsSince.setText("<html><b style='color:" + hex(AcctKit.GREEN_TEXT) + "'>Friends</b> since "
                                    + AcctKit.monthYear(t) + "</html>");
                            dates.setVisible(true);
                            dates.setBorder(new EmptyBorder(0, AcctKit.s(2), AcctKit.s(10), AcctKit.s(2)));
                            AcctKit.row(dates);         // its height again, now that it has words (not cut off)
                        }
                    } else if (r[1]) {
                        friend.setText("Request sent");
                    } else {
                        friend.setEnabled(true);
                    }
                    boolean over = info.gameOver != null && info.gameOver.getAsBoolean();
                    challenge.setEnabled(r[0] && over && info.leaveGame != null);
                    refit.run();
                }
            }.execute();
            friend.addActionListener(e -> {
                SoundManager.playExtraSound("tap.wav");
                friend.setEnabled(false);
                new SwingWorker<String, Void>() {
                    @Override protected String doInBackground() {
                        try { return Friends.add(info.accountId, info.name); }
                        catch (Exception ex) { return null; }
                    }
                    @Override protected void done() {
                        String msg;
                        try { msg = get(); } catch (Exception ex) { msg = null; }
                        if (msg == null) { friend.setEnabled(true); return; }
                        friend.setText(msg.startsWith("You and") ? "Friends" : "Request sent");
                    }
                }.execute();
            });
            challenge.addActionListener(e -> {
                SoundManager.playExtraSound("tap.wav");
                w.dispose();
                if (info.leaveGame != null) info.leaveGame.run();
                SwingUtilities.invokeLater(() -> {
                    for (Frame f : Frame.getFrames()) {
                        if (f instanceof MainMenu) { ((MainMenu) f).challengeFriend(info.accountId, info.name); break; }
                    }
                });
            });
            AcctKit.IconButton more = new AcctKit.IconButton(AcctKit.Ico.DOTS, "More");
            more.setPreferredSize(new Dimension(AcctKit.s(46), AcctKit.s(46)));
            more.addActionListener(e -> showMenu(more, w, info));
            buttons.add(more, BorderLayout.EAST);
        } else {
            AcctKit.KButton more = new AcctKit.KButton("More", AcctKit.Look.SECONDARY, AcctKit.Ico.DOTS, false);
            more.addActionListener(e -> showMenu(more, w, info));
            buttons.add(more, BorderLayout.CENTER);
        }
        body.add(AcctKit.row(buttons, AcctKit.s(46)));

        w.setContentPane(new AcctKit.Shell(AcctKit.s(420), cover, body, pic, AcctKit.s(22), AcctKit.s(52)));
        refit.run();
        Point p = anchor.getLocationOnScreen();
        Rectangle screen = owner == null ? new Rectangle(Toolkit.getDefaultToolkit().getScreenSize())
                : owner.getGraphicsConfiguration().getBounds();
        int x = Math.max(screen.x + 8, Math.min(p.x, screen.x + screen.width - w.getWidth() - 8));
        int y = p.y + anchor.getHeight() + 6;
        if (y + w.getHeight() > screen.y + screen.height - 8) y = p.y - w.getHeight() - 6;
        w.setLocation(x, y);

        // closes when you click anywhere else, or press Esc
        AWTEventListener outside = ev -> {
            if (!(ev instanceof MouseEvent) || ev.getID() != MouseEvent.MOUSE_PRESSED) return;
            Component src = ((MouseEvent) ev).getComponent();
            Window sw = src == null ? null : SwingUtilities.getWindowAncestor(src);
            if (src == w || sw == w || sw instanceof JWindow && sw.getOwner() == w || sw instanceof JDialog && sw.getOwner() == w) return;
            if (BigPopup.windowOf(src) == w) return;              // a click on the card itself
            if (BigPopup.modalOpen()) return;                     // answering a popup it opened (Block?)
            if (AppMenu.isMenu(src)) return;                       // its ••• menu
            if (src instanceof JPopupMenu || SwingUtilities.getAncestorOfClass(JPopupMenu.class, src) != null) return;
            w.dispose();
        };
        Toolkit.getDefaultToolkit().addAWTEventListener(outside, AWTEvent.MOUSE_EVENT_MASK);
        Timer refresh = new Timer(1000, e -> { showRecord.run(); pic.repaint(); });
        refresh.start();
        w.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) {
                Toolkit.getDefaultToolkit().removeAWTEventListener(outside);
                refresh.stop();
                if (open == w) open = null;
            }
        });
        w.getRootPane().registerKeyboardAction(e -> w.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        SoundManager.playExtraSound("tap.wav");
        w.setVisible(true);
    }

    // ── the ••• menu ────────────────────────────────────────────────────────

    private static void showMenu(Component under, Window cardWindow, Info info) {
        // the app's own menu (rounded card, icon tiles, hover glide) -- see AppMenu
        java.util.List<AppMenu.Item> menu = new java.util.ArrayList<>();
        // our own card (the same account on both sides): nothing to block or report
        boolean online = info.playerId != null && !Moderation.isMe(info.playerId);
        boolean muted = info.net != null && info.net.isChatMuted();
        boolean blocked = Moderation.isBlocked(info.playerId);
        if (!blocked) {
            menu.add(new AppMenu.Item(muted ? "Unmute chat" : "Mute chat", Glyph.MUTE, false, true, () -> {
                if (info.net != null) info.net.setChatMuted(!muted);
            }));
        }
        menu.add(new AppMenu.Item(blocked ? "Unblock" : "Block", Glyph.BLOCK, !blocked, online, () -> {
            if (blocked) {
                Moderation.setBlocked(info.playerId, info.name, false);
            } else if (confirm(cardWindow, "Block " + info.name + "?",
                    "You won't see their chat, and Join Game won't match you with them again. "
                            + "You can unblock them in Settings > Privacy.", "Block")) {
                Moderation.setBlocked(info.playerId, info.name, true);
            }
        }));
        menu.add(new AppMenu.Item("Report", Glyph.REPORT, true, online, () -> {
            Window game = cardWindow.getOwner();
            cardWindow.dispose();
            ReportDialog.open(game, info);
        }));
        AppMenu.show(under, 0, under.getHeight() + 4, info.name, null, menu,
                Moderation.isMe(info.playerId) ? "That's you"
                        : online ? null : "Block and Report work in internet games", null, null,
                info.accountId != null && info.rating != null ? ChessTitle.forRating(info.rating) : ChessTitle.NONE);
    }

    static JMenuItem item(String text, Glyph glyph, boolean enabled, Runnable action) {
        JMenuItem it = new JMenuItem(text, glyph.icon(enabled ? INK : MUTED));
        it.setFont(UiFonts.subtext(17f));
        it.setForeground(enabled ? INK : MUTED);
        it.setBackground(CARD);
        it.setOpaque(true);
        it.setEnabled(enabled);
        it.setBorder(new EmptyBorder(10, 12, 10, 28));
        it.setIconTextGap(14);
        it.addActionListener(e -> {
            SoundManager.playExtraSound("tap.wav");
            action.run();
        });
        return it;
    }

    /** A small yes/no popup in the same style. */
    static boolean confirm(Window owner, String title, String text, String yes) {
        return BigPopup.confirm(owner, BigPopup.Tone.DANGER, BigPopup.iconFor(title, true), title, text, yes, "Cancel");
    }

    /** The old confirm, kept aside (BigPopup is used now). */
    static boolean legacyConfirm(Window owner, String title, String text, String yes) {
        final boolean[] ok = {false};
        JDialog d = new BigPopup.InDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        d.setUndecorated(true);
        JPanel c = roundPanel();
        c.setLayout(new BorderLayout(0, 16));
        c.setBorder(new EmptyBorder(24, 26, 22, 26));
        JLabel t = new JLabel(title);
        t.setFont(MainMenu.variantDisplayFont(24f));
        t.setForeground(INK);
        c.add(t, BorderLayout.NORTH);
        JLabel body = new JLabel("<html><div style='width:330px'>" + text + "</div></html>");
        body.setFont(UiFonts.subtext(16f));
        body.setForeground(MUTED);
        c.add(body, BorderLayout.CENTER);
        JPanel row = new JPanel(new GridLayout(1, 2, 10, 0));
        row.setOpaque(false);
        CardButton no = new CardButton("Cancel", false);
        no.addActionListener(e -> d.dispose());
        CardButton go = new CardButton(yes, true);
        go.addActionListener(e -> { ok[0] = true; d.dispose(); });
        row.add(no);
        row.add(go);
        c.add(row, BorderLayout.SOUTH);
        d.setContentPane(c);
        d.pack();
        try { d.setShape(new RoundRectangle2D.Float(0, 0, d.getWidth(), d.getHeight(), 22, 22)); } catch (Exception ignored) { }
        d.setLocationRelativeTo(owner);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setVisible(true);
        return ok[0];
    }

    /** Settings > Privacy > Blocked players: everyone you've blocked, with Unblock. */
    static void showBlockedList(Window owner) {
        BigPopup.InDialog d = PopKit.dialog(owner, "Blocked players");
        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAll();
            java.util.Map<String, String> blocked = Moderation.blockedPlayers();
            if (blocked.isEmpty()) {
                // nobody (left): the note fades in
                PopKit.Row none = ((PopKit.Row) PopKit.wellRow("You haven't blocked anyone.", null, true)).appear(list.isShowing() ? 0 : 80);
                none.getComponent(0).setForeground(PopKit.SUB);
                none.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
                list.add(none);
            }
            int i = 0;
            for (java.util.Map.Entry<String, String> e : blocked.entrySet()) {
                PopKit.Row[] rowRef = new PopKit.Row[1];
                ResultCard.Btn un = PopKit.soft("Unblock", () -> {
                    Moderation.setBlocked(e.getKey(), e.getValue(), false);
                    // the row slides out to the right and the list closes the gap
                    rowRef[0].leave(() -> { if (Moderation.blockedPlayers().isEmpty()) fill[0].run(); });
                });
                un.setPreferredSize(new Dimension(PopKit.u(116), PopKit.u(46)));
                PopKit.Row row = ((PopKit.Row) PopKit.wellRow(e.getValue(), un, i == 0)).appear(80 + i * 55);
                rowRef[0] = row;
                row.putClientProperty(PopupCentring.KEEP_ALIGNMENT, Boolean.TRUE);
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, PopKit.u(66)));
                list.add(row);
                i++;
            }
            list.revalidate();
            list.repaint();
        };
        fill[0].run();
        JPanel well = PopKit.well(PopKit.scroller(list, PopKit.u(330)));
        well.putClientProperty(PopKit.OWN_INTRO, Boolean.TRUE);
        PopKit.Frame frame = new PopKit.Frame(PopKit.u(460), PopKit.Glyph.BAN, null, "Blocked players",
                "Everyone you've blocked.", well,
                PopKit.row(PopKit.gold("Done", d::dispose)), d::dispose).light();
        PopKit.show(d, frame, owner);
    }

    /** A message with one OK button. */
    static void confirmOnly(Window owner, String title, String text) {
        BigPopup.info(owner, BigPopup.toneFor(title), BigPopup.iconFor(title, false), title, text, "Got it");
    }

    static JPanel roundPanel() {
        JPanel p = new JPanel() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(CARD);
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, 22, 22));
                g.setColor(EDGE);
                g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 2, getHeight() - 2, 22, 22));
                g.dispose();
            }
        };
        p.setOpaque(false);
        return p;
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    // ── a rounded button in the card's style ────────────────────────────────

    static class CardButton extends JButton {
        private final boolean primary;
        private boolean hover;
        /** A fill of its own (white text on it), e.g. red for "Cancelled"; null = the usual. */
        private Color custom;

        /** Changes the button to its own colour (white text), e.g. red "Cancelled". */
        void setFill(Color fill) {
            custom = fill;
            repaint();
        }

        /** A button in its own colour, with white text. */
        CardButton(String text, Color fill) {
            this(text, true);
            custom = fill;
        }

        CardButton(String text, boolean primary) {
            super(text);
            this.primary = primary;
            setFont(MainMenu.variantDisplayFont(18f));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(120, 52));
            // Cancel sounds like going back
            if (SoundManager.BACK.equals(SoundManager.clickFor(text))) {
                addActionListener(e -> SoundManager.playExtraSound(SoundManager.BACK));
            }
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isEnabled();
            Color fill = custom != null ? (hover && on ? custom.darker() : custom)
                    : primary ? (on ? (hover ? GREEN.darker() : GREEN) : UiTheme.c(190, 205, 175))
                    : (hover && on ? BTN_HOVER : BTN);
            g.setColor(fill);
            g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 16, 16));
            g.setColor(primary ? Color.WHITE : (on ? INK : MUTED));
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            String t = getText();
            g.drawString(t, (getWidth() - fm.stringWidth(t)) / 2, getHeight() / 2 + (fm.getAscent() - fm.getDescent()) / 2);
            g.dispose();
        }
    }

    // ── small drawn icons for the menu ──────────────────────────────────────

    enum Glyph {
        MUTE, BLOCK, REPORT, ADD_FRIEND, REMOVE_FRIEND;

        Icon icon(Color ink) {
            Glyph kind = this;
            return new Icon() {
                @Override public int getIconWidth() { return 22; }
                @Override public int getIconHeight() { return 22; }
                @Override public void paintIcon(Component c, Graphics g0, int x, int y) {
                    Graphics2D g = (Graphics2D) g0.create();
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.translate(x, y);
                    g.setColor(ink);
                    g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    switch (kind) {
                        case MUTE: {   // a speech bubble with a slash
                            g.draw(new RoundRectangle2D.Float(2, 3, 18, 13, 6, 6));
                            g.drawLine(6, 16, 5, 20);
                            g.drawLine(5, 20, 10, 16);
                            g.drawLine(3, 2, 19, 18);
                            break;
                        }
                        case REMOVE_FRIEND: {   // a person with a minus
                            g.draw(new Ellipse2D.Float(4, 3, 8, 8));
                            g.draw(new java.awt.geom.Arc2D.Float(1, 13, 14, 14, 0, 180, java.awt.geom.Arc2D.OPEN));
                            g.drawLine(14, 10, 21, 10);
                            break;
                        }
                        case ADD_FRIEND: {   // a person with a plus
                            g.draw(new Ellipse2D.Float(4, 3, 8, 8));
                            g.draw(new java.awt.geom.Arc2D.Float(1, 13, 14, 14, 0, 180, java.awt.geom.Arc2D.OPEN));
                            g.drawLine(18, 6, 18, 14);
                            g.drawLine(14, 10, 21, 10);
                            break;
                        }
                        case BLOCK: {  // circle with a bar
                            g.draw(new Ellipse2D.Float(2, 2, 18, 18));
                            g.drawLine(5, 17, 17, 5);
                            break;
                        }
                        default: {     // exclamation in a circle
                            g.fill(new Ellipse2D.Float(1, 1, 20, 20));
                            g.setColor(UiTheme.c(255, 253, 248));
                            g.fillRoundRect(10, 5, 3, 8, 2, 2);
                            g.fill(new Ellipse2D.Float(9.5f, 15, 4, 4));
                        }
                    }
                    g.dispose();
                }
            };
        }
    }
}
