package edu.uark.hillpark.transit;

import edu.uark.hillpark.data.GeoPoint;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Claude's assistance: Spring service that looks up addresses
@Service
public class AddressLookup {

    // Claude's assistance: OpenStreetMap address search URL
    private static final String SEARCH = "https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=us"
            + "&viewbox=-94.40,36.25,-93.95,35.95&bounded=1&q=";
    // Claude's assistance: regex that pulls lat and lon out of the JSON reply
    private static final Pattern LAT = Pattern.compile("\"lat\"\\s*:\\s*\"(-?[0-9.]+)\"");
    private static final Pattern LON = Pattern.compile("\"lon\"\\s*:\\s*\"(-?[0-9.]+)\"");

    // Claude's assistance: web client and address cache
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<String, GeoPoint> found = new ConcurrentHashMap<>();

    // Claude's assistance: finds an address, using the cache first
    public Optional<GeoPoint> find(String address) {
        if (address == null || address.isBlank()) return Optional.empty();
        String key = address.trim().toLowerCase(Locale.US);
        GeoPoint known = found.get(key);
        if (known != null) return Optional.of(known);
        Optional<GeoPoint> p = fetch(address.trim());
        p.ifPresent(g -> found.put(key, g));
        return p;
    }

    // Claude's assistance: web request for the coordinates
    private Optional<GeoPoint> fetch(String address) {
        // "123 Main St" alone is ambiguous; assume Fayetteville unless they gave a city or ZIP
        String q = address.contains(",") || address.matches(".*\\b7\\d{4}\\b.*") ? address : address + ", Fayetteville, AR";
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(SEARCH + URLEncoder.encode(q, StandardCharsets.UTF_8)))
                    .header("User-Agent", "HillPark/1.0 (University of Arkansas class project)")
                    .timeout(Duration.ofSeconds(10)).GET().build();
            String body = http.send(req, HttpResponse.BodyHandlers.ofString()).body();
            Matcher lat = LAT.matcher(body), lon = LON.matcher(body);
            if (lat.find() && lon.find()) return Optional.of(new GeoPoint(Double.parseDouble(lat.group(1)), Double.parseDouble(lon.group(1))));
        } catch (IOException e) {
            // no internet or the service is down: same as not found
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Optional.empty();
    }
}
