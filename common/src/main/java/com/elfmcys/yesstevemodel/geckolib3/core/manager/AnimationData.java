package com.elfmcys.yesstevemodel.geckolib3.core.manager;

import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;

import java.util.Collections;
import java.util.List;

public class AnimationData {
    public float limbSwing;
    private final List<IAnimationController> animationControllers = new ReferenceArrayList<>(0);
    private final List<IAnimationController> orderedControllers = Collections.unmodifiableList(this.animationControllers);

    private final Object2ReferenceOpenHashMap<String, IAnimationController> animationControllerMap = new Object2ReferenceOpenHashMap<>(0);

    public float startTick = -1.0f;

    private float resetTickLength = 3.0f;

    public void addAnimationController(IAnimationController<?> value) {
        this.animationControllers.add(value);
        this.animationControllerMap.put(value.getName(), value);
    }

    public float getResetSpeed() {
        return this.resetTickLength;
    }

    /**
     * 这是任何没有动画的骨骼恢复到其初始位置所需的时间
     *
     * @param resetTickLength 重置时所需的 tick。不能为负数
     */
    public void setResetSpeedInTicks(float resetTickLength) {
        this.resetTickLength = resetTickLength < 0 ? 0 : resetTickLength;
    }

    public List<IAnimationController> getAnimationControllers() {
        return this.orderedControllers;
    }

    public IAnimationController getAnimationControllerByName(String name) {
        return this.animationControllerMap.get(name);
    }

    public void clear() {
        this.limbSwing = 0.0f;
        this.startTick = -1.0f;
        this.resetTickLength = 3.0f;
        for (IAnimationController controller : this.animationControllers) {
            controller.reset();
        }
        this.animationControllers.clear();
        this.animationControllerMap.clear();
    }
}
