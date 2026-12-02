package studio.yesterday.light;

public final class HistoryCheck {
    public static void main(String[] args) {
        History history = new History();
        assert history.find(0, 0) == -1;
        assert history.add(1000) == 0;
        assert history.add(1010) == -1;
        int next = history.add(1120);
        assert history.find(1050, 1120) == 0;
        assert history.find(1120, 1120) == next;
        assert history.available(1120) == 120;

        long now = 1000;
        for (; now <= 22000; now += 120) history.add(now);
        now -= 120;
        assert history.available(now) == 7920;
        assert history.time(history.find(0, now)) == now - 7920;
        assert history.time(history.find(now - 2000, now)) == now - 2040;
        assert history.find(now, now + 9000) == -1;
        assert History.heldTarget(1000, 1200, 2000) == -800;
        assert History.heldTarget(1000, 2000, 2000) == -1400;
        history.clear();
        assert history.available(now) == 0;
        assert history.add(now) == 0;
        System.out.println("History and hold checks passed.");
    }
}
