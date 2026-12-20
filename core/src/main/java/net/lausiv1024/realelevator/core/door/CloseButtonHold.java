package net.lausiv1024.realelevator.core.door;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 同じ人が同じ閉ボタンを押し続けた時間。ボタンを押し直したときは引き継がない。 */
public final class CloseButtonHold {
    public static final int HOLD_TICKS = 100;
    /** 4tick間隔の継続通知が途絶えたら、解放通知が届かなくてもビームを復帰させる。 */
    private static final int TIMEOUT_TICKS = 8;

    private record Press(int index, long start, long last) {
    }

    private final Map<UUID, Press> presses = new HashMap<>();

    public void press(UUID player, int index, long now) {
        presses.put(player, new Press(index, now, now));
    }

    /** 5秒以上の継続を確認したら、その人の長押しだけを残す。 */
    public boolean repeat(UUID player, int index, long now) {
        Press press = presses.get(player);
        if (press == null || press.index() != index || now - press.last() > TIMEOUT_TICKS) {
            return false;
        }
        boolean held = now - press.start() >= HOLD_TICKS;
        if (held) {
            presses.clear();
        }
        presses.put(player, new Press(index, press.start(), now));
        return held;
    }

    public void release(UUID player, int index) {
        Press press = presses.get(player);
        if (press != null && press.index() == index) {
            presses.remove(player);
        }
    }

    public boolean isHeld(long now) {
        if (presses.isEmpty()) {
            return false;
        }
        presses.values().removeIf(press -> now - press.last() > TIMEOUT_TICKS);
        return presses.values().stream().anyMatch(press -> press.last() - press.start() >= HOLD_TICKS);
    }

    public void clear() {
        presses.clear();
    }
}
