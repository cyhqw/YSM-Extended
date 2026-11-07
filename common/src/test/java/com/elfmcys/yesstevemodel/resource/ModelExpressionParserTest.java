package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.client.animation.molang.FnBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.IContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.storage.TempVariableStorage;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.FloatValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModelExpressionParserTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void memoizesByTextAndModeAndRestoresTheOuterScopeAfterAnException() {
        try (var pool = pool(parser(), parser()); var outer = ModelExpressionParser.begin()) {
            IValue expression = ModelExpressionParser.parse("1 + 2", false);
            assertSame(expression, ModelExpressionParser.parse("1 + 2", false));
            assertNotSame(expression, ModelExpressionParser.parse("1 + 2", true));
            assertThrows(IllegalArgumentException.class, () -> {
                try (var inner = ModelExpressionParser.begin()) {
                    assertNotSame(expression, ModelExpressionParser.parse("1 + 2", false));
                    throw new IllegalArgumentException("leave the nested build");
                }
            });
            assertSame(expression, ModelExpressionParser.parse("1 + 2", false));
            pool.verify(GeckoLibCache::getMolangParser, times(2));
        }
    }

    @Test
    void reusedParserDoesNotShareResolvedFunctionsBetweenModels() {
        try (var pool = pool(parser())) {
            IValue first;
            try (var build = ModelExpressionParser.begin()) {
                first = ModelExpressionParser.parse("fn.example()", false);
                assertSame(first, ModelExpressionParser.parse("fn.example()", false));
            }
            assertEquals(11, first.evalAsFloat(ExpressionEvaluator.evaluator(context(11))));

            IValue second;
            try (var build = ModelExpressionParser.begin()) {
                second = ModelExpressionParser.parse("fn.example()", false);
            }
            assertNotSame(first, second);
            assertEquals(22, second.evalAsFloat(ExpressionEvaluator.evaluator(context(22))));
        }
    }

    @Test
    void failedParseDoesNotCarryTemporaryAddressesIntoTheNextExpression() throws Exception {
        MolangParser parser = parser();
        assertThrows(ParseException.class, () -> parser.parseExpressionUnsafe("t.abandoned = ", true));
        try (var pool = pool(parser); var build = ModelExpressionParser.begin()) {
            TempVariableStorage storage = new TempVariableStorage();
            IContext<?> context = mock(IContext.class);
            when(context.tempStorage()).thenReturn(storage);
            IValue value = ModelExpressionParser.parse("t.next = 3; return t.next;", true);
            assertEquals(3, value.evalAsFloat(ExpressionEvaluator.evaluator(context)));
            assertEquals(3.0f, storage.getElement(0));
        }
    }

    private static MolangParser parser() {
        return new MolangParser(Map.of("fn", new FnBinding()));
    }

    private static IContext<?> context(float result) {
        IContext<?> context = mock(IContext.class);
        when(context.resolveExpression("example")).thenReturn(new FloatValue(result));
        when(context.callFunctionWithArgs(any(), any(), any()))
                .thenAnswer(call -> call.<IValue>getArgument(1).evalAsFloat(null));
        return context;
    }

    private static MockedStatic<GeckoLibCache> pool(MolangParser... parsers) {
        ArrayDeque<MolangParser> available = new ArrayDeque<>(Arrays.asList(parsers));
        MockedStatic<GeckoLibCache> pool = mockStatic(GeckoLibCache.class);
        pool.when(GeckoLibCache::getMolangParser).thenAnswer(call -> available.removeFirst());
        pool.when(() -> GeckoLibCache.releaseParser(any())).thenAnswer(call -> {
            MolangParser parser = call.getArgument(0);
            parser.reset();
            available.addLast(parser);
            return null;
        });
        return pool;
    }
}
