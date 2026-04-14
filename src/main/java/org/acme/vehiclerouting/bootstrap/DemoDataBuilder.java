package org.acme.vehiclerouting.bootstrap;

import java.util.List;
import java.util.PrimitiveIterator;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

@ApplicationScoped
public class DemoDataBuilder {

    private static final AtomicLong sequence = new AtomicLong();

    @Inject
    DistanceCalculator distanceCalculator;

    private Location southWestCorner;
    private Location northEastCorner;
    private int customerCount;
    private int vehicleCount;
    private int depotCount;
    private int minDemand;
    private int maxDemand;
    private int vehicleCapacity;

    public static DemoDataBuilder builder() {
        return new DemoDataBuilder();
    }

    public DemoDataBuilder setSouthWestCorner(Location southWestCorner) {
        this.southWestCorner = southWestCorner;
        return this;
    }

    public DemoDataBuilder setNorthEastCorner(Location northEastCorner) {
        this.northEastCorner = northEastCorner;
        return this;
    }

    public DemoDataBuilder setMinDemand(int minDemand) {
        this.minDemand = minDemand;
        return this;
    }

    public DemoDataBuilder setMaxDemand(int maxDemand) {
        this.maxDemand = maxDemand;
        return this;
    }

    public DemoDataBuilder setCustomerCount(int customerCount) {
        this.customerCount = customerCount;
        return this;
    }

    public DemoDataBuilder setVehicleCount(int vehicleCount) {
        this.vehicleCount = vehicleCount;
        return this;
    }

    public DemoDataBuilder setDepotCount(int depotCount) {
        this.depotCount = depotCount;
        return this;
    }

    public DemoDataBuilder setVehicleCapacity(int vehicleCapacity) {
        this.vehicleCapacity = vehicleCapacity;
        return this;
    }

    public VehicleRoutingSolution build() {
        if (minDemand < 1) {
            throw new IllegalStateException("minDemand must be > 0");
        }
        if (maxDemand < 1) {
            throw new IllegalStateException("maxDemand must be > 0");
        }
        if (minDemand >= maxDemand) {
            throw new IllegalStateException("maxDemand must be > minDemand");
        }
        if (vehicleCapacity < 1) {
            throw new IllegalStateException("vehicleCapacity must be > 0");
        }
        if (customerCount < 1) {
            throw new IllegalStateException("customerCount must be > 0");
        }
        if (vehicleCount < 1) {
            throw new IllegalStateException("vehicleCount must be > 0");
        }
        if (depotCount < 1) {
            throw new IllegalStateException("depotCount must be > 0");
        }

        String name = "demo";

        Random random = new Random(0);
        PrimitiveIterator.OfDouble latitudes = random
                .doubles(southWestCorner.getLatitude(), northEastCorner.getLatitude()).iterator();
        PrimitiveIterator.OfDouble longitudes = random
                .doubles(southWestCorner.getLongitude(), northEastCorner.getLongitude()).iterator();

        PrimitiveIterator.OfInt demand = random.ints(minDemand, maxDemand + 1).iterator();

        List<Depot> depotList = List.of(
                new Depot(sequence.incrementAndGet(), "Doukkala", new Location(sequence.incrementAndGet(), 33.22547282, -8.491055635)),
                new Depot(sequence.incrementAndGet(), "HAOUZ", new Location(sequence.incrementAndGet(), 32.51590795, -6.667523803))
        );

        PrimitiveIterator.OfInt depotRandom = random.ints(0, depotList.size()).iterator();

        Supplier<Vehicle> vehicleSupplier = () -> {
            VehicleType vehicleType = random.nextBoolean() ? VehicleType.SOLO : VehicleType.CITERNE;
            VoltageType voltageCapability = vehicleType == VehicleType.CITERNE
                    ? VoltageType.V380
                    : (random.nextBoolean() ? VoltageType.V220 : VoltageType.V380);

            return new Vehicle(
                    sequence.incrementAndGet(),
                    vehicleCapacity,
                    depotList.get(depotRandom.nextInt()),
                    vehicleType,
                    voltageCapability
            );
        };

        List<Vehicle> vehicleList = Stream.generate(vehicleSupplier)
                .limit(vehicleCount)
                .collect(Collectors.toList());

        Supplier<Customer> customerSupplier = () -> new Customer(
                sequence.incrementAndGet(),
                new Location(sequence.incrementAndGet(), latitudes.nextDouble(), longitudes.nextDouble()),
                demand.nextInt(),
                random.nextBoolean() ? VehicleType.SOLO : VehicleType.CITERNE,
                random.nextBoolean() ? MilkType.STANDARD : MilkType.PREMIUM,
                random.nextBoolean() ? VoltageType.V220 : VoltageType.V380
        );

        List<Customer> customerList = Stream.generate(customerSupplier)
                .limit(customerCount)
                .collect(Collectors.toList());

        List<Location> locationList = Stream.concat(
                customerList.stream().map(Customer::getLocation),
                depotList.stream().map(Depot::getLocation)
        ).collect(Collectors.toList());

        distanceCalculator.initDistanceMaps(locationList);

        return new VehicleRoutingSolution(name, locationList,
                depotList, vehicleList, customerList, southWestCorner, northEastCorner);
    }
}