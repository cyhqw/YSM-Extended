package com.elfmcys.yesstevemodel.capability;

import com.google.common.collect.Sets;
import dev.architectury.injectables.annotations.ExpectPlatform;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

import java.util.Iterator;
import java.util.Optional;
import java.util.Set;

public class StarModelsCapability {

    private static java.nio.file.Path localFile() {
        return com.elfmcys.yesstevemodel.model.LocalModelRepository.FOLDER.resolve("client_favorites.json");
    }
    private Set<String> starModels = Sets.newHashSet();
    private final boolean localPersistence;

    public StarModelsCapability() { this(true); }

    public StarModelsCapability(boolean localPersistence) {
        this.localPersistence = localPersistence;
        if (!localPersistence) return;
        java.nio.file.Path file = localFile();
        try {
            if (java.nio.file.Files.isRegularFile(file)) {
                var json = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonArray();
                for (var entry : json) starModels.add(entry.getAsString());
            }
        } catch (Exception e) {
            com.elfmcys.yesstevemodel.YesSteveModel.LOGGER.warn("Failed to read local favorite models", e);
        }
    }

    private void save() {
        if (!localPersistence || com.elfmcys.yesstevemodel.network.NetworkHandler.isClientConnected()) return;
        java.nio.file.Path file = localFile();
        try {
            java.nio.file.Files.createDirectories(file.getParent());
            var json = new com.google.gson.JsonArray();
            starModels.stream().sorted().forEach(json::add);
            java.nio.file.Files.writeString(file, json.toString());
        } catch (Exception e) {
            com.elfmcys.yesstevemodel.YesSteveModel.LOGGER.warn("Failed to save local favorite models", e);
        }
    }

    @ExpectPlatform
    public static Optional<StarModelsCapability> get(Player player) {
        throw new AssertionError();
    }

    public void addModel(String str) {
        this.starModels.add(str);
        save();
    }

    public void copyFrom(StarModelsCapability other) {
        this.starModels = Sets.newHashSet(other.starModels);
    }

    public void removeModel(String str) {
        this.starModels.remove(str);
        save();
    }

    public boolean containsModel(String str) {
        return this.starModels.contains(str);
    }

    public Set<String> getStarModels() {
        return this.starModels;
    }

    public void setStarModels(Set<String> set) {
        this.starModels = Sets.newHashSet(set);
        save();
    }

    public void clear() {
        this.starModels.clear();
        save();
    }

    public ListTag serializeNBT() {
        ListTag listTag = new ListTag();
        Iterator<String> it = this.starModels.iterator();
        while (it.hasNext()) {
            listTag.add(StringTag.valueOf(it.next()));
        }
        return listTag;
    }

    public void deserializeNBT(ListTag listTag) {
        this.starModels.clear();
        for (Tag tag : listTag) {
            if (tag instanceof net.minecraft.nbt.StringTag value) this.starModels.add(value.getAsString());
        }
    }
}
