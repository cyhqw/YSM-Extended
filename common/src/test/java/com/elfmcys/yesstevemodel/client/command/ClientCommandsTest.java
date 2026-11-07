package com.elfmcys.yesstevemodel.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the registered Brigadier tree without starting a game or sending commands. */
class ClientCommandsTest {
    private CommandDispatcher<Object> dispatcher() {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        ClientCommands.register(dispatcher, (source, message) -> {}, (source, message) -> {});
        return dispatcher;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "openysm cache dump", "ysmclient debug self",
            "ysmclient watch state player.use", "ysmclient watch var query.is_using_item",
            "ysmclient molang execute v.test = 1;",
            "ysm model set wine_fox/21_saint skin",
            "ysm model set @s wine_fox/21_saint skin",
            "ysm model set namespace:folder/model skin/blue",
            "ysm model set \"Wine Fox/21 Saint\" \"blue skin/variant\"",
            "ysm model set @s \"Wine Fox/21 Saint\" \"blue skin/variant\"",
            "ysm play @s stop",
            "ysm play animation.weapon/sword:attack",
            "ysm play \"sword attack / custom\"",
            "ysmclient watch state player/use:shield",
            "ysmclient watch state \"player use / shield\"",
            "ysmclient molang watch add pre \"left arm/watch\" v.value = 1;"
    })
    void localCommandsHaveExecutableRoutes(String command) {
        var parsed = dispatcher().parse(command, new Object());
        assertFalse(parsed.getReader().canRead(), () -> "Unparsed command: " + command);
        assertNotNull(parsed.getContext().getCommand(), () -> "No executor for " + command);
    }

    @Test
    void parsedLocalIdsRemainPlainStringsWithTheirFullContents() {
        String command = "ysm model set @s \"Wine Fox/21 Saint\" namespace:skin/blue";
        var parsed = dispatcher().parse(command, new Object());
        assertFalse(parsed.getReader().canRead());
        var context = parsed.getContext().build(command);
        assertEquals("Wine Fox/21 Saint", StringArgumentType.getString(context, "model_id"));
        assertEquals("namespace:skin/blue", StringArgumentType.getString(context, "texture_id"));
    }

    @Test
    void registrationDoesNotExposeServerAdministrationCommands() {
        var root = dispatcher().getRoot().getChild("ysm");
        assertTrue(root.canUse(new Object()), "Local commands must not require server operator status");
        assertNull(root.getChild("auth"));
        assertNull(root.getChild("upload"));
        assertNull(root.getChild("ping"));
    }
}
