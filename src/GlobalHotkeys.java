/*
 * Copyright (C) 2026 2Mx
 * SPDX-License-Identifier: GPL-3.0-only
 */
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.Consumer;

/** Windows bridge for registered shortcuts and clipboard-change notifications. */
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
        start(toggle, reset, null, message);
    }
    public void start(Shortcut toggle, Shortcut reset, Shortcut visibility, Consumer<String> message) {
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
                [DllImport("user32.dll")] public static extern bool TranslateMessage(ref MSG msg);
                [DllImport("user32.dll")] public static extern IntPtr DispatchMessage(ref MSG msg);
                [DllImport("user32.dll", SetLastError=true)] public static extern bool AddClipboardFormatListener(IntPtr h);
                [DllImport("user32.dll")] public static extern bool RemoveClipboardFormatListener(IntPtr h);
                [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern ushort RegisterClassW(ref WNDCLASS wc);
                [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern IntPtr CreateWindowExW(uint ex, string className, string title, uint style, int x, int y, int width, int height, IntPtr parent, IntPtr menu, IntPtr instance, IntPtr param);
                [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern IntPtr DefWindowProcW(IntPtr hwnd, uint msg, IntPtr wParam, IntPtr lParam);
                [DllImport("kernel32.dll", CharSet=CharSet.Unicode)] public static extern IntPtr GetModuleHandleW(string name);
                public delegate IntPtr WindowProc(IntPtr hwnd, uint msg, IntPtr wParam, IntPtr lParam);
                [StructLayout(LayoutKind.Sequential, CharSet=CharSet.Unicode)] public struct WNDCLASS {
                    public uint style; public WindowProc proc; public int classExtra, windowExtra; public IntPtr instance, icon, cursor, background;
                    public string menuName, className;
                }
                private static readonly WindowProc callback = (hwnd, msg, wParam, lParam) => {
                    if (msg == 0x031d) Console.WriteLine("CLIPBOARD");
                    return DefWindowProcW(hwnd, msg, wParam, lParam);
                };
                public static void Run(int parent) {
                    new Thread(() => { try { Process.GetProcessById(parent).WaitForExit(); } catch {} Environment.Exit(0); }) { IsBackground = true }.Start();
                    var wc = new WNDCLASS { proc = callback, instance = GetModuleHandleW(null), className = "McsrDirectionsClipboard" };
                    IntPtr window = IntPtr.Zero;
                    if (RegisterClassW(ref wc) != 0) window = CreateWindowExW(0, wc.className, "", 0, 0, 0, 0, 0, new IntPtr(-3), IntPtr.Zero, wc.instance, IntPtr.Zero);
                    bool clipboard = window != IntPtr.Zero && AddClipboardFormatListener(window);
                    Console.WriteLine(clipboard ? "CLIPBOARD_OK" : "CLIPBOARD_ERROR");
                    bool first = RegisterHotKey(IntPtr.Zero, 1, 0x4000 | MOD1, KEY1);
                    bool second = RegisterHotKey(IntPtr.Zero, 2, 0x4000 | MOD2, KEY2);
                    bool wantsThird = KEY3 != 0;
                    bool third = wantsThird && RegisterHotKey(IntPtr.Zero, 3, 0x4000 | MOD3, KEY3);
                    Console.WriteLine(first ? "TOGGLE_OK" : "TOGGLE_ERROR");
                    Console.WriteLine(second ? "RESET_OK" : "RESET_ERROR");
                    Console.WriteLine(!wantsThird ? "VISIBILITY_UNSET" : third ? "VISIBILITY_OK" : "VISIBILITY_ERROR");
                    MSG msg;
                    while (GetMessage(out msg, IntPtr.Zero, 0, 0) > 0) {
                        if (msg.message == 0x0312) {
                            ulong id = msg.wParam.ToUInt64();
                            if (id == 1) Console.WriteLine("TOGGLE");
                            else if (id == 2) Console.WriteLine("RESET");
                            else if (id == 3) Console.WriteLine("VISIBILITY");
                        }
                        else { TranslateMessage(ref msg); DispatchMessage(ref msg); }
                    }
                    if (clipboard) RemoveClipboardFormatListener(window);
                    if (first) UnregisterHotKey(IntPtr.Zero, 1);
                    if (second) UnregisterHotKey(IntPtr.Zero, 2);
                    if (third) UnregisterHotKey(IntPtr.Zero, 3);
                }
            }
            '@
            Add-Type -TypeDefinition $source
            [McsrHotkey]::Run(PARENT_PID)
            """.replace("PARENT_PID", Long.toString(ProcessHandle.current().pid()))
                .replace("MOD1", Integer.toString(toggle.modifiers())).replace("KEY1", Integer.toString(toggle.key()))
                .replace("MOD2", Integer.toString(reset.modifiers())).replace("KEY2", Integer.toString(reset.key()))
                .replace("MOD3", Integer.toString(visibility == null ? 0 : visibility.modifiers()))
                .replace("KEY3", Integer.toString(visibility == null ? 0 : visibility.key()));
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
