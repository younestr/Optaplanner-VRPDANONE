package org.acme.vehiclerouting.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.optaplanner.core.api.domain.entity.PlanningEntity;
import org.optaplanner.core.api.domain.variable.PlanningListVariable;

@PlanningEntity
public class Vehicle {

    private long id;
    private int capacity;
    private Depot depot;
    private VehicleType type;
    private VoltageType voltageCapability;

    @PlanningListVariable
    private List<Customer> customerList;

    public Vehicle() {
    }

    public Vehicle(long id, int capacity, Depot depot, VehicleType type, VoltageType voltageCapability) {
        this.id = id;
        this.capacity = capacity;
        this.depot = depot;
        this.type = type;
        this.voltageCapability = voltageCapability;
        this.customerList = new ArrayList<>();
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public Depot getDepot() {
        return depot;
    }

    public void setDepot(Depot depot) {
        this.depot = depot;
    }

    public VehicleType getType() {
        return type;
    }

    public void setType(VehicleType type) {
        this.type = type;
    }

    public VoltageType getVoltageCapability() {
        return voltageCapability;
    }

    public void setVoltageCapability(VoltageType voltageCapability) {
        this.voltageCapability = voltageCapability;
    }

    public List<Customer> getCustomerList() {
        return customerList;
    }

    public void setCustomerList(List<Customer> customerList) {
        this.customerList = customerList;
    }

    public List<Location> getRoute() {
        if (customerList.isEmpty()) {
            return Collections.emptyList();
        }

        List<Location> route = new ArrayList<>();

        route.add(depot.getLocation());
        for (Customer customer : customerList) {
            route.add(customer.getLocation());
        }
        route.add(depot.getLocation());

        return route;
    }

    public int getTotalDemand() {
        int totalDemand = 0;
        for (Customer customer : customerList) {
            totalDemand += customer.getDemand();
        }
        return totalDemand;
    }

    public int getStandardDemand() {
        int total = 0;
        for (Customer customer : customerList) {
            if (customer.getMilkType() == MilkType.STANDARD) {
                total += customer.getDemand();
            }
        }
        return total;
    }

    public int getPremiumDemand() {
        int total = 0;
        for (Customer customer : customerList) {
            if (customer.getMilkType() == MilkType.PREMIUM) {
                total += customer.getDemand();
            }
        }
        return total;
    }

    public int getMinorityMilkDemand() {
        return Math.min(getStandardDemand(), getPremiumDemand());
    }

    public int getMilkMixPercentage() {
        int totalDemand = getTotalDemand();
        if (totalDemand == 0) {
            return 0;
        }
        return (int) Math.round((getMinorityMilkDemand() * 100.0) / totalDemand);
    }

    public int getExcessMilkMixPercentage(int maxAllowedMixPercent) {
        return Math.max(0, getMilkMixPercentage() - maxAllowedMixPercent);
    }

    public int getFillRatePercent() {
        if (capacity <= 0) {
            return 0;
        }
        return (int) Math.round((getTotalDemand() * 100.0) / capacity);
    }

    public int getUnderFillPercent() {
        return Math.max(0, 100 - getFillRatePercent());
    }

    public long getTotalDistanceMeters() {
        if (customerList.isEmpty()) {
            return 0;
        }

        long totalDistance = 0;
        Location previousLocation = depot.getLocation();

        for (Customer customer : customerList) {
            totalDistance += previousLocation.getDistanceTo(customer.getLocation());
            previousLocation = customer.getLocation();
        }
        totalDistance += previousLocation.getDistanceTo(depot.getLocation());

        return totalDistance;
    }

    public boolean canServe(Customer customer) {
        if (customer == null || customer.getVoltage() == null || voltageCapability == null) {
            return false;
        }
        if (voltageCapability == VoltageType.V380) {
            return true;
        }
        return customer.getVoltage() == VoltageType.V220;
    }

    @Override
    public String toString() {
        return "Vehicle{" +
                "id=" + id +
                '}';
    }
}