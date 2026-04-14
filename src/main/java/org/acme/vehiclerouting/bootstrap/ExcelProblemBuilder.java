package org.acme.vehiclerouting.bootstrap;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;

import org.acme.vehiclerouting.domain.Customer;
import org.acme.vehiclerouting.domain.Depot;
import org.acme.vehiclerouting.domain.Location;
import org.acme.vehiclerouting.domain.MilkType;
import org.acme.vehiclerouting.domain.Vehicle;
import org.acme.vehiclerouting.domain.VehicleRoutingSolution;
import org.acme.vehiclerouting.domain.VehicleType;
import org.acme.vehiclerouting.domain.VoltageType;
import org.acme.vehiclerouting.domain.geo.DistanceCalculator;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

@ApplicationScoped
public class ExcelProblemBuilder {

    private static final AtomicLong sequence = new AtomicLong();

    @Inject
    DistanceCalculator distanceCalculator;

    public VehicleRoutingSolution buildFromExcel(String filePath) {
        return buildFromExcel(filePath, 5, 10, 8000, 25000);
    }

    public VehicleRoutingSolution buildFromExcel(
            String filePath,
            int soloVehiclesPerDepot,
            int citerneVehiclesPerDepot,
            int soloCapacity,
            int citerneCapacity) {

        if (filePath == null || filePath.trim().isEmpty()) {
            throw new IllegalArgumentException("filePath must not be null or empty");
        }

        if (soloVehiclesPerDepot < 0 || citerneVehiclesPerDepot < 0) {
            throw new IllegalArgumentException("Vehicle counts must be >= 0");
        }

        if (soloCapacity <= 0 || citerneCapacity <= 0) {
            throw new IllegalArgumentException("Vehicle capacities must be > 0");
        }

        List<Customer> customerList = new ArrayList<>();
        List<Depot> depotList = new ArrayList<>();
        List<Vehicle> vehicleList = new ArrayList<>();
        List<Location> locationList = new ArrayList<>();
        Map<String, ZoneDepotSeed> zoneSeedMap = new LinkedHashMap<>();
        DataFormatter formatter = new DataFormatter();

        try (InputStream inputStream = new FileInputStream(filePath);
             Workbook workbook = new XSSFWorkbook(inputStream)) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new IllegalStateException("Excel workbook does not contain any sheet");
            }

            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                throw new IllegalStateException("Excel sheet is empty");
            }

            Map<String, Integer> columnIndexMap = buildColumnIndexMap(headerRow, formatter);

            int zoneCol = requireColumn(columnIndexMap, "ZONE");
            int accessCol = requireColumn(columnIndexMap, "ACCESSIBILITE");
            int xCol = requireColumn(columnIndexMap, "X");
            int yCol = requireColumn(columnIndexMap, "Y");
            int milkCol = requireColumn(columnIndexMap, "TYPE DE LAIT");
            int voltageCol = requireColumn(columnIndexMap, "VOLTAGE");
            int demandCol = requireColumn(columnIndexMap, "DEMANDE");

            int firstDataRow = sheet.getFirstRowNum() + 1;
            int lastDataRow = sheet.getLastRowNum();

            for (int rowIndex = firstDataRow; rowIndex <= lastDataRow; rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                if (row == null || isRowEmpty(row, formatter)) {
                    continue;
                }

                String zone = getRequiredString(row, zoneCol, formatter, "Zone", rowIndex);
                double latitude = getRequiredDouble(row, xCol, formatter, "X", rowIndex);
                double longitude = getRequiredDouble(row, yCol, formatter, "Y", rowIndex);
                long demand = getDemand(row, demandCol, formatter, rowIndex);
                VehicleType accessibility = parseVehicleType(getRequiredString(row, accessCol, formatter, "Accessibilité", rowIndex));
                MilkType milkType = parseMilkType(getRequiredString(row, milkCol, formatter, "Type de lait", rowIndex));
                VoltageType voltage = parseVoltageType(getRequiredString(row, voltageCol, formatter, "Voltage", rowIndex));

                zoneSeedMap.putIfAbsent(zone, new ZoneDepotSeed(zone, latitude, longitude));

                Location customerLocation = new Location(sequence.incrementAndGet(), latitude, longitude);
                Customer customer = new Customer(
                        sequence.incrementAndGet(),
                        customerLocation,
                        (int) demand,
                        accessibility,
                        milkType,
                        voltage
                );

                customerList.add(customer);
                locationList.add(customerLocation);
            }

        } catch (IOException e) {
            throw new RuntimeException("Failed to read Excel file: " + filePath, e);
        }

        if (customerList.isEmpty()) {
            throw new IllegalStateException("No customers were loaded from Excel file: " + filePath);
        }

        for (ZoneDepotSeed seed : zoneSeedMap.values()) {
            Depot depot = new Depot(
                    sequence.incrementAndGet(),
                    seed.zoneName,
                    new Location(sequence.incrementAndGet(), seed.latitude, seed.longitude)
            );
            depotList.add(depot);
            locationList.add(depot.getLocation());

            for (int i = 0; i < soloVehiclesPerDepot; i++) {
                vehicleList.add(new Vehicle(
                        sequence.incrementAndGet(),
                        soloCapacity,
                        depot,
                        VehicleType.SOLO,
                        VoltageType.V220
                ));
            }

            for (int i = 0; i < citerneVehiclesPerDepot; i++) {
                vehicleList.add(new Vehicle(
                        sequence.incrementAndGet(),
                        citerneCapacity,
                        depot,
                        VehicleType.CITERNE,
                        VoltageType.V380
                ));
            }
        }

        distanceCalculator.initDistanceMaps(locationList);

        Location southWestCorner = computeSouthWest(locationList);
        Location northEastCorner = computeNorthEast(locationList);

        return new VehicleRoutingSolution(
                "excel",
                locationList,
                depotList,
                vehicleList,
                customerList,
                southWestCorner,
                northEastCorner
        );
    }

    private Map<String, Integer> buildColumnIndexMap(Row headerRow, DataFormatter formatter) {
        Map<String, Integer> indexMap = new LinkedHashMap<>();
        short lastCellNum = headerRow.getLastCellNum();

        for (int i = 0; i < lastCellNum; i++) {
            Cell cell = headerRow.getCell(i);
            String raw = formatter.formatCellValue(cell);
            if (raw == null) {
                continue;
            }
            String normalized = normalizeHeader(raw);
            if (!normalized.isEmpty()) {
                indexMap.put(normalized, i);
            }
        }

        return indexMap;
    }

    private int requireColumn(Map<String, Integer> columnIndexMap, String columnName) {
        Integer index = columnIndexMap.get(columnName);
        if (index == null) {
            throw new IllegalStateException("Missing required column: " + columnName);
        }
        return index;
    }

    private String normalizeHeader(String value) {
        return value == null
                ? ""
                : value.trim()
                        .replace("é", "e")
                        .replace("è", "e")
                        .replace("ê", "e")
                        .replace("à", "a")
                        .replace("ù", "u")
                        .replace("ï", "i")
                        .replace("î", "i")
                        .replace("ô", "o")
                        .toUpperCase();
    }

    private String getRequiredString(Row row, int cellIndex, DataFormatter formatter, String columnName, int rowIndex) {
        Cell cell = row.getCell(cellIndex);
        String value = formatter.formatCellValue(cell);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("Missing value for column '" + columnName + "' at row " + (rowIndex + 1));
        }
        return value.trim();
    }

    private double getRequiredDouble(Row row, int cellIndex, DataFormatter formatter, String columnName, int rowIndex) {
        String value = getRequiredString(row, cellIndex, formatter, columnName, rowIndex);
        try {
            return Double.parseDouble(value.replace(",", "."));
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Invalid numeric value for column '" + columnName + "' at row " + (rowIndex + 1) + ": " + value, e);
        }
    }

    private long getDemand(Row row, int cellIndex, DataFormatter formatter, int rowIndex) {
        Cell cell = row.getCell(cellIndex);
        String value = formatter.formatCellValue(cell);
        if (value == null || value.trim().isEmpty()) {
            return 0L;
        }
        try {
            return Math.round(Double.parseDouble(value.trim().replace(",", ".")));
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Invalid numeric value for column 'Demande' at row " + (rowIndex + 1) + ": " + value, e);
        }
    }

    private boolean isRowEmpty(Row row, DataFormatter formatter) {
        short lastCellNum = row.getLastCellNum();
        for (int i = 0; i < lastCellNum; i++) {
            Cell cell = row.getCell(i);
            String value = formatter.formatCellValue(cell);
            if (value != null && !value.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private VehicleType parseVehicleType(String value) {
        String normalized = value.trim().toUpperCase();
        if (normalized.contains("CITERNE")) {
            return VehicleType.CITERNE;
        }
        if (normalized.contains("SOLO")) {
            return VehicleType.SOLO;
        }
        throw new IllegalStateException("Unknown Accessibilité value: " + value);
    }

    private MilkType parseMilkType(String value) {
        String normalized = value.trim().toUpperCase();
        if (normalized.contains("PREMIUM")) {
            return MilkType.PREMIUM;
        }
        if (normalized.contains("STANDARD")) {
            return MilkType.STANDARD;
        }
        throw new IllegalStateException("Unknown Type de lait value: " + value);
    }

    private VoltageType parseVoltageType(String value) {
        String normalized = value.trim().toUpperCase();
        if (normalized.contains("380")) {
            return VoltageType.V380;
        }
        if (normalized.contains("220")) {
            return VoltageType.V220;
        }
        throw new IllegalStateException("Unknown Voltage value: " + value);
    }

    private Location computeSouthWest(Collection<Location> locationList) {
        double minLatitude = Double.POSITIVE_INFINITY;
        double minLongitude = Double.POSITIVE_INFINITY;

        for (Location location : locationList) {
            minLatitude = Math.min(minLatitude, location.getLatitude());
            minLongitude = Math.min(minLongitude, location.getLongitude());
        }

        return new Location(sequence.incrementAndGet(), minLatitude, minLongitude);
    }

    private Location computeNorthEast(Collection<Location> locationList) {
        double maxLatitude = Double.NEGATIVE_INFINITY;
        double maxLongitude = Double.NEGATIVE_INFINITY;

        for (Location location : locationList) {
            maxLatitude = Math.max(maxLatitude, location.getLatitude());
            maxLongitude = Math.max(maxLongitude, location.getLongitude());
        }

        return new Location(sequence.incrementAndGet(), maxLatitude, maxLongitude);
    }

    private static class ZoneDepotSeed {
        private final String zoneName;
        private final double latitude;
        private final double longitude;

        private ZoneDepotSeed(String zoneName, double latitude, double longitude) {
            this.zoneName = zoneName;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }
}