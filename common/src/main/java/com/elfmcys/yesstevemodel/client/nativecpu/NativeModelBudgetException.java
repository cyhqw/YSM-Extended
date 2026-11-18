package com.elfmcys.yesstevemodel.client.nativecpu;

/** A valid model exceeded the optional native transfer allowance; its Java reader may still fit. */
public final class NativeModelBudgetException extends IllegalArgumentException {
    public NativeModelBudgetException(String message) { super(message); }
}
