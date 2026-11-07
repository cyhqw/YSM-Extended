package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import org.jetbrains.annotations.Nullable;

/** Discovery and metadata do not imply that a runtime assembly exists. */
public record ModelCatalogEntry(String id, Source source, @Nullable ServerModelInfo metadata,
                                boolean authorized, State state) {
    public interface Source {}
    public record BuiltinSource(String id) implements Source {}
    public enum State { DISCOVERED, QUEUED, LOADING, READY, FAILED }

    public ModelCatalogEntry withState(State next) {
        return new ModelCatalogEntry(id, source, metadata, authorized, next);
    }
}
