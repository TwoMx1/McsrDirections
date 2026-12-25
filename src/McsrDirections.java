/*
 * Copyright (C) 2026 2Mx
 * SPDX-License-Identifier: GPL-3.0-only
 */
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.prefs.Preferences;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.EnumMap;
import java.util.Map;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.*;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

public class McsrDirections {
    private static final Pattern TELEPORT = Pattern.compile("(?:^|\\s)tp\\s+@s\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)(?:\\s|$)");
    private static final Pattern DIMENSION = Pattern.compile("\\bin\\s+([a-z0-9_:.-]+)\\s+run\\s+tp\\b");
    private static final Color BG = new Color(0x2d3138), ROW = new Color(0x292b43), WHITE = new Color(0xeeeeef), RED = new Color(0xdc7477), GREEN = new Color(0x00ce29);
    private final JFrame frame = new JFrame("MCSR Directions v1.1.0");
    private final JTextField targetX = new JTextField(7), targetZ = new JTextField(7);
    private final JComboBox<String> targetDimension = new JComboBox<>(new String[]{"Overworld", "Nether"});
    private final JLabel position = label("Waiting for a Minecraft F3+C snapshot", 13), status = label("Enter target coordinates, then press F3+C in Minecraft.", 13);
    private final JLabel location = cell(), distance = cell(), nether = cell(), angle = cell();
    private Snapshot current;
    private String previousClipboard;
    private final JLabel hotkeyStatus = label("Starting global hotkey...", 12);
    private GlobalHotkeys hotkeys;
    private final Preferences preferences = Preferences.userNodeForPackage(McsrDirections.class);
    private boolean useClipboardListener = preferences.getBoolean("useClipboardListener", false);
    private String ownIgn = preferences.get("ownIgn", "2Mx");
    private boolean showOwnLocation = preferences.getBoolean("showOwnLocation", true);
    private boolean autoColumnWidths = preferences.getBoolean("autoColumnWidths", true);
    private boolean fitWindowToColumns = preferences.getBoolean("fitWindowToColumns", true);
    private boolean fitWindowHeight = preferences.getBoolean("fitWindowHeight", true);
    private JCheckBox fitWindowOption, fitHeightOption;
    private final int[] columnWidths = {
        preferences.getInt("columnWidth0", 90), preferences.getInt("columnWidth1", 160), preferences.getInt("columnWidth2", 80),
        preferences.getInt("columnWidth3", 160), preferences.getInt("columnWidth4", 170)
    };
    private GlobalHotkeys.Shortcut toggleShortcut = new GlobalHotkeys.Shortcut(preferences.getInt("toggleModifiers", 2), preferences.getInt("toggleKey", KeyEvent.VK_NUMPAD9));
    private GlobalHotkeys.Shortcut resetShortcut = new GlobalHotkeys.Shortcut(preferences.getInt("resetModifiers", 2), preferences.getInt("resetKey", KeyEvent.VK_R));
    private GlobalHotkeys.Shortcut visibilityShortcut = preferences.getInt("visibilityKey", 0) == 0 ? null : new GlobalHotkeys.Shortcut(preferences.getInt("visibilityModifiers", 2), preferences.getInt("visibilityKey", 0));
    private String visibilityRegistration = "Not assigned";
    private JLabel visibilityFeedback;
    private String windowSize = preferences.get("windowSize", "Medium");
    private boolean alwaysOnTop = preferences.getBoolean("alwaysOnTop", false);
    private boolean translucent = preferences.getBoolean("translucent", false);
    private boolean toggleOk, resetOk;
    private boolean clipboardNotifications, clipboardRetry;
    private JLabel clipboardModeLabel;
    private boolean showDebug = preferences.getBoolean("showDebug", false);
    private boolean autoDimension = preferences.getBoolean("autoDimension", true);
    private boolean manualEnabled = preferences.getBoolean("manualEnabled", false);
    private JPanel manualInput;
    private final JLabel dimensionIcon = new JLabel();
    private final JLabel manualName = cell();
    private JPanel debugDetails;
    private JPanel mainTitleBar, resizeFooter;
    private JDialog settingsDialog;
    private JPanel debugControls;
    private JPanel resultsTable;
    private ColumnsLayout resultsLayout;
    private JScrollPane resultsScroll;
    private final Map<String, PlayerRow> playerRows = new LinkedHashMap<>(8, 0.75f, true);
    private final Map<StructureTracker.Type, StructureLocation> structureRows = new EnumMap<>(StructureTracker.Type.class);
    private final StructureTracker structureTracker = new StructureTracker();
    private final JLabel logStatus = label("No Minecraft log connected", 12);
    private ChatLogReader chatReader;
    private long chatResetTime;
    private Point dragOffset;
    private int customWidth = preferences.getInt("customWidth", 930);
    private int customHeight = preferences.getInt("customHeight", 255);

