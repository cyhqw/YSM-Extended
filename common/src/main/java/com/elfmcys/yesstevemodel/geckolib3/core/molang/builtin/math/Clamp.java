package com.elfmcys.yesstevemodel.geckolib3.core.molang.builtin.math;

import com.elfmcys.yesstevemodel.molang.runtime.ExecutionContext;
import com.elfmcys.yesstevemodel.molang.runtime.Function;

public class Clamp implements Function {
    @Override
    public Object evaluate(ExecutionContext<?> context, ArgumentCollection arguments) {
        float value = arguments.getAsFloat(context, 0);
        float min = arguments.getAsFloat(context, 1);
        float max = arguments.getAsFloat(context, 2);
        // MoLang 的动态上下界可能交叉，沿用 26.3 中 Mth.clamp 的判断顺序。
        return value < min ? min : Math.min(value, max);
    }

    @Override
    public boolean validateArgumentSize(int size) {
        return size == 3;
    }
}
