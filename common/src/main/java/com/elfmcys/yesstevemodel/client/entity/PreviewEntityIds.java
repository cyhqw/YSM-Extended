package com.elfmcys.yesstevemodel.client.entity;

import java.util.concurrent.atomic.AtomicInteger;

/** IDs for render-only entities that never receive a server spawn packet. */
public final class PreviewEntityIds {
    private static final AtomicInteger NEXT_ID = new AtomicInteger(-1);

    private PreviewEntityIds() {}

    public static int next() {
        return NEXT_ID.getAndDecrement();
    }
}
