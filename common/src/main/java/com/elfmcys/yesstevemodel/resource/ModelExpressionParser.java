package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.FloatValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;

import java.util.HashMap;
import java.util.Map;

/** Compiled fn bindings resolve model functions at runtime, so reuse stops at the model-build boundary. */
public final class ModelExpressionParser implements AutoCloseable {
    private static final ThreadLocal<ModelExpressionParser> CURRENT = new ThreadLocal<>();

    private final ModelExpressionParser previous;
    private final Map<String, IValue> expressions = new HashMap<>();
    private final Map<String, IValue> scripts = new HashMap<>();
    private MolangParser parser;
    private boolean closed;

    private ModelExpressionParser(ModelExpressionParser previous) {
        this.previous = previous;
    }

    public static ModelExpressionParser begin() {
        ModelExpressionParser scope = new ModelExpressionParser(CURRENT.get());
        CURRENT.set(scope);
        return scope;
    }

    public static IValue parse(String expression, boolean script) {
        ModelExpressionParser scope = CURRENT.get();
        if (scope != null) return scope.parseScoped(expression, script);
        MolangParser parser = GeckoLibCache.getMolangParser();
        try {
            return parser.parseExpression(expression, script);
        } finally {
            GeckoLibCache.releaseParser(parser);
        }
    }

    private IValue parseScoped(String expression, boolean script) {
        Map<String, IValue> cache = script ? scripts : expressions;
        IValue cached = cache.get(expression);
        if (cached != null) return cached;
        if (parser == null) parser = GeckoLibCache.getMolangParser();
        try {
            IValue value = parser.parseExpression(expression, script);
            // Preserve diagnostics for parse failures; successful zero literals are MolangValues.
            if (value != FloatValue.ZERO) cache.put(expression, value);
            return value;
        } finally {
            parser.reset();
        }
    }

    @Override
    public void close() {
        if (closed) return;
        if (CURRENT.get() != this) throw new IllegalStateException("Model expression scopes must close in stack order");
        closed = true;
        try {
            expressions.clear();
            scripts.clear();
            if (parser != null) GeckoLibCache.releaseParser(parser);
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
