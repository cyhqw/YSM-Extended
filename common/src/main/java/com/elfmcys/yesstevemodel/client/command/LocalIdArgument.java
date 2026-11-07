package com.elfmcys.yesstevemodel.client.command;

import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import java.util.Collection;
import java.util.List;

/** A client-only identifier: an unquoted token or a Brigadier quoted string. */
public final class LocalIdArgument implements ArgumentType<String> {
    private static final LocalIdArgument INSTANCE = new LocalIdArgument();
    private static final SimpleCommandExceptionType EXPECTED_ID =
            new SimpleCommandExceptionType(new LiteralMessage("Expected a local identifier"));

    private LocalIdArgument() {}

    public static LocalIdArgument id() { return INSTANCE; }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        if (reader.canRead() && StringReader.isQuotedStringStart(reader.peek())) {
            return reader.readString();
        }
        int start = reader.getCursor();
        while (reader.canRead() && !Character.isWhitespace(reader.peek())) reader.skip();
        if (reader.getCursor() == start) throw EXPECTED_ID.createWithContext(reader);
        return reader.getString().substring(start, reader.getCursor());
    }

    @Override
    public Collection<String> getExamples() {
        return List.of("wine_fox/21_saint", "minecraft:trident", "\"My Model/Blue Skin\"");
    }
}
