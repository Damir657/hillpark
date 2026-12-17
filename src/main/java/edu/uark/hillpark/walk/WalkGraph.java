package edu.uark.hillpark.walk;

import edu.uark.hillpark.data.BaseMap;
import edu.uark.hillpark.data.GeoPoint;

import java.util.ArrayDeque;
import java.util.Arrays;

// Claude's assistance: walking paths as a compact graph
public final class WalkGraph {

    private final double[] lat;
    private final double[] lng;
    private final int[] offsets;   // edges of node i are [offsets[i], offsets[i+1])
    private final int[] targets;
    private final double[] lengths;
    private final int[] component; // connected-component id of each node
    private final int mainComponent;

    // Claude's assistance: builds the graph arrays from the map
    public WalkGraph(BaseMap map) {
        this.lat = map.nodeLat();
        this.lng = map.nodeLng();
        int n = map.nodeCount();

        // Two passes. First count how many edges each node has, then fill them in, so node i's neighbors sit in
        // targets[offsets[i]] up to offsets[i + 1]. Flat arrays take way less memory than a list per node for the
        // whole campus map, and Dijkstra runs faster on them. Every path goes both ways, so each edge is stored twice.
        int[] degree = new int[n];
        for (BaseMap.Way w : map.ways()) {
            for (int i = 0; i + 1 < w.nodes().length; i++) {
                if (w.nodes()[i] == w.nodes()[i + 1]) continue;
                degree[w.nodes()[i]]++;
                degree[w.nodes()[i + 1]]++;
            }
        }
        offsets = new int[n + 1];
        for (int i = 0; i < n; i++) offsets[i + 1] = offsets[i] + degree[i];
        targets = new int[offsets[n]];
        lengths = new double[offsets[n]];
        int[] fill = Arrays.copyOf(offsets, n);
        for (BaseMap.Way w : map.ways()) {
            for (int i = 0; i + 1 < w.nodes().length; i++) {
                int a = w.nodes()[i], b = w.nodes()[i + 1];
                if (a == b) continue;
                double d = node(a).metersTo(node(b));
                targets[fill[a]] = b; lengths[fill[a]++] = d;
                targets[fill[b]] = a; lengths[fill[b]++] = d;
            }
        }
        component = labelComponents(n);
        int[] sizes = new int[n];
        for (int c : component) sizes[c]++;
        int best = 0;
        for (int c = 1; c < n; c++) if (sizes[c] > sizes[best]) best = c;
        mainComponent = best;
    }

    // Claude's assistance: small getters for nodes and edges
    public int size() {
        return lat.length;
    }

    public GeoPoint node(int i) {
        return new GeoPoint(lat[i], lng[i]);
    }

    int edgeStart(int node) { return offsets[node]; }
    int edgeEnd(int node) { return offsets[node + 1]; }
    int target(int edge) { return targets[edge]; }
    double length(int edge) { return lengths[edge]; }

    // Claude's assistance: true if the node is on the main connected path network
    public boolean isMain(int node) {
        return component[node] == mainComponent;
    }

    public int edgeCount() {
        return targets.length / 2;
    }

    // Claude's assistance: labels connected parts with BFS
    private int[] labelComponents(int n) {
        int[] comp = new int[n];
        Arrays.fill(comp, -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        int next = 0;
        for (int s = 0; s < n; s++) {
            if (comp[s] != -1) continue;
            comp[s] = next;
            queue.add(s);
            while (!queue.isEmpty()) {
                int u = queue.poll();
                for (int e = offsets[u]; e < offsets[u + 1]; e++) {
                    int v = targets[e];
                    if (comp[v] == -1) { comp[v] = next; queue.add(v); }
                }
            }
            next++;
        }
        return comp;
    }
}

