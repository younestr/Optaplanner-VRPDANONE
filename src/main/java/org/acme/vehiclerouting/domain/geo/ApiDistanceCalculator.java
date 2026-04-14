package org.acme.vehiclerouting.domain.geo;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.enterprise.context.ApplicationScoped;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.acme.vehiclerouting.domain.Location;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class ApiDistanceCalculator implements DistanceCalculator {

    private static final int CHUNK_SIZE = 50;

    @ConfigProperty(name = "routing.osrm.table.url")
    String osrmTableBaseUrl;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public ApiDistanceCalculator() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public long calculateDistance(Location from, Location to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("Locations must not be null.");
        }
        if (from == to || sameCoordinates(from, to)) {
            return 0L;
        }
        double[][] matrix = fetchDistanceMatrix(List.of(from), List.of(to));
        return Math.round(matrix[0][0]);
    }

    @Override
    public Map<Location, Map<Location, Long>> calculateBulkDistance(
            Collection<Location> fromLocations,
            Collection<Location> toLocations) {

        List<Location> fromList = new ArrayList<>(fromLocations);
        List<Location> toList = new ArrayList<>(toLocations);

        Map<Location, Map<Location, Long>> fullDistanceMaps = new HashMap<>();
        for (Location source : fromList) {
            fullDistanceMaps.put(source, new HashMap<>());
        }

        if (fromList.isEmpty() || toList.isEmpty()) {
            return fullDistanceMaps;
        }

        for (int sourceStart = 0; sourceStart < fromList.size(); sourceStart += CHUNK_SIZE) {
            int sourceEnd = Math.min(sourceStart + CHUNK_SIZE, fromList.size());
            List<Location> sourceChunk = fromList.subList(sourceStart, sourceEnd);

            for (int destStart = 0; destStart < toList.size(); destStart += CHUNK_SIZE) {
                int destEnd = Math.min(destStart + CHUNK_SIZE, toList.size());
                List<Location> destChunk = toList.subList(destStart, destEnd);

                double[][] distances = fetchDistanceMatrix(sourceChunk, destChunk);

                for (int i = 0; i < sourceChunk.size(); i++) {
                    Location source = sourceChunk.get(i);
                    Map<Location, Long> distanceMap = fullDistanceMaps.get(source);

                    for (int j = 0; j < destChunk.size(); j++) {
                        Location destination = destChunk.get(j);
                        long distanceMeters = Math.round(distances[i][j]);
                        distanceMap.put(destination, distanceMeters);
                    }
                }
            }
        }

        return fullDistanceMaps;
    }

    private double[][] fetchDistanceMatrix(List<Location> sources, List<Location> destinations) {
        try {
            String coordinates = buildCoordinates(sources, destinations);
            String sourceIndexes = buildIndexes(0, sources.size());
            String destinationIndexes = buildIndexes(sources.size(), sources.size() + destinations.size());

            String url = osrmTableBaseUrl
                    + coordinates
                    + "?annotations=distance"
                    + "&sources=" + URLEncoder.encode(sourceIndexes, StandardCharsets.UTF_8)
                    + "&destinations=" + URLEncoder.encode(destinationIndexes, StandardCharsets.UTF_8);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(60))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                throw new IllegalStateException("OSRM API call failed with status " + response.statusCode() + ": " + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());

            if (!root.has("distances") || root.get("distances").isNull()) {
                throw new IllegalStateException("OSRM response does not contain distances: " + response.body());
            }

            JsonNode distancesNode = root.get("distances");
            double[][] matrix = new double[sources.size()][destinations.size()];

            for (int i = 0; i < sources.size(); i++) {
                JsonNode row = distancesNode.get(i);
                if (row == null || row.isNull()) {
                    throw new IllegalStateException("OSRM returned null row for source index " + i + ": " + response.body());
                }

                for (int j = 0; j < destinations.size(); j++) {
                    Location source = sources.get(i);
                    Location destination = destinations.get(j);

                    if (source == destination || sameCoordinates(source, destination)) {
                        matrix[i][j] = 0;
                        continue;
                    }

                    JsonNode valueNode = row.get(j);
                    if (valueNode == null || valueNode.isNull()) {
                        matrix[i][j] = haversineFallbackMeters(source, destination);
                    } else {
                        matrix[i][j] = valueNode.asDouble();
                    }
                }
            }

            return matrix;
        } catch (IOException e) {
            throw new RuntimeException("Failed to fetch OSRM distance matrix", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Failed to fetch OSRM distance matrix", e);
        }
    }

    private String buildCoordinates(List<Location> sources, List<Location> destinations) {
        return Stream.concat(sources.stream(), destinations.stream())
                .map(location -> location.getLongitude() + "," + location.getLatitude())
                .collect(Collectors.joining(";"));
    }

    private String buildIndexes(int startInclusive, int endExclusive) {
        StringBuilder builder = new StringBuilder();
        for (int i = startInclusive; i < endExclusive; i++) {
            if (i > startInclusive) {
                builder.append(';');
            }
            builder.append(i);
        }
        return builder.toString();
    }

    private boolean sameCoordinates(Location a, Location b) {
        return Double.compare(a.getLatitude(), b.getLatitude()) == 0
                && Double.compare(a.getLongitude(), b.getLongitude()) == 0;
    }

    private long haversineFallbackMeters(Location from, Location to) {
        double earthRadius = 6371000.0;
        double lat1 = Math.toRadians(from.getLatitude());
        double lat2 = Math.toRadians(to.getLatitude());
        double deltaLat = Math.toRadians(to.getLatitude() - from.getLatitude());
        double deltaLon = Math.toRadians(to.getLongitude() - from.getLongitude());

        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(lat1) * Math.cos(lat2)
                * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);

        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return Math.round(earthRadius * c);
    }
}