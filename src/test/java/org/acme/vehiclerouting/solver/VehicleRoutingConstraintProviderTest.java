package org.acme.vehiclerouting.solver;

import java.util.Arrays;

import javax.inject.Inject;

import io.quarkus.test.junit.QuarkusTest;
import org.acme.vehiclerouting.domain.Customer;
import org.acme.vehiclerouting.domain.Depot;
import org.acme.vehiclerouting.domain.Location;
import org.acme.vehiclerouting.domain.MilkType;
import org.acme.vehiclerouting.domain.Vehicle;
import org.acme.vehiclerouting.domain.VehicleRoutingSolution;
import org.acme.vehiclerouting.domain.VehicleType;
import org.acme.vehiclerouting.domain.VoltageType;
import org.acme.vehiclerouting.domain.geo.EuclideanDistanceCalculator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.optaplanner.test.api.score.stream.ConstraintVerifier;

@QuarkusTest
class VehicleRoutingConstraintProviderTest {

    @Inject
    ConstraintVerifier<VehicleRoutingConstraintProvider, VehicleRoutingSolution> constraintVerifier;

    private static final Location location1 = new Location(1L, 0.0, 0.0);
    private static final Location location2 = new Location(2L, 0.0, 4.0);
    private static final Location location3 = new Location(3L, 3.0, 0.0);

    @BeforeAll
    static void initDistanceMaps() {
        new EuclideanDistanceCalculator().initDistanceMaps(Arrays.asList(location1, location2, location3));
    }

    @Test
    void vehicleCapacityUnpenalized() {
        Vehicle vehicleA = new Vehicle(1L, 100, new Depot(1L, "Depot 1", location1), VehicleType.SOLO, VoltageType.V220);
        Customer customer1 = new Customer(2L, location2, 80, VehicleType.SOLO, MilkType.STANDARD, VoltageType.V220);
        vehicleA.getCustomerList().add(customer1);

        constraintVerifier.verifyThat(VehicleRoutingConstraintProvider::vehicleCapacity)
                .given(vehicleA, customer1)
                .penalizesBy(0);
    }

    @Test
    void vehicleCapacityPenalized() {
        Vehicle vehicleA = new Vehicle(1L, 100, new Depot(1L, "Depot 1", location1), VehicleType.SOLO, VoltageType.V220);
        Customer customer1 = new Customer(2L, location2, 80, VehicleType.SOLO, MilkType.STANDARD, VoltageType.V220);
        vehicleA.getCustomerList().add(customer1);

        Customer customer2 = new Customer(3L, location3, 40, VehicleType.SOLO, MilkType.STANDARD, VoltageType.V220);
        vehicleA.getCustomerList().add(customer2);

        constraintVerifier.verifyThat(VehicleRoutingConstraintProvider::vehicleCapacity)
                .given(vehicleA, customer1, customer2)
                .penalizesBy(20);
    }

    @Test
    void totalDistance() {
        Vehicle vehicleA = new Vehicle(1L, 100, new Depot(1L, "Depot 1", location1), VehicleType.SOLO, VoltageType.V220);
        Customer customer1 = new Customer(2L, location2, 80, VehicleType.SOLO, MilkType.STANDARD, VoltageType.V220);
        vehicleA.getCustomerList().add(customer1);

        Customer customer2 = new Customer(3L, location3, 40, VehicleType.SOLO, MilkType.STANDARD, VoltageType.V220);
        vehicleA.getCustomerList().add(customer2);

        constraintVerifier.verifyThat(VehicleRoutingConstraintProvider::totalDistance)
                .given(vehicleA, customer1, customer2)
                .penalizesBy((4 + 5 + 3) * EuclideanDistanceCalculator.METERS_PER_DEGREE);
    }

    @Test
    void vehicleVoltageCompatibilityUnpenalized() {
        Vehicle vehicleA = new Vehicle(1L, 100, new Depot(1L, "Depot 1", location1), VehicleType.SOLO, VoltageType.V380);
        Customer customer1 = new Customer(2L, location2, 50, VehicleType.SOLO, MilkType.STANDARD, VoltageType.V220);
        Customer customer2 = new Customer(3L, location3, 30, VehicleType.SOLO, MilkType.PREMIUM, VoltageType.V380);

        vehicleA.getCustomerList().add(customer1);
        vehicleA.getCustomerList().add(customer2);

        constraintVerifier.verifyThat(VehicleRoutingConstraintProvider::vehicleVoltageCompatibility)
                .given(vehicleA, customer1, customer2)
                .penalizesBy(0);
    }

    @Test
    void vehicleVoltageCompatibilityPenalized() {
        Vehicle vehicleA = new Vehicle(1L, 100, new Depot(1L, "Depot 1", location1), VehicleType.SOLO, VoltageType.V220);
        Customer customer1 = new Customer(2L, location2, 50, VehicleType.SOLO, MilkType.STANDARD, VoltageType.V380);

        vehicleA.getCustomerList().add(customer1);

        constraintVerifier.verifyThat(VehicleRoutingConstraintProvider::vehicleVoltageCompatibility)
                .given(vehicleA, customer1)
                .penalizesBy(1);
    }
}