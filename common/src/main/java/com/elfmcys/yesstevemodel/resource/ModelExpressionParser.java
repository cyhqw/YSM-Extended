package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.FloatValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Compiled fn bindings resolve model functions at runtime. They are not reused across model builds. */
public final class ModelExpressionParser implements AutoCloseable {
    private static final ThreadLocal<ModelExpressionParser> CURRENT = new ThreadLocal<>();

    private final ModelExpressionParser previous;
    private final DeferredExpressions deferred;
    private final Map<String, IValue> expressions = new HashMap<>();
    private final Map<String, IValue> scripts = new HashMap<>();
    private MolangParser parser;
    private boolean closed;

    private ModelExpressionParser(ModelExpressionParser previous, DeferredExpressions deferred) {
        this.previous = previous;
        this.deferred = deferred;
    }

    public static ModelExpressionParser begin() {
        return begin(null);
    }

    static ModelExpressionParser begin(DeferredExpressions deferred) {
        ModelExpressionParser scope = new ModelExpressionParser(CURRENT.get(), deferred);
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
        if (deferred != null) {
            IValue value = deferred.add(expression, script);
            cache.put(expression, value);
            return value;
        }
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

    /** One model's deferred values. Registration ends before the model can be used or upgraded. */
    public static final class DeferredExpressions {
        private volatile List<DeferredValue> pending = new ArrayList<>();

        private IValue add(String source, boolean script) {
            DeferredValue value = new DeferredValue(source, script);
            pending.add(value);
            return value;
        }

        public boolean isFullyPrepared() {
            return pending.isEmpty();
        }

        public void prepareAll() {
            List<DeferredValue> remaining = pending;
            if (remaining.isEmpty()) return;
            MolangParser parser = GeckoLibCache.getMolangParser();
            try {
                for (DeferredValue value : remaining) {
                    ModelLoadCheckpoint.check();
                    value.resolve(parser);
                }
                pending = List.of();
            } finally {
                GeckoLibCache.releaseParser(parser);
            }
        }
    }

    private static final class DeferredValue implements IValue {
        private final boolean script;
        private String source;
        private volatile IValue prepared;

        private DeferredValue(String source, boolean script) {
            this.source = source;
            this.script = script;
        }

        private IValue resolve(MolangParser parser) {
            IValue value = prepared;
            return value != null ? value : prepare(parser);
        }

        private synchronized IValue prepare(MolangParser suppliedParser) {
            if (prepared != null) return prepared;
            MolangParser activeParser = suppliedParser != null ? suppliedParser : GeckoLibCache.getMolangParser();
            try {
                IValue value = activeParser.parseExpression(source, script);
                source = null;
                prepared = value;
                return value;
            } finally {
                if (suppliedParser == null) GeckoLibCache.releaseParser(activeParser);
                else activeParser.reset();
            }
        }

        @Override
        public Object evalUnsafe(ExpressionEvaluator<?> evaluator) {
            return resolve(null).evalUnsafe(evaluator);
        }

        @Override
        public float evalAsFloat(ExpressionEvaluator<?> evaluator) {
            return resolve(null).evalAsFloat(evaluator);
        }

        @Override
        public boolean evalAsBoolean(ExpressionEvaluator<?> evaluator) {
            return resolve(null).evalAsBoolean(evaluator);
        }
    }
}
