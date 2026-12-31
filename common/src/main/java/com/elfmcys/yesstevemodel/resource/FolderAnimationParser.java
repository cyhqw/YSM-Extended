package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel.RawMolangVector;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;

final class FolderAnimationParser {
    private final AnimationValuePool values = new AnimationValuePool();

    RawYsmModel.RawAnimationFile parseAnimations(JsonReader reader) throws IOException {
        var file = new RawYsmModel.RawAnimationFile();
        var errors = new LinkedHashMap<String, RuntimeException>();
        boolean validAnimations = true;
        reader.beginObject();
        while (reader.hasNext()) {
            if (!"animations".equals(reader.nextName())) {
                reader.skipValue();
                continue;
            }
            validAnimations = reader.peek() == JsonToken.BEGIN_OBJECT;
            if (!validAnimations) {
                reader.skipValue();
                continue;
            }
            file.animations.clear();
            errors.clear();
            reader.beginObject();
            while (reader.hasNext()) {
                ModelLoadCheckpoint.check();
                String name = reader.nextName();
                // Gson keeps the first position and last value of a duplicate key. A later clip
                // can replace an ignored value or a conversion error after its JSON was consumed.
                errors.remove(name);
                RawYsmModel.RawAnimation animation = null;
                if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                    var clip = JsonParser.parseReader(reader).getAsJsonObject();
                    try {
                        animation = parseClip(name, clip);
                    } catch (CancellationException cancelled) {
                        throw cancelled;
                    } catch (RuntimeException malformed) {
                        errors.put(name, malformed);
                    }
                } else {
                    reader.skipValue();
                }
                file.animations.put(name, animation);
            }
            reader.endObject();
        }
        reader.endObject();
        if (!validAnimations) throw new IllegalStateException("Expected animations to be an object");
        if (!errors.isEmpty()) throw errors.firstEntry().getValue();
        file.animations.values().removeIf(Objects::isNull);
        return file;
    }

    private RawYsmModel.RawAnimation parseClip(String name, JsonObject aObj) {
        RawYsmModel.RawAnimation anim = new RawYsmModel.RawAnimation();
        anim.name = name;
        anim.length = (float) getDouble(aObj, "animation_length", Float.POSITIVE_INFINITY);

        if (aObj.has("loop")) {
            String loopStr = aObj.get("loop").getAsString();
            if ("true".equals(loopStr)) anim.loopMode = 1;
            else if ("hold_on_last_frame".equals(loopStr)) anim.loopMode = 3;
            else anim.loopMode = 0;
        } else {
            anim.loopMode = 2;
        }

        if (aObj.has("blend_weight")) {
            JsonElement bw = aObj.get("blend_weight");
            if (bw.isJsonPrimitive() && bw.getAsJsonPrimitive().isNumber()) {
                anim.blendWeight = bw.getAsFloat();
            } else {
                anim.blendWeight = bw.getAsString();
            }
        }

        if (aObj.has("bones") && aObj.get("bones").isJsonObject()) {
            JsonObject bonesObj = aObj.getAsJsonObject("bones");
            for (Map.Entry<String, JsonElement> bEntry : bonesObj.entrySet()) {
                if (!bEntry.getValue().isJsonObject()) continue;
                JsonObject bObj = bEntry.getValue().getAsJsonObject();
                RawYsmModel.RawBoneAnimation ba = new RawYsmModel.RawBoneAnimation();
                ba.boneName = values.text(bEntry.getKey());

                parseChannelToKeyframes(bObj, "rotation", ba.rotation);
                parseChannelToKeyframes(bObj, "position", ba.position);
                parseChannelToKeyframes(bObj, "scale", ba.scale);

                anim.boneAnimations.add(ba);
            }
        }

        if (aObj.has("timeline") && aObj.get("timeline").isJsonObject()) {
            JsonObject tlObj = aObj.getAsJsonObject("timeline");
            for (Map.Entry<String, JsonElement> tlEntry : tlObj.entrySet()) {
                RawYsmModel.RawTimelineEvent tle = new RawYsmModel.RawTimelineEvent();
                tle.timestamp = Float.parseFloat(tlEntry.getKey());
                JsonElement val = tlEntry.getValue();
                Iterable<JsonElement> arr = val.isJsonArray() ? val.getAsJsonArray() : Collections.singletonList(val);
                for (JsonElement e : arr) tle.events.add(e.getAsString());
                anim.timelineEvents.add(tle);
            }
        }

        if (aObj.has("sound_effects") && aObj.get("sound_effects").isJsonObject()) {
            JsonObject sfxObj = aObj.getAsJsonObject("sound_effects");
            for (Map.Entry<String, JsonElement> sfxEntry : sfxObj.entrySet()) {
                RawYsmModel.RawSoundEffect sfx = new RawYsmModel.RawSoundEffect();
                sfx.timestamp = Float.parseFloat(sfxEntry.getKey());
                sfx.effectName = getStr(sfxEntry.getValue().getAsJsonObject(), "effect", "");
                anim.soundEffects.add(sfx);
            }
        }

        return anim;
    }

    private void parseChannelToKeyframes(JsonObject bObj, String channel, List<RawYsmModel.RawKeyframe> targetList) {
        if (!bObj.has(channel)) return;
        JsonElement cElem = bObj.get(channel);

        if (!cElem.isJsonObject()) {
            targetList.add(new RawYsmModel.RawKeyframe(0, 0, RawMolangVector.ZERO, jsonElementToMolangVector(cElem), false));
            return;
        }

        JsonObject kfsObj = cElem.getAsJsonObject();
        if (targetList instanceof ArrayList<?> list) list.ensureCapacity(kfsObj.size());
        float previous = Float.NEGATIVE_INFINITY;
        for (var entry : kfsObj.entrySet()) {
            float time = Float.parseFloat(entry.getKey());
            if (!(time > previous)) {
                // Preserve double-precision ordering even when two authored times round to one tick.
                targetList.clear();
                var sorted = new ArrayList<>(kfsObj.entrySet());
                sorted.sort(Comparator.comparingDouble(e -> Double.parseDouble(e.getKey())));
                for (var point : sorted) targetList.add(parseKeyframe(Float.parseFloat(point.getKey()), point.getValue()));
                return;
            }
            targetList.add(parseKeyframe(time, entry.getValue()));
            previous = time;
        }
    }

    private RawYsmModel.RawKeyframe parseKeyframe(float time, JsonElement valElem) {
        var kf = new RawYsmModel.RawKeyframe(time, 0, RawMolangVector.ZERO, RawMolangVector.ZERO, false);
        if (valElem.isJsonObject()) {
            JsonObject obj = valElem.getAsJsonObject();
            if (obj.has("lerp_mode")) {
                String lm = obj.get("lerp_mode").getAsString();
                if ("catmullrom".equals(lm)) kf.interpolationMode = 2;
                else if ("step".equals(lm)) kf.interpolationMode = 1;
            } else
                kf.interpolationMode = 1;

            if (obj.has("pre") && obj.has("post")) {
                kf.hasPreData = true;
                kf.preVector = jsonElementToMolangVector(obj.get("pre"));
                kf.postVector = jsonElementToMolangVector(obj.get("post"));
            } else {
                kf.hasPreData = false;
                kf.postVector = jsonElementToMolangVector(obj.has("post") ? obj.get("post") : obj.has("pre") ? obj.get("pre") : obj);
            }
        } else {
            kf.hasPreData = false;
            kf.postVector = jsonElementToMolangVector(valElem);
        }
        return kf;
    }

    private RawMolangVector jsonElementToMolangVector(JsonElement elem) {
        if (elem == null || elem.isJsonNull()) return RawMolangVector.ZERO;
        JsonElement x = axis(elem, 0), y = axis(elem, 1), z = axis(elem, 2);
        return values.vector(number(x), number(y), number(z), expression(x), expression(y), expression(z), 0);
    }

    private static JsonElement axis(JsonElement elem, int axis) {
        if (!elem.isJsonArray()) return elem;
        var array = elem.getAsJsonArray();
        return axis < array.size() ? array.get(axis) : null;
    }

    private static boolean isNumber(JsonElement elem) {
        return elem != null && elem.isJsonPrimitive() && elem.getAsJsonPrimitive().isNumber();
    }

    private static float number(JsonElement elem) {
        return isNumber(elem) ? elem.getAsFloat() : 0;
    }

    private static String expression(JsonElement elem) {
        return elem == null || isNumber(elem) ? null : elem.getAsString();
    }

    static Map<String, RawYsmModel.RawAnimationController> parseControllers(JsonObject root) {
        Map<String, RawYsmModel.RawAnimationController> targetMap = new LinkedHashMap<>();
        if (!root.has("animation_controllers")) return targetMap;
        JsonObject acs = root.getAsJsonObject("animation_controllers");

        for (Map.Entry<String, JsonElement> acEntry : acs.entrySet()) {
            if (!acEntry.getValue().isJsonObject()) continue;
            JsonObject acObj = acEntry.getValue().getAsJsonObject();

            RawYsmModel.RawAnimationController ac = new RawYsmModel.RawAnimationController();
            ac.animationName = acEntry.getKey();
            ac.initialState = getStr(acObj, "initial_state", "default");

            if (acObj.has("states") && acObj.get("states").isJsonObject()) {
                JsonObject statesObj = acObj.getAsJsonObject("states");
                for (Map.Entry<String, JsonElement> sEntry : statesObj.entrySet()) {
                    if (!sEntry.getValue().isJsonObject()) continue;
                    JsonObject sObj = sEntry.getValue().getAsJsonObject();

                    RawYsmModel.RawControllerState state = new RawYsmModel.RawControllerState();
                    state.name = sEntry.getKey();

                    if (sObj.has("animations") && sObj.get("animations").isJsonArray()) {
                        for (JsonElement ae : sObj.getAsJsonArray("animations")) {
                            if (ae.isJsonPrimitive()) {
                                state.animations.add(new AbstractMap.SimpleEntry<>(ae.getAsString(), ""));
                            } else if (ae.isJsonObject()) {
                                for (Map.Entry<String, JsonElement> objEntry : ae.getAsJsonObject().entrySet()) {
                                    state.animations.add(new AbstractMap.SimpleEntry<>(objEntry.getKey(), objEntry.getValue().getAsString()));
                                }
                            }
                        }
                    }

                    if (sObj.has("transitions") && sObj.get("transitions").isJsonArray()) {
                        for (JsonElement te : sObj.getAsJsonArray("transitions")) {
                            if (te.isJsonObject()) {
                                for (Map.Entry<String, JsonElement> objEntry : te.getAsJsonObject().entrySet()) {
                                    state.transitions.add(new AbstractMap.SimpleEntry<>(objEntry.getKey(), objEntry.getValue().getAsString()));
                                }
                            }
                        }
                    }

                    if (sObj.has("on_entry") && sObj.get("on_entry").isJsonArray()) {
                        for (JsonElement oe : sObj.getAsJsonArray("on_entry")) state.onEntry.add(oe.getAsString());
                    }

                    if (sObj.has("on_exit") && sObj.get("on_exit").isJsonArray()) {
                        for (JsonElement oe : sObj.getAsJsonArray("on_exit")) state.onExit.add(oe.getAsString());
                    }

                    if (sObj.has("sound_effects") && sObj.get("sound_effects").isJsonArray()) {
                        for (JsonElement se : sObj.getAsJsonArray("sound_effects")) {
                            if (se.isJsonObject()) state.soundEffects.add(getStr(se.getAsJsonObject(), "effect", ""));
                            else if (se.isJsonPrimitive()) state.soundEffects.add(se.getAsString());
                        }
                    }

                    // Unpacked models may use the POJO name blend_transitions for the same curve.
                    JsonElement btElem = sObj.has("blend_transition")
                            ? sObj.get("blend_transition")
                            : sObj.get("blend_transitions");
                    if (btElem != null) {
                        if (btElem.isJsonPrimitive() && btElem.getAsJsonPrimitive().isNumber()) {
                            state.blendTransitionValue = btElem.getAsFloat();
                        } else if (btElem.isJsonObject()) {
                            for (Map.Entry<String, JsonElement> btEntry : btElem.getAsJsonObject().entrySet()) {
                                state.blendTransitions.put(Float.parseFloat(btEntry.getKey()), btEntry.getValue().getAsFloat());
                            }
                        }
                    }

                    if (sObj.has("blend_via_shortest_path")) {
                        state.blendViaShortestPath = sObj.get("blend_via_shortest_path").getAsBoolean();
                    }

                    ac.states.add(state);
                }
            }
            targetMap.put(ac.animationName, ac);
        }
        return targetMap;
    }

    private static String getStr(JsonObject obj, String key, String def) {
        return obj.has(key) ? obj.get(key).getAsString() : def;
    }

    private static double getDouble(JsonObject obj, String key, double def) {
        return obj.has(key) ? obj.get(key).getAsDouble() : def;
    }
}
