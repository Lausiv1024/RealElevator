package net.lausiv1024.realelevator.core.control;

import net.lausiv1024.realelevator.core.motion.SpeedSpec;

/**
 * 運転の時間に関する値 [tick]。
 */
public final class OperationTiming {
    /** 普通仕様で戸が閉まって発車を決めてから、実際に動き始めるまでの遅れ（0.5秒）。 */
    public static final int START_DELAY_TICKS = 10;
    /** 行先ボタンの2度押しキャンセルで、応答灯の点いたボタンを2回続けて押したとみなす間隔の上限（0.5秒）。 */
    public static final int DOUBLE_PRESS_TICKS = 10;
    /** 休止で着床したとき、乗客が降りるまで戸を開けておく時間（10秒）。そのあと閉めて休止する。 */
    public static final int REST_DOOR_OPEN_TICKS = 200;
    /**
     * ランディングオープンで、着床の何tick前に戸を開き始めるか（0.75秒）。標準の減速曲線では残り約2px（実機の戸開区間75mmの1.5倍）。
     */
    public static final int LANDING_OPEN_TICKS = 15;

    private OperationTiming() {
    }

    /** 高速仕様（高速・超高速）は全閉と同時に起動する。 */
    public static int startDelayTicks(SpeedSpec speed) {
        return speed.isHighSpeed() ? 0 : START_DELAY_TICKS;
    }
}
