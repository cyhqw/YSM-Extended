package com.elfmcys.yesstevemodel.client.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LocalIdArgumentTest {
    @Test
    void unquotedPathsAndNamespacesStopBeforeTheNextArgument() throws CommandSyntaxException {
        StringReader reader = new StringReader("namespace:folder/model skin/blue");
        assertEquals("namespace:folder/model", LocalIdArgument.id().parse(reader));
        assertEquals(" skin/blue", reader.getRemaining());
    }

    @Test
    void quotedNamesPreserveSpacesSlashesAndEscapedQuotes() throws CommandSyntaxException {
        StringReader reader = new StringReader("\"Wine Fox/\\\"Saint\\\" Model\" next");
        assertEquals("Wine Fox/\"Saint\" Model", LocalIdArgument.id().parse(reader));
        assertEquals(" next", reader.getRemaining());
    }

    @Test
    void singleQuotedNamesUseBrigadierEscaping() throws CommandSyntaxException {
        assertEquals("skin/blue variant", LocalIdArgument.id().parse(new StringReader("'skin/blue variant'")));
    }

    @Test
    void emptyAndUnclosedInputsFailInsteadOfReturningPartialIds() {
        assertThrows(CommandSyntaxException.class, () -> LocalIdArgument.id().parse(new StringReader("")));
        assertThrows(CommandSyntaxException.class, () -> LocalIdArgument.id().parse(new StringReader(" ")));
        assertThrows(CommandSyntaxException.class, () -> LocalIdArgument.id().parse(new StringReader("\"unfinished/id")));
    }
}
