package org.acme.vehiclerouting.domain;

public class Depot {

    private final long id;
    private final String name;
    private final Location location;

    public Depot(long id, String name, Location location) {
        this.id = id;
        this.name = name;
        this.location = location;
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Location getLocation() {
        return location;
    }
}