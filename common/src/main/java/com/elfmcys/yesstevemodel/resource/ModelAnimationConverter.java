package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationState;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.ParticleEventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrameProcessor;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.EasingType;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.RawBoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.TransitionKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.LinearKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.CatmullRomKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.event.EventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.FloatValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.RotationValue;
import com.elfmcys.yesstevemodel.geckolib3.util.IInterpolable;
import com.elfmcys.yesstevemodel.geckolib3.util.LinearKeyframeInterpolator;
import com.elfmcys.yesstevemodel.geckolib3.util.TicksInterpolator;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts animation data within the caller's model expression and constant-pooling scopes. */
public final class ModelAnimationConverter {
    private ModelAnimationConverter() {}

    public static Map<String, Animation> buildAnimations(RawYsmModel.RawAnimationFile animFile, boolean mergeMultilineExpr) {
        return buildAnimations(animFile, mergeMultilineExpr, true);
    }

    public static Map<String, Animation> buildAnimations(RawYsmModel.RawAnimationFile animFile, boolean mergeMultilineExpr, boolean usePreprocessed) {
        Map<String, Animation> result = new LinkedHashMap<>();
        var prepared = usePreprocessed ? animFile.preprocessed : null;
        if (prepared == null) animFile.ensureRaw();
        Vector3v[] vectors = prepared == null ? null : compileVectors(prepared);
        for (RawYsmModel.RawAnimation ra : animFile.animations.values()) {
            var track = prepared == null ? null : prepared.tracks.get(ra.name);
            ILoopType loopMode = ILoopType.EDefaultLoopTypes.PLAY_ONCE;
            if (ra.loopMode == 1) loopMode = ILoopType.EDefaultLoopTypes.LOOP;
            else if (ra.loopMode == 3) loopMode = ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME;

            List<BoneAnimation> boneAnims = new ArrayList<>(ra.boneAnimations.size());
            int boneIndex = 0;
            for (RawYsmModel.RawBoneAnimation rba : ra.boneAnimations) {
                List<BoneKeyFrame> rotFrames = track == null ? parseKeyframes(rba.rotation, true) : preparedFrames(track.bones()[boneIndex][0], vectors);
                List<BoneKeyFrame> posFrames = track == null ? parseKeyframes(rba.position, false) : preparedFrames(track.bones()[boneIndex][1], vectors);
                List<BoneKeyFrame> scaleFrames = track == null ? parseKeyframes(rba.scale, false) : preparedFrames(track.bones()[boneIndex][2], vectors);
                boneAnims.add(new BoneAnimation(rba.boneName, rotFrames, posFrames, scaleFrames));
                boneIndex++;
            }

            List<EventKeyFrame<String>> soundEffects = new ArrayList<>();
            int soundIndex = 0;
            for (RawYsmModel.RawSoundEffect rse : ra.soundEffects) {
                soundEffects.add(new EventKeyFrame<>(track == null ? rse.timestamp * 20.0f : track.soundTicks()[soundIndex], rse.effectName));
                soundIndex++;
            }

            List<EventKeyFrame<IValue[]>> timelineEvents = new ArrayList<>();
            int eventIndex = 0;
            for (RawYsmModel.RawTimelineEvent rte : ra.timelineEvents) {
                List<IValue> values = parse(rte.events, mergeMultilineExpr);
                timelineEvents.add(new EventKeyFrame<>(track == null ? rte.timestamp * 20.0f : track.timelineTicks()[eventIndex], values.toArray(new IValue[0])));
                eventIndex++;
            }

            IValue blendWeight;
            if (ra.blendWeight instanceof Float)
                blendWeight = new FloatValue((Float) ra.blendWeight);
            else if (ra.blendWeight instanceof String)
                try {
                    blendWeight = parse((String) ra.blendWeight);
                } catch (Exception e) {
                    blendWeight = null;
                }
            else blendWeight = null;

            Animation anim = new Animation(ra.name, track == null ? ra.length * 20.0f : track.lengthTicks(), loopMode, null, null, blendWeight, null,
                    boneAnims.toArray(new BoneAnimation[0]), soundEffects.toArray(new EventKeyFrame[0]),
                    new ParticleEventKeyFrame[0], timelineEvents.toArray(new EventKeyFrame[0]));
            result.put(ra.name, anim);
        }
        return result;
    }

