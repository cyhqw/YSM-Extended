package com.elfmcys.yesstevemodel.capability;

/** Entity-owned common state, shared by both loaders without client dependencies. */
public interface EntityModelStateAccess {
    EntityModelState ysm$getModelState();
}
