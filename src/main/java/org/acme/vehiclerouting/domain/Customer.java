package org.acme.vehiclerouting.domain;

public class Customer {

    private long id;
    private Location location;
    private int demand;
    private VehicleType accessibility;
    private MilkType milkType;
    private VoltageType voltage;

    public Customer() {
    }

    public Customer(long id, Location location, int demand, VehicleType accessibility, MilkType milkType, VoltageType voltage) {
        this.id = id;
        this.location = location;
        this.demand = demand;
        this.accessibility = accessibility;
        this.milkType = milkType;
        this.voltage = voltage;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public Location getLocation() {
        return location;
    }

    public void setLocation(Location location) {
        this.location = location;
    }

    public int getDemand() {
        return demand;
    }

    public void setDemand(int demand) {
        this.demand = demand;
    }

    public VehicleType getAccessibility() {
        return accessibility;
    }

    public void setAccessibility(VehicleType accessibility) {
        this.accessibility = accessibility;
    }

    public MilkType getMilkType() {
        return milkType;
    }

    public void setMilkType(MilkType milkType) {
        this.milkType = milkType;
    }

    public VoltageType getVoltage() {
        return voltage;
    }

    public void setVoltage(VoltageType voltage) {
        this.voltage = voltage;
    }

    @Override
    public String toString() {
        return "Customer{" +
                "id=" + id +
                '}';
    }
}