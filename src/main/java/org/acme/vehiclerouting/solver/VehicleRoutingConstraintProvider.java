package org.acme.vehiclerouting.solver;

import org.acme.vehiclerouting.domain.Vehicle;
import org.acme.vehiclerouting.domain.VehicleType;
import org.acme.vehiclerouting.domain.VoltageType;
import org.optaplanner.core.api.score.buildin.hardsoftlong.HardSoftLongScore;
import org.optaplanner.core.api.score.stream.Constraint;
import org.optaplanner.core.api.score.stream.ConstraintFactory;
import org.optaplanner.core.api.score.stream.ConstraintProvider;

public class VehicleRoutingConstraintProvider implements ConstraintProvider {

    @Override
    public Constraint[] defineConstraints(ConstraintFactory factory) {
        return new Constraint[] {
                vehicleCapacity(factory),
                customerAccessibility(factory),
                vehicleVoltageCompatibility(factory),
                minimizeMilkTypeMix(factory),
                maximizeFillRate(factory),
                totalDistance(factory),
        };
    }

    /* HARD VEHICLE CAPACITY CONSTRAINT */

    protected Constraint vehicleCapacity(ConstraintFactory factory) {
        return factory.forEach(Vehicle.class)
                .filter(vehicle -> vehicle.getTotalDemand() > vehicle.getCapacity())
                .penalizeLong(HardSoftLongScore.ONE_HARD,
                        vehicle -> vehicle.getTotalDemand() - vehicle.getCapacity())
                .asConstraint("vehicleCapacity");
    }

    /* HARD ACCESSIBILITY CONSTRAINT */

    protected Constraint customerAccessibility(ConstraintFactory factory) {
        return factory.forEach(Vehicle.class)
                .penalizeLong(HardSoftLongScore.ONE_HARD,
                        vehicle -> vehicle.getCustomerList().stream()
                                .filter(customer -> customer.getAccessibility() == VehicleType.SOLO
                                        && vehicle.getType() == VehicleType.CITERNE)
                                .count())
                .asConstraint("customerAccessibility");
    }

    /* SOFT MILK TYPE MIX CONSTRAINT */

    protected Constraint minimizeMilkTypeMix(ConstraintFactory factory) {
        return factory.forEach(Vehicle.class)
                .filter(vehicle -> !vehicle.getCustomerList().isEmpty())
                .penalizeLong(HardSoftLongScore.ofSoft(10),
                        Vehicle::getMinorityMilkDemand)
                .asConstraint("minimizeMilkTypeMix");
    }

    /* SOFT MAXIMIZING FILL RATE CONSTRAINT */

    protected Constraint maximizeFillRate(ConstraintFactory factory) {
        return factory.forEach(Vehicle.class)
                .filter(vehicle -> !vehicle.getCustomerList().isEmpty())
                .penalizeLong(HardSoftLongScore.ofSoft(5),
                        Vehicle::getUnderFillPercent)
                .asConstraint("maximizeFillRate");
    }

    /* HARD VOLTAGE COMPATIBILITY CONSTRAINT */    
    protected Constraint vehicleVoltageCompatibility(ConstraintFactory factory) {
        return factory.forEach(Vehicle.class)
                .penalizeLong(HardSoftLongScore.ONE_HARD,
                        vehicle -> vehicle.getCustomerList().stream()
                                .filter(customer ->
                                        vehicle.getVoltageCapability() == VoltageType.V220
                                                && customer.getVoltage() == VoltageType.V380)
                                .count())
                .asConstraint("vehicleVoltageCompatibility");
        }

    /* MINIMIZING DISTANCE SOFT CONSTRAINT */

    protected Constraint totalDistance(ConstraintFactory factory) {
        return factory.forEach(Vehicle.class)
                .penalizeLong(HardSoftLongScore.ONE_SOFT,
                        Vehicle::getTotalDistanceMeters)
                .asConstraint("distanceFromPreviousStandstill");
    }
}