    private static Vector3v[] compileVectors(PreprocessedAnimation prepared) {
        IValue[] expressions = new IValue[prepared.expressions.length];
        for (int i = 0; i < expressions.length; i++) expressions[i] = parse(prepared.expressions[i]);
        Vector3v[] vectors = new Vector3v[prepared.rotations.length];
        for (int vector = 0; vector < vectors.length; vector++) {
            int offset = vector * 3;
            IValue x = expression(prepared, expressions, vector, 0);
            IValue y = expression(prepared, expressions, vector, 1);
            IValue z = expression(prepared, expressions, vector, 2);
            vectors[vector] = x == null && y == null && z == null
                    ? Vector3v.constant(prepared.constants[offset], prepared.constants[offset + 1], prepared.constants[offset + 2])
                    : new Vector3v(prepared.constants[offset], prepared.constants[offset + 1], prepared.constants[offset + 2], x, y, z);
        }
        return vectors;
    }

    private static IValue expression(PreprocessedAnimation prepared, IValue[] expressions, int vector, int axis) {
        int index = prepared.expressionIndices[vector * 3 + axis];
        if (index < 0) return null;
        IValue value = expressions[index];
        return prepared.rotations[vector] ? new RotationValue(value, axis != 2) : value;
    }

    private static List<BoneKeyFrame> preparedFrames(PreprocessedAnimation.Channel channel, Vector3v[] vectors) {
        if (channel.size() == 0) return List.of();
        List<BoneKeyFrame> frames = new ArrayList<>(channel.size());
        for (int index = 0; index < channel.size(); index++) {
            int offset = index * 6;
            int[] descriptors = channel.descriptors();
            float start = channel.times()[index * 2], duration = channel.times()[index * 2 + 1];
            Vector3v begin = vectors[descriptors[offset + 2]], end = vectors[descriptors[offset + 3]], post = vectors[descriptors[offset + 5]];
            frames.add(switch (descriptors[offset]) {
                case 0 -> new TransitionKeyFrame(duration, begin, post);
                case 1 -> new LinearKeyFrame(start, duration, begin, end, post);
                case 2 -> new CatmullRomKeyFrame(start, duration, vectors[descriptors[offset + 1]], begin, end, vectors[descriptors[offset + 4]], post);
                default -> throw new IllegalArgumentException("Invalid prepared animation interpolation");
            });
        }
        return frames;
    }

    private static List<BoneKeyFrame> parseKeyframes(List<RawYsmModel.RawKeyframe> frames, boolean isRotation) {
        if (frames.isEmpty()) return List.of();
        List<RawBoneKeyFrame> builders = new ArrayList<>(frames.size());
        for (RawYsmModel.RawKeyframe rk : frames) {
            RawBoneKeyFrame builder = new RawBoneKeyFrame();
            builder.startTick = rk.timestamp * 20.0f;
            builder.easingType = rk.interpolationMode == 2 ? EasingType.CATMULLROM : EasingType.LINEAR;
            builder.contiguous = !rk.hasPreData;

            if (rk.hasPreData) {
                assignToBuilder(builder, rk.preData, rk.preVector, true);
                assignToBuilder(builder, rk.postData, rk.postVector, false);
            } else {
                assignToBuilder(builder, rk.postData, rk.postVector, true);
            }
            builders.add(builder);
        }
        return BoneKeyFrameProcessor.process(builders, isRotation);
    }

