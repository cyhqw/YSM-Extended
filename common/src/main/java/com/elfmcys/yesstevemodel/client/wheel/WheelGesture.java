package com.elfmcys.yesstevemodel.client.wheel;

public final class WheelGesture {
    public enum State { IDLE, PENDING, FULL, QUICK }
    private State state = State.IDLE;
    private long deadline;

    public State state() { return state; }

    public void press(long now, long holdMillis) {
        if (state != State.IDLE) return;
        deadline = now + holdMillis * 1_000_000L;
        state = State.PENDING;
    }

    public boolean hold(long now) {
        if (state != State.PENDING || now - deadline < 0) return false;
        state = State.QUICK;
        return true;
    }

    public boolean tap(long now) {
        if (state != State.PENDING) return false;
        state = now - deadline < 0 ? State.FULL : State.IDLE;
        return state == State.FULL;
    }

    public void cancel() { state = State.IDLE; }
    void browse() { state = State.FULL; }
}
