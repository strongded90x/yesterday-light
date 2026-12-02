package studio.yesterday.light;

final class History {
    static final int WINDOW_MS = 8000;
    static final int SPACING_MS = 120;
    static final int CAPACITY = WINDOW_MS / SPACING_MS + 2;
    private final long[] times = new long[CAPACITY];
    private int next;
    private int size;

    int add(long now) {
        if (size > 0 && now - times[index(0)] < SPACING_MS) return -1;
        int slot = next;
        times[slot] = now;
        next = (next + 1) % CAPACITY;
        if (size < CAPACITY) size++;
        return slot;
    }

    int find(long requested, long now) {
        long target = Math.max(now - WINDOW_MS, requested);
        int oldestAllowed = -1;
        for (int i = 0; i < size; i++) {
            int slot = index(i);
            if (times[slot] < now - WINDOW_MS) break;
            oldestAllowed = slot;
            if (times[slot] <= target) return slot;
        }
        return oldestAllowed;
    }

    long time(int slot) {
        return times[slot];
    }

    long available(long now) {
        int slot = find(now - WINDOW_MS, now);
        return slot < 0 ? 0 : Math.min(WINDOW_MS, now - times[slot]);
    }

    void clear() {
        size = 0;
        next = 0;
    }

    private int index(int back) {
        return (next + CAPACITY - 1 - back) % CAPACITY;
    }

    static long heldTarget(long settledAt, long now, int delayMs) {
        long held = Math.max(0, now - settledAt - 300);
        return now - delayMs - held * 2;
    }
}
