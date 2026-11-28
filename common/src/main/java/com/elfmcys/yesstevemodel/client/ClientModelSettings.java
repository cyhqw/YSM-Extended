package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.client.animation.molang.struct.RoamingStruct;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.variable.ScopedVariableBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.MolangValue;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import com.elfmcys.yesstevemodel.molang.parser.ast.*;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SRequestExecuteMolangPacket;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Persists the resulting values of local model controls, rather than replaying their actions. */
public final class ClientModelSettings {
    private static final Pattern VARIABLE_PATH = Pattern.compile("v\\.[a-z_][a-z0-9_]*(?:\\.[a-z_][a-z0-9_]*)?");

    private ClientModelSettings() {}

    public static boolean isEnabled() {
        return ClientOnlyMode.isActive() || NetworkHandler.isClientConnected();
    }

    public static void execute(AnimatableEntity<?> animatable, String expression) throws ParseException {
        IValue value = GeckoLibCache.parseSimpleExpression(expression);
        String context = ClientOnlySelection.contextKey();
        if (isEnabled() && context != null && animatable instanceof PlayerCapability player && player.isLocalPlayerModel()) {
            String modelId = player.getModelId();
            IValue captured = capture(value, values -> ClientOnlySelection.saveModelSettings(context, modelId, values));
            // UI expressions are evaluated later, potentially after leaving the world or switching models.
            animatable.executeExpression(evaluator -> matches(player, context, modelId) ? captured.evalUnsafe(evaluator) : null,
                    true, false, null);
        } else {
            animatable.executeExpression(value, true, false, null);
        }
    }

    public static void applyControl(AnimatableEntity<?> animatable, String expression) throws ParseException {
        execute(animatable, expression);
        if (!GeckoLibCache.isRoamingVariableAssignment(expression) && NetworkHandler.isClientConnected() && !ServerConfig.LOW_BANDWIDTH_USAGE.get()) {
            NetworkHandler.sendToServer(new C2SRequestExecuteMolangPacket(expression, animatable.getEntity().getId()));
        }
    }

    /** Called after the new animation storage exists; defaults and player.init run before this restore. */
    public static void restore(PlayerCapability player) {
        if (!isEnabled() || !player.isLocalPlayerModel() || !player.isModelReady()) return;
        String context = ClientOnlySelection.contextKey();
        if (context == null) return;
        String modelId = player.getModelId();
        player.executeExpression(evaluator -> {
            if (matches(player, context, modelId)) restore(player, evaluator, context, modelId, true);
            return null;
        }, true, false, null);
    }

    /** Execute server edits normally, then restore preferences before their reset values can be persisted. */
    public static void executeFromServer(PlayerCapability player, IValue value) {
        String context = ClientOnlySelection.contextKey();
        if (ClientOnlyMode.isActive() || !NetworkHandler.isClientConnected() || !player.isLocalPlayerModel() || context == null) {
            player.executeExpression(value, true, false, null);
            return;
        }
        String modelId = player.getModelId();
        player.executeExpression(evaluator -> {
            if (!matches(player, context, modelId)) return null;
            RoamingStruct roaming = player.getServerVarContainer() instanceof RoamingStruct struct ? struct : null;
            boolean notify = roaming != null && roaming.areChangeNotificationsEnabled();
            if (roaming != null) roaming.setChangeNotificationsEnabled(false);
            try {
                return value.evalUnsafe(evaluator);
            } finally {
                try {
                    restore(player, evaluator, context, modelId, false);
                } finally {
                    if (roaming != null) roaming.setChangeNotificationsEnabled(notify);
                }
            }
        }, true, false, null);
    }

