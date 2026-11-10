package com.elfmcys.yesstevemodel.audio;

import com.elfmcys.yesstevemodel.client.event.ClientTickEvent;

import java.util.LinkedList;

public class ObjectPool {

    // Audio workers acquire/release decoders while the client tick expires idle entries.
    private static final LinkedList<PoolEntry<NativeAudioDecoder>> pool = new LinkedList<>();

    private static volatile int nextExpirationTick = 0;

    public static NativeAudioDecoder acquire() {
        synchronized (pool) {
            if (!pool.isEmpty()) {
                NativeAudioDecoder decoder = pool.removeLast().value;
                if (pool.isEmpty()) {
                    nextExpirationTick = 0;
                }
                return decoder;
            }
            return new NativeAudioDecoder();
        }
    }

    public static void release(NativeAudioDecoder decoder) {
        decoder.reset();
        synchronized (pool) {
            PoolEntry<NativeAudioDecoder> poolEntry = new PoolEntry<>(decoder, ClientTickEvent.getTickCount() + 200);
            if (pool.isEmpty()) {
                nextExpirationTick = poolEntry.expirationTick;
            }
            pool.addLast(poolEntry);
        }
    }

    public static void cleanup() {
        int i;
        if (nextExpirationTick != 0 && (i = ClientTickEvent.getTickCount()) > nextExpirationTick) {
            synchronized (pool) {
                while (!pool.isEmpty()) {
                    PoolEntry<NativeAudioDecoder> first = pool.getFirst();
                    if (first.expirationTick <= i) {
                        first.value.destroy();
                        pool.removeFirst();
                    } else {
                        nextExpirationTick = first.expirationTick;
                        return;
                    }
                }
                nextExpirationTick = 0;
            }
        }
    }

    private record PoolEntry<T>(T value, int expirationTick) {
    }
}
