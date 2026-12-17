package edu.uark.hillpark.walk;

import edu.uark.hillpark.data.CampusBuilding;
import edu.uark.hillpark.data.CampusData;
import edu.uark.hillpark.data.GeoPoint;
import edu.uark.hillpark.data.ParkingLot;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Claude's assistance: Spring service for walking distances and routes
@Service
public class WalkRouter {

    private final WalkGraph graph;
    private final NearestNode snapper;
    // Claude's assistance: thread-safe caches of lot exits and building map points
    // Spring only makes one WalkRouter for the whole app, so every user shares these caches and two people
    // can search at the same time. That's why they're ConcurrentHashMap and synchronized. The tree cache
    // below drops the least recently used tree past 160 so memory doesn't keep growing.
    private final Map<String, List<Exit>> lotExits = new ConcurrentHashMap<>();
    private final Map<String, NearestNode.Snap> buildingSnaps = new ConcurrentHashMap<>();
    // Claude's assistance: cache of recent shortest-path trees
    private final Map<Integer, ShortestPaths> nodeTrees = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, ShortestPaths> eldest) {
            return size() > 160;
        }
    });

    public WalkRouter(CampusData data) {
        this.graph = new WalkGraph(data.baseMap());
        this.snapper = new NearestNode(graph);
    }

    public WalkGraph graph() {
        return graph;
    }

    // Claude's assistance: record for one lot exit
    private record Exit(GeoPoint at, double fromCenterM, NearestNode.Snap snap) { }

    // Claude's assistance: a possible lot exit every 15 m along the lot outline
    private static final double EXIT_SPACING_M = 15;

    // Claude's assistance: exit points along the lot's edges
    private List<Exit> exits(ParkingLot lot) {
        return lotExits.computeIfAbsent(lot.id(), k -> {
            List<Exit> out = new ArrayList<>();
            out.add(new Exit(lot.center(), 0, snapper.nearest(lot.center())));
            for (List<GeoPoint> ring : lot.outline()) {
                for (int i = 0; i + 1 < ring.size(); i++) {
                    GeoPoint a = ring.get(i), b = ring.get(i + 1);
                    int steps = Math.max(1, (int) Math.ceil(a.metersTo(b) / EXIT_SPACING_M));
                    for (int s = 0; s < steps; s++) {
                        double f = (double) s / steps;
                        GeoPoint p = new GeoPoint(a.lat() + (b.lat() - a.lat()) * f, a.lng() + (b.lng() - a.lng()) * f);
                        out.add(new Exit(p, lot.center().metersTo(p), snapper.nearest(p)));
                    }
                }
            }
            return List.copyOf(out);
        });
    }

    // Claude's assistance: the building's nearest path point, cached
    private NearestNode.Snap buildingSnap(CampusBuilding b) {
        return buildingSnaps.computeIfAbsent(b.name(), k -> snapper.nearest(b.location()));
    }

    // Claude's assistance: lot exit with the shortest walk
    private Exit bestExit(ParkingLot lot, ShortestPaths fromBuilding) {
        Exit best = null;
        double bestM = Double.POSITIVE_INFINITY;
        for (Exit e : exits(lot)) {
            double m = e.fromCenterM() + e.snap().meters() + fromBuilding.distanceTo(e.snap().node());
            if (m < bestM) {
                bestM = m;
                best = e;
            }
        }
        return best;
    }

    // Claude's assistance: walking meters from a lot to a building
    public double meters(ParkingLot lot, CampusBuilding building) {
        NearestNode.Snap b = buildingSnap(building);
        ShortestPaths fromBuilding = treeAt(b.node());   // the network is undirected: building → exit = exit → building
        Exit e = bestExit(lot, fromBuilding);
        return e.fromCenterM() + e.snap().meters() + fromBuilding.distanceTo(e.snap().node()) + b.meters();
    }

    // Claude's assistance: walking route from lot to building
    public List<GeoPoint> route(ParkingLot lot, CampusBuilding building) {
        ShortestPaths fromBuilding = treeAt(buildingSnap(building).node());
        Exit e = bestExit(lot, fromBuilding);
        List<Integer> path = new ArrayList<>(fromBuilding.pathTo(e.snap().node()));
        Collections.reverse(path);
        List<GeoPoint> out = new ArrayList<>();
        out.add(e.at());
        for (int node : path) out.add(graph.node(node));
        out.add(building.location());
        return out;
    }

    // Claude's assistance: walking meters between two points
    public double meters(GeoPoint from, GeoPoint to) {
        NearestNode.Snap a = snapper.nearest(from);
        NearestNode.Snap b = snapper.nearest(to);
        return a.meters() + treeAt(a.node()).distanceTo(b.node()) + b.meters();
    }

    public double meters(CampusBuilding building, GeoPoint to) {
        NearestNode.Snap a = buildingSnap(building);
        NearestNode.Snap b = snapper.nearest(to);
        return a.meters() + treeAt(a.node()).distanceTo(b.node()) + b.meters();
    }

    // Claude's assistance: the walking route between two points
    public List<GeoPoint> route(GeoPoint from, GeoPoint to) {
        NearestNode.Snap a = snapper.nearest(from);
        List<GeoPoint> out = new ArrayList<>();
        out.add(from);
        for (int node : treeAt(a.node()).pathTo(snapper.nearest(to).node())) out.add(graph.node(node));
        out.add(to);
        return out;
    }

    // Claude's assistance: gets or builds a shortest-path tree (thread-safe)
    private ShortestPaths treeAt(int node) {
        synchronized (nodeTrees) {
            return nodeTrees.computeIfAbsent(node, n -> new ShortestPaths(graph, n));
        }
    }
}

