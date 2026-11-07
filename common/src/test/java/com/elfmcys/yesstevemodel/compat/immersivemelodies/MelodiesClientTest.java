package com.elfmcys.yesstevemodel.compat.immersivemelodies;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MelodiesClientTest {
    @Test
    void missingEntityClearsHeldNoteAndElapsedTimeWithoutAccessingTheGame() {
        var data = new ImmersiveMelodiesCompat.ImmersiveMelodiesData();
        data.pitch = 1.5f;
        data.volume = 1;
        data.current = 0.8f;
        data.delta = 400;
        data.time = 3000;
        MelodiesClient.update(null, data);
        assertEquals(0, data.pitch);
        assertEquals(0, data.volume);
        assertEquals(0, data.current);
        assertEquals(0, data.delta);
        assertEquals(0, data.time);
    }
}
