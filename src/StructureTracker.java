/*
 * Copyright (C) 2026 2Mx
 * SPDX-License-Identifier: GPL-3.0-only
 */
/** Tracks the newest structure announcement until a coordinate message arrives or two seconds elapse. */
public final class StructureTracker {
    public enum Type { LAVA, BASTION, FORTRESS }
    private static final long TIMEOUT_NANOS = 2_000_000_000L;
    private Type pending;
    private long announcedAt;
    public void announce(Type type, long time, boolean enabled) {
        pending = enabled ? type : null;
        announcedAt = time;
    }
    public Type consume(long time) {
        Type result = pending;
        pending = null;
        if (result == null || time < announcedAt || time - announcedAt > TIMEOUT_NANOS) return null;
        return result;
    }
    public void clear() { pending = null; }
    public void disable(Type type) { if (pending == type) clear(); }
}
