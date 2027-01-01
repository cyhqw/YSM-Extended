package com.elfmcys.yesstevemodel.client.model.processor;

record ControllerSlot(String name, String event) {
    static ControllerSlot of(String prefix, String slot) {
        return new ControllerSlot(prefix + "." + slot, prefix + "_ctrl_" + slot);
    }

    static boolean matches(String key, String base, boolean allowBase, boolean namedSuffix) {
        int length = base.length();
        if (!key.startsWith(base)) return false;
        if (key.length() == length) return allowBase;
        if (key.length() <= length + 1 || key.charAt(length) != '_') return false;
        return namedSuffix ? key.indexOf('.', length + 1) < 0
                : key.length() == length + 2 && isNumbered(key.charAt(length + 1));
    }

    static boolean isNumbered(char digit) {
        return digit >= '0' && digit <= '7';
    }

    String fromEvent(String key) {
        return name + key.substring(event.length());
    }
}
