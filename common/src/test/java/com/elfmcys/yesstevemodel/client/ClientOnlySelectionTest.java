package com.elfmcys.yesstevemodel.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ClientOnlySelectionTest {
    @TempDir
    Path root;

    @Test
    void serverHostCaseAndTheDefaultPortShareOneProfile() {
        assertEquals(ClientOnlySelection.serverKey("EXAMPLE.org"),
                ClientOnlySelection.serverKey("example.org:25565"));
        assertNotEquals(ClientOnlySelection.serverKey("example.org:25565"),
                ClientOnlySelection.serverKey("example.org:25566"));
        assertNotEquals(ClientOnlySelection.serverKey("example.org"),
                ClientOnlySelection.serverKey("other.example.org"));
    }

    @Test
    void ipv6DefaultPortNormalizationRetainsNonDefaultPorts() {
        assertEquals(ClientOnlySelection.serverKey("[2001:db8::1]"),
                ClientOnlySelection.serverKey("[2001:db8::1]:25565"));
        assertNotEquals(ClientOnlySelection.serverKey("[2001:db8::1]:25565"),
                ClientOnlySelection.serverKey("[2001:db8::1]:25566"));
    }

    @Test
    void worldProfilesUseNormalizedPathsAndKeepIdenticallyNamedSavesSeparate() {
        Path first = root.resolve("instance-a/saves/My World");
        Path equivalent = root.resolve("instance-a/saves/unused/../My World");
        Path second = root.resolve("instance-b/saves/My World");
        assertEquals(ClientOnlySelection.worldKey(first), ClientOnlySelection.worldKey(equivalent));
        assertNotEquals(ClientOnlySelection.worldKey(first), ClientOnlySelection.worldKey(second));
        Path relative = Path.of("saves", "My World");
        assertEquals(ClientOnlySelection.worldKey(relative),
                ClientOnlySelection.worldKey(relative.toAbsolutePath()));
    }
}
