package net.lausiv1024.realelevator.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import net.lausiv1024.realelevator.RealElevator;
import net.lausiv1024.realelevator.block.PowerReceiverBlock;
import net.lausiv1024.realelevator.block.PowerReceiverBlockEntity;
import net.lausiv1024.realelevator.core.announce.Announcement;
import net.lausiv1024.realelevator.core.announce.AnnouncementConfig;
import net.lausiv1024.realelevator.core.announce.ChimeType;
import net.lausiv1024.realelevator.core.announce.AnnouncementScript;
import net.lausiv1024.realelevator.core.car.Box;
import net.lausiv1024.realelevator.core.car.CarGeometry;
import net.lausiv1024.realelevator.core.car.CarModel;
import net.lausiv1024.realelevator.core.car.CarSpec;
import net.lausiv1024.realelevator.core.car.Entrance;
import net.lausiv1024.realelevator.core.control.CollectiveControl.PressResult;
import net.lausiv1024.realelevator.core.control.OperationTiming;
import net.lausiv1024.realelevator.core.control.TravelDirection;
import net.lausiv1024.realelevator.core.door.DoorController;
import net.lausiv1024.realelevator.core.door.DoorGeometry;
import net.lausiv1024.realelevator.core.door.DoorState;
import net.lausiv1024.realelevator.core.door.DoorTiming;
import net.lausiv1024.realelevator.core.motion.SpeedSpec;
import net.lausiv1024.realelevator.core.panel.ButtonLayout;
import net.lausiv1024.realelevator.core.panel.FixtureConfig;
import net.lausiv1024.realelevator.entity.ButtonHost;
import net.lausiv1024.realelevator.entity.CarTransport;
import net.lausiv1024.realelevator.entity.CarCollisions;
import net.lausiv1024.realelevator.entity.ConfigTags;
import net.lausiv1024.realelevator.entity.ElevatorCarEntity;
import net.lausiv1024.realelevator.entity.ElevatorGroups;
import net.lausiv1024.realelevator.entity.LandingDoorEntity;
import net.lausiv1024.realelevator.registry.ModBlocks;
import net.lausiv1024.realelevator.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * かご・扉・ボタンのサーバー側の動作確認。runGameTestServer で実行する。
 *
 * <p>空の 7×14×7 の空間に、かご（P-11、南向き）と各階の乗場の扉を置く。
 * 2階床のときは下階と7ブロック上の上階、3階床のときは4ブロックおき。
 */
@GameTestHolder(RealElevator.MODID)
@PrefixGameTestTemplate(false)
public class ElevatorCarGameTests {
    private static final String TEMPLATE = "empty_shaft";
    private static final BlockPos LOWER = new BlockPos(3, 2, 3);
    private static final int RISE = 7;
    private static final CarModel MODEL = CarModel.P11;
    /** バニラの衝突判定は面の手前にわずかなすき間を残すので、その分を許す。 */
    private static final double EPS = 1e-3;

