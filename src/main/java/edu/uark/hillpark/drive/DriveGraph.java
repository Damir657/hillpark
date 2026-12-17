package edu.uark.hillpark.drive;

import edu.uark.hillpark.data.BaseMap;
import edu.uark.hillpark.data.GeoPoint;

import java.util.Arrays;
import java.util.PriorityQueue;

// Claude's assistance: road network graph for drive times
public final class DriveGraph {

    // Claude's assistance: assumed speed for each road class, fastest first
    static final double[] SPEED_KMH = {56, 48, 40, 32, 15};

    private final BaseMap map;
    private final int n;
    private final int[] fwdStart, fwdTo, fwdEdge;   // outgoing adjacency
    private final int[] revStart, revTo, revEdge;   // incoming adjacency (for backward search)
    private final double[] seconds;                 // free-flow seconds per edge
    private final int[] roadClass;
    private final GeoPoint[] mid;                   // edge midpoints, for matching traffic points
    private final boolean[] drivable;               // node touches a drivable edge

    // Claude's assistance: builds the road graph arrays
    public DriveGraph(BaseMap map) {
        this.map = map;
        this.n = map.nodeCount();
        int m = 0;
        for (BaseMap.Way w : map.ways()) {
            if (w.roadClass() > 4) continue;
            int segs = w.nodes().length - 1;
            m += w.oneWay() == 0 ? 2 * segs : segs;
        }
        int[] from = new int[m], to = new int[m];
        seconds = new double[m];
        roadClass = new int[m];
        mid = new GeoPoint[m];
        drivable = new boolean[n];
        int e = 0;
        for (BaseMap.Way w : map.ways()) {
            if (w.roadClass() > 4) continue;
            double mps = SPEED_KMH[w.roadClass()] / 3.6;
            for (int i = 0; i + 1 < w.nodes().length; i++) {
                int a = w.nodes()[i], b = w.nodes()[i + 1];
                double len = map.node(a).metersTo(map.node(b));
                GeoPoint md = new GeoPoint((map.nodeLat()[a] + map.nodeLat()[b]) / 2, (map.nodeLng()[a] + map.nodeLng()[b]) / 2);
                drivable[a] = drivable[b] = true;
                if (w.oneWay() >= 0) { from[e] = a; to[e] = b; seconds[e] = len / mps; roadClass[e] = w.roadClass(); mid[e] = md; e++; }
                if (w.oneWay() <= 0) { from[e] = b; to[e] = a; seconds[e] = len / mps; roadClass[e] = w.roadClass(); mid[e] = md; e++; }
            }
        }
        fwdStart = new int[n + 1]; fwdTo = new int[m]; fwdEdge = new int[m];
        revStart = new int[n + 1]; revTo = new int[m]; revEdge = new int[m];
        for (int i = 0; i < m; i++) { fwdStart[from[i] + 1]++; revStart[to[i] + 1]++; }
        for (int i = 0; i < n; i++) { fwdStart[i + 1] += fwdStart[i]; revStart[i + 1] += revStart[i]; }
        int[] fFill = Arrays.copyOf(fwdStart, n), rFill = Arrays.copyOf(revStart, n);
        for (int i = 0; i < m; i++) {
            fwdTo[fFill[from[i]]] = to[i]; fwdEdge[fFill[from[i]]++] = i;
            revTo[rFill[to[i]]] = from[i]; revEdge[rFill[to[i]]++] = i;
        }
    }

    // Claude's assistance: small getters for edges and nodes
    public int edgeCount() { return seconds.length; }
    public int roadClass(int edge) { return roadClass[edge]; }
    public GeoPoint midpoint(int edge) { return mid[edge]; }
    public double freeFlowSeconds(int edge) { return seconds[edge]; }
    public boolean isDrivable(int node) { return drivable[node]; }
    public int size() { return n; }
    public GeoPoint node(int i) { return map.node(i); }

    // Claude's assistance: Dijkstra drive times with traffic
    public double[] times(int source, boolean backward, double[] slowdown) {
        double[] dist = new double[n];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        dist[source] = 0;
        int[] start = backward ? revStart : fwdStart, nbr = backward ? revTo : fwdTo, edge = backward ? revEdge : fwdEdge;
        PriorityQueue<double[]> queue = new PriorityQueue<>((x, y) -> Double.compare(x[0], y[0]));
        queue.add(new double[]{0, source});
        while (!queue.isEmpty()) {
            double[] cur = queue.poll();
            int u = (int) cur[1];
            if (cur[0] > dist[u]) continue;
            for (int k = start[u]; k < start[u + 1]; k++) {
                int v = nbr[k];
                double nd = dist[u] + seconds[edge[k]] * slowdown[edge[k]];
                if (nd < dist[v]) { dist[v] = nd; queue.add(new double[]{nd, v}); }
            }
        }
        return dist;
    }
}