    private static void restore(PlayerCapability player, ExpressionEvaluator<?> evaluator, String context,
                                String modelId, boolean syncAllOrdinary) {
        // Read when evaluated so a queued restore cannot undo a newer local edit.
        Map<String, Float> saved = ClientOnlySelection.getModelSettings(modelId);
        String expression = restoreExpression(saved);
        if (expression.isEmpty()) return;
        try {
            IValue value = GeckoLibCache.parseSimpleExpression(expression);
            Map<String, Float> ordinary = new LinkedHashMap<>();
            if (!ClientOnlyMode.isActive() && NetworkHandler.isClientConnected() && value instanceof MolangValue molang) {
                Map<String, Expression> targets = new LinkedHashMap<>();
                molang.getExpressions().forEach(child -> collectAssignments(child, targets));
                targets.forEach((name, target) -> {
                    if (name.startsWith("v.roaming.")) return; // RoamingStruct uses the original feedback packet.
                    Object current = evaluator.eval(target);
                    Float expected = saved.get(name);
                    if (syncAllOrdinary || !(current instanceof Number number) || number.floatValue() != expected) {
                        ordinary.put(name, expected);
                    }
                });
            }
            value.evalUnsafe(evaluator);
            if (!ordinary.isEmpty()) {
                // Keep network sends on the client thread, with another check after asynchronous evaluation.
                Minecraft.getInstance().execute(() -> {
                    if (matches(player, context, modelId) && !ClientOnlyMode.isActive() && NetworkHandler.isClientConnected()
                            && Minecraft.getInstance().player == player.getEntity()) {
                        Map<String, Float> latest = new LinkedHashMap<>(ClientOnlySelection.getModelSettings(modelId));
                        latest.keySet().retainAll(ordinary.keySet());
                        NetworkHandler.sendToServer(new C2SRequestExecuteMolangPacket(restoreExpression(latest), player.getEntity().getId()));
                    }
                });
            }
        } catch (ParseException e) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to restore local model settings for {}", modelId, e);
        }
    }

    private static boolean matches(PlayerCapability player, String context, String modelId) {
        return isEnabled() && context.equals(ClientOnlySelection.contextKey()) && modelId.equals(player.getModelId());
    }

    static IValue capture(IValue value, Consumer<Map<String, Float>> sink) {
        Map<String, Expression> targets = new LinkedHashMap<>();
        if (value instanceof MolangValue molang) {
            molang.getExpressions().forEach(expression -> collectAssignments(expression, targets));
        }
        if (targets.isEmpty()) return value;
        return evaluator -> {
            Object result = value.evalUnsafe(evaluator);
            Map<String, Float> values = new LinkedHashMap<>();
            // Read with the same evaluator immediately after the edit, before another animation or UI edit runs.
            targets.forEach((name, target) -> {
                Object current = evaluator.eval(target);
                Float number = null;
                if (current instanceof Number numeric) number = numeric.floatValue();
                else if (current instanceof Boolean flag) number = flag ? 1.0f : 0.0f;
                if (number != null && Float.isFinite(number)) values.put(name, number);
            });
            if (!values.isEmpty()) sink.accept(Map.copyOf(values));
            return result;
        };
    }

    public static IValue prepareWheelWrite(String expression, String context, String modelId) throws ParseException {
        return capture(GeckoLibCache.parseSimpleExpression(expression), values -> ClientOnlySelection.saveModelSettings(context, modelId, values));
    }

    static String restoreExpression(Map<String, Float> values) {
        StringBuilder expression = new StringBuilder();
        values.forEach((name, value) -> {
            if (name != null && VARIABLE_PATH.matcher(name).matches() && value != null && Float.isFinite(value)) {
                // The Molang lexer accepts decimal literals, but not Float.toString's exponent notation.
                expression.append(name).append('=').append(new BigDecimal(value.toString()).toPlainString()).append(';');
            }
        });
        return expression.toString();
    }

    private static void collectAssignments(Expression expression, Map<String, Expression> targets) {
        if (expression instanceof BinaryExpression binary) {
            if (binary.op() == BinaryExpression.Op.ASSIGN) {
                String name = variablePath(binary.left());
                if (name != null && VARIABLE_PATH.matcher(name).matches()) targets.put(name, binary.left());
            }
            collectAssignments(binary.left(), targets);
            // An arrow evaluates its right hand side on another entity, outside this player's settings.
            if (binary.op() != BinaryExpression.Op.ARROW) collectAssignments(binary.right(), targets);
        } else if (expression instanceof BinaryOperationExpression binary) {
            collectAssignments(binary.getLeft(), targets);
            collectAssignments(binary.getRight(), targets);
        } else if (expression instanceof ExecutionScopeExpression scope) {
            scope.expressions().forEach(child -> collectAssignments(child, targets));
        } else if (expression instanceof TernaryConditionalExpression ternary) {
            collectAssignments(ternary.condition(), targets);
            collectAssignments(ternary.trueExpression(), targets);
            collectAssignments(ternary.falseExpression(), targets);
        } else if (expression instanceof UnaryExpression unary) {
            collectAssignments(unary.expression(), targets);
        } else if (expression instanceof CallExpression call) {
            for (int index = 0; index < call.arguments().size(); index++) {
                collectAssignments(call.arguments().getExpression(index), targets);
            }
        }
    }

    @Nullable
    private static String variablePath(Expression expression) {
        if (expression instanceof AssignableVariableExpression variable) {
            String name = ScopedVariableBinding.getVariableName(variable.target());
            return name == null ? null : "v." + name;
        }
        if (expression instanceof StructAccessExpression access) {
            String parent = variablePath(access.left());
            return parent == null ? null : parent + "." + StringPool.getString(access.path());
        }
        return null;
    }
}