    private record Elevator(ElevatorCarEntity car, List<LandingDoorEntity> landingDoors) {
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void carLandsExactlyOnUpperFloor(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        int upperY = helper.absolutePos(LOWER).getY() + RISE;
        helper.assertTrue(car.pressCarCall(1) == PressResult.REGISTERED, "the call should be registered");
        helper.assertTrue(car.pressCarCall(1) == PressResult.ALREADY_REGISTERED, "the same call should not be registered twice");
        helper.succeedWhen(() -> {
            helper.assertTrue(!car.isMoving() && car.getY() == upperY, "not landed yet: " + car.getY());
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void standingEntityRidesUp(GameTestHelper helper) {
        ridesTo(helper, SpeedSpec.NORMAL_HIGH, true);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void standingEntityRidesDown(GameTestHelper helper) {
        ridesTo(helper, SpeedSpec.NORMAL_HIGH, false);
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void standingEntityRidesUltraHighSpeed(GameTestHelper helper) {
        ridesTo(helper, SpeedSpec.ULTRA_HIGH, true);
    }

    /** かごの床に立たせた防具立てが、走行中も床から離れず、到着後も床の上にいること。 */
    private static void ridesTo(GameTestHelper helper, SpeedSpec speed, boolean up) {
        ElevatorCarEntity car = spawn(helper, up ? 0 : 1, speed, 0, RISE).car();
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY(), car.getZ());

        // 防具立てが床に落ち着いてから発車する
        helper.runAtTickTime(5, () -> helper.assertTrue(car.pressCarCall(up ? 1 : 0) == PressResult.REGISTERED, "not registered"));
        helper.onEachTick(() -> {
            double gap = stand.getY() - car.getY();
            if (helper.getTick() > 2 && Math.abs(gap) > 0.01) {
                helper.fail("left the floor by " + gap + " at tick " + helper.getTick(), stand);
            }
            // 加減速中も、tickの中間で乗客の視点とかごの床の間隔が変わらないこと。
            if (car.isMoving()) {
                double riderY = Mth.lerp(0.5, stand.yo, stand.getY());
                double renderGap = riderY - car.renderY(0.5F);
                if (Math.abs(renderGap) > 1e-7) {
                    helper.fail("rendered floor offset " + renderGap + " at tick " + helper.getTick(), stand);
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(!car.isMoving() && car.getY() == car.floors()[up ? 1 : 0], "not arrived yet");
            helper.assertTrue(Math.abs(stand.getY() - car.getY()) < EPS, "not on the floor: " + stand.getY() + " / " + car.getY());
            helper.assertTrue(stand.onGround(), "not on ground");
        });
    }

    /**
     * 高速で上昇中に、乗っている防具立てが床の中に入り込んでも（クライアントの時刻が飛んだときと同じ状況）、
     * 下へ抜けずに床の上へ戻る。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void entitySunkIntoTheFloorIsLiftedBack(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.HIGH, 0, RISE).car();
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY(), car.getZ());
        helper.runAtTickTime(5, () -> car.pressCarCall(1));
        AtomicBoolean pushed = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!pushed.get() && car.isMoving() && car.getY() > car.floors()[0] + 2) {
                pushed.set(true);
                stand.setPos(stand.getX(), car.getY() - 0.3, stand.getZ());
            } else if (pushed.get() && stand.getY() < car.getY() - 0.31) {
                helper.fail("fell through the floor: " + (stand.getY() - car.getY()), stand);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(pushed.get() && !car.isMoving(), "not arrived yet");
            helper.assertTrue(Math.abs(stand.getY() - car.getY()) < EPS, "not on the floor: " + (stand.getY() - car.getY()));
        });
    }

    /**
     * 上昇中、サーバーにあるプレイヤーの位置は通信の遅れの分だけかごの床より下に見える。
     * 1秒遅れた位置でも、浮遊時間を数えない（飛行でキックしない）対象になる。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void aLaggingRiderIsNotCountedAsFloating(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.HIGH, 0, RISE).car();
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.setNoGravity(true);
        helper.runAtTickTime(5, () -> car.pressCarCall(1));
        AtomicBoolean lagged = new AtomicBoolean();
        helper.onEachTick(() -> {
            double now = helper.getLevel().getGameTime();
            double laggingY = car.yAt(now - 20);
            stand.setPos(car.getX(), laggingY, car.getZ());
            if (car.isMoving() && car.getY() - laggingY > 1) {
                lagged.set(true);
            }
            if (!CarTransport.ridesLagging(stand)) {
                helper.fail("counted as floating " + (laggingY - car.getY()) + " below the floor", stand);
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(lagged.get() && !car.isMoving(), "not arrived yet"));
    }

    /** 閉まった戸越しにかごのボタンへの線は通らず、かごの中から、また乗場の側から乗場のボタンへの線は通る。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public static void buttonsCannotBeReachedThroughClosedDoors(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE);
        ElevatorCarEntity car = elevator.car();
        Vec3 button = car.buttonBox(indexOf(car.buttons(), ButtonLayout.Kind.OPEN, -1)).getCenter();
        Vec3 outward = Vec3.atLowerCornerOf(car.facing().getNormal());
        Vec3 inside = new Vec3(car.getX(), button.y, car.getZ());
        Vec3 landing = inside.add(outward.scale(4));
        helper.assertTrue(CarCollisions.isObstructed(helper.getLevel(), landing, button), "the closed door should block the line");
        helper.assertTrue(!CarCollisions.isObstructed(helper.getLevel(), inside, button), "the panel should be reachable from inside the car");

        LandingDoorEntity door = elevator.landingDoors().get(0);
        Vec3 hallButton = door.buttonBox(0).getCenter();
        helper.assertTrue(!CarCollisions.isObstructed(helper.getLevel(), hallButton.add(outward), hallButton), "the hall button should be reachable from the landing");
        helper.assertTrue(CarCollisions.isObstructed(helper.getLevel(), inside, hallButton), "the hall button should not be reachable from inside the closed car");
        helper.succeed();
    }

    /** 開延長ボタンは既定では付かず、設定でオンにすると付く。オフに戻すと、延長中でも延長をやめる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void openExtensionButtonFollowsTheSetting(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        helper.assertTrue(car.buttons().stream().noneMatch(b -> b.kind() == ButtonLayout.Kind.OPEN_EXTEND), "off by default");
        car.setFixtures(car.fixtures().withOpenExtension(true));
        car.pressButton(indexOf(car.buttons(), ButtonLayout.Kind.OPEN_EXTEND, -1));
        helper.assertTrue(car.isDoorExtended(), "the extension should be on");
        car.setFixtures(car.fixtures().withOpenExtension(false));
        helper.assertTrue(!car.isDoorExtended(), "turning it off should end the extension");
        helper.assertTrue(car.buttons().stream().noneMatch(b -> b.kind() == ButtonLayout.Kind.OPEN_EXTEND), "the button should be removed");
        helper.succeed();
    }

    /** 開延長ボタンを押すと戸を開けたままにし、閉ボタンで解除して閉める。ボタンの応答灯は延長中だけ点く。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void openExtensionKeepsTheDoorOpenUntilClosePressed(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        car.setFixtures(car.fixtures().withOpenExtension(true));
        int extend = indexOf(car.buttons(), ButtonLayout.Kind.OPEN_EXTEND, -1);
        int close = indexOf(car.buttons(), ButtonLayout.Kind.CLOSE, -1);
        car.pressButton(extend);
        helper.assertTrue(car.isDoorExtended() && car.isButtonLit(extend), "the extension should be on");
        helper.runAtTickTime(200, () -> {
            helper.assertTrue(car.doorState() == DoorState.OPEN && car.isDoorExtended(), "should stay open past the usual dwell");
            car.pressButton(close);
            helper.assertTrue(!car.isDoorExtended() && !car.isButtonLit(extend), "the close button should cancel the extension");
            helper.assertTrue(car.doorState() == DoorState.CLOSING, "should start closing");
            helper.succeed();
        });
    }

    /** かご内でしゃがんでいるプレイヤーがいると、開ボタンを押したものとして戸が開く。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void aSneakingRiderHoldsTheDoorOpen(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        Player rider = helper.makeMockPlayer(GameType.SURVIVAL);
        rider.moveTo(car.getX(), car.getY(), car.getZ());
        rider.setShiftKeyDown(true);
        helper.getLevel().addFreshEntity(rider);
        helper.succeedWhen(() -> {
            helper.assertTrue(car.doorState() != DoorState.CLOSED, "the door should open");
            rider.discard();
        });
    }

    /** 到着チャイムは、鳴り終わるまで乗場のボタンを押しても鳴らし直さない。鳴り終わったあとは鳴らす。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void chimeDoesNotOverlapWhenHallButtonIsMashed(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        car.setAnnouncements(new AnnouncementConfig(false, false, ChimeType.CHIME_1));
        car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
        long first = car.chimeEndTick();
        helper.assertTrue(first > helper.getLevel().getGameTime(), "the chime should ring");
        helper.runAfterDelay(5, () -> {
            car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
            helper.assertTrue(car.chimeEndTick() == first, "should not ring again while ringing");
        });
        helper.runAfterDelay(50, () -> {
            car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
            helper.assertTrue(car.chimeEndTick() > first, "should ring again after it ended");
            helper.succeed();
        });
    }

    /** チャイム3は4つ目の音までの間隔と最後の音の余韻の長さ（3.55秒）だけ、重ねて鳴らさない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void chimeThreeRingsLongerBeforeItCanRingAgain(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        car.setAnnouncements(new AnnouncementConfig(false, false, ChimeType.CHIME_3));
        car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
        long first = car.chimeEndTick();
        helper.assertTrue(first == helper.getLevel().getGameTime() + ChimeType.CHIME_3.ringTicks(), "chime 3 rings for 3.55 s");
        helper.runAfterDelay(66, () -> {
            car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
            helper.assertTrue(car.chimeEndTick() == first, "should still be ringing after 66 ticks");
            helper.succeed();
        });
    }

    /** チャイムの種類を選べるようになる前の保存（オン／オフ）は、オンならチャイム1、オフならなしとして読む。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 20)
    public static void oldChimeOnOffLoadsAsChimeOneOrNone(GameTestHelper helper) {
        CompoundTag on = new CompoundTag();
        on.putBoolean("Chime", true);
        CompoundTag off = new CompoundTag();
        off.putBoolean("Chime", false);
        helper.assertTrue(ConfigTags.readAnnouncements(on).chime() == ChimeType.CHIME_1, "on is chime 1");
        helper.assertTrue(ConfigTags.readAnnouncements(off).chime() == ChimeType.NONE, "off is none");
        helper.assertTrue(ConfigTags.readAnnouncements(new CompoundTag()).chime() == ChimeType.NONE, "missing is the default");
        AnnouncementConfig three = AnnouncementConfig.DEFAULT.withChime(ChimeType.CHIME_3);
        helper.assertTrue(ConfigTags.readAnnouncements(ConfigTags.writeAnnouncements(three)).equals(three), "the type round-trips");
        helper.succeed();
    }

    /**
     * かごのいる階の乗場ボタンを、戸が開いている間に連打しても、ランタンの点滅は始め直さず、行先方向のアナウンスも1回だけ。
     * 戸が閉まりきったあとに押せば、また点滅を始め、アナウンスも流す。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void mashingTheHallButtonDoesNotRestartTheLanternOrRepeatTheAnnouncement(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        car.setAnnouncements(new AnnouncementConfig(true, false, ChimeType.CHIME_1));
        car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
        long lantern = car.lanternStartTick();
        AtomicLong announced = new AtomicLong(Long.MIN_VALUE);
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(car.doorState() == DoorState.OPEN, "the door should be open: " + car.doorState());
            announced.set(car.directionAnnouncedTick());
            helper.assertTrue(announced.get() != Long.MIN_VALUE, "the direction should be announced once the door is open");
            for (int i = 0; i < 3; i++) {
                car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
            }
            helper.assertTrue(car.lanternStartTick() == lantern, "the lantern should keep blinking from the first press");
            helper.assertTrue(car.directionAnnouncedTick() == announced.get(), "the direction should not be announced again");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 60 && car.doorState() == DoorState.CLOSED, "not closed yet");
            car.pressHallCall(0, TravelDirection.UP, Entrance.FRONT, false);
            helper.assertTrue(car.lanternStartTick() > lantern, "pressing after the door closed should start the lantern again");
        });
    }

    /** 最上階に着いたら、呼びがなくても下りに反転し（方向灯とランタン）、戸が閉まって呼びがなければ消える。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void theTopFloorTurnsDownUntilTheDoorCloses(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        helper.runAtTickTime(5, () -> car.pressCarCall(1));
        AtomicBoolean opened = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!opened.get() && !car.isMoving() && car.doorState() == DoorState.OPEN && car.getY() > car.floors()[0] + 1) {
                opened.set(true);
                helper.assertTrue(car.indicatorDirection() == TravelDirection.DOWN, "should turn down at the top: " + car.indicatorDirection());
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(opened.get() && car.doorState() == DoorState.CLOSED, "not closed yet");
            helper.assertTrue(car.indicatorDirection() == TravelDirection.NONE, "should go dark without calls: " + car.indicatorDirection());
        });
    }

    /** 乗場のボタンを押したままのあいだは戸を開けておき、離してから乗場呼びの開放待機がたつと閉める。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void holdingTheHallButtonKeepsTheDoorOpen(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE);
        ElevatorCarEntity car = elevator.car();
        LandingDoorEntity door = elevator.landingDoors().get(0);
        int up = indexOf(door.buttons(), ButtonLayout.Kind.HALL_UP, 0);
        door.pressButton(up);
        // 開放待機（80tick）を大きく超えて押したままにする
        helper.onEachTick(() -> {
            if (helper.getTick() <= 200 && helper.getTick() % 4 == 0) {
                door.holdButton(up);
            }
            if (helper.getTick() > 60 && helper.getTick() <= 200) {
                helper.assertTrue(car.doorState() == DoorState.OPEN, "should stay open while held: " + car.doorState() + " at " + helper.getTick());
            }
        });
        helper.runAtTickTime(200 + 80 + 30, () -> {
            helper.assertTrue(car.doorState() != DoorState.OPEN, "should close after the dwell once released");
            helper.succeed();
        });
    }

    /** 止まっているかごの床にごく浅く入り込んだものは、衝突判定をすり抜けないよう、床の上へ戻す（プレイヤーが乗ったボートと同じ状況）。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void entitySlightlyInsideARestingFloorIsLiftedBack(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY() - 0.001, car.getZ());
        helper.succeedWhen(() -> helper.assertTrue(helper.getTick() > 5 && stand.getY() >= car.getY() - 1e-6 && stand.getY() < car.getY() + 0.01,
                "not back on the floor: " + (stand.getY() - car.getY())));
    }

    /** 走っているかごの床に合わせる面は、足にいちばん近い床の面で、遠すぎれば合わせない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void restingSurfaceIsTheNearestFloorOfTheMovingCar(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.HIGH, 0, RISE).car();
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.setNoGravity(true);
        car.pressCarCall(1);
        helper.succeedWhen(() -> {
            helper.assertTrue(car.isMoving() && car.getY() > car.floors()[0] + 1, "not moving yet");
            double now = helper.getLevel().getGameTime();
            stand.setPos(car.getX(), car.getY() - 0.2, car.getZ());
            helper.assertTrue(Math.abs(car.restingSurface(stand, now) - car.yAt(now)) < 1e-6, "should match the floor");
            stand.setPos(car.getX() + 100, car.getY(), car.getZ());
            helper.assertTrue(Double.isNaN(car.restingSurface(stand, now)), "should not match outside the car");
        });
    }

    /** 着床すると戸が開き、行先階の乗場の扉だけが一緒に開く。開放待機のあと閉じる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void doorsOpenOnArrivalTogetherWithThatLandingDoor(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE);
        ElevatorCarEntity car = elevator.car();
        LandingDoorEntity lowerDoor = elevator.landingDoors().get(0);
        LandingDoorEntity upperDoor = elevator.landingDoors().get(1);
        AtomicBoolean sawOpen = new AtomicBoolean();
        helper.assertTrue(car.pressCarCall(1) == PressResult.REGISTERED, "not registered");
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            double carDoor = car.doorFractionAt(now);
            if (car.isMoving() && carDoor > 0) {
                helper.fail("the door opened while moving");
            }
            if (lowerDoor.fractionAt(now) > 0) {
                helper.fail("the landing door of the other floor opened");
            }
            if (Math.abs(upperDoor.fractionAt(now) - carDoor) > 1e-9) {
                helper.fail("the landing door does not follow the car door");
            }
            if (car.doorState() == DoorState.OPEN) {
                sawOpen.set(true);
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(sawOpen.get() && car.doorState() == DoorState.CLOSED, "the door cycle is not finished"));
    }

    /** 戸が開いている間に呼びを受けても、全閉になるまで発車しない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void departureWaitsForDoorsToClose(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        int upperY = helper.absolutePos(LOWER).getY() + RISE;
        helper.assertTrue(car.pressHallCall(0, TravelDirection.UP) == PressResult.SERVED_HERE, "the door should open at the current floor");
        helper.assertTrue(car.pressCarCall(1) == PressResult.REGISTERED, "not registered");
        AtomicLong closedAt = new AtomicLong(-1);
        AtomicBoolean departed = new AtomicBoolean();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (car.isMoving() && car.doorState() != DoorState.CLOSED) {
                helper.fail("departed with the door " + car.doorState());
            }
            if (car.doorState() == DoorState.CLOSED && closedAt.get() < 0) {
                closedAt.set(now);
            }
            if (closedAt.get() >= 0 && !car.isMoving() && !departed.get()) {
                car.holdButton(indexOf(car.buttons(), ButtonLayout.Kind.OPEN, -1));
                helper.assertTrue(!car.openDoorForWheelchair() && !car.extendDoor(Entrance.FRONT), "open accepted during start delay");
                helper.assertTrue(car.pressCarCall(0) == PressResult.INVALID, "current floor reopened the doors");
                helper.assertTrue(car.pressHallCall(0, TravelDirection.UP) == PressResult.INVALID, "hall call reopened the doors");
                helper.assertTrue(car.doorState() == DoorState.CLOSED, "door reopened during start delay");
            }
            if (car.isMoving() && !departed.getAndSet(true)) {
                // 戸が閉まってから少し遅れて動き始める
                helper.assertTrue(now - closedAt.get() == OperationTiming.START_DELAY_TICKS,
                        "departed " + (now - closedAt.get()) + " ticks after the door closed");
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(car.getY() == upperY && !car.isMoving(), "not arrived yet"));
    }

    /** 高速・超高速では全閉になったtickに発車する。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void highSpeedDepartsAsSoonAsDoorsClose(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity high = spawnGroupCar(helper, x - 4, 0, SpeedSpec.HIGH, 0, RISE);
        ElevatorCarEntity ultra = spawnGroupCar(helper, x + 4, 0, SpeedSpec.ULTRA_HIGH, 0, RISE);
        for (ElevatorCarEntity car : List.of(high, ultra)) {
            car.pressHallCall(0, TravelDirection.UP);
            car.pressCarCall(1);
        }
        helper.onEachTick(() -> {
            for (ElevatorCarEntity car : List.of(high, ultra)) {
                helper.assertTrue(car.isMoving() == (car.doorState() == DoorState.CLOSED), "wrong departure tick: " + car.speed());
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(high.isMoving() && ultra.isMoving(), "not departed yet"));
    }

    /** 閉まりかけの戸に物が触れると開き直し、取り除くと閉じる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void safetyShoeReopensClosingDoors(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        helper.assertTrue(car.pressCarCall(0) == PressResult.SERVED_HERE, "the door should open");

        // 戸が全開になってから、かごの戸に触れるがビームの検知領域には入らない位置（かごの中、戸のすぐ内側）に防具立てを置く
        double doorZ = CarGeometry.entrance(MODEL).maxZ() - 0.2;
        helper.assertTrue(doorZ + 0.25 < DoorGeometry.beamZone(CarSpec.of(MODEL)).minZ(), "the stand should stay out of the beam");
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY() + 3, car.getZ() - 2);
        helper.runAtTickTime(45, () -> stand.moveTo(car.getX(), car.getY(), car.getZ() + doorZ));

        AtomicBoolean sawClosing = new AtomicBoolean();
        AtomicBoolean reversed = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (car.doorState() == DoorState.CLOSED && !reversed.get() && helper.getTick() > 45) {
                helper.fail("closed on the obstacle");
            }
            if (car.doorState() == DoorState.CLOSING) {
                sawClosing.set(true);
            } else if (sawClosing.get() && car.doorState() == DoorState.OPENING && !reversed.get()) {
                reversed.set(true);
                stand.discard();
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(reversed.get() && car.doorState() == DoorState.CLOSED, "not reversed and closed yet"));
    }

    /** 多光軸ビーム：閉まり始めてから出入口の真ん中に入ると、戸が触れる前（閉まり始めてすぐ）に開き直す。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void beamSensorReopensBeforeTheDoorsTouch(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        helper.assertTrue(car.pressCarCall(0) == PressResult.SERVED_HERE, "the door should open");
        Box beam = DoorGeometry.beamZone(CarSpec.of(MODEL));
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY() + 3, car.getZ() - 2);

        AtomicBoolean entered = new AtomicBoolean();
        AtomicBoolean reversed = new AtomicBoolean();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (!entered.get() && car.doorState() == DoorState.CLOSING) {
                entered.set(true);
                stand.moveTo(car.getX(), car.getY(), car.getZ() + (beam.minZ() + beam.maxZ()) / 2);
            } else if (entered.get() && !reversed.get() && car.doorState() == DoorState.OPENING) {
                reversed.set(true);
                helper.assertTrue(car.doorFractionAt(now) > 0.9, "should reopen before the doors reach the middle: " + car.doorFractionAt(now));
                stand.discard();
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(reversed.get() && car.doorState() == DoorState.CLOSED, "not reversed and closed yet"));
    }

    /**
     * 開ききっているあいだに多光軸ビームが人を検知していると、待機時間がたっても閉めず、戸閉アナウンスも流さない。
     * いなくなってから待機時間と戸閉アナウンスの時間がたつと閉め始める。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void beamSensorHoldsTheOpenDoor(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        helper.assertTrue(car.pressCarCall(0) == PressResult.SERVED_HERE, "the door should open");
        Box beam = DoorGeometry.beamZone(CarSpec.of(MODEL));
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY(), car.getZ() + (beam.minZ() + beam.maxZ()) / 2);
        AtomicLong leftAt = new AtomicLong(-1);
        helper.runAtTickTime(200, () -> {
            helper.assertTrue(car.doorState() == DoorState.OPEN, "the door should stay open while someone is in the doorway");
            helper.assertTrue(car.recentAnnouncements().stream().noneMatch(a -> a.type() == Announcement.Type.DOOR_CLOSE),
                    "the close announcement should not play");
            stand.discard();
            leftAt.set(helper.getLevel().getGameTime());
        });
        AtomicLong closingAt = new AtomicLong(-1);
        helper.onEachTick(() -> {
            if (closingAt.get() < 0 && car.doorState() == DoorState.CLOSING) {
                closingAt.set(helper.getLevel().getGameTime());
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(closingAt.get() >= 0, "not closing yet");
            long waited = closingAt.get() - leftAt.get();
            long expected = DoorTiming.STANDARD.carDwellTicks() + AnnouncementScript.DOOR_CLOSE_WAIT_TICKS;
            helper.assertTrue(Math.abs(waited - expected) <= 1, "closed " + waited + " ticks after leaving");
        });
    }

    /** ビームがすでに遮られていれば、閉ボタンを連打しても反転は発生しない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 250)
    public static void tappingCloseAgainstABlockedBeamDoesNotStartNudging(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressCarCall(0);
        blockBeam(helper, car);
        int close = indexOf(car.buttons(), ButtonLayout.Kind.CLOSE, -1);
        UUID player = UUID.randomUUID();
        helper.onEachTick(() -> {
            if (helper.getTick() >= 50 && helper.getTick() % 4 == 0) {
                car.pressButton(close, player);
                car.releaseButton(close, player);
            }
        });
        helper.runAtTickTime(180, () -> {
            helper.assertTrue(!car.isNudging() && car.doorState() == DoorState.OPEN, "repeated taps started closing");
            helper.assertTrue(car.recentAnnouncements().stream().noneMatch(a -> a.type() == Announcement.Type.DOOR_CLOSE),
                    "announced closing despite the blocked beam");
            helper.succeed();
        });
    }

    private static ArmorStand blockBeam(GameTestHelper helper, ElevatorCarEntity car) {
        Box beam = DoorGeometry.beamZone(car.spec());
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY(), car.getZ() + (beam.minZ() + beam.maxZ()) / 2);
        return stand;
    }

    /** 閉ボタンを押し始めてから5秒後、まだビームが遮られていても低速で閉め始める。 */
    private static void holdCloseAgainstBeam(GameTestHelper helper, ElevatorCarEntity car, int close, UUID player, int until) {
        helper.assertTrue(ButtonHost.isHoldable(car.buttons().get(close)), "close button must send repeat events");
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick == 50) {
                car.pressButton(close, player);
            } else if (tick > 50 && tick <= until && (tick - 50) % 4 == 0) {
                car.holdButton(close, player);
            }
            if (tick >= 50 && tick < 150) {
                helper.assertTrue(car.doorState() == DoorState.OPEN && !car.isNudging(), "closed before five seconds");
            }
            if (tick == 151) {
                helper.assertTrue(car.doorState() == DoorState.CLOSING && car.isNudging(), "low-speed close did not start");
                car.openDoor(Entrance.FRONT);
                car.pressHallCall(0, TravelDirection.UP);
                helper.assertTrue(car.doorState() == DoorState.CLOSING, "open request interrupted low-speed close");
            }
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 250)
    public static void releasingCloseWithBeamBlockedStopsBuzzerAndReopens(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressCarCall(0);
        blockBeam(helper, car);
        int close = indexOf(car.buttons(), ButtonLayout.Kind.CLOSE, -1);
        UUID player = UUID.randomUUID();
        holdCloseAgainstBeam(helper, car, close, player, 170);
        helper.runAtTickTime(171, () -> {
            car.releaseButton(close, player);
            helper.assertTrue(!car.isNudging() && car.doorState() == DoorState.OPENING, "release did not stop and reverse");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void releasedCloseFinishesSlowlyWithClearBeam(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressCarCall(0);
        ArmorStand stand = blockBeam(helper, car);
        int close = indexOf(car.buttons(), ButtonLayout.Kind.CLOSE, -1);
        UUID player = UUID.randomUUID();
        holdCloseAgainstBeam(helper, car, close, player, 158);
        helper.runAtTickTime(159, () -> {
            stand.discard();
            car.releaseButton(close, player);
        });
        helper.runAtTickTime(249, () -> helper.assertTrue(car.isNudging() && car.doorState() == DoorState.CLOSING,
                "low-speed close ended early"));
        helper.runAtTickTime(251, () -> {
            helper.assertTrue(!car.isNudging() && car.doorState() == DoorState.CLOSED, "buzzer did not stop at full close");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 250)
    public static void releasedCloseKeepsLowSpeedUntilBeamIsBlockedAgain(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.setFixtures(car.fixtures().withWheelchairPanel(true));
        car.pressCarCall(0);
        ArmorStand stand = blockBeam(helper, car);
        int close = wheelchairIndexOf(car.buttons(), ButtonLayout.Kind.CLOSE, -1);
        UUID player = UUID.randomUUID();
        holdCloseAgainstBeam(helper, car, close, player, 158);
        helper.runAtTickTime(159, () -> {
            stand.discard();
            car.releaseButton(close, player);
        });
        helper.runAtTickTime(200, () -> {
            helper.assertTrue(car.isNudging() && Math.abs(car.doorFractionAt(helper.getLevel().getGameTime()) - 0.5) < EPS,
                    "should still be closing slowly after release");
            blockBeam(helper, car);
        });
        helper.runAtTickTime(202, () -> {
            helper.assertTrue(!car.isNudging() && car.doorState() == DoorState.OPENING, "beam did not resume after release");
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void safetyShoeCancelsHeldCloseUntilANewPress(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressCarCall(0);
        blockBeam(helper, car);
        int close = indexOf(car.buttons(), ButtonLayout.Kind.CLOSE, -1);
        holdCloseAgainstBeam(helper, car, close, UUID.randomUUID(), 350);
        // 出入口の中央でビームだけを遮っているうちは閉まり、戸板が触れたときに反転する。
        helper.runAtTickTime(190, () -> helper.assertTrue(car.isNudging() && car.doorState() == DoorState.CLOSING,
                "beam stopped the doors while held"));
        AtomicBoolean reversed = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (helper.getTick() > 190 && car.doorState() == DoorState.OPENING) {
                helper.assertTrue(!car.isNudging(), "buzzer still active after shoe contact");
                reversed.set(true);
            }
        });
        helper.runAtTickTime(350, () -> {
            helper.assertTrue(reversed.get(), "safety shoe did not interrupt held close");
            helper.assertTrue(!car.isNudging() && car.doorState() == DoorState.OPEN, "held close restarted without a new press");
            helper.succeed();
        });
    }

    /**
     * ナッジング：閉まりかけの戸が5回続けて反転すると、低速で閉め続ける。セーフティシューでは開き直すが、開ききるとすぐ閉め始め、
     * 開ボタンは効かない。物がなくなると、閉まりきってナッジングが終わる。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 2400)
    public static void fiveReversalsStartNudging(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        helper.assertTrue(car.pressCarCall(0) == PressResult.SERVED_HERE, "the door should open");
        // かごの戸に触れるが、ビームの検知領域には入らない位置
        double doorZ = CarGeometry.entrance(MODEL).maxZ() - 0.2;
        ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, LOWER);
        stand.moveTo(car.getX(), car.getY(), car.getZ() + doorZ);
        int open = indexOf(car.buttons(), ButtonLayout.Kind.OPEN, -1);

        AtomicInteger reversals = new AtomicInteger();
        AtomicBoolean wasClosing = new AtomicBoolean();
        AtomicLong nudgeClosingAt = new AtomicLong(-1);
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            DoorState state = car.doorState();
            if (wasClosing.get() && state == DoorState.OPENING) {
                reversals.incrementAndGet();
                if (reversals.get() < DoorController.NUDGE_REVERSALS) {
                    helper.assertTrue(!car.isNudging(), "nudging too early after " + reversals.get() + " reversals");
                } else {
                    // 5回目の反転では、まず普通に開き直し、開ききってからナッジングに入る
                    helper.assertTrue(!car.isNudging(), "nudging should wait until the doors have reopened");
                }
            }
            if (car.isNudging() && state == DoorState.CLOSING) {
                if (stand.isAlive()) {
                    // 開ボタンは効かない。ナッジング中の閉動作を一度見たら、物を取り除く
                    car.pressButton(open);
                    helper.assertTrue(car.doorState() == DoorState.CLOSING, "the open button should be ignored while nudging");
                    stand.discard();
                    nudgeClosingAt.set(now);
                }
            }
            if (state == DoorState.CLOSED && reversals.get() > 0 && reversals.get() < DoorController.NUDGE_REVERSALS) {
                helper.fail("closed before nudging");
            }
            wasClosing.set(state == DoorState.CLOSING);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(nudgeClosingAt.get() >= 0 && car.doorState() == DoorState.CLOSED, "not closed by nudging yet");
            helper.assertTrue(!car.isNudging(), "nudging should end once closed");
        });
    }

    /** ナッジング：開ボタンを押し続けて60秒たつと、低速で閉め始め、開ボタンは効かなくなる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 1800)
    public static void sixtySecondsOpenStartNudging(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        int open = indexOf(car.buttons(), ButtonLayout.Kind.OPEN, -1);
        car.pressButton(open);
        car.pressCarCall(1);
        long openedAt = helper.getLevel().getGameTime();
        AtomicLong nudgedAt = new AtomicLong(-1);
        AtomicLong closedAt = new AtomicLong(-1);
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (nudgedAt.get() < 0 && car.isNudging()) {
                nudgedAt.set(now);
                helper.assertTrue(car.doorState() == DoorState.CLOSING, "nudging should start closing");
            }
            if (nudgedAt.get() >= 0 && closedAt.get() < 0 && car.doorState() == DoorState.CLOSED) {
                closedAt.set(now);
            }
            if ((now - openedAt) % 4 == 0) {
                // 強制戸閉から全閉後の発車待ちまで、開ボタンを押し続ける。
                car.holdButton(open);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(closedAt.get() >= 0, "not closed yet: nudged at " + nudgedAt.get() + ", opened at " + openedAt
                    + ", state " + car.doorState() + ", nudging " + car.isNudging() + ", now " + helper.getLevel().getGameTime());
            long waited = nudgedAt.get() - openedAt;
            helper.assertTrue(Math.abs(waited - DoorController.NUDGE_OPEN_TICKS) <= 2, "nudging started after " + waited + " ticks");
            long closing = closedAt.get() - nudgedAt.get();
            helper.assertTrue(Math.abs(closing - DoorController.NUDGE_CLOSE_TICKS) <= 2, "closing took " + closing + " ticks");
            helper.assertTrue(car.isMoving(), "held open button prevented departure after nudging");
        });
    }

    /**
     * 乗合全自動：1階から、2階の下り呼びと3階のかご呼びを登録すると、上昇中は2階を通過して3階に止まり、
     * 反転して2階に止まる。応えた呼びの応答灯は消える。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200)
    public static void collectiveControlServesCallsInTravelOrder(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.HIGH, 0, 4, 8).car();
        helper.assertTrue(car.pressHallCall(1, TravelDirection.DOWN) == PressResult.REGISTERED, "hall call not registered");
        helper.assertTrue(car.pressCarCall(2) == PressResult.REGISTERED, "car call not registered");
        helper.assertTrue(car.isHallCallLit(1, TravelDirection.DOWN) && car.isCarCallLit(2), "lamps should be lit");

        List<Integer> stops = new ArrayList<>();
        AtomicBoolean wasClosed = new AtomicBoolean(true);
        helper.onEachTick(() -> {
            boolean closed = car.doorState() == DoorState.CLOSED;
            if (wasClosed.get() && !closed) {
                stops.add(car.floorIndexAt(car.getY()));
            }
            wasClosed.set(closed);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(stops.equals(List.of(2, 1)), "stops so far: " + stops);
            helper.assertTrue(!car.isHallCallLit(1, TravelDirection.DOWN) && !car.isCarCallLit(2), "lamps should be off");
        });
    }

    /** 走行中に途中の階で呼ばれても、減速が間に合えばその階に止まる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200)
    public static void stopsOnTheWayWhenThereIsRoomToBrake(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        car.pressCarCall(2);
        helper.runAtTickTime(OperationTiming.START_DELAY_TICKS + 5, () -> {
            helper.assertTrue(car.isMoving(), "should have departed");
            helper.assertTrue(car.pressHallCall(1, TravelDirection.UP) == PressResult.REGISTERED, "not registered");
        });
        List<Integer> stops = recordStops(helper, car);
        helper.succeedWhen(() -> helper.assertTrue(stops.equals(List.of(1, 2)), "stops so far: " + stops));
    }

    /** 減速が間に合わない位置で呼ばれたら通過し、あとで戻って応える。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200)
    public static void passesAFloorWhenItIsTooLateToBrake(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        double secondFloorY = car.floors()[1];
        car.pressCarCall(2);
        AtomicBoolean called = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!called.get() && car.getY() >= secondFloorY - 0.5) {
                called.set(true);
                helper.assertTrue(car.pressHallCall(1, TravelDirection.UP) == PressResult.REGISTERED, "not registered");
            }
        });
        List<Integer> stops = recordStops(helper, car);
        helper.succeedWhen(() -> helper.assertTrue(stops.equals(List.of(2, 1)), "stops so far: " + stops));
    }

    /** 階床表示は、走行中は進行方向の矢印と通過中の階を出し、呼びがなくなると矢印を消す。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200)
    public static void indicatorFollowsTheCar(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        helper.assertTrue(car.indicatorDirection() == TravelDirection.NONE, "no arrow while idle");
        car.pressCarCall(2);
        List<Integer> shown = new ArrayList<>();
        AtomicBoolean arrived = new AtomicBoolean();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            int floor = car.indicatorFloor(now);
            if (shown.isEmpty() || shown.get(shown.size() - 1) != floor) {
                shown.add(floor);
            }
            if (car.isMoving() && car.indicatorDirection() != TravelDirection.UP) {
                helper.fail("the arrow should point up while moving up");
            }
            if (!car.isMoving() && car.doorState() != DoorState.CLOSED) {
                arrived.set(true);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(arrived.get() && car.doorState() == DoorState.CLOSED, "the door cycle is not finished");
            helper.assertTrue(shown.equals(List.of(0, 1, 2)), "shown floors: " + shown);
            helper.assertTrue(car.indicatorDirection() == TravelDirection.NONE, "the arrow should disappear");
            helper.assertTrue(car.floorLabel(2).equals("3"), "labels count from 1");
        });
    }

    /** 方向の決まっていないかごが止まっている階で乗場ボタンを押すと、その時点で矢印が出る。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void hallCallAtTheStoppedFloorShowsTheArrowImmediately(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        helper.assertTrue(car.indicatorDirection() == TravelDirection.NONE, "no arrow while idle");
        helper.assertTrue(car.pressHallCall(0, TravelDirection.UP) == PressResult.SERVED_HERE, "the door should open");
        helper.assertTrue(car.indicatorDirection() == TravelDirection.UP, "the arrow should point up right away");
        helper.assertTrue(car.syncedIndicatorDirection() == TravelDirection.UP, "the direction should be sent to clients");
        helper.succeed();
    }

    /** 操作盤を両側にすると左側のボタンでも呼べ、配置を変えても登録済みの呼びは消えない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void bothPanelsWorkAndConfigChangesKeepCalls(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        car.pressCarCall(2);
        int rightOnly = car.buttons().size();
        car.setFixtures(car.fixtures().withPanelSides(FixtureConfig.PanelSides.BOTH));
        helper.assertTrue(car.buttons().size() == rightOnly * 2, "the left panel should be added");
        helper.assertTrue(car.isCarCallLit(2), "registered calls should survive a config change");

        // 左側の操作盤の2階のボタン
        int leftSecondFloor = -1;
        for (int i = rightOnly; i < car.buttons().size(); i++) {
            if (car.buttons().get(i).kind() == ButtonLayout.Kind.CAR_CALL && car.buttons().get(i).floor() == 1) {
                leftSecondFloor = i;
            }
        }
        helper.assertTrue(leftSecondFloor >= 0, "no left button for the 2nd floor");
        car.pressButton(leftSecondFloor);
        helper.assertTrue(car.isCarCallLit(1) && car.isButtonLit(leftSecondFloor) && car.isButtonLit(indexOf(car.buttons(), ButtonLayout.Kind.CAR_CALL, 1)),
                "both panels should light up");
        helper.succeed();
    }

    /**
     * ホールランタンは、到着チャイムが鳴ってから扉が閉まるまで、中間階では進行方向の段、最上階では両方の段が点く。
     * 行先でもなく、かごがいない階は点かない。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200)
    public static void hallLanternLightsWhileTheDoorIsOpen(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8);
        ElevatorCarEntity car = elevator.car();
        LandingDoorEntity middle = elevator.landingDoors().get(1);
        LandingDoorEntity top = elevator.landingDoors().get(2);
        car.pressHallCall(1, TravelDirection.UP);
        AtomicBoolean sawMiddle = new AtomicBoolean();
        AtomicBoolean sawMiddleBeforeArrival = new AtomicBoolean();
        AtomicBoolean pressed = new AtomicBoolean();
        AtomicBoolean sawTop = new AtomicBoolean();
        helper.onEachTick(() -> {
            for (LandingDoorEntity door : elevator.landingDoors()) {
                boolean here = door.isCarHere() && car.doorState() != DoorState.CLOSED;
                boolean approaching = car.isMoving() && car.announcedFloor() == door.floorIndex();
                if (!here && !approaching && !door.litLanternSections().isEmpty()) {
                    helper.fail("a lantern lit on a floor the car is neither at nor arriving at", door);
                }
            }
            if (!middle.litLanternSections().isEmpty()) {
                helper.assertTrue(middle.litLanternSections().equals(Set.of(TravelDirection.UP)), "middle: " + middle.litLanternSections());
                sawMiddle.set(true);
                if (car.isMoving()) {
                    sawMiddleBeforeArrival.set(true);
                } else if (!pressed.getAndSet(true)) {
                    // 乗った人が最上階を押した
                    car.pressCarCall(2);
                }
            }
            if (!top.litLanternSections().isEmpty()) {
                helper.assertTrue(top.litLanternSections().equals(Set.of(TravelDirection.UP, TravelDirection.DOWN)), "top: " + top.litLanternSections());
                sawTop.set(true);
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(sawMiddle.get() && sawMiddleBeforeArrival.get() && sawTop.get()
                && car.doorState() == DoorState.CLOSED, "not finished yet"));
    }

    /**
     * 到着チャイムは走行中、到着が確定した時点（途中階で呼ばれても止まれなくなった時点）で鳴る。
     * その後に途中階で呼ばれても止まらない。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200)
    public static void arrivalIsAnnouncedOnceItCannotChange(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        car.pressCarCall(2);
        AtomicBoolean announced = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!announced.get() && car.isArrivalAnnounced()) {
                announced.set(true);
                helper.assertTrue(car.isMoving(), "should be announced before arriving");
                // 発車直後（まだ止まれるうち）には鳴らない
                helper.assertTrue(car.getY() > car.floors()[0], "announced before departing");
                car.pressHallCall(1, TravelDirection.UP);
            }
        });
        List<Integer> stops = recordStops(helper, car);
        helper.succeedWhen(() -> helper.assertTrue(announced.get() && stops.equals(List.of(2, 1)), "stops so far: " + stops));
    }

    /** 6秒より長い走行では、到着チャイムは到着の6秒前に鳴る（隣の階なので発車時点で確定しているが、それより待つ）。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void longTripAnnouncesSixSecondsBeforeArrival(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_LOW, 0, RISE).car();
        car.pressCarCall(1);
        int upperY = car.floors()[1];
        AtomicLong departedAt = new AtomicLong(-1);
        AtomicLong announcedAt = new AtomicLong(-1);
        AtomicLong arrivedAt = new AtomicLong(-1);
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (departedAt.get() < 0 && car.isMoving()) {
                departedAt.set(now);
            }
            if (announcedAt.get() < 0 && car.isArrivalAnnounced()) {
                announcedAt.set(now);
            }
            if (arrivedAt.get() < 0 && car.getY() == upperY) {
                arrivedAt.set(now);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(arrivedAt.get() >= 0 && announcedAt.get() >= 0, "not arrived yet");
            long lead = arrivedAt.get() - announcedAt.get();
            helper.assertTrue(announcedAt.get() > departedAt.get(), "should wait after departing");
            helper.assertTrue(lead >= 119 && lead <= 121, "announced " + lead + " ticks before arriving");
        });
    }

    /** 自動で閉めるときは、戸閉アナウンスの時間だけ待ってから閉め始める。設定で切ると待たない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void automaticClosingWaitsForTheCloseAnnouncement(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        ElevatorCarEntity quiet = spawnCarOnly(helper, helper.absolutePos(LOWER).getX() + 3.5);
        quiet.setAnnouncements(quiet.announcements().withDoorClose(false));
        car.pressCarCall(0);
        quiet.pressCarCall(0);
        AtomicLong openedAt = new AtomicLong(-1);
        AtomicLong closingAt = new AtomicLong(-1);
        AtomicLong quietClosingAt = new AtomicLong(-1);
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (openedAt.get() < 0 && car.doorState() == DoorState.OPEN) {
                openedAt.set(now);
            }
            if (closingAt.get() < 0 && car.doorState() == DoorState.CLOSING) {
                closingAt.set(now);
            }
            if (quietClosingAt.get() < 0 && quiet.doorState() == DoorState.CLOSING) {
                quietClosingAt.set(now);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(closingAt.get() >= 0 && quietClosingAt.get() >= 0, "not closing yet");
            long dwell = DoorTiming.STANDARD.carDwellTicks();
            long waited = closingAt.get() - openedAt.get();
            helper.assertTrue(waited == dwell + AnnouncementScript.DOOR_CLOSE_WAIT_TICKS, "closed after " + waited + " ticks");
            helper.assertTrue(quietClosingAt.get() - openedAt.get() == dwell, "without the announcement it should not wait");
        });
    }

    /** 閉ボタンでは、戸閉アナウンスを待たずにすぐ閉め始める。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void closeButtonDoesNotWaitForTheAnnouncement(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressHallCall(0, TravelDirection.UP);
        AtomicBoolean pressed = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!pressed.get() && car.doorState() == DoorState.OPEN) {
                pressed.set(true);
                helper.assertTrue(car.closeDoor(), "the close button should work");
                helper.assertTrue(car.doorState() == DoorState.CLOSING, "should start closing right away");
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(pressed.get() && car.doorState() == DoorState.CLOSED, "not closed yet"));
    }

    /** 自動で閉めるときの戸閉アナウンスが流れているあいだに閉ボタンを押しても、戸閉アナウンスを流し直さない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void closeButtonDuringTheCloseAnnouncementDoesNotRepeatIt(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressCarCall(0);
        AtomicBoolean pressed = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!pressed.get() && car.doorState() == DoorState.OPEN && car.recentAnnouncements().stream()
                    .anyMatch(a -> a.type() == Announcement.Type.DOOR_CLOSE)) {
                pressed.set(true);
                helper.assertTrue(car.closeDoor(), "the close button should still close the door");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(pressed.get() && car.doorState() == DoorState.CLOSED, "not closed yet");
            long closes = car.recentAnnouncements().stream().filter(a -> a.type() == Announcement.Type.DOOR_CLOSE).count();
            helper.assertTrue(closes == 1, "the close announcement should play once: " + closes);
        });
    }

    /** 群管理のための、扉なしのかご。停止階は floors（下階からの高さ）で、start 番目の階に置く。 */
    private static ElevatorCarEntity spawnGroupCar(GameTestHelper helper, double x, int start, int... rises) {
        return spawnGroupCar(helper, x, start, SpeedSpec.NORMAL_HIGH, rises);
    }

    private static ElevatorCarEntity spawnGroupCar(GameTestHelper helper, double x, int start, SpeedSpec speed, int... rises) {
        BlockPos lower = helper.absolutePos(LOWER);
        int[] floors = new int[rises.length];
        for (int i = 0; i < rises.length; i++) {
            floors[i] = lower.getY() + rises[i];
        }
        ElevatorCarEntity car = ModEntities.ELEVATOR_CAR.get().create(helper.getLevel());
        if (car == null) {
            throw new IllegalStateException("failed to create the car");
        }
        car.moveTo(x, floors[start], lower.getZ() + 0.5, 0, 0);
        car.setup(MODEL, Direction.SOUTH, floors, speed);
        helper.getLevel().addFreshEntity(car);
        return car;
    }

    /** 別の乗場で押しても、同じ高さ・向きで戸を開けているかごが優先される。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 450)
    public static void groupReopensTheArrivedCarUntilEightyPercentClosed(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity arrived = spawnGroupCar(helper, x - 4, 1, 0, 4, 8);
        ElevatorCarEntity idle = spawnGroupCar(helper, x + 4, 0, 4, 8);
        ElevatorGroups.join(arrived, idle);
        arrived.pressHallCall(1, TravelDirection.UP);
        AtomicBoolean reopened = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (arrived.doorState() == DoorState.OPEN) {
                if (!reopened.get()) {
                    ElevatorGroups.pressHallCall(idle, 0, TravelDirection.UP, Entrance.FRONT, false);
                    helper.assertTrue(idle.doorState() == DoorState.CLOSED, "idle car opened while another car was boarding");
                }
                arrived.closeDoor();
            } else if (arrived.doorState() == DoorState.CLOSING && !reopened.get()) {
                double fraction = arrived.doorFractionAt(helper.getLevel().getGameTime());
                if (fraction <= 0.25) {
                    helper.assertTrue(fraction >= 0.2, "missed the reopening window");
                    ElevatorGroups.pressHallCall(idle, 0, TravelDirection.UP, Entrance.FRONT, false);
                    helper.assertTrue(arrived.doorState() == DoorState.OPENING && idle.doorState() == DoorState.CLOSED,
                            "same-direction call did not reopen the arrived car");
                    reopened.set(true);
                }
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(reopened.get() && arrived.doorState() == DoorState.CLOSING
                    && arrived.doorFractionAt(helper.getLevel().getGameTime()) < 0.2, "not past the threshold yet");
            ElevatorGroups.pressHallCall(idle, 0, TravelDirection.UP, Entrance.FRONT, false);
            helper.assertTrue(idle.doorState() == DoorState.OPENING && arrived.doorState() == DoorState.CLOSING,
                    "normal dispatch should resume after 80% closed");
        });
    }

    /** ランディングオープンで最上階に着いた機は下りに反転する。隣の乗場で押し続けてもこの機を開けておく。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 450)
    public static void groupCanBoardDuringLandingOpenAndHoldFromAnotherLanding(GameTestHelper helper) {
        Elevator idle = spawn(helper, 1, SpeedSpec.NORMAL_LOW, 0, RISE);
        LandingDoorEntity landing = idle.landingDoors().get(1);
        int down = indexOf(landing.buttons(), ButtonLayout.Kind.HALL_DOWN, 1);
        ElevatorCarEntity arriving = spawnGroupCar(helper, idle.car().getX() + 5, 0, 0, RISE);
        ElevatorGroups.join(arriving, idle.car());
        arriving.setLandingOpen(true);
        arriving.pressCarCall(1);
        AtomicLong pressed = new AtomicLong(-1);
        helper.onEachTick(() -> {
            if (pressed.get() < 0 && arriving.doorState() == DoorState.OPENING) {
                helper.assertTrue(arriving.isMoving(), "expected landing open");
                landing.pressButton(down);
                pressed.set(helper.getTick());
            }
            if (pressed.get() >= 0 && helper.getTick() % 4 == 0) {
                landing.holdButton(down);
                helper.assertTrue(idle.car().doorState() == DoorState.CLOSED, "idle car should not open");
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(pressed.get() >= 0 && helper.getTick() - pressed.get() >= 150, "still holding");
            helper.assertTrue(arriving.doorState() == DoorState.OPEN, "other landing did not keep the arrived car open");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void groupSkipsTheDepartingCarAtItsOwnFloor(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity leaving = spawnGroupCar(helper, x - 4, 0, 0, RISE);
        ElevatorCarEntity other = spawnGroupCar(helper, x + 4, 1, 0, RISE);
        ElevatorGroups.join(leaving, other);
        leaving.pressHallCall(0, TravelDirection.UP);
        leaving.pressCarCall(1);
        helper.succeedWhen(() -> {
            helper.assertTrue(leaving.doorState() == DoorState.CLOSED && !leaving.isMoving(), "waiting for start delay");
            ElevatorGroups.pressHallCall(leaving, 0, TravelDirection.UP, Entrance.FRONT, false);
            helper.assertTrue(other.isHallCallLit(0, TravelDirection.UP) && leaving.doorState() == DoorState.CLOSED,
                    "the other car should take the call");
        });
    }

    /** 群管理：乗場呼びは、着くまでの時間がいちばん短いかごに割り当て、群のすべての乗場で応答灯が点く。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public static void aGroupHallCallGoesToTheCarThatArrivesFirst(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity bottom = spawnGroupCar(helper, x - 4, 0, 0, 8, 12);
        ElevatorCarEntity top = spawnGroupCar(helper, x + 4, 2, 0, 8, 12);
        helper.assertTrue(ElevatorGroups.join(bottom, top).getString().length() > 0 && bottom.groupId().equals(top.groupId())
                && bottom.groupId().isPresent(), "the two cars should be in one group");
        // 8 の上りの呼びは、下のかご（8ブロック先）より上のかご（4ブロック先）のほうが早い
        ElevatorGroups.pressHallCall(bottom, 1, TravelDirection.UP, Entrance.FRONT, false);
        helper.assertTrue(top.isHallCallLit(1, TravelDirection.UP) && !bottom.isHallCallLit(1, TravelDirection.UP),
                "the call should go to the upper car");
        helper.assertTrue(ElevatorGroups.isHallCallLit(bottom, 1, TravelDirection.UP, Entrance.FRONT, false),
                "the hall button should light on every landing of the group");
        // 同じ呼びをもう一度押しても、別のかごには割り当てない
        ElevatorGroups.pressHallCall(bottom, 1, TravelDirection.UP, Entrance.FRONT, false);
        helper.assertTrue(!bottom.isHallCallLit(1, TravelDirection.UP), "the call should stay with the upper car");
        // 群から外すと、残りが1台なのでその群はなくなる
        ElevatorGroups.leave(top);
        helper.assertTrue(top.groupId().isEmpty() && bottom.groupId().isEmpty(), "the group should be gone");
        helper.succeed();
    }

    /** 群管理：群に入れたかごは群の側のアナウンスの設定になり、群の1台を変えるとほかのかごも同じになる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public static void aGroupSharesTheAnnouncementSettings(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity selected = spawnGroupCar(helper, x - 4, 0, 0, 8, 12);
        ElevatorCarEntity target = spawnGroupCar(helper, x + 4, 0, 0, 8, 12);
        AnnouncementConfig group = new AnnouncementConfig(false, true, ChimeType.CHIME_2);
        selected.setAnnouncements(group);
        target.setAnnouncements(new AnnouncementConfig(true, false, ChimeType.NONE));
        ElevatorGroups.join(selected, target);
        helper.assertTrue(target.announcements().equals(group), "the joined car should take the group's settings");
        AnnouncementConfig changed = group.withChime(ChimeType.CHIME_3).withArrival(true);
        target.setAnnouncements(changed);
        ElevatorGroups.shareAnnouncements(target);
        helper.assertTrue(selected.announcements().equals(changed), "changing one car should change the whole group");
        // 群から外したあとは、そろえない
        ElevatorGroups.leave(target);
        target.setAnnouncements(AnnouncementConfig.DEFAULT);
        ElevatorGroups.shareAnnouncements(target);
        helper.assertTrue(selected.announcements().equals(changed), "a car out of the group should not change the others");
        helper.succeed();
    }

    /** 群管理：車椅子用のボタンの呼びは、遠くても車椅子対応のかごに割り当てる。応えられる車椅子対応のかごがなければ登録しない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public static void aWheelchairCallGoesToAWheelchairCar(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity wheelchairCar = spawnGroupCar(helper, x - 4, 0, 0, 8, 16);
        ElevatorCarEntity plain = spawnGroupCar(helper, x + 4, 2, 0, 8, 12);
        wheelchairCar.setFixtures(wheelchairCar.fixtures().withWheelchairPanel(true));
        ElevatorGroups.join(wheelchairCar, plain);
        // 8 の上りは、普通のかご（上、4ブロック先）のほうが早いが、車椅子用のボタンなので下の車椅子対応のかごに割り当てる
        ElevatorGroups.pressHallCall(wheelchairCar, 1, TravelDirection.UP, Entrance.FRONT, true);
        helper.assertTrue(wheelchairCar.isHallCallLit(1, TravelDirection.UP) && !plain.isHallCallLit(1, TravelDirection.UP),
                "the wheelchair call should go to the wheelchair car");
        // 普通のボタンの呼びは、今までどおりいちばん早いかごに
        ElevatorGroups.pressHallCall(wheelchairCar, 1, TravelDirection.DOWN, Entrance.FRONT, false);
        helper.assertTrue(plain.isHallCallLit(1, TravelDirection.DOWN), "a normal call should go to the nearest car");
        // 普通のかごに呼びがあっても、車椅子用のボタンの呼びはそのかごには付けない
        ElevatorGroups.pressHallCall(wheelchairCar, 1, TravelDirection.DOWN, Entrance.FRONT, true);
        helper.assertTrue(wheelchairCar.isWheelchairHallCallLit(1, TravelDirection.DOWN, Entrance.FRONT),
                "the wheelchair call should be added to the wheelchair car");
        // 12 には車椅子対応のかごが止まらないので、車椅子用のボタンの呼びは登録しない
        helper.assertTrue(ElevatorGroups.pressHallCall(plain, 2, TravelDirection.DOWN, Entrance.FRONT, true) == PressResult.INVALID
                && !plain.isHallCallLit(2, TravelDirection.DOWN), "no wheelchair car can answer, so the call is not registered");
        helper.succeed();
    }

    /** 群管理：同じ階で待っているかごどうしなら、乗場のボタンを押した乗場に近いかごに割り当てる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public static void aGroupCallAmongEqualCarsGoesToTheNearestLanding(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity left = spawnGroupCar(helper, x - 4, 0, 0, 8, 12);
        ElevatorCarEntity right = spawnGroupCar(helper, x + 4, 0, 0, 8, 12);
        ElevatorGroups.join(left, right);
        ElevatorGroups.pressHallCall(right, 1, TravelDirection.UP, Entrance.FRONT, false);
        helper.assertTrue(right.isHallCallLit(1, TravelDirection.UP) && !left.isHallCallLit(1, TravelDirection.UP),
                "pressed at the right landing, the right car should answer");
        ElevatorGroups.pressHallCall(left, 2, TravelDirection.DOWN, Entrance.FRONT, false);
        helper.assertTrue(left.isHallCallLit(2, TravelDirection.DOWN) && !right.isHallCallLit(2, TravelDirection.DOWN),
                "pressed at the left landing, the left car should answer");
        helper.succeed();
    }

    /** 群管理：休止中のかごや、その階に止まらないかごには割り当てない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public static void aGroupSkipsCarsThatCannotAnswer(GameTestHelper helper) {
        double x = helper.absolutePos(LOWER).getX() + 0.5;
        ElevatorCarEntity near = spawnGroupCar(helper, x - 4, 1, 0, 4, 12);
        ElevatorCarEntity far = spawnGroupCar(helper, x + 4, 0, 0, 8, 12);
        ElevatorGroups.join(near, far);
        // 8 には far だけが止まるので、near が近くても far に割り当てる
        ElevatorGroups.pressHallCall(far, 1, TravelDirection.DOWN, Entrance.FRONT, false);
        helper.assertTrue(far.isHallCallLit(1, TravelDirection.DOWN), "only the car that stops at 8 can answer");
        helper.succeed();
    }

    /** 乗場の扉なしで、下階にかごだけを置く（扉どうしが重ならないよう、x をずらせる）。 */
    private static ElevatorCarEntity spawnCarOnly(GameTestHelper helper, double x) {
        BlockPos lower = helper.absolutePos(LOWER);
        ElevatorCarEntity car = ModEntities.ELEVATOR_CAR.get().create(helper.getLevel());
        if (car == null) {
            throw new IllegalStateException("failed to create the car");
        }
        car.moveTo(x, lower.getY(), lower.getZ() + 0.5, 0, 0);
        car.setup(MODEL, Direction.SOUTH, new int[] {lower.getY(), lower.getY() + RISE}, SpeedSpec.NORMAL_HIGH);
        helper.getLevel().addFreshEntity(car);
        return car;
    }

    /** 到着すると、戸を開き始めるときに「◯階です。」、開ききったときに行先方向を流す。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void arrivalAnnouncesTheFloorThenTheDirection(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        car.pressHallCall(1, TravelDirection.UP);
        AtomicBoolean sawFloor = new AtomicBoolean();
        AtomicBoolean sawDirection = new AtomicBoolean();
        AtomicReference<DoorState> previous = new AtomicReference<>(DoorState.CLOSED);
        helper.onEachTick(() -> {
            DoorState state = car.doorState();
            if (previous.get() == DoorState.CLOSED && state == DoorState.OPENING && !car.isMoving()) {
                helper.assertTrue(car.recentAnnouncements().get(0).equals(Announcement.arrival("2")),
                        "the floor should be announced as the door starts opening: " + car.recentAnnouncements());
                sawFloor.set(true);
            }
            if (previous.get() == DoorState.OPENING && state == DoorState.OPEN && sawFloor.get() && !sawDirection.get()) {
                helper.assertTrue(car.recentAnnouncements().get(0).equals(Announcement.direction(TravelDirection.UP)),
                        "the direction should be announced once the door is open: " + car.recentAnnouncements());
                sawDirection.set(true);
            }
            previous.set(state);
        });
        helper.succeedWhen(() -> helper.assertTrue(sawFloor.get() && sawDirection.get(), "not announced yet"));
    }

    /** かごがいる階の乗場呼びでは、階の案内はせず、行先方向だけを流す。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void hallCallAtTheCarFloorAnnouncesOnlyTheDirection(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressHallCall(0, TravelDirection.UP);
        helper.succeedWhen(() -> {
            helper.assertTrue(car.doorState() == DoorState.OPEN, "not open yet");
            helper.assertTrue(car.recentAnnouncements().equals(List.of(Announcement.direction(TravelDirection.UP))),
                    "announcements: " + car.recentAnnouncements());
        });
    }

    /** 戸が開いている間に行先が決まったら、その場で行先方向を流す。同じ方向は繰り返さない。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 200)
    public static void directionIsAnnouncedWhenItIsDecidedWhileTheDoorIsOpen(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 1, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        // かご呼びでその場の戸を開く（方向は決まらない）
        helper.assertTrue(car.pressCarCall(1) == PressResult.SERVED_HERE, "the door should open");
        AtomicBoolean pressed = new AtomicBoolean();
        helper.onEachTick(() -> {
            if (!pressed.get() && car.doorState() == DoorState.OPEN) {
                helper.assertTrue(car.recentAnnouncements().isEmpty(), "nothing should be announced yet: " + car.recentAnnouncements());
                pressed.set(true);
                // 乗った人が下の階を押した
                car.pressCarCall(0);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(pressed.get(), "not pressed yet");
            helper.assertTrue(car.recentAnnouncements().equals(List.of(Announcement.direction(TravelDirection.DOWN))),
                    "announcements: " + car.recentAnnouncements());
        });
    }

    /** 行先方向を流している間に閉ボタンを押すと、戸閉アナウンスは流さない。流し終わってからなら流す。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void closeButtonDuringTheDirectionSkipsTheCloseAnnouncement(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        ElevatorCarEntity later = spawnCarOnly(helper, helper.absolutePos(LOWER).getX() + 3.5);
        car.pressHallCall(0, TravelDirection.UP);
        later.pressHallCall(0, TravelDirection.UP);
        AtomicLong openedAt = new AtomicLong(-1);
        AtomicBoolean pressedEarly = new AtomicBoolean();
        AtomicBoolean pressedLate = new AtomicBoolean();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (openedAt.get() < 0 && car.doorState() == DoorState.OPEN) {
                openedAt.set(now);
            }
            if (openedAt.get() >= 0 && !pressedEarly.get()) {
                // 「上へ参ります。」を流し始めた直後
                pressedEarly.set(true);
                car.closeDoor();
            }
            if (openedAt.get() >= 0 && !pressedLate.get() && now >= openedAt.get() + AnnouncementScript.DIRECTION_TICKS + 2
                    && later.doorState() == DoorState.OPEN) {
                pressedLate.set(true);
                later.closeDoor();
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(pressedEarly.get() && pressedLate.get(), "not pressed yet");
            helper.assertTrue(car.recentAnnouncements().equals(List.of(Announcement.direction(TravelDirection.UP))),
                    "should skip the close announcement: " + car.recentAnnouncements());
            helper.assertTrue(later.recentAnnouncements().get(0).equals(Announcement.doorClose()),
                    "should announce after the direction: " + later.recentAnnouncements());
        });
    }

    /** 行先方向を流している間に開放待機が終わったら、戸閉アナウンスを流さず、待たずに閉め始める。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 300)
    public static void automaticClosingDuringTheDirectionSkipsTheCloseAnnouncement(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 1, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        car.pressCarCall(1);
        AtomicLong openedAt = new AtomicLong(-1);
        AtomicLong closingAt = new AtomicLong(-1);
        AtomicBoolean pressed = new AtomicBoolean();
        long dwell = DoorTiming.STANDARD.carDwellTicks();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (openedAt.get() < 0 && car.doorState() == DoorState.OPEN) {
                openedAt.set(now);
            }
            // 開放待機が終わる少し前に行先が決まり、「下へ参ります。」が流れ始める
            if (openedAt.get() >= 0 && !pressed.get() && now >= openedAt.get() + dwell - 5) {
                pressed.set(true);
                car.pressCarCall(0);
            }
            if (closingAt.get() < 0 && car.doorState() == DoorState.CLOSING) {
                closingAt.set(now);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(closingAt.get() >= 0, "not closing yet");
            helper.assertTrue(closingAt.get() - openedAt.get() == dwell, "should close without waiting: " + (closingAt.get() - openedAt.get()));
            helper.assertTrue(car.recentAnnouncements().equals(List.of(Announcement.direction(TravelDirection.DOWN))),
                    "should skip the close announcement: " + car.recentAnnouncements());
        });
    }

    /** 停止階の間隔が5ブロック未満のかごでは、乗場の器具を出入口の上に付けられず、横へ移す。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 20)
    public static void overDoorHallFixturesNeedFiveBlockFloors(GameTestHelper helper) {
        FixtureConfig overDoor = FixtureConfig.DEFAULT.withHallIndicator(FixtureConfig.HallIndicator.OVER_DOOR)
                .withHallLantern(FixtureConfig.HallLanternPlacement.OVER_DOOR);
        ElevatorCarEntity low = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8).car();
        low.setFixtures(overDoor);
        helper.assertTrue(low.fixtures().hallIndicator() == FixtureConfig.HallIndicator.OVER_BUTTONS, "the indicator should move beside the door");
        helper.assertTrue(low.fixtures().hallLantern() == FixtureConfig.HallLanternPlacement.BESIDE_DOOR, "the lantern should move beside the door");
        ElevatorCarEntity tall = spawnCarOnly(helper, helper.absolutePos(LOWER).getX() + 3.5);
        tall.setFixtures(overDoor);
        helper.assertTrue(tall.fixtures().equals(overDoor), "with 7-block floors the door top is fine");
        helper.succeed();
    }

    /** 戸が開き始めるたびに、その階を記録する。 */
    private static List<Integer> recordStops(GameTestHelper helper, ElevatorCarEntity car) {
        List<Integer> stops = new ArrayList<>();
        AtomicBoolean wasClosed = new AtomicBoolean(true);
        helper.onEachTick(() -> {
            boolean closed = car.doorState() == DoorState.CLOSED;
            if (wasClosed.get() && !closed) {
                stops.add(car.floorIndexAt(car.getY()));
            }
            wasClosed.set(closed);
        });
        return stops;
    }

    /** 操作盤と乗場のボタンを押すと、呼びが登録されて応答灯がつく。開ボタンで戸が開く。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void buttonsRegisterCalls(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE);
        ElevatorCarEntity car = elevator.car();
        LandingDoorEntity upperDoor = elevator.landingDoors().get(1);

        int secondFloor = indexOf(car.buttons(), ButtonLayout.Kind.CAR_CALL, 1);
        int down = indexOf(upperDoor.buttons(), ButtonLayout.Kind.HALL_DOWN, 1);
        helper.assertTrue(upperDoor.buttons().size() == 1, "the top floor should have only the down button");

        upperDoor.pressButton(down);
        helper.assertTrue(upperDoor.isButtonLit(down), "the hall button should light up");
        car.pressButton(secondFloor);
        helper.assertTrue(car.isButtonLit(secondFloor), "the car button should light up");

        // 発車前に開ボタンを押すと、1階で戸が開き直す
        car.pressButton(indexOf(car.buttons(), ButtonLayout.Kind.OPEN, -1));
        helper.assertTrue(car.doorState() == DoorState.OPENING, "the open button should open the door");
        helper.succeed();
    }

    /**
     * 車椅子用操作盤の行先ボタンで着いた階では、開放待機が延びてゆっくり閉じる。
     * 普通の操作盤で押しても車椅子用操作盤は点かず、車椅子用操作盤で押すと両方点く。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void wheelchairCarCallsHoldTheDoorLonger(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE);
        ElevatorCarEntity car = elevator.car();
        int usual = car.buttons().size();
        car.setFixtures(car.fixtures().withWheelchairPanel(true));
        helper.assertTrue(car.buttons().size() == usual + (2 + 3) * 2, "a wheelchair panel (open, close, 2 floors, emergency) on each side wall");
        int wheelchairSecond = wheelchairIndexOf(car.buttons(), ButtonLayout.Kind.CAR_CALL, 1);
        int usualSecond = indexOf(car.buttons(), ButtonLayout.Kind.CAR_CALL, 1);
        car.pressButton(usualSecond);
        helper.assertTrue(car.isButtonLit(usualSecond) && !car.isButtonLit(wheelchairSecond), "only the usual panel should light up");
        car.pressButton(wheelchairSecond);
        helper.assertTrue(car.isButtonLit(wheelchairSecond) && car.isButtonLit(usualSecond), "both panels should light up");
        int top = car.floors()[1];
        helper.succeedWhen(() -> {
            helper.assertTrue(!car.isMoving() && car.getY() == top && car.doorState() == DoorState.OPEN, "not open yet");
            helper.assertTrue(car.doorDwellTicks() == DoorTiming.STANDARD.wheelchairDwellTicks() && car.isDoorSlowClose(),
                    "the wheelchair stop should wait longer and close slowly");
        });
    }

    /** 乗場の車椅子用ボタンは▲▼の下にあり、押すと車椅子用と普通のボタンが点き、着いたら開放待機が延びる。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void wheelchairHallButtonsHoldTheDoorLonger(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE);
        ElevatorCarEntity car = elevator.car();
        LandingDoorEntity upper = elevator.landingDoors().get(1);
        helper.assertTrue(upper.buttons().size() == 1, "no wheelchair button before it is enabled");
        car.setFixtures(car.fixtures().withWheelchairPanel(true));
        helper.assertTrue(upper.buttons().size() == 2, "the top floor has the usual and the wheelchair down button");
        int usualDown = indexOf(upper.buttons(), ButtonLayout.Kind.HALL_DOWN, 1);
        int wheelchairDown = wheelchairIndexOf(upper.buttons(), ButtonLayout.Kind.HALL_DOWN, 1);
        // 普通のボタンで登録したあとに車椅子用を押しても、車椅子用として扱う
        upper.pressButton(usualDown);
        helper.assertTrue(upper.isButtonLit(usualDown) && !upper.isButtonLit(wheelchairDown), "only the usual button should light");
        upper.pressButton(wheelchairDown);
        helper.assertTrue(upper.isButtonLit(usualDown) && upper.isButtonLit(wheelchairDown), "both buttons should light");
        int top = car.floors()[1];
        helper.succeedWhen(() -> {
            helper.assertTrue(!car.isMoving() && car.getY() == top && car.doorState() == DoorState.OPEN, "not open yet");
            helper.assertTrue(car.doorDwellTicks() == DoorTiming.STANDARD.wheelchairDwellTicks() && car.isDoorSlowClose(),
                    "the wheelchair stop should wait longer and close slowly");
            helper.assertTrue(!upper.isButtonLit(wheelchairDown) && !upper.isButtonLit(usualDown), "the lamps should go out");
        });
    }

    /**
     * 応答灯の点いた行先ボタンを素早く2回押すと取り消す。間を空けて押しても取り消さない。
     * 走行中に行先を取り消して呼びがなくなったら、止まれる階に止まり、戸は開けない。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 600)
    public static void doublePressCancelsTheCarCall(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE, RISE * 2, RISE * 3).car();
        int top = indexOf(car.buttons(), ButtonLayout.Kind.CAR_CALL, 3);
        car.pressButton(top);
        car.pressButton(top);
        helper.assertTrue(car.isButtonLit(top), "the registering press and the next one are not a double press");
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicBoolean opened = new AtomicBoolean();
        helper.runAfterDelay(20, () -> {
            // 前の押下から間が空いたので取り消さない
            car.pressButton(top);
            helper.assertTrue(car.isButtonLit(top), "a slow second press should not cancel");
            helper.assertTrue(car.isMoving(), "the car should be on its way");
            car.pressButton(top);
            helper.assertTrue(!car.isButtonLit(top) && !car.isCarCallLit(3), "a quick double press should cancel");
            cancelled.set(true);
        });
        helper.onEachTick(() -> {
            if (cancelled.get() && car.doorState() != DoorState.CLOSED) {
                opened.set(true);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(cancelled.get() && !car.isMoving(), "still moving");
            helper.assertTrue(car.floorIndexAt(car.getY()) >= 1 && car.floorIndexAt(car.getY()) < 3, "should stop on the way: " + car.getY());
            helper.assertTrue(!opened.get() && car.doorState() == DoorState.CLOSED, "the doors should stay closed");
        });
    }

    /**
     * ランディングオープン：着床の0.75秒前に戸を開き始め、その時点で行先の呼びが消え、乗場の扉も一緒に開き始める。
     * かごは運転曲線どおりに着床する。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void landingOpenStartsOpeningBeforeTheCarLands(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE);
        ElevatorCarEntity car = elevator.car();
        LandingDoorEntity upper = elevator.landingDoors().get(1);
        car.setLandingOpen(true);
        car.pressCarCall(1);
        int top = car.floors()[1];
        AtomicLong openingAt = new AtomicLong(-1);
        AtomicLong landedAt = new AtomicLong(-1);
        AtomicBoolean landingDoorMovedEarly = new AtomicBoolean();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (openingAt.get() < 0 && car.doorState() == DoorState.OPENING) {
                openingAt.set(now);
                helper.assertTrue(car.isMoving(), "the doors should start opening before the car lands");
                helper.assertTrue(!car.isCarCallLit(1), "the call should be answered when the doors start opening");
                helper.assertTrue(Math.abs(car.yAt(now) - top) < 3 / 16.0, "the car should be within about 2px: " + (top - car.yAt(now)));
            }
            if (car.isMoving() && upper.fractionAt(now) > 0) {
                landingDoorMovedEarly.set(true);
            }
            if (openingAt.get() >= 0 && landedAt.get() < 0 && !car.isMoving()) {
                landedAt.set(now);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(landedAt.get() >= 0, "not landed yet");
            long early = landedAt.get() - openingAt.get();
            helper.assertTrue(early >= OperationTiming.LANDING_OPEN_TICKS - 1 && early <= OperationTiming.LANDING_OPEN_TICKS + 2,
                    "opened " + early + " ticks before landing");
            helper.assertTrue(landingDoorMovedEarly.get(), "the landing doors should open together");
            helper.assertTrue(car.getY() == top, "the car should land exactly");
        });
    }

    /** 運転切替盤を置いてかごにつなぎ、隣にレッドストーンブロックを置いて通常運転させる。レッドストーンブロックの位置を返す。 */
    private static BlockPos powerFromReceiver(GameTestHelper helper, ElevatorCarEntity car) {
        BlockPos receiverPos = new BlockPos(0, 1, 0);
        BlockPos source = new BlockPos(0, 1, 1);
        helper.setBlock(receiverPos, ModBlocks.POWER_RECEIVER.get().defaultBlockState());
        helper.setBlock(source, Blocks.REDSTONE_BLOCK);
        BlockPos absolute = helper.absolutePos(receiverPos);
        if (!(helper.getLevel().getBlockEntity(absolute) instanceof PowerReceiverBlockEntity receiver)) {
            throw new IllegalStateException("no power receiver");
        }
        receiver.setCar(car.getUUID());
        car.linkPowerReceiver(absolute);
        helper.assertTrue(helper.getLevel().getBlockState(absolute).getValue(PowerReceiverBlock.POWERED), "the receiver should be powered");
        return source;
    }

    /**
     * 休止時の自動着床：走行中に運転切替盤の信号が切れると、止まれる最寄りの階に止まって戸を開け、10秒後に閉めて休止する。
     * 休止中は呼びが消え、乗場ボタンも行先ボタンも受け付けず、表示器は消える。開ボタンでは開く。通常運転に戻ると、また呼べる。
     */
    @GameTest(template = TEMPLATE, timeoutTicks = 1200)
    public static void restingLandsAtTheNearestFloor(GameTestHelper helper) {
        Elevator elevator = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, 4, 8, 12);
        ElevatorCarEntity car = elevator.car();
        BlockPos source = powerFromReceiver(helper, car);
        car.pressCarCall(3);
        car.pressHallCall(2, TravelDirection.DOWN);
        AtomicLong cutAt = new AtomicLong(-1);
        AtomicLong landedAt = new AtomicLong(-1);
        AtomicLong closedAt = new AtomicLong(-1);
        AtomicBoolean restored = new AtomicBoolean();
        helper.onEachTick(() -> {
            long now = helper.getLevel().getGameTime();
            if (cutAt.get() < 0 && car.isMoving() && car.yAt(now) > car.floors()[0] + 1) {
                helper.setBlock(source, Blocks.AIR);
                cutAt.set(now);
            }
            if (cutAt.get() >= 0 && landedAt.get() < 0 && !car.isMoving()) {
                landedAt.set(now);
                helper.assertTrue(car.isResting(), "the car should be resting");
                helper.assertTrue(!car.isCarCallLit(3) && !car.isHallCallLit(2, TravelDirection.DOWN), "the calls should be cleared");
                helper.assertTrue(car.indicatorLabel(now).equals("--") && car.indicatorDirection() == TravelDirection.NONE,
                        "the indicators should show hyphens");
                helper.assertTrue(car.pressHallCall(0, TravelDirection.UP) == PressResult.INVALID && car.pressCarCall(0) == PressResult.INVALID,
                        "buttons should not register calls while resting");
            }
            if (landedAt.get() >= 0 && closedAt.get() < 0 && car.doorState() == DoorState.CLOSED) {
                closedAt.set(now);
                // 休止中も、開ボタンでは開く
                helper.assertTrue(car.openDoor(Entrance.FRONT) && car.doorState() == DoorState.OPENING, "the open button should still work");
                helper.setBlock(source, Blocks.REDSTONE_BLOCK);
            }
            if (closedAt.get() >= 0 && !restored.get() && !car.isResting()) {
                restored.set(true);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(restored.get(), "the car should return to service");
            int floor = car.floorIndexAt(car.getY());
            helper.assertTrue(floor >= 1 && floor <= 3, "should have landed on a floor on the way: " + car.getY());
            long open = closedAt.get() - landedAt.get();
            helper.assertTrue(open >= OperationTiming.REST_DOOR_OPEN_TICKS, "the doors should stay open for the passengers: " + open);
            helper.assertTrue(car.pressCarCall(floor == 0 ? 1 : 0) == PressResult.REGISTERED, "calls work again after returning to service");
        });
    }

    /** 止まっているときに休止すると、その階で戸を開けて休止する。運転切替盤を壊すと、通常運転の扱いに戻る。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 400)
    public static void restingWhileStoppedOpensTheDoorAndBreakingTheReceiverRestoresPower(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        BlockPos source = powerFromReceiver(helper, car);
        helper.runAfterDelay(5, () -> helper.setBlock(source, Blocks.AIR));
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(car.isResting() && car.doorState() == DoorState.OPENING, "the door should open when it starts resting");
            helper.setBlock(new BlockPos(0, 1, 0), Blocks.AIR);
        });
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(car.powerReceiverPos() == null, "breaking the receiver should disconnect it");
            helper.assertTrue(!car.isResting(), "without a switch the car is always in service");
            helper.succeed();
        });
    }

    private static int wheelchairIndexOf(List<ButtonLayout.Button> buttons, ButtonLayout.Kind kind, int floor) {
        for (int i = 0; i < buttons.size(); i++) {
            ButtonLayout.Button button = buttons.get(i);
            if (button.wheelchair() && button.kind() == kind && button.floor() == floor) {
                return i;
            }
        }
        throw new IllegalStateException("no wheelchair button " + kind + " " + floor);
    }

    /** 非常呼びボタンは飾りで、押しても呼びは登録されず戸も動かない。表示器の色の設定は保存と同期で残る。 */
    @GameTest(template = TEMPLATE, timeoutTicks = 40)
    public static void emergencyButtonIsDecorationAndIndicatorColorIsKept(GameTestHelper helper) {
        ElevatorCarEntity car = spawn(helper, 0, SpeedSpec.NORMAL_HIGH, 0, RISE).car();
        car.pressButton(indexOf(car.buttons(), ButtonLayout.Kind.EMERGENCY, -1));
        helper.assertTrue(!car.isCarCallLit(0) && !car.isCarCallLit(1) && car.doorState() == DoorState.CLOSED && !car.isMoving(),
                "the emergency button should do nothing but beep");
        helper.assertTrue(car.buttonLabel(indexOf(car.buttons(), ButtonLayout.Kind.CAR_CALL, 1)).equals("2"), "the car call shows its floor");
        car.setFixtures(car.fixtures().withIndicatorColor(FixtureConfig.IndicatorColor.BLUE));
        ElevatorCarEntity copy = ModEntities.ELEVATOR_CAR.get().create(helper.getLevel());
        copy.load(car.saveWithoutId(new CompoundTag()));
        helper.assertTrue(copy.fixtures().indicatorColor() == FixtureConfig.IndicatorColor.BLUE, "the color should be saved");
        helper.succeed();
    }

    private static int indexOf(List<ButtonLayout.Button> buttons, ButtonLayout.Kind kind, int floor) {
        for (int i = 0; i < buttons.size(); i++) {
            if (buttons.get(i).kind() == kind && buttons.get(i).floor() == floor) {
                return i;
            }
        }
        throw new IllegalStateException("no button " + kind + " " + floor);
    }

    /**
     * @param startFloor かごを置く階
     * @param rises      各階の、LOWER からの高さ
     */
    private static Elevator spawn(GameTestHelper helper, int startFloor, SpeedSpec speed, int... rises) {
        BlockPos lower = helper.absolutePos(LOWER);
        int[] floors = new int[rises.length];
        for (int i = 0; i < rises.length; i++) {
            floors[i] = lower.getY() + rises[i];
        }
        ElevatorCarEntity car = ModEntities.ELEVATOR_CAR.get().create(helper.getLevel());
        if (car == null) {
            throw new IllegalStateException("failed to create the car");
        }
        car.moveTo(lower.getX() + 0.5, floors[startFloor], lower.getZ() + 0.5, 0, 0);
        car.setup(MODEL, Direction.SOUTH, floors, speed);
        helper.getLevel().addFreshEntity(car);

        List<LandingDoorEntity> doors = new ArrayList<>();
        for (int floorY : floors) {
            LandingDoorEntity door = ModEntities.LANDING_DOOR.get().create(helper.getLevel());
            if (door == null) {
                throw new IllegalStateException("failed to create the landing door");
            }
            door.moveTo(car.getX(), floorY, car.getZ(), 0, 0);
            door.setup(car);
            helper.getLevel().addFreshEntity(door);
            doors.add(door);
        }
        return new Elevator(car, doors);
    }
}