    private static class PlayerRow {
        final JLabel name = cell(), location = cell(), distance = cell(), nether = cell(), angle = cell();
        double x, z;
        PlayerRow(String player, double x, double z) { name.setText(player); this.x = x; this.z = z; }
    }
    private record StructureLocation(PlayerRow row, boolean nether) {}
    record Snapshot(double x, double y, double z, double yaw, double pitch, String dimension) {}
    record Guidance(double overworldX, double overworldZ, double netherX, double netherZ, double distance, double yaw, double turn) {}
    static String encodeSnapshot(Snapshot s) {
        return s.x + "|" + s.y + "|" + s.z + "|" + s.yaw + "|" + s.pitch + "|" + s.dimension;
    }
    static Snapshot decodeSnapshot(String text) {
        if (text == null) return null;
        String[] parts = text.split("\\|", -1);
        if (parts.length != 6 || !parts[5].matches("[a-z0-9_:.-]+")) return null;
        try {
            double[] v = new double[5];
            for (int i = 0; i < v.length; i++) { v[i] = Double.parseDouble(parts[i]); if (!Double.isFinite(v[i])) return null; }
            return new Snapshot(v[0], v[1], v[2], v[3], v[4], parts[5]);
        } catch (NumberFormatException e) { return null; }
    }
    static boolean titleBarVisible(Rectangle window, Rectangle screen) {
        // Keep enough of the title bar on one connected screen to drag or close it.
        return window.y >= screen.y && (long) window.y + 34 <= (long) screen.y + screen.height
                && (long) window.x + 120 <= (long) screen.x + screen.width
                && (long) window.x + window.width - 120 >= screen.x;
    }
    private void saveTarget() {
        String x = targetX.getText(), z = targetZ.getText();
        if (x.length() <= Preferences.MAX_VALUE_LENGTH) preferences.put("targetX", x);
        if (z.length() <= Preferences.MAX_VALUE_LENGTH) preferences.put("targetZ", z);
        preferences.putInt("targetDimension", targetDimension.getSelectedIndex());
    }
    private void saveSnapshot() {
        if (current == null) preferences.remove("lastSnapshot");
        else preferences.put("lastSnapshot", encodeSnapshot(current));
    }
    private void updatePositionLabel() {
        if (current == null) position.setText("Waiting for a Minecraft F3+C snapshot");
        else position.setText(String.format(Locale.US, "Position: %.2f, %.2f, %.2f  |  yaw: %.2f°  |  %s", current.x, current.y, current.z, current.yaw, current.dimension));
    }
    private void saveWindowPosition() {
        if (frame.isShowing() && (frame.getExtendedState() & Frame.ICONIFIED) == 0) {
            Point p = frame.getLocation(); preferences.putInt("windowX", p.x); preferences.putInt("windowY", p.y);
            preferences.putBoolean("hasWindowPosition", true);
        }
    }
    private void restoreWindowPosition() {
        if (preferences.getBoolean("hasWindowPosition", false)) {
            int x = preferences.getInt("windowX", 0), y = preferences.getInt("windowY", 0);
            Rectangle bounds = new Rectangle(x, y, frame.getWidth(), frame.getHeight());
            for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
                if (titleBarVisible(bounds, device.getDefaultConfiguration().getBounds())) { frame.setLocation(x, y); return; }
            }
        }
        frame.setLocationRelativeTo(null);
    }
    static Snapshot parse(String text) {
        Matcher m = TELEPORT.matcher(text);
        if (!m.find()) return null;
        try {
            double[] v = new double[5];
            for (int i = 0; i < v.length; i++) {
                v[i] = Double.parseDouble(m.group(i + 1));
                if (!Double.isFinite(v[i])) return null;
            }
            Matcher d = DIMENSION.matcher(text);
            return new Snapshot(v[0], v[1], v[2], v[3], v[4], d.find() ? d.group(1) : "unknown");
        } catch (NumberFormatException e) { return null; }
    }
    static double normalize(double angle) { return ((angle + 180) % 360 + 360) % 360 - 180; }
    static double targetYaw(double dx, double dz) { return normalize(Math.toDegrees(Math.atan2(-dx, dz))); }
    static Guidance guidance(double x, double z, boolean targetInNether, Snapshot player) {
        double ox = targetInNether ? x * 8 : x, oz = targetInNether ? z * 8 : z;
        double nx = ox / 8, nz = oz / 8;
        boolean playerInNether = player.dimension.equals("minecraft:the_nether");
        double dx = (playerInNether ? nx : ox) - player.x, dz = (playerInNether ? nz : oz) - player.z;
        double dist = Math.hypot(dx, dz), yaw = dist < 1e-9 ? Double.NaN : targetYaw(dx, dz);
        return new Guidance(ox, oz, nx, nz, dist, yaw, normalize(yaw - player.yaw));
    }
    private static JLabel label(String text, int size) { JLabel l = new JLabel(text); l.setForeground(WHITE); l.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size)); return l; }
    private static JLabel cell() { JLabel l = label("—", 28); l.setHorizontalAlignment(SwingConstants.CENTER); return l; }
    private static String number(double value) { if (value == 0) value = 0; return String.format(Locale.US, "%.3f", value).replaceAll("0+$", "").replaceAll("\\.$", ""); }
    private static String coordinate(double value) { return "<span style='color:" + (value < 0 ? "#dc7477" : "#eeeeef") + "'>" + number(value) + "</span>"; }
    private static String coordinates(double x, double z) { return "<html>(" + coordinate(x) + ", " + coordinate(z) + ")</html>"; }
    // Ninjabrain's dark-lavender palette interpolates through HSB red, yellow, and green.
    static String turnColor(double turn) {
        double score = Math.max(0, Math.min(1, 1 - Math.abs(turn) / 180.0));
        Color left = score < 0.5 ? Color.RED : Color.YELLOW;
        Color right = score < 0.5 ? Color.YELLOW : new Color(0x00ce29);
        float t = (float) (score < 0.5 ? score * 2 : (score - 0.5) * 2);
        float[] a = Color.RGBtoHSB(left.getRed(), left.getGreen(), left.getBlue(), null);
        float[] b = Color.RGBtoHSB(right.getRed(), right.getGreen(), right.getBlue(), null);
        Color result = Color.getHSBColor(a[0] * (1 - t) + b[0] * t, a[1] * (1 - t) + b[1] * t, a[2] * (1 - t) + b[2] * t);
        return String.format(Locale.ROOT, "#%02x%02x%02x", result.getRed(), result.getGreen(), result.getBlue());
    }
    private void update() {
        try {
            double x = Double.parseDouble(targetX.getText().trim()), z = Double.parseDouble(targetZ.getText().trim());
            if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 30000000 || Math.abs(z) > 30000000) throw new NumberFormatException();
            boolean netherTarget = targetDimension.getSelectedIndex() == 1;
            double ox = netherTarget ? x * 8 : x, oz = netherTarget ? z * 8 : z;
            location.setText(coordinates(ox, oz)); nether.setText(coordinates(ox / 8, oz / 8));
            if (current == null) { distance.setText("—"); angle.setText("—"); return; }
            if (!current.dimension.equals("minecraft:overworld") && !current.dimension.equals("minecraft:the_nether")) {
                distance.setText("—"); angle.setText("—");
                status.setText("Unsupported dimension: " + current.dimension + ". Use Overworld or Nether."); return;
            }
            Guidance g = guidance(x, z, netherTarget, current);
            distance.setText(String.format(Locale.US, "%.0f", g.distance));
            if (Double.isNaN(g.yaw)) angle.setText("At target");
            else {
                String arrow = g.turn < 0 ? "&lt;-" : "-&gt;";
                angle.setText(String.format(Locale.US, "<html>%.2f <span style='color:%s'>(%s %.1f)</span></html>", g.yaw, turnColor(g.turn), arrow, Math.abs(g.turn)));
            }
            status.setText("Distance in " + (current.dimension.equals("minecraft:the_nether") ? "Nether" : "Overworld") + " blocks. Press F3+C to refresh.");
        } catch (NumberFormatException e) {
            location.setText("—"); nether.setText("—"); distance.setText("—"); angle.setText("—");
            status.setText("Enter valid target X and Z coordinates.");
        } finally { updatePlayerRows(); }
    }
    private void updatePlayerRows() {
        boolean playerTargetNether = targetDimension.getSelectedIndex() == 1;
        for (PlayerRow row : playerRows.values()) renderTarget(row, playerTargetNether, false);
        for (Map.Entry<StructureTracker.Type, StructureLocation> entry : structureRows.entrySet()) {
            boolean netherOnly = structureIsNetherOnly(entry.getKey());
            renderTarget(entry.getValue().row(), netherOnly, netherOnly);
        }
        refreshColumnLayout();
    }
    static boolean structureIsNetherOnly(StructureTracker.Type type) {
        return type == StructureTracker.Type.BASTION || type == StructureTracker.Type.FORTRESS;
    }
    static boolean canNavigate(boolean netherOnly, Snapshot player) {
        return player != null && (player.dimension.equals("minecraft:the_nether") || (!netherOnly && player.dimension.equals("minecraft:overworld")));
    }
    private void renderTarget(PlayerRow row, boolean netherTarget, boolean netherOnly) {
        double ox = netherTarget ? row.x * 8 : row.x, oz = netherTarget ? row.z * 8 : row.z;
        row.location.setText(netherOnly ? "—" : coordinates(ox, oz)); row.nether.setText(coordinates(ox / 8, oz / 8));
        if (!canNavigate(netherOnly, current)) {
            row.distance.setText("—"); row.angle.setText("—"); return;
        }
        Guidance g = guidance(row.x, row.z, netherTarget, current);
        row.distance.setText(String.format(Locale.US, "%.0f", g.distance));
        if (Double.isNaN(g.yaw)) row.angle.setText("At target");
        else row.angle.setText(String.format(Locale.US, "<html>%.2f <span style='color:%s'>(%s %.1f)</span></html>", g.yaw, turnColor(g.turn), g.turn < 0 ? "&lt;-" : "-&gt;", Math.abs(g.turn)));
    }
    private boolean structureEnabled(StructureTracker.Type type) {
        return preferences.getBoolean("showStructure_" + type.name(), true);
    }
    private static String structureName(StructureTracker.Type type) {
        String name = type.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
    private static void setStructureIcon(StructureTracker.Type type, JLabel label, int size) {
        String name = structureName(type);
        java.net.URL resource = McsrDirections.class.getResource("/icons/" + type.name().toLowerCase(Locale.ROOT) + ".png");
        if (resource != null) {
            Image image = new ImageIcon(resource).getImage().getScaledInstance(size, size, Image.SCALE_SMOOTH);
            label.setIcon(new ImageIcon(image)); label.setText("");
        } else { label.setIcon(null); label.setText(name); }
        label.setToolTipText(name); label.getAccessibleContext().setAccessibleName(name);
    }
    private void setApplicationIcon() {
        java.net.URL resource = McsrDirections.class.getResource("/icons/app.png");
        if (resource == null) return;
        Image source = new ImageIcon(resource).getImage();
        java.util.List<Image> sizes = new java.util.ArrayList<>();
        for (int size : new int[]{16, 24, 32, 48, 64}) sizes.add(source.getScaledInstance(size, size, Image.SCALE_SMOOTH));
        frame.setIconImages(sizes);
    }
    private void saveStructure(StructureTracker.Type type) {
        StructureLocation location = structureRows.get(type);
        String key = "structure_" + type.name();
        if (location == null) preferences.remove(key);
        else preferences.put(key, location.row().x + "|" + location.row().z + "|" + location.nether());
    }
    private void restoreStructures() {
        for (StructureTracker.Type type : StructureTracker.Type.values()) {
            String[] fields = preferences.get("structure_" + type.name(), "").split("\\|", -1);
            if (fields.length != 3 || (!fields[2].equals("true") && !fields[2].equals("false"))) continue;
            try {
                double x = Double.parseDouble(fields[0]), z = Double.parseDouble(fields[1]);
                if (Double.isFinite(x) && Double.isFinite(z) && Math.abs(x) <= 30000000 && Math.abs(z) <= 30000000)
                    structureRows.put(type, new StructureLocation(new PlayerRow(structureName(type), x, z), structureIsNetherOnly(type)));
            } catch (NumberFormatException ignored) { }
        }
    }
    private int visibleStructures() {
        int count = 0;
        for (StructureTracker.Type type : StructureTracker.Type.values()) if (structureEnabled(type) && structureRows.containsKey(type)) count++;
        return count;
    }
    private void captureStructure(StructureTracker.Type type, ChatLogReader.Coordinates value) {
        boolean isNew = !structureRows.containsKey(type);
        structureRows.put(type, new StructureLocation(new PlayerRow(structureName(type), value.x(), value.z()), structureIsNetherOnly(type)));
        saveStructure(type); rebuildPlayerRows(); if (isNew) applyAppearance();
    }
    static boolean matchesOwnIgn(String configured, String player) {
        return configured != null && !configured.isEmpty() && player != null && configured.equalsIgnoreCase(player);
    }
    static boolean shouldTrackPlayer(boolean showOwn, String configured, String player) {
        return showOwn || !matchesOwnIgn(configured, player);
    }
    private void removeOwnRowIfHidden() {
        if (showOwnLocation || ownIgn.isEmpty()) return;
        if (playerRows.remove(ownIgn.toLowerCase(Locale.ROOT)) != null) {
            savePlayers(); rebuildPlayerRows(); if (frame.isDisplayable()) applyAppearance();
        }
    }
    private void savePlayers() {
        StringBuilder saved = new StringBuilder();
        for (PlayerRow row : playerRows.values()) saved.append(row.name.getText()).append('|').append(row.x).append('|').append(row.z).append('\n');
        preferences.put("chatPlayers", saved.toString());
    }
    private void restorePlayers() {
        boolean skippedOwnRow = false;
        for (String line : preferences.get("chatPlayers", "").split("\n")) {
            String[] fields = line.split("\\|", -1);
            if (fields.length != 3 || !fields[0].matches("[A-Za-z0-9_]{1,16}")) continue;
            if (!shouldTrackPlayer(showOwnLocation, ownIgn, fields[0])) { skippedOwnRow = true; continue; }
            try {
                double x = Double.parseDouble(fields[1]), z = Double.parseDouble(fields[2]);
                if (Double.isFinite(x) && Double.isFinite(z) && Math.abs(x) <= 30000000 && Math.abs(z) <= 30000000 && playerRows.size() < 6)
                    playerRows.put(fields[0].toLowerCase(Locale.ROOT), new PlayerRow(fields[0], x, z));
            } catch (NumberFormatException ignored) { }
        }
        if (skippedOwnRow) savePlayers();
    }
    private static void addTableCell(JPanel table, JLabel cell) {
        int index = table.getComponentCount();
        cell.setMinimumSize(new Dimension(0, 0));
        if (index >= 5) {
            javax.swing.border.Border padding = cell.getBorder();
            cell.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0x1b1d30)), padding));
        }
        table.add(cell);
    }
    private void refreshColumnLayout() {
        if (resultsTable == null || resultsLayout == null) return;
        Dimension needed = resultsLayout.preferredLayoutSize(resultsTable);
        resultsTable.setPreferredSize(needed);
        if (resultsScroll != null) {
            resultsScroll.setPreferredSize(needed);
            resultsScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, needed.height));
        }
        // Grow the window when a category requires more room, with scrolling as a
        // fallback on a display too narrow to fit all categories.
        if (frame.isShowing()) {
            Rectangle screen = frame.getGraphicsConfiguration().getBounds();
            Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(frame.getGraphicsConfiguration());
            int usableWidth = Math.max(350, screen.width - insets.left - insets.right);
            int manualWidth = manualInput != null && manualInput.isVisible() ? manualInput.getPreferredSize().width : 0;
            int debugWidth = debugControls != null && debugControls.isVisible() ? debugControls.getPreferredSize().width : 0;
            int requiredWidth = ColumnsLayout.requiredWindowWidth(needed.width, manualWidth, debugWidth);
            if (mainTitleBar != null) requiredWidth = Math.max(requiredWidth, mainTitleBar.getPreferredSize().width);
            int width = Math.min(usableWidth, requiredWidth);
            if ((!fitWindowToColumns && width > frame.getWidth()) || (fitWindowToColumns && width != frame.getWidth())) {
                frame.setSize(width, frame.getHeight());
                int left = screen.x + insets.left, right = screen.x + screen.width - insets.right;
                if ((long) frame.getX() + width > right) frame.setLocation(Math.max(left, right - width), frame.getY());
            }
        }
        if (resultsScroll != null) {
            int scrollbar = frame.isShowing() && needed.width > frame.getWidth() ? resultsScroll.getHorizontalScrollBar().getPreferredSize().height : 0;
            resultsScroll.setPreferredSize(new Dimension(needed.width, needed.height + scrollbar));
            resultsScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, needed.height + scrollbar));
        }
        fitHeightToVisibleContent(needed);
        resultsTable.revalidate(); resultsTable.repaint();
    }
    private void fitHeightToVisibleContent(Dimension tableSize) {
        if (!fitWindowHeight || !frame.isShowing() || mainTitleBar == null || resizeFooter == null) return;
        int manual = manualInput != null && manualInput.isVisible() ? manualInput.getPreferredSize().height : 0;
        int controls = debugControls != null && debugControls.isVisible() ? debugControls.getPreferredSize().height : 0;
        int details = debugDetails != null && debugDetails.isVisible() ? debugDetails.getPreferredSize().height : 0;
        int scrollbar = resultsScroll != null && tableSize.width > frame.getWidth() ? resultsScroll.getHorizontalScrollBar().getPreferredSize().height : 0;
        int requested = WindowSizing.contentHeight(mainTitleBar.getPreferredSize().height, tableSize.height, manual, controls, details, resizeFooter.getPreferredSize().height, scrollbar);
        Rectangle screen = frame.getGraphicsConfiguration().getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(frame.getGraphicsConfiguration());
        int top = screen.y + insets.top, bottom = screen.y + screen.height - insets.bottom;
        int height = WindowSizing.clampHeight(requested, bottom - top);
        if (height != frame.getHeight()) {
            frame.setSize(frame.getWidth(), height);
            if ((long) frame.getY() + height > bottom) frame.setLocation(frame.getX(), Math.max(top, bottom - height));
        }
    }
    private int extraResultRows() {
        return Math.max(0, (manualEnabled ? 1 : 0) + playerRows.size() + visibleStructures() - 1);
    }
    private void updateDimensionIcon() {
        boolean netherSelected = targetDimension.getSelectedIndex() == 1;
        String name = netherSelected ? "Nether" : "Overworld";
        java.net.URL resource = McsrDirections.class.getResource(netherSelected ? "/icons/nether.png" : "/icons/overworld.png");
        if (resource != null) {
            Image image = new ImageIcon(resource).getImage().getScaledInstance(26, 26, Image.SCALE_SMOOTH);
            dimensionIcon.setIcon(new ImageIcon(image)); dimensionIcon.setText("");
        } else { dimensionIcon.setIcon(null); dimensionIcon.setText(netherSelected ? "N" : "O"); }
        dimensionIcon.setToolTipText("Target dimension: " + name); dimensionIcon.getAccessibleContext().setAccessibleName("Target dimension: " + name);
    }
    static int dimensionIndexFor(Snapshot snapshot, int selected, boolean automatic) {
        if (!automatic || snapshot == null) return selected;
        if (snapshot.dimension.equals("minecraft:overworld")) return 0;
        if (snapshot.dimension.equals("minecraft:the_nether")) return 1;
        return selected;
    }
    private void applySnapshotDimension(Snapshot snapshot) {
        targetDimension.setSelectedIndex(dimensionIndexFor(snapshot, targetDimension.getSelectedIndex(), autoDimension));
    }
    private void rebuildPlayerRows() {
        if (resultsTable == null) return;
        while (resultsTable.getComponentCount() > 5) resultsTable.remove(5);
        int fontSize = windowSize.equals("Small") ? 18 : windowSize.equals("Large") ? 24 : 21;
        if (manualEnabled) {
            manualName.setText("Manual");
            for (JLabel c : new JLabel[]{manualName, location, distance, nether, angle}) {
                c.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, fontSize)); c.setOpaque(true); c.setBackground(ROW); c.setBorder(BorderFactory.createEmptyBorder(5, 3, 5, 3)); addTableCell(resultsTable, c);
            }
        }
        for (PlayerRow row : playerRows.values()) {
            row.name.setForeground(matchesOwnIgn(ownIgn, row.name.getText()) ? new Color(0xffd700) : WHITE);
            for (JLabel c : new JLabel[]{row.name, row.location, row.distance, row.nether, row.angle}) {
                c.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, fontSize)); c.setOpaque(true); c.setBackground(ROW); c.setBorder(BorderFactory.createEmptyBorder(5, 3, 5, 3)); addTableCell(resultsTable, c);
            }
        }
        for (StructureTracker.Type type : StructureTracker.Type.values()) {
            StructureLocation structure = structureRows.get(type);
            if (structure == null || !structureEnabled(type)) continue;
            PlayerRow row = structure.row();
            setStructureIcon(type, row.name, fontSize + 7);
            for (JLabel c : new JLabel[]{row.name, row.location, row.distance, row.nether, row.angle}) {
                c.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, fontSize)); c.setOpaque(true); c.setBackground(ROW); c.setBorder(BorderFactory.createEmptyBorder(5, 3, 5, 3)); addTableCell(resultsTable, c);
            }
        }
        if (resultsTable.getComponentCount() == 5) {
            JLabel placeholder = cell(); placeholder.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16)); placeholder.setText("—");
            addTableCell(resultsTable, placeholder);
            for (int i = 1; i < 5; i++) addTableCell(resultsTable, cell());
        }
        updatePlayerRows();
    }
    private void acceptChatCoordinates(ChatLogReader.Coordinates value) {
        if (!shouldTrackPlayer(showOwnLocation, ownIgn, value.player())) return;
        String key = value.player().toLowerCase(Locale.ROOT);
        PlayerRow row = playerRows.get(key);
        boolean changedCount = false;
        if (row == null) {
            if (playerRows.size() == 6) playerRows.remove(playerRows.keySet().iterator().next());
            else changedCount = true;
            row = new PlayerRow(value.player(), value.x(), value.z()); playerRows.put(key, row);
        } else { row.name.setText(value.player()); row.x = value.x(); row.z = value.z(); }
        rebuildPlayerRows(); savePlayers();
        if (changedCount) applyAppearance();
    }
    private void connectLog(Path log) {
        if (chatReader != null) { chatReader.close(); chatReader = null; }
        structureTracker.clear();
        final ChatLogReader[] holder = new ChatLogReader[1];
        holder[0] = new ChatLogReader(log, value -> {
            long received = System.nanoTime();
            SwingUtilities.invokeLater(() -> {
                if (chatReader != holder[0] || received < chatResetTime) return;
                StructureTracker.Type matched = structureTracker.consume(received);
                if (matched == null) acceptChatCoordinates(value); else captureStructure(matched, value);
            });
        }, announcement -> {
            long received = System.nanoTime();
            SwingUtilities.invokeLater(() -> {
                if (chatReader == holder[0] && received >= chatResetTime)
                    structureTracker.announce(announcement.type(), received, structureEnabled(announcement.type()));
            });
        }, message -> SwingUtilities.invokeLater(() -> { if (chatReader == holder[0]) logStatus.setText(message); }));
        try {
            holder[0].start(); chatReader = holder[0]; preferences.put("minecraftLogPath", log.toAbsolutePath().toString());
            Path absolute = log.toAbsolutePath().normalize();
            Path game = absolute.getParent() == null ? null : absolute.getParent().getParent();
            Path instance = game == null ? null : game.getParent();
            String name = instance != null && instance.getFileName() != null ? instance.getFileName().toString() : absolute.getFileName().toString();
            logStatus.setText("Connected: " + name);
        } catch (Exception ex) { logStatus.setText("Could not open Minecraft log; use Detect Prism to select it."); }
    }
    private void detectPrismLog() {
        java.util.List<ChatLogReader.Candidate> candidates = ChatLogReader.discover();
        if (candidates.isEmpty()) {
            JFileChooser chooser = new JFileChooser(); chooser.setDialogTitle("Select Minecraft logs/latest.log");
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) connectLog(chooser.getSelectedFile().toPath());
        } else {
            Object[] choices = new Object[candidates.size() + 1];
            for (int i = 0; i < candidates.size(); i++) choices[i] = candidates.get(i);
            choices[candidates.size()] = "Browse for another log...";
            Object selected = JOptionPane.showInputDialog(frame, "Choose the Prism instance to read:", "Detect Prism", JOptionPane.QUESTION_MESSAGE, null, choices, choices[0]);
            if (selected instanceof ChatLogReader.Candidate) connectLog(((ChatLogReader.Candidate) selected).log());
            else if (selected != null) {
                JFileChooser chooser = new JFileChooser(); chooser.setDialogTitle("Select Minecraft logs/latest.log");
                if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) connectLog(chooser.getSelectedFile().toPath());
            }
        }
    }
    private void readClipboard(boolean manual) {
        try {
            String text = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            if (!manual && text.equals(previousClipboard)) { clipboardRetry = false; return; }
            previousClipboard = text;
            clipboardRetry = false;
            Snapshot snapshot = parse(text);
            if (snapshot != null) {
                current = snapshot;
                applySnapshotDimension(snapshot); saveSnapshot(); updatePositionLabel(); update();
            } else if (manual) status.setText("Clipboard does not contain a valid F3+C teleport command.");
        } catch (Exception ex) { if (manual) status.setText("Clipboard unavailable. Try again."); }
    }
    private JButton titleButton(String text, String tooltip) {
        JButton button = new JButton() {
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(WHITE); g.setStroke(new BasicStroke(1.7f));
                int x = getWidth() / 2, y = getHeight() / 2;
                if (tooltip.equals("Minimize")) g.drawLine(x - 7, y + 3, x + 7, y + 3);
                else if (tooltip.equals("Close")) { g.drawLine(x - 6, y - 6, x + 6, y + 6); g.drawLine(x + 6, y - 6, x - 6, y + 6); }
                else {
                    g.drawOval(x - 5, y - 5, 10, 10);
                    for (int i = 0; i < 8; i++) {
                        double angle = i * Math.PI / 4;
                        g.drawLine(x + (int)(6 * Math.cos(angle)), y + (int)(6 * Math.sin(angle)), x + (int)(9 * Math.cos(angle)), y + (int)(9 * Math.sin(angle)));
                    }
                }
                g.dispose();
            }
        };
        button.setToolTipText(tooltip); button.getAccessibleContext().setAccessibleName(tooltip);
        button.setForeground(WHITE); button.setBackground(new Color(0x1b1b28));
        button.setFocusPainted(false); button.setBorderPainted(false);
        button.setContentAreaFilled(false); button.setOpaque(false);
        button.setPreferredSize(new Dimension(42, 34));
        return button;
    }
    private JButton actionButton(String text) {
        JButton button = new JButton(text); button.setForeground(WHITE); button.setBackground(new Color(0x383c46));
        button.setFocusPainted(false); button.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        return button;
    }
    private void installWindowDragging(JComponent component, Window window) {
        MouseAdapter drag = new MouseAdapter() {
            public void mousePressed(MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) { Point point = e.getLocationOnScreen(); Point origin = window.getLocation(); dragOffset = new Point(point.x - origin.x, point.y - origin.y); } }
            public void mouseReleased(MouseEvent e) { dragOffset = null; }
            public void mouseDragged(MouseEvent e) {
                if (dragOffset != null) {
                    Point screen = e.getLocationOnScreen(); window.setLocation(screen.x - dragOffset.x, screen.y - dragOffset.y);
                }
            }
        };
        component.addMouseListener(drag); component.addMouseMotionListener(drag);
    }
    private void show() {
        frame.setUndecorated(true);
        // Requesting visibility should not activate the game helper window.
        frame.setAutoRequestFocus(false);
        setApplicationIcon();
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        // Reset the potentially oversized saved dimensions once when upgrading.
        if (!preferences.getBoolean("stableWindowScale021", false)) {
            windowSize = "Medium"; customWidth = 930; customHeight = 270;
            preferences.put("windowSize", windowSize); preferences.putInt("customWidth", customWidth); preferences.putInt("customHeight", customHeight);
            preferences.putBoolean("stableWindowScale021", true);
        }
        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ctrl shift HOME"), "recoverWindow");
        frame.getRootPane().getActionMap().put("recoverWindow", new AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent e) { recoverWindow(); }
        });
        int savedDimension = preferences.getInt("targetDimension", 1);
        targetDimension.setSelectedIndex(savedDimension == 0 ? 0 : 1);
        targetX.setText(preferences.get("targetX", "")); targetZ.setText(preferences.get("targetZ", ""));
        current = decodeSnapshot(preferences.get("lastSnapshot", null)); applySnapshotDimension(current); updatePositionLabel();
        JPanel root = new JPanel(new BorderLayout()); root.setBackground(ROW);
        JPanel titleBar = new JPanel(new BorderLayout()); mainTitleBar = titleBar; titleBar.setBackground(new Color(0x1b1b28));
        JLabel title = label("MCSR Directions", 19); title.setBorder(BorderFactory.createEmptyBorder(0, 9, 0, 0));
        JLabel version = label(" v1.1.0", 12); version.setForeground(new Color(0x9294a1));
        JLabel credit = label("  by 2Mx", 12); credit.setForeground(new Color(0xffd700));
        FlowLayout titleLayout = new FlowLayout(FlowLayout.LEFT, 0, 0); titleLayout.setAlignOnBaseline(true);
        JPanel titleText = new JPanel(titleLayout); titleText.setOpaque(false); titleText.add(title); titleText.add(version); titleText.add(credit);
        titleBar.add(titleText, BorderLayout.WEST);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0)); controls.setOpaque(false);
        JButton settings = titleButton("⚙", "Settings"), minimize = titleButton("−", "Minimize"), close = titleButton("×", "Close");
        settings.addActionListener(e -> showSettings()); minimize.addActionListener(e -> frame.setState(Frame.ICONIFIED));
        close.addActionListener(e -> frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING)));
        dimensionIcon.setPreferredSize(new Dimension(34, 34)); dimensionIcon.setHorizontalAlignment(SwingConstants.CENTER); updateDimensionIcon();
        controls.add(dimensionIcon); controls.add(settings); controls.add(minimize); controls.add(close); titleBar.add(controls, BorderLayout.EAST);
        installWindowDragging(titleBar, frame); installWindowDragging(titleText, frame); installWindowDragging(title, frame); installWindowDragging(version, frame); installWindowDragging(credit, frame);
        root.add(titleBar, BorderLayout.NORTH);
        JPanel panel = new JPanel(); panel.setBackground(ROW); panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        resultsLayout = new ColumnsLayout(() -> autoColumnWidths, () -> columnWidths);
        JPanel table = new JPanel(resultsLayout); resultsTable = table; table.setBackground(BG);
        for (String heading : new String[]{"IGN", "Location", "Dist.", "Nether", "Angle"}) { JLabel h = label(heading, 20); h.setOpaque(true); h.setBackground(BG); h.setHorizontalAlignment(SwingConstants.CENTER); h.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0)); addTableCell(table, h); }
        restorePlayers(); restoreStructures(); rebuildPlayerRows();
        JScrollPane tableScroll = new JScrollPane(table, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED); resultsScroll = tableScroll;
        tableScroll.setBorder(null); tableScroll.setAlignmentX(Component.LEFT_ALIGNMENT); tableScroll.setMinimumSize(new Dimension(0, 70)); tableScroll.getViewport().setBackground(ROW); panel.add(tableScroll); rebuildPlayerRows();
        JPanel input = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8)); manualInput = input; input.setVisible(manualEnabled); input.setBackground(BG); input.setAlignmentX(Component.LEFT_ALIGNMENT);
        targetX.setBackground(new Color(0x202130)); targetX.setForeground(WHITE); targetX.setCaretColor(WHITE);
        targetZ.setBackground(new Color(0x202130)); targetZ.setForeground(WHITE); targetZ.setCaretColor(WHITE);
        targetDimension.setBackground(new Color(0x202130)); targetDimension.setForeground(WHITE);
        input.add(label("Manual target", 15)); input.add(label("X", 15)); input.add(targetX); input.add(label("Z", 15)); input.add(targetZ);
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, input.getPreferredSize().height)); panel.add(input);
        JPanel logPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2)); debugControls = logPanel; logPanel.setVisible(showDebug); logPanel.setBackground(ROW); logPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton detect = actionButton("Detect Prism"); detect.addActionListener(e -> detectPrismLog());
        JButton paste = actionButton("Read clipboard"); paste.addActionListener(e -> readClipboard(true));
        JButton reset = actionButton("Reset"); reset.addActionListener(e -> reset());
        logPanel.add(label("Target", 15)); logPanel.add(targetDimension); logPanel.add(detect); logPanel.add(paste); logPanel.add(reset); logPanel.add(logStatus); logPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, logPanel.getPreferredSize().height)); panel.add(logPanel);
        JPanel details = new JPanel(); debugDetails = details; details.setVisible(showDebug); details.setBackground(ROW); details.setBorder(BorderFactory.createEmptyBorder(7, 10, 8, 10)); details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS)); details.setAlignmentX(Component.LEFT_ALIGNMENT);
        details.add(position); details.add(Box.createVerticalStrut(3)); details.add(status); details.add(Box.createVerticalStrut(3)); details.add(hotkeyStatus); details.setMaximumSize(new Dimension(Integer.MAX_VALUE, details.getPreferredSize().height)); panel.add(details);
        JPanel footer = new JPanel(new BorderLayout()); resizeFooter = footer; footer.setBackground(ROW); footer.setMaximumSize(new Dimension(Integer.MAX_VALUE, 15)); footer.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel grip = label("◢", 14); grip.setForeground(new Color(0x9294a1)); grip.setCursor(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR));
        grip.setToolTipText("Drag to resize the window");
        MouseAdapter resize = new MouseAdapter() {
            private Point start; private Dimension original;
            public void mousePressed(MouseEvent e) { start = e.getLocationOnScreen(); original = frame.getSize(); }
            public void mouseDragged(MouseEvent e) {
                if (start == null) return;
                Point now = e.getLocationOnScreen();
                Rectangle screen = frame.getGraphicsConfiguration().getBounds();
                if (fitWindowToColumns && Math.abs(now.x - start.x) > 3) {
                    fitWindowToColumns = false; preferences.putBoolean("fitWindowToColumns", false);
                    if (fitWindowOption != null) fitWindowOption.setSelected(false);
                }
                if (fitWindowHeight && Math.abs(now.y - start.y) > 3) {
                    fitWindowHeight = false; preferences.putBoolean("fitWindowHeight", false);
                    if (fitHeightOption != null) fitHeightOption.setSelected(false);
                }
                customWidth = Math.max(350, Math.min(original.width + now.x - start.x, Math.max(350, screen.width)));
                int extraHeight = extraResultRows() * 40;
                int desired = WindowSizing.clampHeight(original.height + now.y - start.y, screen.height);
                customHeight = desired - extraHeight;
                windowSize = "Custom"; frame.setSize(customWidth, desired);
                preferences.put("windowSize", windowSize); preferences.putInt("customWidth", customWidth); preferences.putInt("customHeight", customHeight);
            }
            public void mouseReleased(MouseEvent e) { start = null; }
        };
        grip.addMouseListener(resize); grip.addMouseMotionListener(resize); footer.add(grip, BorderLayout.EAST); footer.setPreferredSize(new Dimension(20, 15)); root.add(footer, BorderLayout.SOUTH);
        DocumentListener listener = new DocumentListener() { public void insertUpdate(DocumentEvent e) { saveTarget(); update(); } public void removeUpdate(DocumentEvent e) { saveTarget(); update(); } public void changedUpdate(DocumentEvent e) { saveTarget(); update(); } };
        targetX.getDocument().addDocumentListener(listener); targetZ.getDocument().addDocumentListener(listener); targetDimension.addActionListener(e -> { saveTarget(); updateDimensionIcon(); update(); });
        root.add(panel, BorderLayout.CENTER); frame.setContentPane(root); frame.setMinimumSize(new Dimension(350, WindowSizing.MIN_HEIGHT));
        applyAppearance(); restoreWindowPosition(); frame.setVisible(true);
        Timer savePosition = new Timer(400, e -> saveWindowPosition()); savePosition.setRepeats(false);
        frame.addComponentListener(new ComponentAdapter() { public void componentMoved(ComponentEvent e) { if (frame.isShowing()) savePosition.restart(); } });
        frame.addWindowListener(new WindowAdapter() { public void windowClosing(WindowEvent e) {
            saveTarget(); saveSnapshot(); savePlayers(); saveWindowPosition(); if (chatReader != null) chatReader.close();
            try { preferences.flush(); } catch (java.util.prefs.BackingStoreException ignored) { }
        } });
        update();
        // Keep the restored snapshot instead of re-importing an old clipboard on startup.
        if (current != null) {
            try { previousClipboard = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor); }
            catch (Exception ignored) { }
        } else readClipboard(false);
        // Retry transient clipboard locks and fall back to polling if the Windows listener fails.
        new Timer(100, e -> { if (!useClipboardListener || !clipboardNotifications || clipboardRetry) readClipboard(false); }).start();
        startHotkeys();
        String lastLog = preferences.get("minecraftLogPath", "");
        if (!lastLog.isEmpty()) { try { Path log = Paths.get(lastLog); if (Files.isRegularFile(log)) connectLog(log); } catch (Exception ignored) { } }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { if (hotkeys != null) hotkeys.close(); }));
    }
    private void reset() {
        // Preserve the last clipboard value so a reset does not immediately re-import it.
        try { previousClipboard = (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor); } catch (Exception ignored) { }
        chatResetTime = System.nanoTime(); structureTracker.clear(); playerRows.clear(); savePlayers();
        structureRows.clear(); for (StructureTracker.Type type : StructureTracker.Type.values()) saveStructure(type);
        rebuildPlayerRows();
        current = null; saveSnapshot();
        targetX.setText(""); targetZ.setText(""); targetDimension.setSelectedIndex(1);
        position.setText("Waiting for a Minecraft F3+C snapshot");
        status.setText("Cleared. Enter a target and press F3+C in Minecraft.");
        update();
        status.setText("Cleared. Enter a target and press F3+C in Minecraft.");
        applyAppearance();
    }
    private void recoverWindow() {
        windowSize = "Medium"; customWidth = 930; customHeight = 270;
        preferences.put("windowSize", windowSize); preferences.putInt("customWidth", customWidth); preferences.putInt("customHeight", customHeight);
        applyAppearance(); frame.setLocationRelativeTo(null);
    }
    private int minimumContentHeight() { return showDebug ? 270 : manualEnabled ? 210 : 170; }
    private void applyAppearance() {
        frame.setAlwaysOnTop(alwaysOnTop);
        try { frame.setOpacity(translucent ? 0.88f : 1f); }
        catch (UnsupportedOperationException | IllegalComponentStateException ex) { translucent = false; status.setText("Window translucency is not supported on this display."); }
        Rectangle screen = frame.getGraphicsConfiguration().getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(frame.getGraphicsConfiguration());
        int top = screen.y + insets.top, bottom = screen.y + screen.height - insets.bottom;
        int width, baseHeight;
        switch (windowSize) {
            case "Small" -> { width = 760; baseHeight = minimumContentHeight(); }
            case "Large" -> { width = 1100; baseHeight = minimumContentHeight() + 30; }
            case "Custom" -> {
                customWidth = Math.max(350, Math.min(customWidth, Math.max(350, screen.width)));
                customHeight = Math.max(-400, Math.min(customHeight, Math.max(WindowSizing.MIN_HEIGHT, screen.height)));
                width = customWidth; baseHeight = customHeight;
            }
            default -> { width = 930; baseHeight = minimumContentHeight(); }
        }
        int height = WindowSizing.clampHeight(baseHeight + extraResultRows() * 40, bottom - top);
        frame.setSize(width, height);
        if (frame.isShowing() && (long) frame.getY() + height > bottom)
            frame.setLocation(frame.getX(), Math.max(top, bottom - height));
        int size = windowSize.equals("Small") ? 18 : windowSize.equals("Large") ? 24 : 21;
        for (JLabel c : new JLabel[]{location, distance, nether, angle}) c.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, size));
        rebuildPlayerRows();
    }
    static boolean shouldShowWindow(boolean visible, int state) { return !visible || (state & Frame.ICONIFIED) != 0; }
    private void toggleWindowVisibility() {
        if (shouldShowWindow(frame.isVisible(), frame.getExtendedState())) {
            frame.setAutoRequestFocus(false);
            if ((frame.getExtendedState() & Frame.ICONIFIED) != 0) frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
            if (!frame.isVisible()) { applyAppearance(); frame.setVisible(true); update(); }
        } else {
            if (settingsDialog != null) settingsDialog.dispose();
            saveWindowPosition(); frame.setVisible(false);
        }
    }
    private GlobalHotkeys.Shortcut captureShortcut(JDialog owner) {
        // Free registered shortcuts while recording so Windows delivers the pressed keys here.
        GlobalHotkeys previous = hotkeys; hotkeys = null; clipboardNotifications = false;
        if (previous != null) previous.close();
        JDialog dialog = new JDialog(owner, "Set hotkey", true);
        JLabel prompt = new JLabel("Press Ctrl, Alt or Shift + a key (Esc to cancel)", SwingConstants.CENTER);
        prompt.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24)); dialog.add(prompt);
        final GlobalHotkeys.Shortcut[] captured = {null};
        KeyEventDispatcher dispatcher = event -> {
            if (event.getID() != KeyEvent.KEY_PRESSED) return true;
            if (event.getKeyCode() == KeyEvent.VK_ESCAPE) { dialog.dispose(); return true; }
            GlobalHotkeys.Shortcut shortcut = GlobalHotkeys.Shortcut.from(event);
            if (shortcut != null) { captured[0] = shortcut; dialog.dispose(); }
            else prompt.setText("Use Ctrl, Alt or Shift + a letter, number, numpad or F key");
            return true;
        };
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(dispatcher);
        dialog.pack(); dialog.setLocationRelativeTo(owner);
        try { dialog.setVisible(true); } finally {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(dispatcher);
            startHotkeys();
        }
        return captured[0];
    }
    private static class CheckIcon implements Icon {
        private final boolean checked;
        CheckIcon(boolean checked) { this.checked = checked; }
        public int getIconWidth() { return 16; }
        public int getIconHeight() { return 16; }
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(new Color(0x171823)); g2.fillRect(x, y, 16, 16);
            if (checked) {
                g2.setColor(new Color(0x007d19)); g2.fillRect(x + 2, y + 2, 12, 12);
                g2.setColor(new Color(0x00c52d)); g2.fillRect(x + 3, y + 3, 10, 10);
                g2.setColor(new Color(0x32e052)); g2.drawLine(x + 4, y + 4, x + 12, y + 4);
            } else { g2.setColor(new Color(0x202130)); g2.fillRect(x + 2, y + 2, 12, 12); }
            g2.dispose();
        }
    }
    private static class SettingsTab extends JButton {
        private boolean selected;
        private boolean hovered;
        SettingsTab(String title) {
            super(title); setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            setBorder(BorderFactory.createEmptyBorder(7, 10, 7, 10)); setFocusPainted(false);
            setContentAreaFilled(false); setOpaque(false); setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                public void mouseEntered(MouseEvent e) { hovered = true; updateStyle(); }
                public void mouseExited(MouseEvent e) { hovered = false; updateStyle(); }
            });
            updateStyle();
        }
        void setActive(boolean active) { selected = active; updateStyle(); }
        private void updateStyle() {
            setForeground(selected && !hovered ? new Color(0xc0c0c0) : new Color(0xe5e5e5));
            repaint();
        }
        protected void paintComponent(Graphics graphics) {
            graphics.setColor(selected ? new Color(0x33383d) : hovered ? new Color(0x373c42) : new Color(0x202130));
            graphics.fillRect(0, 0, getWidth(), getHeight());
            super.paintComponent(graphics);
        }
    }
    private void showSettings() {
        if (settingsDialog != null && settingsDialog.isDisplayable()) { settingsDialog.dispose(); return; }
        JDialog dialog = new JDialog(frame, "Settings", false); dialog.setUndecorated(true);
        settingsDialog = dialog; dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() { public void windowClosed(WindowEvent e) { if (settingsDialog == dialog) settingsDialog = null; } });
        JPanel root = new JPanel(new BorderLayout()); root.setBackground(ROW);
        JPanel titleBar = new JPanel(new BorderLayout()); titleBar.setBackground(new Color(0x1b1b28));
        JLabel heading = label("Settings", 19); heading.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        JButton close = titleButton("×", "Close"); close.addActionListener(e -> dialog.dispose());
        titleBar.add(heading, BorderLayout.CENTER); titleBar.add(close, BorderLayout.EAST);
        installWindowDragging(titleBar, dialog); installWindowDragging(heading, dialog); root.add(titleBar, BorderLayout.NORTH);
        JPanel content = new JPanel(new BorderLayout()); content.setBackground(ROW);
        JPanel tabBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); tabBar.setBackground(new Color(0x1b1b28));
        JPanel cards = new JPanel(new CardLayout()); cards.setBackground(ROW);
        SettingsTab basicTab = new SettingsTab("Basic"), hotkeyTab = new SettingsTab("Hotkeys"), clipboardTab = new SettingsTab("Clipboard"), structuresTab = new SettingsTab("Locations"), columnsTab = new SettingsTab("Columns"), profileTab = new SettingsTab("Profile");
        SettingsTab[] tabs = {basicTab, hotkeyTab, clipboardTab, structuresTab, columnsTab, profileTab};
        for (SettingsTab tab : tabs) tabBar.add(tab);
        String[] cardNames = {"basic", "hotkeys", "clipboard", "structures", "columns", "profile"};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i].addActionListener(e -> {
                for (int j = 0; j < tabs.length; j++) tabs[j].setActive(j == index);
                ((CardLayout) cards.getLayout()).show(cards, cardNames[index]);
            });
        }
        basicTab.setActive(true);
        content.add(tabBar, BorderLayout.NORTH); content.add(cards, BorderLayout.CENTER);
        JPanel basic = new JPanel(); basic.setBackground(ROW); basic.setBorder(BorderFactory.createEmptyBorder(15, 18, 15, 18)); basic.setLayout(new BoxLayout(basic, BoxLayout.Y_AXIS));
        basic.add(label("Window size", 16));
        JPanel sizes = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4)); sizes.setBackground(ROW); sizes.setAlignmentX(Component.LEFT_ALIGNMENT); ButtonGroup group = new ButtonGroup();
        for (String size : new String[]{"Small", "Medium", "Large", "Custom"}) {
            JRadioButton button = new JRadioButton(size, size.equals(windowSize)); button.setForeground(WHITE); button.setBackground(ROW); button.setFocusPainted(false); group.add(button); sizes.add(button);
            button.addActionListener(e -> { windowSize = size; preferences.put("windowSize", size); applyAppearance(); });
        }
        basic.add(sizes); JLabel hint = label("Custom: drag the bottom-right corner of the main window", 12); hint.setForeground(new Color(0xb7b9c9)); basic.add(hint); basic.add(Box.createVerticalStrut(10));
        JCheckBox top = new JCheckBox("Always on top", alwaysOnTop), transparent = new JCheckBox("Translucent window", translucent), debug = new JCheckBox("Show debug information", showDebug);
        JCheckBox automatic = new JCheckBox("Use correct type (automatic dimension)", autoDimension), manual = new JCheckBox("Show manual target input", manualEnabled);
        JCheckBox fitHeight = new JCheckBox("Fit window height to content", fitWindowHeight); fitHeightOption = fitHeight;
        for (JCheckBox box : new JCheckBox[]{top, transparent, debug, automatic, manual, fitHeight}) { box.setForeground(WHITE); box.setBackground(ROW); box.setFocusPainted(false); box.setIcon(new CheckIcon(false)); box.setSelectedIcon(new CheckIcon(true)); box.setIconTextGap(8); }
        top.addActionListener(e -> { alwaysOnTop = top.isSelected(); preferences.putBoolean("alwaysOnTop", alwaysOnTop); applyAppearance(); });
        transparent.addActionListener(e -> { translucent = transparent.isSelected(); applyAppearance(); transparent.setSelected(translucent); preferences.putBoolean("translucent", translucent); });
        debug.addActionListener(e -> { showDebug = debug.isSelected(); preferences.putBoolean("showDebug", showDebug); debugDetails.setVisible(showDebug); debugControls.setVisible(showDebug); applyAppearance(); frame.revalidate(); frame.repaint(); });
        automatic.addActionListener(e -> { autoDimension = automatic.isSelected(); preferences.putBoolean("autoDimension", autoDimension); if (autoDimension) { applySnapshotDimension(current); updateDimensionIcon(); update(); } });
        manual.addActionListener(e -> { manualEnabled = manual.isSelected(); preferences.putBoolean("manualEnabled", manualEnabled); manualInput.setVisible(manualEnabled); rebuildPlayerRows(); applyAppearance(); frame.revalidate(); frame.repaint(); });
        fitHeight.addActionListener(e -> {
            fitWindowHeight = fitHeight.isSelected(); preferences.putBoolean("fitWindowHeight", fitWindowHeight);
            if (!fitWindowHeight) {
                windowSize = "Custom"; customWidth = frame.getWidth(); customHeight = frame.getHeight() - extraResultRows() * 40;
                preferences.put("windowSize", windowSize); preferences.putInt("customWidth", customWidth); preferences.putInt("customHeight", customHeight);
                for (java.awt.Component component : sizes.getComponents()) if (component instanceof JRadioButton && ((JRadioButton) component).getText().equals("Custom")) ((JRadioButton) component).setSelected(true);
            }
            refreshColumnLayout();
        });
        basic.add(top); basic.add(transparent); basic.add(debug); basic.add(automatic); basic.add(manual); basic.add(fitHeight); cards.add(basic, "basic");
        JPanel keys = new JPanel(new GridLayout(0, 2, 10, 10)); keys.setBackground(ROW); keys.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        JButton toggleButton = actionButton(toggleShortcut.display()), resetButton = actionButton(resetShortcut.display());
        JButton visibilityButton = actionButton(visibilityShortcut == null ? "Not assigned" : visibilityShortcut.display());
        JButton clearVisibility = actionButton("Clear show/hide hotkey");
        visibilityFeedback = label("", 12); visibilityFeedback.setForeground(new Color(0xb7b9c9));
        keys.add(label("Toggle target dimension", 14)); keys.add(toggleButton);
        keys.add(label("Reset all", 14)); keys.add(resetButton);
        keys.add(label("Show / hide window", 14)); keys.add(visibilityButton);
        keys.add(visibilityFeedback); keys.add(clearVisibility); updateVisibilityFeedback();
        toggleButton.addActionListener(e -> {
            GlobalHotkeys.Shortcut chosen = captureShortcut(dialog); if (chosen == null) return;
            if (chosen.equals(resetShortcut) || chosen.equals(visibilityShortcut)) { JOptionPane.showMessageDialog(dialog, "Choose a shortcut that is not already in use by this app."); return; }
            toggleShortcut = chosen; preferences.putInt("toggleModifiers", chosen.modifiers()); preferences.putInt("toggleKey", chosen.key()); toggleButton.setText(chosen.display()); startHotkeys();
        });
        resetButton.addActionListener(e -> {
            GlobalHotkeys.Shortcut chosen = captureShortcut(dialog); if (chosen == null) return;
            if (chosen.equals(toggleShortcut) || chosen.equals(visibilityShortcut)) { JOptionPane.showMessageDialog(dialog, "Choose a shortcut that is not already in use by this app."); return; }
            resetShortcut = chosen; preferences.putInt("resetModifiers", chosen.modifiers()); preferences.putInt("resetKey", chosen.key()); resetButton.setText(chosen.display()); startHotkeys();
        });
        visibilityButton.addActionListener(e -> {
            GlobalHotkeys.Shortcut chosen = captureShortcut(dialog); if (chosen == null) return;
            if (chosen.equals(toggleShortcut) || chosen.equals(resetShortcut)) { JOptionPane.showMessageDialog(dialog, "Choose a shortcut that is not already in use by this app."); return; }
            visibilityShortcut = chosen; preferences.putInt("visibilityModifiers", chosen.modifiers()); preferences.putInt("visibilityKey", chosen.key()); visibilityButton.setText(chosen.display()); startHotkeys();
        });
        clearVisibility.addActionListener(e -> {
            visibilityShortcut = null; preferences.remove("visibilityModifiers"); preferences.remove("visibilityKey"); visibilityButton.setText("Not assigned"); startHotkeys();
        });
        cards.add(keys, "hotkeys");
        JPanel clipboardPanel = new JPanel(); clipboardPanel.setBackground(ROW); clipboardPanel.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18)); clipboardPanel.setLayout(new BoxLayout(clipboardPanel, BoxLayout.Y_AXIS));
        clipboardPanel.add(label("Clipboard update method", 16));
        JRadioButton polling = new JRadioButton("Check every 100 ms", !useClipboardListener);
        JRadioButton listener = new JRadioButton("Windows clipboard listener", useClipboardListener);
        ButtonGroup methods = new ButtonGroup(); methods.add(polling); methods.add(listener);
        for (JRadioButton button : new JRadioButton[]{polling, listener}) { button.setBackground(ROW); button.setForeground(WHITE); button.setFocusPainted(false); clipboardPanel.add(button); }
        clipboardModeLabel = label("", 13); clipboardModeLabel.setForeground(new Color(0xb7b9c9)); clipboardPanel.add(Box.createVerticalStrut(12)); clipboardPanel.add(clipboardModeLabel);
        polling.addActionListener(e -> setClipboardMode(false)); listener.addActionListener(e -> setClipboardMode(true));
        updateClipboardModeLabel(); cards.add(clipboardPanel, "clipboard");
        JPanel locationsPanel = new JPanel(); locationsPanel.setBackground(ROW); locationsPanel.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18)); locationsPanel.setLayout(new BoxLayout(locationsPanel, BoxLayout.Y_AXIS));
        locationsPanel.add(label("Track announced locations", 16)); locationsPanel.add(Box.createVerticalStrut(10));
        for (StructureTracker.Type type : StructureTracker.Type.values()) {
            JCheckBox box = new JCheckBox(structureName(type), structureEnabled(type)); box.setBackground(ROW); box.setForeground(WHITE); box.setFocusPainted(false); box.setIcon(new CheckIcon(false)); box.setSelectedIcon(new CheckIcon(true)); box.setIconTextGap(8);
            box.addActionListener(e -> {
                boolean enabled = box.isSelected(); preferences.putBoolean("showStructure_" + type.name(), enabled);
                if (!enabled) structureTracker.disable(type);
                rebuildPlayerRows(); applyAppearance(); frame.revalidate(); frame.repaint();
            });
            locationsPanel.add(box);
        }
        cards.add(locationsPanel, "structures");
        JPanel columnsPanel = new JPanel(); columnsPanel.setBackground(ROW); columnsPanel.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16)); columnsPanel.setLayout(new BoxLayout(columnsPanel, BoxLayout.Y_AXIS));
        JCheckBox automaticColumns = new JCheckBox("Automatic column widths", autoColumnWidths);
        automaticColumns.setForeground(WHITE); automaticColumns.setBackground(ROW); automaticColumns.setFocusPainted(false); automaticColumns.setIcon(new CheckIcon(false)); automaticColumns.setSelectedIcon(new CheckIcon(true)); automaticColumns.setIconTextGap(8);
        columnsPanel.add(automaticColumns);
        JCheckBox fitWindow = new JCheckBox("Fit window to columns", fitWindowToColumns); fitWindowOption = fitWindow;
        fitWindow.setForeground(WHITE); fitWindow.setBackground(ROW); fitWindow.setFocusPainted(false); fitWindow.setIcon(new CheckIcon(false)); fitWindow.setSelectedIcon(new CheckIcon(true)); fitWindow.setIconTextGap(8);
        fitWindow.addActionListener(e -> { fitWindowToColumns = fitWindow.isSelected(); preferences.putBoolean("fitWindowToColumns", fitWindowToColumns); refreshColumnLayout(); });
        columnsPanel.add(fitWindow);
        String[] names = {"IGN", "Location", "Dist.", "Nether", "Angle"};
        JSlider[] sliders = new JSlider[names.length];
        for (int i = 0; i < names.length; i++) {
            final int column = i;
            JPanel line = new JPanel(new BorderLayout(8, 0)); line.setBackground(ROW); line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            JLabel name = label(names[i], 14); name.setPreferredSize(new Dimension(75, 24));
            int initialWidth = Math.max(40, Math.min(400, columnWidths[i]));
            JSlider slider = new JSlider(40, 400, initialWidth); sliders[i] = slider; slider.setBackground(ROW); slider.setEnabled(!autoColumnWidths);
            JLabel value = label(initialWidth + " px", 12); value.setPreferredSize(new Dimension(48, 24));
            slider.addChangeListener(e -> { columnWidths[column] = slider.getValue(); preferences.putInt("columnWidth" + column, columnWidths[column]); value.setText(columnWidths[column] + " px"); refreshColumnLayout(); });
            line.add(name, BorderLayout.WEST); line.add(slider, BorderLayout.CENTER); line.add(value, BorderLayout.EAST); columnsPanel.add(line);
        }
        automaticColumns.addActionListener(e -> {
            autoColumnWidths = automaticColumns.isSelected(); preferences.putBoolean("autoColumnWidths", autoColumnWidths);
            for (JSlider slider : sliders) slider.setEnabled(!autoColumnWidths);
            refreshColumnLayout();
        });
        JLabel columnHint = label("Columns always grow to fit their contents.", 12); columnHint.setForeground(new Color(0xb7b9c9)); columnsPanel.add(columnHint);
        cards.add(columnsPanel, "columns");
        JPanel profile = new JPanel(); profile.setBackground(ROW); profile.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18)); profile.setLayout(new BoxLayout(profile, BoxLayout.Y_AXIS));
        profile.add(label("Your Minecraft IGN", 16)); profile.add(Box.createVerticalStrut(8));
        JPanel ignRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0)); ignRow.setBackground(ROW); ignRow.setAlignmentX(Component.LEFT_ALIGNMENT); ignRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        JTextField ignField = new JTextField(ownIgn, 16); ignField.setBackground(new Color(0x202130)); ignField.setForeground(WHITE); ignField.setCaretColor(WHITE);
        JButton saveIgn = actionButton("Save IGN"); ignRow.add(ignField); ignRow.add(Box.createHorizontalStrut(8)); ignRow.add(saveIgn); profile.add(ignRow);
        JLabel ignStatus = label("", 12); ignStatus.setForeground(new Color(0xb7b9c9)); profile.add(Box.createVerticalStrut(6)); profile.add(ignStatus);
        Runnable saveIgnAction = () -> {
            String value = ignField.getText().trim();
            if (!value.matches("[A-Za-z0-9_]{1,16}")) { ignStatus.setText("IGN must contain 1–16 letters, numbers, or underscores."); return; }
            ownIgn = value; preferences.put("ownIgn", ownIgn); ignField.setText(value);
            removeOwnRowIfHidden(); rebuildPlayerRows(); if (frame.isDisplayable()) applyAppearance();
            ignStatus.setText("IGN saved.");
        };
        saveIgn.addActionListener(e -> saveIgnAction.run()); ignField.addActionListener(e -> saveIgnAction.run());
        JCheckBox ownRow = new JCheckBox("Show my location", showOwnLocation);
        ownRow.setForeground(WHITE); ownRow.setBackground(ROW); ownRow.setFocusPainted(false); ownRow.setIcon(new CheckIcon(false)); ownRow.setSelectedIcon(new CheckIcon(true)); ownRow.setIconTextGap(8);
        ownRow.addActionListener(e -> { showOwnLocation = ownRow.isSelected(); preferences.putBoolean("showOwnLocation", showOwnLocation); removeOwnRowIfHidden(); });
        profile.add(Box.createVerticalStrut(12)); profile.add(ownRow);
        JLabel ownHint = label("When off, your ordinary chat coordinates are ignored.", 12); ownHint.setForeground(new Color(0xb7b9c9)); profile.add(Box.createVerticalStrut(5)); profile.add(ownHint);
        cards.add(profile, "profile");
        root.add(content, BorderLayout.CENTER); dialog.setContentPane(root); dialog.setSize(520, 410); dialog.setLocationRelativeTo(frame); dialog.setVisible(true);
    }
    private void setClipboardMode(boolean listener) {
        useClipboardListener = listener; preferences.putBoolean("useClipboardListener", listener);
        clipboardRetry = true; readClipboard(false); updateClipboardModeLabel();
    }
    private void updateClipboardModeLabel() {
        if (clipboardModeLabel == null) return;
        if (!useClipboardListener) clipboardModeLabel.setText("Active: polling every 100 ms");
        else if (clipboardNotifications) clipboardModeLabel.setText("Active: Windows listener (registered)");
        else clipboardModeLabel.setText("Listener unavailable or starting; using 100 ms polling");
    }
    private void startHotkeys() {
        if (hotkeys != null) hotkeys.close();
        clipboardNotifications = false; updateClipboardModeLabel();
        toggleOk = false; resetOk = false; visibilityRegistration = visibilityShortcut == null ? "Not assigned" : "Starting..."; updateVisibilityFeedback(); hotkeyStatus.setText("Starting global hotkeys...");
        GlobalHotkeys instance = new GlobalHotkeys(); hotkeys = instance;
        instance.start(toggleShortcut, resetShortcut, visibilityShortcut, event -> SwingUtilities.invokeLater(() -> {
            if (hotkeys != instance) return;
            switch (event) {
                case "CLIPBOARD_OK" -> { clipboardNotifications = true; updateClipboardModeLabel(); if (useClipboardListener) { clipboardRetry = true; readClipboard(false); } }
                case "CLIPBOARD_ERROR" -> { clipboardNotifications = false; updateClipboardModeLabel(); }
                case "CLIPBOARD" -> { if (useClipboardListener) { clipboardRetry = true; readClipboard(false); } }
                case "TOGGLE" -> targetDimension.setSelectedIndex(1 - targetDimension.getSelectedIndex());
                case "RESET" -> reset();
                case "VISIBILITY" -> toggleWindowVisibility();
                case "VISIBILITY_OK" -> { visibilityRegistration = "Ready"; updateVisibilityFeedback(); updateHotkeyStatus(); }
                case "VISIBILITY_ERROR" -> { visibilityRegistration = "Unavailable; choose another"; updateVisibilityFeedback(); }
                case "VISIBILITY_UNSET" -> { visibilityRegistration = "Not assigned"; updateVisibilityFeedback(); }
                case "TOGGLE_OK" -> { toggleOk = true; updateHotkeyStatus(); }
                case "RESET_OK" -> { resetOk = true; updateHotkeyStatus(); }
                case "TOGGLE_ERROR" -> hotkeyStatus.setText("Toggle hotkey unavailable; choose another in Settings.");
                case "RESET_ERROR" -> hotkeyStatus.setText("Reset hotkey unavailable; choose another in Settings.");
                case "STOPPED" -> { clipboardNotifications = false; updateClipboardModeLabel(); visibilityRegistration = "Hotkey service stopped"; updateVisibilityFeedback(); hotkeyStatus.setText("Global hotkeys could not start or stopped."); }
                default -> { if (event.startsWith("Global hotkeys")) { hotkeyStatus.setText(event); visibilityRegistration = event; updateVisibilityFeedback(); } }
            }
        }));
    }
    private void updateVisibilityFeedback() { if (visibilityFeedback != null) visibilityFeedback.setText(visibilityRegistration); }
    private void updateHotkeyStatus() {
        if (toggleOk && resetOk) hotkeyStatus.setText("Toggle: " + toggleShortcut.display() + "   |   Reset: " + resetShortcut.display() + (visibilityShortcut == null ? "" : "   |   Window: " + visibilityShortcut.display()));
    }
    public static void main(String[] args) {
        // Windows monitors can have different DPI settings. Keep the logical pixel scale
        // fixed for this window so its size and drag coordinates stay stable across them.
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows"))
            System.setProperty("sun.java2d.uiScale", "1");
        SwingUtilities.invokeLater(() -> new McsrDirections().show());
    }
}
