package edu.uark.hillpark.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

// Claude's assistance: Spring service for campus data
@Service
public class CampusData {

    private final List<ParkingLot> lots;
    private final List<CampusBuilding> buildings;
    private final BaseMap baseMap;

    // Claude's assistance: loads lots, buildings and map at startup
    public CampusData() {
        ObjectMapper json = new ObjectMapper();
        try {
            this.lots = readLots(json.readTree(open("data/lots.json")));
            this.buildings = readBuildings(open("data/buildings.csv"));
            this.baseMap = readBaseMap(json.readTree(open("data/campus_base.json")));
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't load the campus data", e);
        }
    }

    public List<ParkingLot> lots() {
        return lots;
    }

    public List<CampusBuilding> buildings() {
        return buildings;
    }

    public BaseMap baseMap() {
        return baseMap;
    }

    // Claude's assistance: finds a lot by id
    public Optional<ParkingLot> lot(String id) {
        return lots.stream().filter(l -> l.id().equals(id)).findFirst();
    }

    // Claude's assistance: buildings a student could have class in, sorted by name
    public List<CampusBuilding> destinations() {
        return buildings.stream()
                .filter(b -> !List.of("Parking Garage", "Sorority & Fraternity Housing", "Hotel").contains(b.category()))
                .sorted(Comparator.comparing(CampusBuilding::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    // Claude's assistance: finds a building by name
    public Optional<CampusBuilding> building(String name) {
        return buildings.stream().filter(b -> b.name().equals(name)).findFirst();
    }

    // ---------------------------------------------------------------- loading

    // Claude's assistance: opens a file packaged in src/main/resources
    private static InputStream open(String path) throws IOException {
        return new ClassPathResource(path).getInputStream();
    }

    // Claude's assistance: turns a [lat, lng] JSON pair into a GeoPoint
    private static GeoPoint point(JsonNode pair) {
        return new GeoPoint(pair.get(0).asDouble(), pair.get(1).asDouble());
    }

    // Claude's assistance: reads each lot's fields and outline from lots.json
    private static List<ParkingLot> readLots(JsonNode root) {
        List<ParkingLot> out = new ArrayList<>();
        for (JsonNode l : root) {
            List<String> cats = new ArrayList<>();
            l.get("categories").forEach(c -> cats.add(c.asText()));
            List<List<GeoPoint>> rings = new ArrayList<>();
            for (JsonNode ring : l.get("outline")) {
                List<GeoPoint> pts = new ArrayList<>();
                ring.forEach(p -> pts.add(point(p)));
                rings.add(pts);
            }
            out.add(new ParkingLot(l.get("id").asText(), l.get("name").asText(), l.get("type").asText(), List.copyOf(cats),
                    l.get("permits").asText(""), l.get("stalls").asInt(), "official".equals(l.get("stallsSource").asText()),
                    l.get("areaM2").asDouble(), l.get("rules").asText(""), point(l.get("center")), List.copyOf(rings)));
        }
        return List.copyOf(out);
    }

    // Claude's assistance: reads buildings.csv line by line with a BufferedReader
    private static List<CampusBuilding> readBuildings(InputStream in) throws IOException {
        List<CampusBuilding> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String header = r.readLine();
            if (header == null) return List.of();
            String line;
            while ((line = r.readLine()) != null) {
                List<String> f = Csv.split(line);
                out.add(new CampusBuilding(f.get(0), f.get(1), new GeoPoint(Double.parseDouble(f.get(2)), Double.parseDouble(f.get(3)))));
            }
        }
        return List.copyOf(out);
    }

    // Claude's assistance: decodes the compressed map file
    private static BaseMap readBaseMap(JsonNode root) {
        JsonNode origin = root.get("origin");
        double lat0 = origin.get(0).asDouble(), lng0 = origin.get(1).asDouble(), q = origin.get(2).asDouble();
        JsonNode nodes = root.get("nodes");
        int n = nodes.size() / 2;
        double[] lat = new double[n], lng = new double[n];
        for (int i = 0; i < n; i++) {
            lat[i] = lat0 + nodes.get(2 * i).asInt() / q;
            lng[i] = lng0 + nodes.get(2 * i + 1).asInt() / q;
        }
        List<BaseMap.Way> ways = new ArrayList<>();
        for (JsonNode w : root.get("ways")) {
            JsonNode ids = w.get("n");
            int[] arr = new int[ids.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = ids.get(i).asInt();
            ways.add(new BaseMap.Way(w.get("k").asInt(), w.has("nm") ? w.get("nm").asText() : "", w.has("o") ? w.get("o").asInt() : 0, arr));
        }
        JsonNode p = root.get("planned");
        JsonNode pc = p.get("c");
        BaseMap.Planned planned = new BaseMap.Planned(p.get("name").asText(),
                new GeoPoint(lat0 + pc.get(0).asInt() / q, lng0 + pc.get(1).asInt() / q), p.get("stalls").asInt(), p.get("note").asText());
        return new BaseMap(lat, lng, List.copyOf(ways), rings(root.get("buildings"), "r", lat0, lng0, q),
                rings(root.get("green"), null, lat0, lng0, q), rings(root.get("water"), null, lat0, lng0, q),
                rings(root.get("pitches"), null, lat0, lng0, q), planned);
    }

    // Claude's assistance: decodes map shapes into points
    private static List<List<GeoPoint>> rings(JsonNode arr, String field, double lat0, double lng0, double q) {
        List<List<GeoPoint>> out = new ArrayList<>();
        for (JsonNode item : arr) {
            JsonNode flat = field == null ? item : item.get(field);
            List<GeoPoint> ring = new ArrayList<>(flat.size() / 2);
            for (int i = 0; i + 1 < flat.size(); i += 2) {
                ring.add(new GeoPoint(lat0 + flat.get(i).asInt() / q, lng0 + flat.get(i + 1).asInt() / q));
            }
            out.add(ring);
        }
        return List.copyOf(out);
    }
}

