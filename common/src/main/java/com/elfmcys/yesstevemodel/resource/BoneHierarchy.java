package com.elfmcys.yesstevemodel.resource;

/** Stable indices with a separate parent-first calculation order. No recursive traversal. */
public final class BoneHierarchy {
    private BoneHierarchy() {}

    public static int[] calculationOrder(int[] parents) {
        int[] order = new int[parents.length];
        int[] path = new int[parents.length];
        byte[] visited = new byte[parents.length];
        int count = 0;
        for (int start = 0; start < parents.length; start++) {
            int current = start, depth = 0;
            while (current != -1 && visited[current] == 0) {
                visited[current] = 1;
                path[depth++] = current;
                int parent = parents[current];
                if (parent < -1 || parent >= parents.length) throw new IllegalArgumentException("Invalid bone parent: " + parent);
                current = parent;
            }
            if (current != -1 && visited[current] == 1) throw new IllegalArgumentException("Cyclic bone hierarchy at index " + current);
            while (depth > 0) {
                int bone = path[--depth];
                visited[bone] = 2;
                order[count++] = bone;
            }
        }
        return order;
    }
}