    private static void assignToBuilder(RawBoneKeyFrame builder, Object[] data, RawYsmModel.RawMolangVector vector,
                                        boolean isPre) {
        for (int axis = 0; axis < 3; axis++) {
            double dVal = 0.0;
            IValue iVal = null;
            if (vector != null) {
                dVal = vector.constant(axis);
                String expression = vector.expression(axis);
                if (expression != null) iVal = parse(expression);
            } else {
                Object val = data[axis];
                if (val instanceof Float number) dVal = number;
                else if (val instanceof String expression) iVal = parse(expression);
            }
            if (isPre) {
                if (axis == 0) {
                    builder.preX = dVal;
                    builder.preXValue = iVal;
                } else if (axis == 1) {
                    builder.preY = dVal;
                    builder.preYValue = iVal;
                } else if (axis == 2) {
                    builder.preZ = dVal;
                    builder.preZValue = iVal;
                }
            } else {
                if (axis == 0) {
                    builder.postX = dVal;
                    builder.postXValue = iVal;
                } else if (axis == 1) {
                    builder.postY = dVal;
                    builder.postYValue = iVal;
                } else if (axis == 2) {
                    builder.postZ = dVal;
                    builder.postZValue = iVal;
                }
            }
        }
    }

    public static Map<String, AnimationController> buildControllers(Map<String, RawYsmModel.RawAnimationController> rawControllers, boolean mergeMultilineExpr) {
        Map<String, AnimationController> result = new LinkedHashMap<>();
        for (RawYsmModel.RawAnimationController rac : rawControllers.values()) {
            List<AnimationState> states = new ArrayList<>();
            for (RawYsmModel.RawControllerState rs : rac.states) {
                List<Pair<String, IValue>> animations = new ArrayList<>();
                for (Map.Entry<String, String> e : rs.animations) {
                    IValue blend = null;
                    if (!e.getValue().isEmpty()) {
                        try {
                            blend = parse(e.getValue());
                        } catch (Exception ignore) {
                        }
                    }
                    animations.add(Pair.of(e.getKey(), blend));
                }

                List<Pair<String, IValue>> transitions = new ArrayList<>();
                for (Map.Entry<String, String> e : rs.transitions) {
                    IValue condition = parse(e.getValue());
                    transitions.add(Pair.of(e.getKey(), condition));
                }

                List<IValue> onEntry = parse(rs.onEntry, mergeMultilineExpr);
                List<IValue> onExit = parse(rs.onExit, mergeMultilineExpr);

                IInterpolable blendTransition;
                if (!rs.blendTransitions.isEmpty()) {
                    float[] keys = new float[rs.blendTransitions.size()];
                    float[] values = new float[rs.blendTransitions.size()];
                    int i = 0;
                    for (Map.Entry<Float, Float> e : rs.blendTransitions.entrySet()) {
                        keys[i] = e.getKey();
                        values[i] = e.getValue();
                        i++;
                    }
                    blendTransition = new LinearKeyframeInterpolator(keys, values);
                } else {
                    blendTransition = new TicksInterpolator(rs.blendTransitionValue);
                }

                states.add(new AnimationState(rs.name, animations.toArray(new Pair[0]), transitions.toArray(new Pair[0]), rs.soundEffects.toArray(new String[0]), onEntry.toArray(new IValue[0]), onExit.toArray(new IValue[0]), blendTransition, rs.blendViaShortestPath));
            }
            result.put(rac.animationName,
                    new AnimationController(
                            rac.initialState.isEmpty() ? "default" : rac.initialState,
                            states.toArray(new AnimationState[0])
                    )
            );
        }
        return result;
    }

    static List<IValue> parse(List<String> array, boolean mergeMultilineExpr) {
        if (array.isEmpty()) return List.of();
        List<IValue> values = new ArrayList<>();

        if (!mergeMultilineExpr) {
            for (String expr : array) values.add(parse(expr));
            return values;
        }

        try {
            values.add(parse(array.size() == 1 ? array.getFirst() : String.join("\n", array)));
        } catch (Throwable ex) {
            values.add(FloatValue.ZERO);
        }
        return values;
    }

    static IValue parse(String str) {
        try {
            return ModelExpressionParser.parse(str, false);
        } catch (Throwable ex) {
            return FloatValue.ZERO;
        }
    }
}
