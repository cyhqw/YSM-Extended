package com.elfmcys.yesstevemodel.molang.runtime;

/**
 * An evaluator-owned value. Mutable implementations are not thread-safe, including during copy.
 * Cross-thread consumers must snapshot mutable values on the owning thread and safely publish them;
 * copy() alone is not a synchronization boundary.
 */
public interface Struct {
    Object getProperty(int name);

    void putProperty(int name, Object value);

    /** Copies the value for assignment; specialized read-only views may return themselves. */
    Struct copy();
}
