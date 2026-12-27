package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.compat.CompatPolicy;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationState;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.ParticleEventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.TransitionKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.LinearKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.CatmullRomKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.event.EventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.FloatValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.util.IInterpolable;
import com.elfmcys.yesstevemodel.geckolib3.util.LinearKeyframeInterpolator;
import com.elfmcys.yesstevemodel.geckolib3.util.TicksInterpolator;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.apache.commons.lang3.tuple.Pair;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts animation data within the caller's model expression and constant-pooling scopes. */
public final class ModelAnimationConverter {
    private ModelAnimationConverter() {}

    public static Map<String, Animation> buildAnimations(RawYsmModel.RawAnimationFile animFile, boolean mergeMultilineExpr) {
        boolean deferBones = switch (animFile.animType) {
            case 4 -> !CompatPolicy.TACZ;
            case 7 -> !CompatPolicy.PARCOOL;
            case 8 -> !CompatPolicy.SWEM;
            case 9 -> !CompatPolicy.SLASHBLADE;
            case 10 -> !CompatPolicy.TOUHOU_LITTLE_MAID;
            case 13 -> !CompatPolicy.IRONS_SPELLBOOKS;
            default -> false;
        };
        var preview = ModelExpressionParser.preview();
        Map<String, Animation> result = LinkedHashMap.newLinkedHashMap(animFile.animations.size());
        for (RawYsmModel.RawAnimation ra : animFile.animations.values()) {
            ILoopType loopMode = ILoopType.EDefaultLoopTypes.PLAY_ONCE;
            if (ra.loopMode == 1) loopMode = ILoopType.EDefaultLoopTypes.LOOP;
            else if (ra.loopMode == 3) loopMode = ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME;

            List<BoneAnimation> boneAnims;
            if (ra.boneAnimations.isEmpty()) {
                boneAnims = List.of();
            } else if (deferBones || preview != null && !preview.usesClip(ra.name)) {
                var lazy = new DeferredBones(ra.boneAnimations);
                // Inactive compatibility clips remain on-demand even after the player upgrade.
                if (!deferBones) preview.defer(lazy);
                boneAnims = lazy;
            } else {
                boneAnims = buildBones(ra.boneAnimations);
            }

            List<EventKeyFrame<String>> soundEffects = new ArrayList<>();
            for (RawYsmModel.RawSoundEffect rse : ra.soundEffects) {
                soundEffects.add(new EventKeyFrame<>(rse.timestamp * 20.0f, rse.effectName));
            }

            List<EventKeyFrame<IValue[]>> timelineEvents = new ArrayList<>();
            for (RawYsmModel.RawTimelineEvent rte : ra.timelineEvents) {
                List<IValue> values = parse(rte.events, mergeMultilineExpr);
                timelineEvents.add(new EventKeyFrame<>(rte.timestamp * 20.0f, values.toArray(new IValue[0])));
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

            Animation anim = new Animation(ra.name, ra.length * 20.0f, loopMode, null, null, blendWeight, null,
                    boneAnims, soundEffects.toArray(new EventKeyFrame[0]),
                    new ParticleEventKeyFrame[0], timelineEvents.toArray(new EventKeyFrame[0]));
            result.put(ra.name, anim);
        }
        return result;
    }

    private static List<BoneAnimation> buildBones(List<RawYsmModel.RawBoneAnimation> source) {
        var bones = new ArrayList<BoneAnimation>(source.size());
        for (var bone : source) {
            bones.add(new BoneAnimation(bone.boneName, parseKeyframes(bone.rotation, true),
                    parseKeyframes(bone.position, false), parseKeyframes(bone.scale, false)));
        }
        return bones;
    }

    /** Count the same authored keys before and after promotion without preparing a preview. */
    public static long keyframeCount(Animation clip) {
        if (clip.boneAnimations instanceof DeferredBones deferred) return deferred.keyframes;
        long count = 0;
        for (var bone : clip.boneAnimations) {
            count += (long) bone.rotationKeyFrames.size() + bone.positionKeyFrames.size() + bone.scaleKeyFrames.size();
        }
        return count;
    }

    /** Names, events and list sizes stay available for browsing. Each clip builds once on first use. */
    static final class DeferredBones extends AbstractList<BoneAnimation> {
        private final int size;
        private final long keyframes;
        private List<RawYsmModel.RawBoneAnimation> source;
        private volatile List<BoneAnimation> prepared;

        DeferredBones(List<RawYsmModel.RawBoneAnimation> source) {
            this.source = source;
            this.size = source.size();
            long count = 0;
            for (var bone : source) count += (long) bone.rotation.size() + bone.position.size() + bone.scale.size();
            this.keyframes = count;
        }

        @Override public int size() { return size; }

        @Override public BoneAnimation get(int index) {
            var bones = prepared;
            if (bones != null) return bones.get(index);
            try (var ignored = ModelExpressionParser.begin()) {
                return prepareInScope().get(index);
            }
        }

        synchronized List<BoneAnimation> prepareInScope() {
            if (prepared == null) {
                prepared = buildBones(source);
                source = null;
            }
            return prepared;
        }
    }

    private static List<BoneKeyFrame> parseKeyframes(List<RawYsmModel.RawKeyframe> frames, boolean isRotation) {
        if (frames.isEmpty()) return List.of();
        var source = frames.iterator();
        FrameValues begin = FrameValues.read(source.next(), isRotation);
        var first = new TransitionKeyFrame(begin.tick, begin.pre, begin.post);
        if (!source.hasNext()) return List.of(first);
        List<BoneKeyFrame> result = new ArrayList<>(frames.size());
        result.add(first);
        FrameValues left = begin, end = FrameValues.read(source.next(), isRotation);
        while (true) {
            FrameValues right = source.hasNext() ? FrameValues.read(source.next(), isRotation) : null;
            float duration = end.tick - begin.tick;
            result.add(begin.curved || end.curved
                    ? new CatmullRomKeyFrame(begin.tick, duration, left.post, begin.post, end.pre,
                            right == null ? end.pre : right.pre, end.post)
                    : new LinearKeyFrame(begin.tick, duration, begin.post, end.pre, end.post));
            if (right == null) return result;
            left = begin; begin = end; end = right;
        }
    }

    private record FrameValues(float tick, boolean curved, Vector3v pre, Vector3v post) {
        static FrameValues read(RawYsmModel.RawKeyframe frame, boolean rotation) {
            Vector3v pre = frame.hasPreData ? vector(frame.preData, frame.preVector, rotation) : null;
            Vector3v post = vector(frame.postData, frame.postVector, rotation);
            return new FrameValues(frame.timestamp * 20f, frame.interpolationMode == 2, pre == null ? post : pre, post);
        }

        private static Vector3v vector(Object[] values, RawYsmModel.RawMolangVector typed, boolean rotation) {
            if (typed != null) return Vector3v.fromModelAxes(typed.x(), typed.y(), typed.z(),
                    expression(typed.xExpression()), expression(typed.yExpression()), expression(typed.zExpression()), rotation);
            return Vector3v.fromModelAxes(number(values[0]), number(values[1]), number(values[2]),
                    expression(values[0]), expression(values[1]), expression(values[2]), rotation);
        }

        private static float number(Object value) { return value instanceof Float number ? number : 0; }
        private static IValue expression(Object value) { return value instanceof String text ? parse(text) : null; }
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
