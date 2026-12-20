import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.util.Locale;
import java.util.regex.*;
import javax.swing.*;

public class McsrDirections {
    // Minecraft Java's F3+C copies an /execute ... run tp @s command.
    private static final Pattern TELEPORT = Pattern.compile("(?:^|\\s)tp\\s+@s\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)\\s+([-+0-9.eE]+)(?:\\s|$)");
    private static final Pattern DIMENSION = Pattern.compile("\\bin\\s+([a-z0-9_:.-]+)\\s+run\\s+tp\\b");
    private final JFrame frame = new JFrame("MCSR Directions");
    private final JTextField targetX = new JTextField(8), targetZ = new JTextField(8);
    private final JLabel position = new JLabel("Waiting for a Minecraft F3+C snapshot"), result = new JLabel("Enter a target and copy your position in Minecraft."), status = new JLabel(" ");
    private Snapshot current;
    private String previousClipboard;

    record Snapshot(double x, double y, double z, double yaw, double pitch, String dimension) {}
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
    private void update() {
        if (current == null) return;
        position.setText(String.format(Locale.US, "Position: %.2f, %.2f, %.2f  |  yaw: %.2f°  |  %s", current.x, current.y, current.z, current.yaw, current.dimension));
        try {
            double x = Double.parseDouble(targetX.getText().trim()), z = Double.parseDouble(targetZ.getText().trim());
            if (!Double.isFinite(x) || !Double.isFinite(z)) throw new NumberFormatException();
            double dx = x - current.x, dz = z - current.z;
            double distance = Math.hypot(dx, dz);
            if (distance < 0.000001) { result.setText("You are at the target (horizontal distance: 0 blocks)."); return; }
            double yaw = targetYaw(dx, dz), turn = normalize(yaw - current.yaw);
            String direction = Math.abs(turn) < 0.05 ? "On target" : String.format(Locale.US, "Turn %s %.1f°", turn > 0 ? "right" : "left", Math.abs(turn));
            result.setText(String.format(Locale.US, "Distance: %.1f blocks  |  Aim yaw: %.1f°  |  %s", distance, yaw, direction));
        } catch (NumberFormatException ex) { result.setText("Enter valid target X and Z coordinates."); }
    }
    private void readClipboard(boolean manual) {
        try {
            Object data = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            String text = (String) data;
            if (!manual && text.equals(previousClipboard)) return;
            previousClipboard = text;
            Snapshot snapshot = parse(text);
            if (snapshot != null) { current = snapshot; status.setText("Snapshot received. Press F3+C again to refresh."); update(); }
            else if (manual) status.setText("Clipboard does not contain a valid F3+C teleport command.");
        } catch (Exception ex) { if (manual) status.setText("Clipboard unavailable. Try again."); }
    }
    private void show() {
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        JPanel panel = new JPanel(); panel.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18)); panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JPanel target = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        target.add(new JLabel("Target X:")); target.add(targetX); target.add(new JLabel("Z:")); target.add(targetZ);
        JButton calculate = new JButton("Calculate"), paste = new JButton("Read clipboard"); target.add(calculate); target.add(paste);
        calculate.addActionListener(e -> update()); paste.addActionListener(e -> readClipboard(true));
        targetX.addActionListener(e -> update()); targetZ.addActionListener(e -> update());
        panel.add(target); panel.add(Box.createVerticalStrut(18)); panel.add(position); panel.add(Box.createVerticalStrut(12)); panel.add(result); panel.add(Box.createVerticalStrut(12)); panel.add(status);
        frame.setContentPane(panel); frame.setSize(720, 230); frame.setLocationRelativeTo(null); frame.setVisible(true);
        new Timer(500, e -> readClipboard(false)).start();
    }
    public static void main(String[] args) { SwingUtilities.invokeLater(() -> new McsrDirections().show()); }
}
