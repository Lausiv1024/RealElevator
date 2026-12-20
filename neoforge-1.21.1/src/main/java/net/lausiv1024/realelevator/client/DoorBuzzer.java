package net.lausiv1024.realelevator.client;

import java.util.IdentityHashMap;
import java.util.Map;

import net.lausiv1024.realelevator.RealElevator;
import net.lausiv1024.realelevator.entity.ElevatorCarEntity;
import net.lausiv1024.realelevator.entity.ElevatorTracker;
import net.lausiv1024.realelevator.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** 同期された戸の状態に合わせて、反転したかごのブザーだけを鳴動の途中でも止める。 */
@EventBusSubscriber(modid = RealElevator.MODID, value = Dist.CLIENT)
final class DoorBuzzer {
    private static final int INTERVAL_TICKS = 20;
    private static final double SPEAKER_HEIGHT = 2.5;
    private static final Map<ElevatorCarEntity, Buzz> playing = new IdentityHashMap<>();

    private record Buzz(SoundInstance sound, int startedAt) {
    }

    private DoorBuzzer() {
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        playing.entrySet().removeIf(entry -> {
            ElevatorCarEntity car = entry.getKey();
            if (car.level() == minecraft.level && !car.isRemoved() && car.isNudging()) {
                return false;
            }
            minecraft.getSoundManager().stop(entry.getValue().sound());
            return true;
        });
        if (minecraft.level == null || minecraft.isPaused()) {
            return;
        }
        for (ElevatorCarEntity car : ElevatorTracker.cars(minecraft.level)) {
            if (!car.isNudging() || car.isRemoved()) {
                continue;
            }
            Buzz previous = playing.get(car);
            if (previous == null || car.tickCount - previous.startedAt() >= INTERVAL_TICKS) {
                SoundInstance sound = new SimpleSoundInstance(ModSounds.NUDGE_BUZZER.get(), SoundSource.BLOCKS, 1, 1,
                        SoundInstance.createUnseededRandom(), car.getX(), car.getY() + SPEAKER_HEIGHT, car.getZ());
                minecraft.getSoundManager().play(sound);
                playing.put(car, new Buzz(sound, car.tickCount));
            }
        }
    }
}
