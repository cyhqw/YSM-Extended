package com.elfmcys.yesstevemodel.capability;

import org.jetbrains.annotations.Nullable;

/** Entity-owned common state, shared by both loaders without client dependencies. */
public interface EntityModelStateAccess {
    @Nullable EntityModelState ysm$findModelState();

    EntityModelState ysm$getModelState();
}
