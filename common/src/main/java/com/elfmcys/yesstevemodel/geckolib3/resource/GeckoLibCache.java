package com.elfmcys.yesstevemodel.geckolib3.resource;

import com.elfmcys.yesstevemodel.client.animation.molang.TLMBinding;
import com.elfmcys.yesstevemodel.client.animation.molang.YSMBinding;
import com.elfmcys.yesstevemodel.client.animation.molang.ArgsVariable;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.builtin.MathBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.builtin.QueryBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.animation.molang.FnBinding;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import org.apache.commons.lang3.concurrent.ConcurrentException;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Pattern;

public class GeckoLibCache {

    private static final ConcurrentLinkedQueue<MolangParser> PARSER_POOL = new ConcurrentLinkedQueue<>();

    private static final Pattern ROAMING_VAR_PATTERN = Pattern.compile("^([;\\s]*(v|variable)\\.roaming\\.[A-Za-z0-9_]+\\s*=[^;]+[;\\s]*)+$", 2);

    public static MolangParser getMolangParser() {
        MolangParser parser = PARSER_POOL.poll();
        if (parser == null) {
            return createMolangParser();
        }
        return parser;
    }

    public static void releaseParser(MolangParser parser) {
        parser.reset();
        PARSER_POOL.add(parser);
    }

    public static IValue parseSimpleExpression(String molangExpression) throws ParseException {
        MolangParser parser = getMolangParser();
        try {
            return parser.parseExpressionUnsafe(molangExpression, false);
        } finally {
            releaseParser(parser);
        }
    }

    private static MolangParser createMolangParser() {
        HashMap<String, Object> map = new HashMap<>(Bindings.EXTRA);
        map.put("fn", new FnBinding());
        return new MolangParser(map);
    }

    private static final class Bindings {
        private static final Map<String, Object> EXTRA = extraBindings();
        private static final Map<String, Object> GLOBAL = globalBindings();

        private static Map<String, Object> extraBindings() {
            try {
                return Map.of("ysm", YSMBinding.INSTANCE.get(), "ctrl", CtrlBinding.INSTANCE.get(),
                        "tlm", TLMBinding.INSTANCE.get(), "args", ArgsVariable.INSTANCE);
            } catch (ConcurrentException e) {
                throw new RuntimeException(e);
            }
        }

        private static Map<String, Object> globalBindings() {
            Map<String, Object> bindings = new HashMap<>(EXTRA);
            bindings.put("math", MathBinding.INSTANCE);
            bindings.put("q", QueryBinding.INSTANCE);
            return Map.copyOf(bindings);
        }
    }

    public static Map<String, Object> getGlobalBindings() {
        return Bindings.GLOBAL;
    }

    public static boolean isRoamingVariableAssignment(String str) {
        return ROAMING_VAR_PATTERN.matcher(str).find();
    }
}
