package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.IContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.storage.VariableStorage;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClientModelSettingsTest {
    @BeforeAll
    static void initializeMinecraft() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void checkboxSliderAndCompoundPresetRestoreIntoFreshModelStorage() throws Exception {
        Harness current = new Harness();
        Map<String, Float> saved = new LinkedHashMap<>();
        // These are the assignment forms emitted by the built-in model controls.
        current.capture("v.roaming.B=1", saved);
        current.capture("v.player_eyeballs=-35.5", saved);
        current.capture("v.roaming.yushe=1;v.roaming.face=3;v.roaming.mouth=10;"
                + "v.player_root_size=0.6;v.player_head_width=-0.2;", saved);

        Map<String, Float> expected = Map.of(
                "v.roaming.b", 1.0f,
                "v.player_eyeballs", -35.5f,
                "v.roaming.yushe", 1.0f,
                "v.roaming.face", 3.0f,
                "v.roaming.mouth", 10.0f,
                "v.player_root_size", 0.6f,
                "v.player_head_width", -0.2f);
        assertEquals(expected, saved);

        Harness rejoined = new Harness();
        rejoined.evaluate("v.roaming.b=0;v.player_eyeballs=0;v.roaming.face=0;");
        rejoined.evaluate(ClientModelSettings.restoreExpression(saved));
        assertSettings(expected, rejoined);
    }

    @Test
    void toggleRunsOnceAndRestorationNeverReplaysItsQueryOrIncrement() throws Exception {
        Harness model = new Harness();
        when(model.context.isDebugMode()).thenReturn(true);
        model.evaluate("v.roaming.helmet=0;v.edits=0;");
        Map<String, Float> saved = new LinkedHashMap<>();

        model.capture("query.debug_output('changed');v.roaming.helmet=!v.roaming.helmet;v.edits=v.edits+1;", saved);

        assertEquals(Map.of("v.roaming.helmet", 1.0f, "v.edits", 1.0f), saved);
        assertSettings(saved, model);
        verify(model.context, times(1)).logWarning("changed");

        String restore = ClientModelSettings.restoreExpression(saved);
        model.evaluate(restore);
        model.evaluate(restore);
        assertSettings(saved, model);
        verify(model.context, times(1)).logWarning("changed");
    }

    @Test
    void aliasesAndCaseShareCanonicalNamesIncludingCustomStructMembers() throws Exception {
        Harness model = new Harness();
        Map<String, Float> saved = new LinkedHashMap<>();

        model.capture("VARIABLE.Roaming.B=1;Variable.Player_Eyeballs=-12.5;v.Costume.Cape=1;variable.costume.cape=0;", saved);

        assertEquals(Map.of("v.roaming.b", 1.0f, "v.player_eyeballs", -12.5f, "v.costume.cape", 0.0f), saved);
        Harness rejoined = new Harness();
        rejoined.evaluate(ClientModelSettings.restoreExpression(saved));
        assertSettings(saved, rejoined);
    }

    @Test
    void readingControlsOrExecutingTemporaryAndQueryExpressionsDoesNotSaveSettings() throws Exception {
        Harness model = new Harness();
        when(model.context.isDebugMode()).thenReturn(true);
        model.evaluate("v.roaming.helmet=1;");
        List<Map<String, Float>> writes = new ArrayList<>();
        IValue value = model.parse("t.scratch=v.roaming.helmet;query.debug_output('read');v.roaming.helmet;");

        ClientModelSettings.capture(value, writes::add).evalUnsafe(model.evaluator);

        assertTrue(writes.isEmpty());
        assertEquals(1.0f, model.read("t.scratch"));
        verify(model.context, times(1)).logWarning("read");
    }

    @Test
    void capturePersistsOnlyFiniteNumbersAndBooleans() throws Exception {
        ContextBinding values = new ContextBinding();
        values.var("enabled", context -> Boolean.TRUE);
        values.var("disabled", context -> Boolean.FALSE);
        values.var("number", context -> -7.25d);
        values.var("nan", context -> Float.NaN);
        values.var("infinite", context -> Float.POSITIVE_INFINITY);
        values.var("overflow", context -> Double.MAX_VALUE);
        values.var("text", context -> "a model label");
        values.var("missing", context -> null);
        Harness model = new Harness(Map.of("test", values));
        Map<String, Float> saved = new LinkedHashMap<>();

        model.capture("v.enabled=test.enabled;v.disabled=test.disabled;v.number=test.number;"
                + "v.nan=test.nan;v.infinite=test.infinite;v.overflow=test.overflow;"
                + "v.text=test.text;v.missing=test.missing;", saved);

        assertEquals(Map.of("v.enabled", 1.0f, "v.disabled", 0.0f, "v.number", -7.25f), saved);
    }

    @Test
    void restoreIgnoresMalformedPathsAndNonFiniteValues() throws Exception {
        Map<String, Float> saved = new LinkedHashMap<>();
        saved.put("v.roaming.helmet", 1.0f);
        saved.put(null, 2.0f);
        saved.put("", 2.0f);
        saved.put("variable.helmet", 2.0f);
        saved.put("t.helmet", 2.0f);
        saved.put("q.debug_output('injected')", 2.0f);
        saved.put("v.helmet;query.debug_output('injected');v.other", 2.0f);
        saved.put("v.costume.cape.extra", 2.0f);
        saved.put("v.bad-name", 2.0f);
        saved.put("v.nan", Float.NaN);
        saved.put("v.infinite", Float.NEGATIVE_INFINITY);
        saved.put("v.missing", null);
        Harness model = new Harness();
        Map<String, Float> restored = new LinkedHashMap<>();

        model.capture(ClientModelSettings.restoreExpression(saved), restored);

        assertEquals(Map.of("v.roaming.helmet", 1.0f), restored);
    }

    @Test
    void restoreRoundTripsTinyAndVeryLargeFiniteFloatsThroughTheRealLexer() throws Exception {
        Map<String, Float> saved = Map.of(
                "v.tiny", Float.MIN_VALUE,
                "v.small", 0.0000001f,
                "v.large", Float.MAX_VALUE,
                "v.negative", -Float.MAX_VALUE);
        Harness model = new Harness();

        model.evaluate(ClientModelSettings.restoreExpression(saved));

        assertSettings(saved, model);
    }

    @Test
    void capturesFinalAssignmentsNestedInsideLoopAndConditionalPreset() throws Exception {
        Harness model = new Harness();
        model.evaluate("v.counter=0;v.roaming.style=0;");
        Map<String, Float> saved = new LinkedHashMap<>();

        model.capture("loop(3,{v.counter=v.counter+1;});"
                + "v.counter==3?{v.roaming.style=2;}:{v.roaming.style=4;};", saved);

        assertEquals(Map.of("v.counter", 3.0f, "v.roaming.style", 2.0f), saved);
        Harness rejoined = new Harness();
        rejoined.evaluate(ClientModelSettings.restoreExpression(saved));
        assertSettings(saved, rejoined);
    }

    private static void assertSettings(Map<String, Float> expected, Harness model) throws ParseException {
        for (var entry : expected.entrySet()) {
            assertEquals(entry.getValue().floatValue(), model.read(entry.getKey()), entry.getKey());
        }
    }

    private static final class Harness {
        private final IContext<Object> context;
        private final ExpressionEvaluator<IContext<Object>> evaluator;
        private final MolangParser parser;

        private Harness() {
            this(Map.of());
        }

        @SuppressWarnings("unchecked")
        private Harness(Map<String, Object> bindings) {
            context = mock(IContext.class);
            VariableStorage storage = new VariableStorage();
            when(context.scopedStorage()).thenReturn(storage);
            when(context.foreignStorage()).thenReturn(storage);
            when(context.tempStorage()).thenReturn(storage.getLocalVariables());
            evaluator = ExpressionEvaluator.evaluator(context);
            parser = new MolangParser(bindings);
        }

        private IValue parse(String expression) throws ParseException {
            return parser.parseExpressionUnsafe(expression, false);
        }

        private void evaluate(String expression) throws ParseException {
            parse(expression).evalUnsafe(evaluator);
        }

        private float read(String expression) throws ParseException {
            return parse(expression).evalAsFloat(evaluator);
        }

        private void capture(String expression, Map<String, Float> saved) throws ParseException {
            ClientModelSettings.capture(parse(expression), saved::putAll).evalUnsafe(evaluator);
        }
    }
}
