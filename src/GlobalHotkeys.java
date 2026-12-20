import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.Consumer;

/** Windows RegisterHotKey bridge. Only registered shortcuts are received. */
public final class GlobalHotkeys implements AutoCloseable {
    public record Shortcut(int modifiers, int key) {
        public String display() {
            String s = ( (modifiers & 2) != 0 ? "Ctrl + " : "") + ((modifiers & 1) != 0 ? "Alt + " : "") + ((modifiers & 4) != 0 ? "Shift + " : "");
            if (key >= 0x60 && key <= 0x69) return s + "Numpad " + (key - 0x60);
            return s + KeyEvent.getKeyText(key);
        }
        public static Shortcut from(KeyEvent event) {
            int code = event.getKeyCode();
            if (code == KeyEvent.VK_CONTROL || code == KeyEvent.VK_SHIFT || code == KeyEvent.VK_ALT || code == KeyEvent.VK_META) return null;
            // Supported key values use the same virtual-key codes in Java and Windows.
            boolean supported = (code >= KeyEvent.VK_A && code <= KeyEvent.VK_Z) || (code >= KeyEvent.VK_0 && code <= KeyEvent.VK_9)
                    || (code >= KeyEvent.VK_NUMPAD0 && code <= KeyEvent.VK_NUMPAD9) || (code >= KeyEvent.VK_F1 && code <= KeyEvent.VK_F12);
            int mods = ((event.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0 ? 2 : 0)
                    | ((event.getModifiersEx() & InputEvent.ALT_DOWN_MASK) != 0 ? 1 : 0)
                    | ((event.getModifiersEx() & InputEvent.SHIFT_DOWN_MASK) != 0 ? 4 : 0);
            return supported && mods != 0 ? new Shortcut(mods, code) : null;
        }
    }
    private volatile Process process;
    private volatile boolean closed;
    public void start(Shortcut toggle, Shortcut reset, Consumer<String> message) {
        if (!System.getProperty("os.name").toLowerCase().contains("windows")) { message.accept("Global hotkeys require Windows."); return; }
        String script = """
            $ErrorActionPreference = 'Stop'
            $source = @'
            using System;
            using System.Diagnostics;
            using System.Runtime.InteropServices;
            using System.Threading;
            public static class McsrHotkey {
                [StructLayout(LayoutKind.Sequential)] public struct MSG {
                    public IntPtr hwnd; public uint message; public UIntPtr wParam;
                    public IntPtr lParam; public uint time; public int x; public int y; public uint privateValue;
                }
                [DllImport("user32.dll", SetLastError=true)] public static extern bool RegisterHotKey(IntPtr h, int id, uint modifiers, uint key);
                [DllImport("user32.dll")] public static extern bool UnregisterHotKey(IntPtr h, int id);
                [DllImport("user32.dll")] public static extern int GetMessage(out MSG msg, IntPtr h, uint min, uint max);
                public static void Run(int parent) {
                    new Thread(() => { try { Process.GetProcessById(parent).WaitForExit(); } catch {} Environment.Exit(0); }) { IsBackground = true }.Start();
                    bool first = RegisterHotKey(IntPtr.Zero, 1, 0x4000 | MOD1, KEY1);
                    bool second = RegisterHotKey(IntPtr.Zero, 2, 0x4000 | MOD2, KEY2);
                    Console.WriteLine(first ? "TOGGLE_OK" : "TOGGLE_ERROR");
                    Console.WriteLine(second ? "RESET_OK" : "RESET_ERROR");
                    MSG msg;
                    while (GetMessage(out msg, IntPtr.Zero, 0, 0) > 0) if (msg.message == 0x0312) Console.WriteLine(msg.wParam.ToUInt64() == 1 ? "TOGGLE" : "RESET");
                    if (first) UnregisterHotKey(IntPtr.Zero, 1);
                    if (second) UnregisterHotKey(IntPtr.Zero, 2);
                }
            }
            '@
            Add-Type -TypeDefinition $source
            [McsrHotkey]::Run(PARENT_PID)
            """.replace("PARENT_PID", Long.toString(ProcessHandle.current().pid()))
                .replace("MOD1", Integer.toString(toggle.modifiers())).replace("KEY1", Integer.toString(toggle.key()))
                .replace("MOD2", Integer.toString(reset.modifiers())).replace("KEY2", Integer.toString(reset.key()));
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        Thread thread = new Thread(() -> {
            try {
                Process child = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded).redirectErrorStream(true).start();
                synchronized (this) { if (closed) { child.destroy(); return; } process = child; }
                try (BufferedReader in = new BufferedReader(new InputStreamReader(child.getInputStream()))) {
                    String line;
                    while ((line = in.readLine()) != null) if (!closed) message.accept(line);
                }
                if (!closed) message.accept("STOPPED");
            } catch (Exception e) { if (!closed) message.accept("STOPPED"); }
        }, "global-hotkeys");
        thread.setDaemon(true); thread.start();
    }
    public synchronized void close() { closed = true; if (process != null) { process.destroy(); try { process.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } } }
}
