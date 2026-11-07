package com.elfmcys.yesstevemodel.client.renderer;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** A displayed frame owns animation; each native hand submission owns its own draw pass. */
public final class FirstPersonRenderContext {
    private static long frameId;
    private static Pass current;

    private FirstPersonRenderContext() {}

    public static void beginFrame() {
        frameId++;
    }

    public static @Nullable Pass current() {
        return current;
    }

    public static Pass open(LocalPlayer player, float partialTick, SubmitNodeCollector nodes,
            @Nullable Matrix4fc projection, boolean bobView, float walkDistance, float bob) {
        Pass pass = new Pass(current, frameId, player, partialTick, nodes, projection,
                bobView, walkDistance, bob);
        current = pass;
        return pass;
    }

    public static final class Pass implements AutoCloseable {
        private final Pass previous;
        private final long frame;
        private final LocalPlayer player;
        private final float partialTick;
        private final SubmitNodeCollector nodes;
        private final @Nullable Matrix4f projection;
        private final boolean bobView;
        private final float walkDistance;
        private final float bob;
        private boolean backgroundSubmitted;

        private Pass(Pass previous, long frame, LocalPlayer player, float partialTick,
                SubmitNodeCollector nodes, @Nullable Matrix4fc projection, boolean bobView,
                float walkDistance, float bob) {
            this.previous = previous;
            this.frame = frame;
            this.player = player;
            this.partialTick = partialTick;
            this.nodes = nodes;
            // A shader-owned projection must not be culled using vanilla's camera matrix.
            this.projection = projection == null ? null : new Matrix4f(projection);
            this.bobView = bobView;
            this.walkDistance = walkDistance;
            this.bob = bob;
        }

        public long frame() { return frame; }
        public LocalPlayer player() { return player; }
        public float partialTick() { return partialTick; }
        public SubmitNodeCollector nodes() { return nodes; }
        public @Nullable Matrix4fc projection() { return projection; }
        public boolean bobView() { return bobView; }
        public float walkDistance() { return walkDistance; }
        public float bob() { return bob; }
        public boolean backgroundSubmitted() { return backgroundSubmitted; }
        public void markBackgroundSubmitted() { backgroundSubmitted = true; }

        @Override
        public void close() {
            current = previous;
        }
    }
}
