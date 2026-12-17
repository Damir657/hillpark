package edu.uark.hillpark.walk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

// Claude's assistance: shortest walking distances (Dijkstra)
public final class ShortestPaths {

    private final int source;
    private final double[] dist;
    private final int[] prev;

    // Claude's assistance: record for a queue entry (point + distance so far)
    private record Entry(int node, double dist) { }

    // Claude's assistance: Dijkstra's algorithm with a PriorityQueue
    public ShortestPaths(WalkGraph g, int source) {
        this.source = source;
        int n = g.size();
        dist = new double[n];
        prev = new int[n];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        Arrays.fill(prev, -1);
        dist[source] = 0;
        PriorityQueue<Entry> queue = new PriorityQueue<>((a, b) -> Double.compare(a.dist(), b.dist()));
        queue.add(new Entry(source, 0));
        while (!queue.isEmpty()) {
            Entry cur = queue.poll();
            int u = cur.node();
            if (cur.dist() > dist[u]) continue; // stale entry: u was already settled with a shorter distance
            for (int e = g.edgeStart(u); e < g.edgeEnd(u); e++) {
                int v = g.target(e);
                double nd = dist[u] + g.length(e);
                if (nd < dist[v]) {
                    dist[v] = nd;
                    prev[v] = u;
                    queue.add(new Entry(v, nd));
                }
            }
        }
    }

    // Claude's assistance: getters for the start point and the distance to a point
    public int source() {
        return source;
    }

    public double distanceTo(int node) {
        return dist[node];
    }

    // Claude's assistance: walks prev[] back from the end to rebuild the route
    public List<Integer> pathTo(int node) {
        if (Double.isInfinite(dist[node])) return List.of();
        List<Integer> path = new ArrayList<>();
        for (int v = node; v != -1; v = prev[v]) path.add(v);
        Collections.reverse(path);
        return path;
    }
}

