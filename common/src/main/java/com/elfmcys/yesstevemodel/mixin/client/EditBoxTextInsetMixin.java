package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EditBox.class)
abstract class EditBoxTextInsetMixin {
    @Shadow private int textX;
    @Shadow private int textY;

    @Inject(method = "updateTextPosition", at = @At("TAIL"))
    private void ysm$applyTextInset(CallbackInfo ci) {
        if ((Object) this instanceof WhiteRoundedUi.TextInset inset) {
            EditBox box = (EditBox) (Object) this;
            this.textX = box.getX() + inset.textInsetLeft();
            this.textY = box.getY() + inset.textInsetTop();
        }
    }
}
