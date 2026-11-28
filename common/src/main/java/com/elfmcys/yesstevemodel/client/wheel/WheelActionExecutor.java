package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelSettings;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SPlayAnimationPacket;
import com.elfmcys.yesstevemodel.network.message.C2SRequestExecuteMolangPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import java.util.ArrayList;
import java.util.Objects;

final class WheelActionExecutor {
    private record Write(String expression, IValue compiled) {}
    private record Operation(IValue read, Write off, Write on) {}
    final PlayerCapability player;
    final WheelCatalog catalog;
    final String modelId, context;

    WheelActionExecutor(PlayerCapability player, WheelCatalog catalog) {
        this.player = player;
        this.catalog = catalog;
        modelId = player.getModelId();
        context = ClientOnlySelection.contextKey();
    }
    boolean current() {
        var client = Minecraft.getInstance();
        return client.player == player.getEntity() && client.player.isAlive() && client.level == player.getEntity().level()
                && Objects.equals(context, ClientOnlySelection.contextKey()) && modelId.equals(player.getModelId())
                && player.getModelAssembly() == catalog.assembly && (!NetworkHandler.isClientConnected() || ServerConfig.CAN_SWITCH_MODEL.get());
    }
    private Write compile(String expression) throws ParseException {
        return new Write(expression, ClientModelSettings.prepareWheelWrite(expression, context, modelId));
    }
    boolean execute(WheelPreset preset) {
        if (!current() || !catalog.valid(preset)) return false;
        if (preset.steps().isEmpty()) { finish(preset.action()); return true; }
        var operations = new ArrayList<Operation>();
        try {
            for (var step : preset.steps()) {
                Write off = compile(catalog.expression(step, false));
                boolean toggle = step.op() == WheelPreset.Op.TOGGLE;
                operations.add(new Operation(toggle ? GeckoLibCache.parseSimpleExpression(catalog.resolve(step).form().getValue()) : null,
                        off, toggle ? compile(catalog.expression(step, true)) : off));
            }
        } catch (ParseException error) { failed(error); return false; }
        var client = Minecraft.getInstance();
        player.executeExpression(evaluator -> {
            var applied = new ArrayList<String>();
            boolean success = false;
            try {
                for (var operation : operations) {
                    if (!current()) return null;
                    Write write = operation.off;
                    if (operation.read != null) {
                        Object value = operation.read.evalUnsafe(evaluator);
                        if (!(value instanceof Number) && !(value instanceof Boolean)) throw new IllegalArgumentException("Invalid checkbox value");
                        if (!(value instanceof Number number ? number.doubleValue() > 0 : (Boolean)value)) write = operation.on;
                    }
                    write.compiled.evalUnsafe(evaluator);
                    applied.add(write.expression);
                }
                success = true;
            } catch (RuntimeException error) { client.execute(() -> failed(error)); }
            boolean finished = success;
            client.execute(() -> {
                if (!current()) return;
                if (NetworkHandler.isClientConnected() && !ServerConfig.LOW_BANDWIDTH_USAGE.get()) {
                    for (String expression : applied) if (!GeckoLibCache.isRoamingVariableAssignment(expression))
                        NetworkHandler.sendToServer(new C2SRequestExecuteMolangPacket(expression, player.getEntity().getId()));
                }
                if (finished) finish(preset.action());
            });
            return null;
        }, true, false, null);
        return true;
    }
    private void failed(Exception error) {
        YesSteveModel.LOGGER.warn("Failed to execute wheel preset for {}", modelId, error);
        if (current()) Minecraft.getInstance().player.sendSystemMessage(WheelScreen.text("invalid"));
    }
    private void finish(WheelPreset.Action action) {
        if (!current()) return;
        var client = Minecraft.getInstance();
        if (action != null) {
            int index = catalog.index(action);
            if (index < 0) return;
            if (NetworkHandler.isClientConnected()) NetworkHandler.sendToServer(new C2SPlayAnimationPacket(index, action.category()));
            else player.requestModelSwitch(action.key());
            if (GeneralConfig.PRINT_ANIMATION_ROULETTE_MSG.get()) client.player.sendSystemMessage(Component.translatable("message.yes_steve_model.model.animation_roulette.play", action.key()));
        }
        client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
    }
}
